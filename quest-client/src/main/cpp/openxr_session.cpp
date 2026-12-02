#define XR_USE_PLATFORM_ANDROID
#define XR_USE_GRAPHICS_API_OPENGL_ES
#include <jni.h>
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES2/gl2.h>
#include <GLES2/gl2ext.h>
#include <android/log.h>

#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <sstream>
#include <string>
#include <thread>
#include <utility>
#include <vector>
#include <algorithm>
#include <cerrno>
#include <condition_variable>
#include <deque>
#include <fcntl.h>
#include <poll.h>

#include <arpa/inet.h>
#include <netdb.h>
#include <sys/socket.h>
#include <unistd.h>
#include <sys/time.h>

#define LOG_TAG "AndroidVR-OpenXR"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
std::atomic<bool> gRunning{false};
std::mutex gThreadMutex;
std::thread gSessionThread;

struct PendingHaptic { int hand; float amplitude; XrDuration duration; float frequency; };
std::mutex gHapticMutex;
std::vector<PendingHaptic> gPendingHaptics;

struct Swapchain {
    XrSwapchain handle{XR_NULL_HANDLE};
    int32_t width{0};
    int32_t height{0};
    std::vector<XrSwapchainImageOpenGLESKHR> images;
};

struct ControllerActions {
    XrActionSet set{XR_NULL_HANDLE};
    XrAction gripPose{XR_NULL_HANDLE};
    XrAction trigger{XR_NULL_HANDLE};
    XrAction squeeze{XR_NULL_HANDLE};
    XrAction thumbstick{XR_NULL_HANDLE};
    XrAction primary{XR_NULL_HANDLE};
    XrAction secondary{XR_NULL_HANDLE};
    XrAction menu{XR_NULL_HANDLE};
    XrAction stickClick{XR_NULL_HANDLE};
    XrAction haptic{XR_NULL_HANDLE};
    XrPath hands[2]{XR_NULL_PATH, XR_NULL_PATH};
    XrSpace gripSpaces[2]{XR_NULL_HANDLE, XR_NULL_HANDLE};
};

struct EglState {
    EGLDisplay display{EGL_NO_DISPLAY};
    EGLConfig config{nullptr};
    EGLContext context{EGL_NO_CONTEXT};
    EGLSurface surface{EGL_NO_SURFACE};
};

void reportStatus(JNIEnv* env, jobject activity, jmethodID callback, const std::string& message) {
    if (!callback || !activity) return;
    jstring value = env->NewStringUTF(message.c_str());
    env->CallVoidMethod(activity, callback, value);
    env->DeleteLocalRef(value);
    if (env->ExceptionCheck()) env->ExceptionClear();
}

bool checkXr(XrResult result, const char* stage, JNIEnv* env, jobject activity,
             jmethodID callback) {
    if (XR_SUCCEEDED(result)) return true;
    std::ostringstream message;
    message << stage << " failed (OpenXR result " << static_cast<int>(result) << ")";
    reportStatus(env, activity, callback, message.str());
    return false;
}

bool hasExtension(const std::vector<XrExtensionProperties>& extensions, const char* name) {
    return std::any_of(extensions.begin(), extensions.end(), [name](const auto& item) {
        return std::strcmp(item.extensionName, name) == 0;
    });
}

bool createEgl(EglState& egl) {
    egl.display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (egl.display == EGL_NO_DISPLAY) return false;
    EGLint major = 0, minor = 0;
    if (!eglInitialize(egl.display, &major, &minor)) return false;

    const EGLint configAttributes[] = {
        EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
        EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT_KHR,
        EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_NONE
    };
    EGLint count = 0;
    if (!eglChooseConfig(egl.display, configAttributes, &egl.config, 1, &count) || count < 1)
        return false;

    const EGLint contextAttributes[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
    egl.context = eglCreateContext(egl.display, egl.config, EGL_NO_CONTEXT, contextAttributes);
    if (egl.context == EGL_NO_CONTEXT) return false;

    const EGLint pbufferAttributes[] = {EGL_WIDTH, 16, EGL_HEIGHT, 16, EGL_NONE};
    egl.surface = eglCreatePbufferSurface(egl.display, egl.config, pbufferAttributes);
    if (egl.surface == EGL_NO_SURFACE) return false;
    return eglMakeCurrent(egl.display, egl.surface, egl.surface, egl.context) == EGL_TRUE;
}

void destroyEgl(EglState& egl) {
    if (egl.display != EGL_NO_DISPLAY) {
        eglMakeCurrent(egl.display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        if (egl.surface != EGL_NO_SURFACE) eglDestroySurface(egl.display, egl.surface);
        if (egl.context != EGL_NO_CONTEXT) eglDestroyContext(egl.display, egl.context);
        eglTerminate(egl.display);
    }
    egl = {};
}

GLuint compileShader(GLenum type, const char* source) {
    GLuint shader = glCreateShader(type);
    glShaderSource(shader, 1, &source, nullptr);
    glCompileShader(shader);
    GLint ok = GL_FALSE;
    glGetShaderiv(shader, GL_COMPILE_STATUS, &ok);
    if (!ok) {
        char log[1024]{};
        glGetShaderInfoLog(shader, sizeof(log), nullptr, log);
        LOGE("Shader compile failed: %s", log);
        glDeleteShader(shader);
        return 0;
    }
    return shader;
}

GLuint createVideoProgram() {
    const char* vertex = R"(
        attribute vec2 aPosition;
        varying vec2 vUv;
        void main() {
            gl_Position = vec4(aPosition, 0.0, 1.0);
            vUv = aPosition * 0.5 + 0.5;
        })";
    const char* fragment = R"(
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        varying vec2 vUv;
        uniform samplerExternalOES uVideo;
        uniform mat4 uTexMatrix;
        uniform float uEye;
        uniform float uPackedStereo;
        uniform float uVideoAspect;
        uniform float uViewportAspect;
        uniform float uUseVideo;
        uniform float uTime;
        void main() {
            vec2 imageUv = vUv;
            if (uVideoAspect > uViewportAspect) {
                imageUv.y = (vUv.y - 0.5) * (uViewportAspect / uVideoAspect) + 0.5;
            } else {
                imageUv.x = (vUv.x - 0.5) * (uVideoAspect / uViewportAspect) + 0.5;
            }
            float insideImage = step(0.0, imageUv.x) * step(imageUv.x, 1.0) *
                                step(0.0, imageUv.y) * step(imageUv.y, 1.0);
            vec2 packedUv = vec2(mix(imageUv.x, imageUv.x * 0.5 + uEye * 0.5, uPackedStereo), imageUv.y);
            vec4 transformed = uTexMatrix * vec4(packedUv, 0.0, 1.0);
            vec3 base = vec3(0.025 + 0.02 * uEye, 0.08, 0.16 + 0.04 * uEye);
            float grid = step(0.985, fract(vUv.x * 16.0)) +
                         step(0.985, fract(vUv.y * 10.0));
            float marker = 1.0 - step(0.025,
                distance(vUv, vec2(fract(uTime * 0.12), 0.5)));
            vec3 diagnostic = mix(base, vec3(0.15, 0.65, 0.9), clamp(grid, 0.0, 1.0) * 0.4);
            diagnostic = mix(diagnostic, vec3(1.0), marker);
            vec4 video = texture2D(uVideo, transformed.xy);
            float videoMix = uUseVideo * insideImage;
            gl_FragColor = vec4(mix(diagnostic, video.rgb, videoMix), 1.0);
        })";
    GLuint vs = compileShader(GL_VERTEX_SHADER, vertex);
    GLuint fs = compileShader(GL_FRAGMENT_SHADER, fragment);
    if (!vs || !fs) return 0;
    GLuint program = glCreateProgram();
    glAttachShader(program, vs);
    glAttachShader(program, fs);
    glBindAttribLocation(program, 0, "aPosition");
    glLinkProgram(program);
    GLint ok = GL_FALSE;
    glGetProgramiv(program, GL_LINK_STATUS, &ok);
    glDeleteShader(vs);
    glDeleteShader(fs);
    if (!ok) {
        char log[1024]{};
        glGetProgramInfoLog(program, sizeof(log), nullptr, log);
        LOGE("Program link failed: %s", log);
        glDeleteProgram(program);
        return 0;
    }
    return program;
}

bool sendAll(int fd, const std::string& payload) {
    size_t sent = 0;
    while (sent < payload.size()) {
        const ssize_t count = send(fd, payload.data() + sent, payload.size() - sent, MSG_NOSIGNAL);
        if (count < 0) {
            if (errno == EINTR) continue;
            return false;
        }
        if (count == 0) return false;
        sent += static_cast<size_t>(count);
    }
    return true;
}

int connectTracking(const std::string& host, int port) {
    if (host.empty()) return -1;
    addrinfo hints{};
    hints.ai_family = AF_UNSPEC;
    hints.ai_socktype = SOCK_STREAM;
    addrinfo* addresses = nullptr;
    const std::string service = std::to_string(port);
    if (getaddrinfo(host.c_str(), service.c_str(), &hints, &addresses) != 0) return -1;
    int connectedFd = -1;
    for (addrinfo* address = addresses; address; address = address->ai_next) {
        const int fd = socket(address->ai_family, address->ai_socktype, address->ai_protocol);
        if (fd < 0) continue;
        const int originalFlags = fcntl(fd, F_GETFL, 0);
        if (originalFlags < 0 || fcntl(fd, F_SETFL, originalFlags | O_NONBLOCK) < 0) {
            close(fd);
            continue;
        }
        int result = connect(fd, address->ai_addr, address->ai_addrlen);
        if (result < 0 && errno == EINPROGRESS) {
            pollfd descriptor{fd, POLLOUT, 0};
            result = poll(&descriptor, 1, 300);
            if (result > 0 && (descriptor.revents & POLLOUT) != 0) {
                int socketError = 0;
                socklen_t errorLength = sizeof(socketError);
                if (getsockopt(fd, SOL_SOCKET, SO_ERROR, &socketError, &errorLength) == 0 &&
                    socketError == 0) {
                    result = 0;
                } else {
                    result = -1;
                }
            } else {
                result = -1;
            }
        }
        if (result == 0 && fcntl(fd, F_SETFL, originalFlags) == 0) {
            timeval timeout{0, 20000};
            setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof(timeout));
            connectedFd = fd;
            break;
        }
        close(fd);
    }
    freeaddrinfo(addresses);
    return connectedFd;
}

class TrackingSender {
public:
    void start(const std::string& host) {
        if (host.empty() || running_.exchange(true)) return;
        host_ = host;
        worker_ = std::thread([this] { run(); });
    }

    void enqueue(const std::string& sample) {
        if (!running_) return;
        std::lock_guard<std::mutex> guard(mutex_);
        if (queue_.size() >= 2) queue_.pop_front();
        queue_.push_back(sample + "\n");
        condition_.notify_one();
    }

    void stop() {
        running_ = false;
        condition_.notify_all();
        const int fd = activeFd_.exchange(-1);
        if (fd >= 0) {
            shutdown(fd, SHUT_RDWR);
            close(fd);
        }
        if (worker_.joinable()) worker_.join();
        std::lock_guard<std::mutex> guard(mutex_);
        queue_.clear();
    }

private:
    void run() {
        while (running_) {
            const int fd = connectTracking(host_, 47779);
            if (fd < 0) {
                std::unique_lock<std::mutex> guard(mutex_);
                condition_.wait_for(guard, std::chrono::seconds(1), [this] {
                    return !running_.load();
                });
                continue;
            }
            activeFd_ = fd;
            while (running_) {
                std::string payload;
                {
                    std::unique_lock<std::mutex> guard(mutex_);
                    condition_.wait_for(guard, std::chrono::milliseconds(100), [this] {
                        return !running_.load() || !queue_.empty();
                    });
                    if (!running_) break;
                    if (queue_.empty()) continue;
                    payload = std::move(queue_.front());
                    queue_.pop_front();
                }
                if (!sendAll(fd, payload)) break;
            }
            int expected = fd;
            if (activeFd_.compare_exchange_strong(expected, -1)) close(fd);
        }
    }

    std::string host_;
    std::atomic<bool> running_{false};
    std::atomic<int> activeFd_{-1};
    std::mutex mutex_;
    std::condition_variable condition_;
    std::deque<std::string> queue_;
    std::thread worker_;
};

float finiteOrZero(float value) {
    return std::isfinite(value) ? value : 0.0f;
}
void appendVector(std::ostringstream& out, const XrVector3f& p) {
    out << "[" << finiteOrZero(p.x) << "," << finiteOrZero(p.y) << ","
        << finiteOrZero(p.z) << "]";
}
void appendQuaternion(std::ostringstream& out, const XrQuaternionf& q) {
    out << "[" << finiteOrZero(q.x) << "," << finiteOrZero(q.y) << ","
        << finiteOrZero(q.z) << "," << finiteOrZero(q.w) << "]";
}

XrPath makePath(XrInstance instance, const char* value) {
    XrPath path = XR_NULL_PATH;
    xrStringToPath(instance, value, &path);
    return path;
}

XrAction makeAction(XrInstance instance, XrActionSet set, XrActionType type,
                    const char* name, const char* localized,
                    const XrPath* hands, uint32_t handCount) {
    XrActionCreateInfo info{XR_TYPE_ACTION_CREATE_INFO};
    std::strncpy(info.actionName, name, XR_MAX_ACTION_NAME_SIZE - 1);
    std::strncpy(info.localizedActionName, localized, XR_MAX_LOCALIZED_ACTION_NAME_SIZE - 1);
    info.actionType = type;
    info.countSubactionPaths = handCount;
    info.subactionPaths = hands;
    XrAction action = XR_NULL_HANDLE;
    if (XR_FAILED(xrCreateAction(set, &info, &action))) return XR_NULL_HANDLE;
    return action;
}

bool createControllerActions(XrInstance instance, XrSession session, ControllerActions& input) {
    input.hands[0] = makePath(instance, "/user/hand/left");
    input.hands[1] = makePath(instance, "/user/hand/right");
    XrActionSetCreateInfo setInfo{XR_TYPE_ACTION_SET_CREATE_INFO};
    std::strncpy(setInfo.actionSetName, "androidvr_input", XR_MAX_ACTION_SET_NAME_SIZE - 1);
    std::strncpy(setInfo.localizedActionSetName, "AndroidVR Input", XR_MAX_LOCALIZED_ACTION_SET_NAME_SIZE - 1);
    setInfo.priority = 0;
    if (XR_FAILED(xrCreateActionSet(instance, &setInfo, &input.set))) return false;

    input.gripPose = makeAction(instance, input.set, XR_ACTION_TYPE_POSE_INPUT,
        "grip_pose", "Grip Pose", input.hands, 2);
    input.trigger = makeAction(instance, input.set, XR_ACTION_TYPE_FLOAT_INPUT,
        "trigger", "Trigger", input.hands, 2);
    input.squeeze = makeAction(instance, input.set, XR_ACTION_TYPE_FLOAT_INPUT,
        "squeeze", "Squeeze", input.hands, 2);
    input.thumbstick = makeAction(instance, input.set, XR_ACTION_TYPE_VECTOR2F_INPUT,
        "thumbstick", "Thumbstick", input.hands, 2);
    input.primary = makeAction(instance, input.set, XR_ACTION_TYPE_BOOLEAN_INPUT,
        "primary", "Primary Button", input.hands, 2);
    input.secondary = makeAction(instance, input.set, XR_ACTION_TYPE_BOOLEAN_INPUT,
        "secondary", "Secondary Button", input.hands, 2);
    input.menu = makeAction(instance, input.set, XR_ACTION_TYPE_BOOLEAN_INPUT,
        "menu", "Menu Button", input.hands, 2);
    input.stickClick = makeAction(instance, input.set, XR_ACTION_TYPE_BOOLEAN_INPUT,
        "stick_click", "Thumbstick Click", input.hands, 2);
    input.haptic = makeAction(instance, input.set, XR_ACTION_TYPE_VIBRATION_OUTPUT,
        "haptic", "Haptic Output", input.hands, 2);

    const XrPath profile = makePath(instance, "/interaction_profiles/oculus/touch_controller");
    std::vector<XrActionSuggestedBinding> bindings;
    auto add = [&](XrAction action, const char* path) {
        if (action != XR_NULL_HANDLE) bindings.push_back({action, makePath(instance, path)});
    };
    add(input.gripPose, "/user/hand/left/input/grip/pose");
    add(input.gripPose, "/user/hand/right/input/grip/pose");
    add(input.trigger, "/user/hand/left/input/trigger/value");
    add(input.trigger, "/user/hand/right/input/trigger/value");
    add(input.squeeze, "/user/hand/left/input/squeeze/value");
    add(input.squeeze, "/user/hand/right/input/squeeze/value");
    add(input.thumbstick, "/user/hand/left/input/thumbstick");
    add(input.thumbstick, "/user/hand/right/input/thumbstick");
    add(input.primary, "/user/hand/left/input/x/click");
    add(input.primary, "/user/hand/right/input/a/click");
    add(input.secondary, "/user/hand/left/input/y/click");
    add(input.secondary, "/user/hand/right/input/b/click");
    add(input.menu, "/user/hand/left/input/menu/click");
    add(input.stickClick, "/user/hand/left/input/thumbstick/click");
    add(input.stickClick, "/user/hand/right/input/thumbstick/click");
    add(input.haptic, "/user/hand/left/output/haptic");
    add(input.haptic, "/user/hand/right/output/haptic");
    XrInteractionProfileSuggestedBinding suggested{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};
    suggested.interactionProfile = profile;
    suggested.countSuggestedBindings = static_cast<uint32_t>(bindings.size());
    suggested.suggestedBindings = bindings.data();
    xrSuggestInteractionProfileBindings(instance, &suggested);

    XrSessionActionSetsAttachInfo attach{XR_TYPE_SESSION_ACTION_SETS_ATTACH_INFO};
    attach.countActionSets = 1;
    attach.actionSets = &input.set;
    if (XR_FAILED(xrAttachSessionActionSets(session, &attach))) return false;

    for (int hand = 0; hand < 2; ++hand) {
        XrActionSpaceCreateInfo spaceInfo{XR_TYPE_ACTION_SPACE_CREATE_INFO};
        spaceInfo.action = input.gripPose;
        spaceInfo.subactionPath = input.hands[hand];
        spaceInfo.poseInActionSpace.orientation.w = 1.0f;
        if (input.gripPose != XR_NULL_HANDLE)
            xrCreateActionSpace(session, &spaceInfo, &input.gripSpaces[hand]);
    }
    return true;
}

void destroyControllerActions(ControllerActions& input) {
    for (auto& space : input.gripSpaces) {
        if (space != XR_NULL_HANDLE) xrDestroySpace(space);
        space = XR_NULL_HANDLE;
    }
    if (input.set != XR_NULL_HANDLE) xrDestroyActionSet(input.set);
    input.set = XR_NULL_HANDLE;
}

void syncControllerActions(XrSession session, const ControllerActions& input) {
    if (input.set == XR_NULL_HANDLE) return;
    XrActiveActionSet active{input.set, XR_NULL_PATH};
    XrActionsSyncInfo sync{XR_TYPE_ACTIONS_SYNC_INFO};
    sync.countActiveActionSets = 1;
    sync.activeActionSets = &active;
    xrSyncActions(session, &sync);
}

std::string trackingJson(XrSession session, XrSpace viewSpace, XrSpace localSpace, XrTime time,
                         PFN_xrLocateHandJointsEXT locateHands,
                         XrHandTrackerEXT leftTracker, XrHandTrackerEXT rightTracker,
                         const ControllerActions& controllers,
                         XrViewStateFlags viewStateFlags,
                         XrDuration predictedDisplayPeriod,
                         const std::vector<XrView>& locatedViews,
                         const std::vector<XrViewConfigurationView>& viewConfigs) {
    XrSpaceLocation head{XR_TYPE_SPACE_LOCATION};
    XrResult headResult = xrLocateSpace(viewSpace, localSpace, time, &head);
    std::ostringstream out;
    out << "{\"type\":\"tracking_sample\",\"time_ns\":" << time
        << ",\"predicted_display_time_ns\":" << time
        << ",\"predicted_display_period_ns\":" << predictedDisplayPeriod
        << ",\"time_source\":\"quest_monotonic\","
        << "\"coordinate_space\":{\"name\":\"local\",\"handedness\":\"right\","
        << "\"units\":\"meters\",\"up\":\"+y\",\"forward\":\"-z\"}"
        << ",\"head\":{\"valid\":"
        << ((XR_SUCCEEDED(headResult) &&
             (head.locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT) &&
             (head.locationFlags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT)) ? "true" : "false")
        << ",\"position\":";
    appendVector(out, head.pose.position);
    out << ",\"orientation\":";
    appendQuaternion(out, head.pose.orientation);
    std::vector<size_t> validViewIndices;
    for (size_t index = 0; index < locatedViews.size(); ++index) {
        const auto& fov = locatedViews[index].fov;
        if (std::isfinite(fov.angleLeft) && std::isfinite(fov.angleRight) &&
            std::isfinite(fov.angleUp) && std::isfinite(fov.angleDown) &&
            fov.angleLeft < 0.0f && fov.angleRight > 0.0f &&
            fov.angleUp > 0.0f && fov.angleDown < 0.0f &&
            index < viewConfigs.size()) {
            validViewIndices.push_back(index);
        }
    }
    out << "},\"view_configuration\":{\"view_count\":" << validViewIndices.size()
        << ",\"views\":[";
    for (size_t viewIndex = 0; viewIndex < validViewIndices.size(); ++viewIndex) {
        if (viewIndex) out << ",";
        const size_t index = validViewIndices[viewIndex];
        const auto& view = locatedViews[index];
        const auto& config = viewConfigs[index];
        const bool viewPoseValid =
            (viewStateFlags & XR_VIEW_STATE_POSITION_VALID_BIT) != 0 &&
            (viewStateFlags & XR_VIEW_STATE_ORIENTATION_VALID_BIT) != 0;
        out << "{\"fov\":{\"left\":" << finiteOrZero(view.fov.angleLeft)
            << ",\"right\":" << finiteOrZero(view.fov.angleRight)
            << ",\"up\":" << finiteOrZero(view.fov.angleUp)
            << ",\"down\":" << finiteOrZero(view.fov.angleDown)
            << "},\"resolution\":{\"width\":" << config.recommendedImageRectWidth
            << ",\"height\":" << config.recommendedImageRectHeight
            << "},\"pose_valid\":" << (viewPoseValid ? "true" : "false")
            << ",\"pose\":{\"position\":");
        appendVector(out, view.pose.position);
        out << ",\"orientation\":";
        appendQuaternion(out, view.pose.orientation);
        out << "}}";
    }
    out << "]},\"hands\":{";

    const char* names[] = {"left", "right"};
    XrHandTrackerEXT trackers[] = {leftTracker, rightTracker};
    for (int hand = 0; hand < 2; ++hand) {
        if (hand) out << ",";
        out << "\"" << names[hand] << "\":";
        if (!trackers[hand] || !locateHands) {
            out << "{\"active\":false}";
            continue;
        }
        std::vector<XrHandJointLocationEXT> joints(XR_HAND_JOINT_COUNT_EXT);
        XrHandJointLocationsEXT locations{XR_TYPE_HAND_JOINT_LOCATIONS_EXT};
        locations.jointCount = static_cast<uint32_t>(joints.size());
        locations.jointLocations = joints.data();
        XrHandJointsLocateInfoEXT locateInfo{XR_TYPE_HAND_JOINTS_LOCATE_INFO_EXT};
        locateInfo.baseSpace = localSpace;
        locateInfo.time = time;
        XrResult result = locateHands(trackers[hand], &locateInfo, &locations);
        const bool active = XR_SUCCEEDED(result) && locations.isActive;
        out << "{\"active\":" << (active ? "true" : "false");
        if (active) {
            out << ",\"joints\":[";
            for (size_t jointIndex = 0; jointIndex < joints.size(); ++jointIndex) {
                if (jointIndex) out << ",";
                const auto& joint = joints[jointIndex];
                const bool positionValid =
                    (joint.locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT) != 0;
                const bool orientationValid =
                    (joint.locationFlags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT) != 0;
                out << "{\"id\":" << jointIndex
                    << ",\"position_valid\":" << (positionValid ? "true" : "false")
                    << ",\"orientation_valid\":" << (orientationValid ? "true" : "false")
                    << ",\"position\":";
                appendVector(out, joint.pose.position);
                out << ",\"orientation\":";
                appendQuaternion(out, joint.pose.orientation);
                out << ",\"radius\":" << finiteOrZero(joint.radius) << "}";
            }
            out << "]";
        }
        out << "}";
    }
    out << "},\"controllers\":{";
    for (int hand = 0; hand < 2; ++hand) {
        if (hand) out << ",";
        out << (hand == 0 ? "\"left\":" : "\"right\":");
        XrActionStateGetInfo getInfo{XR_TYPE_ACTION_STATE_GET_INFO};
        getInfo.subactionPath = controllers.hands[hand];
        XrActionStatePose poseState{XR_TYPE_ACTION_STATE_POSE};
        if (controllers.gripPose != XR_NULL_HANDLE) {
            getInfo.action = controllers.gripPose;
            xrGetActionStatePose(session, &getInfo, &poseState);
        }
        XrSpaceLocation grip{XR_TYPE_SPACE_LOCATION};
        bool poseValid = false;
        if (controllers.gripSpaces[hand] != XR_NULL_HANDLE) {
            XrResult poseResult = xrLocateSpace(controllers.gripSpaces[hand], localSpace, time, &grip);
            poseValid = XR_SUCCEEDED(poseResult) &&
                (grip.locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT) &&
                (grip.locationFlags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT);
        }
        auto readFloat = [&](XrAction action) {
            XrActionStateFloat state{XR_TYPE_ACTION_STATE_FLOAT};
            if (action != XR_NULL_HANDLE) {
                getInfo.action = action;
                xrGetActionStateFloat(session, &getInfo, &state);
            }
            return state.isActive ? state.currentState : 0.0f;
        };
        auto readBool = [&](XrAction action) {
            XrActionStateBoolean state{XR_TYPE_ACTION_STATE_BOOLEAN};
            if (action != XR_NULL_HANDLE) {
                getInfo.action = action;
                xrGetActionStateBoolean(session, &getInfo, &state);
            }
            return state.isActive && state.currentState;
        };
        XrActionStateVector2f stick{XR_TYPE_ACTION_STATE_VECTOR2F};
        if (controllers.thumbstick != XR_NULL_HANDLE) {
            getInfo.action = controllers.thumbstick;
            xrGetActionStateVector2f(session, &getInfo, &stick);
        }
        out << "{\"pose_valid\":" << (poseValid ? "true" : "false")
            << ",\"position\":";
        appendVector(out, grip.pose.position);
        out << ",\"orientation\":";
        appendQuaternion(out, grip.pose.orientation);
        out << ",\"trigger\":" << finiteOrZero(readFloat(controllers.trigger))
            << ",\"squeeze\":" << finiteOrZero(readFloat(controllers.squeeze))
            << ",\"stick\":[" << finiteOrZero(stick.isActive ? stick.currentState.x : 0.0f)
            << "," << finiteOrZero(stick.isActive ? stick.currentState.y : 0.0f) << "]"
            << ",\"primary\":" << (readBool(controllers.primary) ? "true" : "false")
            << ",\"secondary\":" << (readBool(controllers.secondary) ? "true" : "false")
            << ",\"menu\":" << (readBool(controllers.menu) ? "true" : "false")
            << ",\"stick_click\":" << (readBool(controllers.stickClick) ? "true" : "false")
            << "}";
    }
    out << "}}";
    return out.str();
}

void destroySwapchains(std::vector<Swapchain>& swapchains) {
    for (auto& swapchain : swapchains) {
        if (swapchain.handle != XR_NULL_HANDLE) xrDestroySwapchain(swapchain.handle);
    }
    swapchains.clear();
}

void runSession(JavaVM* vm, jobject activity, std::string host) {
    JNIEnv* env = nullptr;
    bool attached = false;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        if (vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return;
        attached = true;
    }
    jclass activityClass = env->GetObjectClass(activity);
    jmethodID statusCallback = env->GetMethodID(activityClass, "onNativeStatus", "(Ljava/lang/String;)V");
    jmethodID createSurfaceCallback = env->GetMethodID(activityClass, "onOpenXrVideoSurfaceCreated",
        "(I)Landroid/view/Surface;");
    jmethodID updateTextureCallback = env->GetMethodID(activityClass, "updateOpenXrVideoTexture", "()[F");
    jmethodID packedStereoCallback = env->GetMethodID(activityClass, "isOpenXrPackedStereo", "()Z");
    jmethodID videoAspectCallback = env->GetMethodID(activityClass, "getOpenXrVideoAspect", "()F");
    jmethodID stoppedCallback = env->GetMethodID(activityClass, "onOpenXrSessionStopped", "()V");
    jmethodID trackingCallback = env->GetMethodID(activityClass, "onNativeTrackingSample", "(Ljava/lang/String;)V");

    auto finish = [&]() {
        gRunning = false;
        { std::lock_guard<std::mutex> hapticLock(gHapticMutex); gPendingHaptics.clear(); }
        if (stoppedCallback) env->CallVoidMethod(activity, stoppedCallback);
        if (env->ExceptionCheck()) env->ExceptionClear();
        if (activityClass) env->DeleteLocalRef(activityClass);
        env->DeleteGlobalRef(activity);
        if (attached) vm->DetachCurrentThread();
        gRunning = false;
    };

    reportStatus(env, activity, statusCallback, "Initializing Quest OpenXR session…");
    PFN_xrInitializeLoaderKHR initializeLoader = nullptr;
    XrResult result = xrGetInstanceProcAddr(XR_NULL_HANDLE, "xrInitializeLoaderKHR",
        reinterpret_cast<PFN_xrVoidFunction*>(&initializeLoader));
    if (XR_FAILED(result) || !initializeLoader) {
        reportStatus(env, activity, statusCallback, "OpenXR Android loader initialization is unavailable.");
        finish(); return;
    }
    XrLoaderInitInfoAndroidKHR loaderInfo{XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR};
    loaderInfo.applicationVM = vm;
    loaderInfo.applicationContext = activity;
    result = initializeLoader(reinterpret_cast<const XrLoaderInitInfoBaseHeaderKHR*>(&loaderInfo));
    if (XR_FAILED(result)) {
        reportStatus(env, activity, statusCallback, "OpenXR loader initialization failed.");
        finish(); return;
    }

    uint32_t extCount = 0;
    result = xrEnumerateInstanceExtensionProperties(nullptr, 0, &extCount, nullptr);
    if (XR_FAILED(result)) {
        reportStatus(env, activity, statusCallback, "Could not enumerate OpenXR extensions.");
        finish(); return;
    }
    std::vector<XrExtensionProperties> available(extCount);
    for (auto& ext : available) ext = {XR_TYPE_EXTENSION_PROPERTIES};
    if (extCount) xrEnumerateInstanceExtensionProperties(nullptr, extCount, &extCount, available.data());

    const bool androidExt = hasExtension(available, XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME);
    const bool glesExt = hasExtension(available, XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME);
    const bool handsExt = hasExtension(available, XR_EXT_HAND_TRACKING_EXTENSION_NAME);
    if (!androidExt || !glesExt) {
        reportStatus(env, activity, statusCallback,
            "Runtime is missing Android instance creation or OpenGL ES support.");
        finish(); return;
    }

    const char* enabled[] = {XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME,
        XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME, XR_EXT_HAND_TRACKING_EXTENSION_NAME};
    std::vector<const char*> enabledNames{enabled[0], enabled[1]};
    if (handsExt) enabledNames.push_back(enabled[2]);

    XrInstanceCreateInfoAndroidKHR androidInfo{XR_TYPE_INSTANCE_CREATE_INFO_ANDROID_KHR};
    androidInfo.applicationVM = vm;
    androidInfo.applicationActivity = activity;
    XrInstanceCreateInfo instanceInfo{XR_TYPE_INSTANCE_CREATE_INFO};
    instanceInfo.next = &androidInfo;
    std::strncpy(instanceInfo.applicationInfo.applicationName, "AndroidVR Client",
                 XR_MAX_APPLICATION_NAME_SIZE - 1);
    instanceInfo.applicationInfo.applicationVersion = 4;
    std::strncpy(instanceInfo.applicationInfo.engineName, "AndroidVR Host",
                 XR_MAX_ENGINE_NAME_SIZE - 1);
    instanceInfo.applicationInfo.engineVersion = 1;
    instanceInfo.applicationInfo.apiVersion = XR_CURRENT_API_VERSION;
    instanceInfo.enabledExtensionCount = static_cast<uint32_t>(enabledNames.size());
    instanceInfo.enabledExtensionNames = enabledNames.data();

    XrInstance instance = XR_NULL_HANDLE;
    result = xrCreateInstance(&instanceInfo, &instance);
    if (!checkXr(result, "xrCreateInstance", env, activity, statusCallback)) { finish(); return; }

    XrSystemGetInfo systemInfo{XR_TYPE_SYSTEM_GET_INFO};
    systemInfo.formFactor = XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY;
    XrSystemId systemId = XR_NULL_SYSTEM_ID;
    result = xrGetSystem(instance, &systemInfo, &systemId);
    if (!checkXr(result, "xrGetSystem", env, activity, statusCallback)) {
        xrDestroyInstance(instance); finish(); return;
    }

    PFN_xrGetOpenGLESGraphicsRequirementsKHR getGlesRequirements = nullptr;
    result = xrGetInstanceProcAddr(instance, "xrGetOpenGLESGraphicsRequirementsKHR",
        reinterpret_cast<PFN_xrVoidFunction*>(&getGlesRequirements));
    if (XR_FAILED(result) || !getGlesRequirements) {
        reportStatus(env, activity, statusCallback, "OpenXR GLES requirements entry point unavailable.");
        xrDestroyInstance(instance); finish(); return;
    }
    XrGraphicsRequirementsOpenGLESKHR glesRequirements{
        XR_TYPE_GRAPHICS_REQUIREMENTS_OPENGL_ES_KHR};
    result = getGlesRequirements(instance, systemId, &glesRequirements);
    if (XR_FAILED(result)) {
        reportStatus(env, activity, statusCallback, "Could not query OpenXR GLES requirements.");
        xrDestroyInstance(instance); finish(); return;
    }

    EglState egl;
    if (!createEgl(egl)) {
        reportStatus(env, activity, statusCallback, "Could not create the OpenGL ES context.");
        destroyEgl(egl); xrDestroyInstance(instance); finish(); return;
    }

    XrGraphicsBindingOpenGLESAndroidKHR graphicsBinding{
        XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};
    graphicsBinding.display = egl.display;
    graphicsBinding.config = egl.config;
    graphicsBinding.context = egl.context;
    XrSessionCreateInfo sessionInfo{XR_TYPE_SESSION_CREATE_INFO};
    sessionInfo.next = &graphicsBinding;
    sessionInfo.systemId = systemId;
    XrSession session = XR_NULL_HANDLE;
    result = xrCreateSession(instance, &sessionInfo, &session);
    if (!checkXr(result, "xrCreateSession", env, activity, statusCallback)) {
        destroyEgl(egl); xrDestroyInstance(instance); finish(); return;
    }

    uint32_t viewCount = 0;
    XrViewConfigurationType viewType = XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;
    result = xrEnumerateViewConfigurationViews(instance, systemId, viewType, 0, &viewCount, nullptr);
    std::vector<XrViewConfigurationView> viewConfigs(viewCount);
    for (auto& view : viewConfigs) view = {XR_TYPE_VIEW_CONFIGURATION_VIEW};
    if (XR_SUCCEEDED(result) && viewCount) {
        result = xrEnumerateViewConfigurationViews(instance, systemId, viewType,
            viewCount, &viewCount, viewConfigs.data());
    }
    if (!checkXr(result, "xrEnumerateViewConfigurationViews", env, activity, statusCallback) ||
        viewCount != 2) {
        xrDestroySession(session); destroyEgl(egl); xrDestroyInstance(instance); finish(); return;
    }

    uint32_t formatCount = 0;
    xrEnumerateSwapchainFormats(session, 0, &formatCount, nullptr);
    std::vector<int64_t> formats(formatCount);
    if (formatCount) xrEnumerateSwapchainFormats(session, formatCount, &formatCount, formats.data());
    int64_t selectedFormat = GL_RGBA8;
    if (std::find(formats.begin(), formats.end(), GL_SRGB8_ALPHA8) != formats.end())
        selectedFormat = GL_SRGB8_ALPHA8;
    else if (std::find(formats.begin(), formats.end(), GL_RGBA8) == formats.end() && !formats.empty())
        selectedFormat = formats.front();

    std::vector<Swapchain> swapchains(viewCount);
    for (uint32_t i = 0; i < viewCount; ++i) {
        auto& sc = swapchains[i];
        sc.width = static_cast<int32_t>(viewConfigs[i].recommendedImageRectWidth);
        sc.height = static_cast<int32_t>(viewConfigs[i].recommendedImageRectHeight);
        XrSwapchainCreateInfo info{XR_TYPE_SWAPCHAIN_CREATE_INFO};
        info.usageFlags = XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT;
        info.format = selectedFormat;
        info.sampleCount = viewConfigs[i].recommendedSwapchainSampleCount;
        info.width = sc.width;
        info.height = sc.height;
        info.faceCount = 1;
        info.arraySize = 1;
        info.mipCount = 1;
        result = xrCreateSwapchain(session, &info, &sc.handle);
        if (XR_FAILED(result)) break;
        uint32_t imageCount = 0;
        xrEnumerateSwapchainImages(sc.handle, 0, &imageCount, nullptr);
        if (imageCount == 0) {
            result = XR_ERROR_RUNTIME_FAILURE;
            break;
        }
        sc.images.resize(imageCount);
        for (auto& image : sc.images) image = {XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR};
        result = xrEnumerateSwapchainImages(sc.handle, imageCount, &imageCount,
            reinterpret_cast<XrSwapchainImageBaseHeader*>(sc.images.data()));
        if (XR_FAILED(result)) break;
    }
    if (XR_FAILED(result)) {
        reportStatus(env, activity, statusCallback, "Could not create OpenXR stereo swapchains.");
        destroySwapchains(swapchains); xrDestroySession(session);
        destroyEgl(egl); xrDestroyInstance(instance); finish(); return;
    }

    XrReferenceSpaceCreateInfo spaceInfo{XR_TYPE_REFERENCE_SPACE_CREATE_INFO};
    spaceInfo.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_LOCAL;
    spaceInfo.poseInReferenceSpace.orientation.w = 1.0f;
    XrSpace localSpace = XR_NULL_HANDLE;
    result = xrCreateReferenceSpace(session, &spaceInfo, &localSpace);
    XrReferenceSpaceCreateInfo viewSpaceInfo{XR_TYPE_REFERENCE_SPACE_CREATE_INFO};
    viewSpaceInfo.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_VIEW;
    viewSpaceInfo.poseInReferenceSpace.orientation.w = 1.0f;
    XrSpace viewSpace = XR_NULL_HANDLE;
    if (XR_SUCCEEDED(result)) result = xrCreateReferenceSpace(session, &viewSpaceInfo, &viewSpace);
    if (XR_FAILED(result)) {
        reportStatus(env, activity, statusCallback, "Could not create OpenXR reference spaces.");
        if (localSpace) xrDestroySpace(localSpace);
        destroySwapchains(swapchains); xrDestroySession(session);
        destroyEgl(egl); xrDestroyInstance(instance); finish(); return;
    }

    PFN_xrCreateHandTrackerEXT createHandTracker = nullptr;
    PFN_xrDestroyHandTrackerEXT destroyHandTracker = nullptr;
    PFN_xrLocateHandJointsEXT locateHandJoints = nullptr;
    XrHandTrackerEXT leftTracker = XR_NULL_HANDLE, rightTracker = XR_NULL_HANDLE;
    if (handsExt) {
        xrGetInstanceProcAddr(instance, "xrCreateHandTrackerEXT",
            reinterpret_cast<PFN_xrVoidFunction*>(&createHandTracker));
        xrGetInstanceProcAddr(instance, "xrDestroyHandTrackerEXT",
            reinterpret_cast<PFN_xrVoidFunction*>(&destroyHandTracker));
        xrGetInstanceProcAddr(instance, "xrLocateHandJointsEXT",
            reinterpret_cast<PFN_xrVoidFunction*>(&locateHandJoints));
        if (createHandTracker && destroyHandTracker && locateHandJoints) {
            XrHandTrackerCreateInfoEXT handInfo{XR_TYPE_HAND_TRACKER_CREATE_INFO_EXT};
            handInfo.handJointSet = XR_HAND_JOINT_SET_DEFAULT_EXT;
            handInfo.hand = XR_HAND_LEFT_EXT;
            createHandTracker(session, &handInfo, &leftTracker);
            handInfo.hand = XR_HAND_RIGHT_EXT;
            createHandTracker(session, &handInfo, &rightTracker);
        }
    }

    ControllerActions controllerActions;
    const bool controllerInputReady = createControllerActions(instance, session, controllerActions);
    (void)controllerInputReady;

    GLuint program = createVideoProgram();
    GLuint framebuffer = 0;
    glGenFramebuffers(1, &framebuffer);
    GLuint videoTexture = 0;
    glGenTextures(1, &videoTexture);
    glBindTexture(GL_TEXTURE_EXTERNAL_OES, videoTexture);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    const GLfloat triangle[] = {-1.f,-1.f, 3.f,-1.f, -1.f,3.f};
    GLuint vertexBuffer = 0;
    glGenBuffers(1, &vertexBuffer);
    glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer);
    glBufferData(GL_ARRAY_BUFFER, sizeof(triangle), triangle, GL_STATIC_DRAW);
    GLint positionLoc = glGetAttribLocation(program, "aPosition");
    GLint videoLoc = glGetUniformLocation(program, "uVideo");
    GLint matrixLoc = glGetUniformLocation(program, "uTexMatrix");
    GLint eyeLoc = glGetUniformLocation(program, "uEye");
    GLint packedStereoLoc = glGetUniformLocation(program, "uPackedStereo");
    GLint videoAspectLoc = glGetUniformLocation(program, "uVideoAspect");
    GLint viewportAspectLoc = glGetUniformLocation(program, "uViewportAspect");
    GLint useVideoLoc = glGetUniformLocation(program, "uUseVideo");
    GLint timeLoc = glGetUniformLocation(program, "uTime");

    if (!program || !framebuffer || !videoTexture || !vertexBuffer || positionLoc < 0 || packedStereoLoc < 0 ||
        videoAspectLoc < 0 || viewportAspectLoc < 0) {
        reportStatus(env, activity, statusCallback, "Could not initialize the OpenXR GLES video renderer.");
        destroyControllerActions(controllerActions);
        if (leftTracker && destroyHandTracker) destroyHandTracker(leftTracker);
        if (rightTracker && destroyHandTracker) destroyHandTracker(rightTracker);
        if (videoTexture) glDeleteTextures(1, &videoTexture);
        if (vertexBuffer) glDeleteBuffers(1, &vertexBuffer);
        if (framebuffer) glDeleteFramebuffers(1, &framebuffer);
        if (program) glDeleteProgram(program);
        xrDestroySpace(viewSpace);
        xrDestroySpace(localSpace);
        destroySwapchains(swapchains);
        xrDestroySession(session);
        destroyEgl(egl);
        xrDestroyInstance(instance);
        finish();
        return;
    }

    jobject javaSurface = nullptr;
    if (createSurfaceCallback) {
        javaSurface = env->CallObjectMethod(activity, createSurfaceCallback,
            static_cast<jint>(videoTexture));
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            javaSurface = nullptr;
        }
    }
    if (javaSurface) env->DeleteLocalRef(javaSurface);

    TrackingSender trackingSender;
    trackingSender.start(host);
    reportStatus(env, activity, statusCallback,
        "OpenXR session created. Stereo rendering active; Wi-Fi tracking sender is running and will reconnect when available.");

    bool sessionRunning = false;
    bool exitRenderLoop = false;
    XrSessionState sessionState = XR_SESSION_STATE_UNKNOWN;
    std::vector<XrView> views(viewCount);
    for (auto& view : views) view = {XR_TYPE_VIEW};
    std::vector<XrCompositionLayerProjectionView> projectionViews(viewCount);
    for (auto& view : projectionViews) view = {XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW};
    XrCompositionLayerProjection projectionLayer{XR_TYPE_COMPOSITION_LAYER_PROJECTION};
    projectionLayer.space = localSpace;

    while (gRunning && !exitRenderLoop) {
        XrEventDataBuffer event{XR_TYPE_EVENT_DATA_BUFFER};
        while (xrPollEvent(instance, &event) == XR_SUCCESS) {
            if (event.type == XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED) {
                const auto* changed = reinterpret_cast<const XrEventDataSessionStateChanged*>(&event);
                sessionState = changed->state;
                if (sessionState == XR_SESSION_STATE_READY && !sessionRunning) {
                    XrSessionBeginInfo begin{XR_TYPE_SESSION_BEGIN_INFO};
                    begin.primaryViewConfigurationType = viewType;
                    if (XR_SUCCEEDED(xrBeginSession(session, &begin))) sessionRunning = true;
                } else if (sessionState == XR_SESSION_STATE_STOPPING && sessionRunning) {
                    xrEndSession(session);
                    sessionRunning = false;
                } else if (sessionState == XR_SESSION_STATE_EXITING ||
                           sessionState == XR_SESSION_STATE_LOSS_PENDING) {
                    exitRenderLoop = true;
                }
            }
            event = {XR_TYPE_EVENT_DATA_BUFFER};
        }

        if (!sessionRunning) {
            std::this_thread::sleep_for(std::chrono::milliseconds(10));
            continue;
        }

        XrFrameWaitInfo waitInfo{XR_TYPE_FRAME_WAIT_INFO};
        XrFrameState frameState{XR_TYPE_FRAME_STATE};
        result = xrWaitFrame(session, &waitInfo, &frameState);
        if (XR_FAILED(result)) break;
        XrFrameBeginInfo beginInfo{XR_TYPE_FRAME_BEGIN_INFO};
        result = xrBeginFrame(session, &beginInfo);
        if (XR_FAILED(result)) break;
        syncControllerActions(session, controllerActions);
        std::vector<PendingHaptic> pendingHaptics;
        {
            std::lock_guard<std::mutex> hapticLock(gHapticMutex);
            pendingHaptics.swap(gPendingHaptics);
        }
        if (controllerActions.haptic != XR_NULL_HANDLE) {
            for (const auto& pulse : pendingHaptics) {
                XrHapticActionInfo hapticInfo{XR_TYPE_HAPTIC_ACTION_INFO};
                hapticInfo.action = controllerActions.haptic;
                hapticInfo.subactionPath = controllerActions.hands[pulse.hand];
                XrHapticVibration vibration{XR_TYPE_HAPTIC_VIBRATION};
                vibration.duration = pulse.duration;
                vibration.frequency = pulse.frequency;
                vibration.amplitude = pulse.amplitude;
                xrApplyHapticFeedback(session, &hapticInfo,
                    reinterpret_cast<const XrHapticBaseHeader*>(&vibration));
            }
        }

        uint32_t locatedCount = 0;
        XrViewState viewState{XR_TYPE_VIEW_STATE};
        XrViewLocateInfo locateInfo{XR_TYPE_VIEW_LOCATE_INFO};
        locateInfo.viewConfigurationType = viewType;
        locateInfo.displayTime = frameState.predictedDisplayTime;
        locateInfo.space = localSpace;
        result = xrLocateViews(session, &locateInfo, &viewState,
            static_cast<uint32_t>(views.size()), &locatedCount, views.data());

        XrCompositionLayerBaseHeader* layers[] = {
            reinterpret_cast<XrCompositionLayerBaseHeader*>(&projectionLayer)};
        GLfloat transform[16] = {
            1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1
        };
        bool hasVideo = false;
        bool packedStereo = true;
        float videoAspect = 16.0f / 9.0f;
        if (videoAspectCallback) {
            const jfloat reportedAspect = env->CallFloatMethod(activity, videoAspectCallback);
            if (!env->ExceptionCheck() && std::isfinite(reportedAspect) && reportedAspect > 0.05f && reportedAspect < 20.0f) {
                videoAspect = reportedAspect;
            } else if (env->ExceptionCheck()) {
                env->ExceptionClear();
            }
        }
        if (packedStereoCallback) {
            packedStereo = env->CallBooleanMethod(activity, packedStereoCallback) == JNI_TRUE;
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                packedStereo = true;
            }
        }
        jfloatArray matrixArray = nullptr;
        if (XR_SUCCEEDED(result) && frameState.shouldRender && updateTextureCallback) {
            matrixArray = static_cast<jfloatArray>(
                env->CallObjectMethod(activity, updateTextureCallback));
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                matrixArray = nullptr;
            }
            if (matrixArray) {
                if (env->GetArrayLength(matrixArray) >= 16) {
                    env->GetFloatArrayRegion(matrixArray, 0, 16, transform);
                    hasVideo = true;
                }
                env->DeleteLocalRef(matrixArray);
            }
        }
        bool allViewsRendered = true;
        if (XR_SUCCEEDED(result) && frameState.shouldRender && locatedCount == viewCount) {
            for (uint32_t eye = 0; eye < viewCount; ++eye) {
                auto& sc = swapchains[eye];
                XrSwapchainImageAcquireInfo acquireInfo{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};
                uint32_t imageIndex = 0;
                if (XR_FAILED(xrAcquireSwapchainImage(sc.handle, &acquireInfo, &imageIndex))) {
                    allViewsRendered = false;
                    continue;
                }
                XrSwapchainImageWaitInfo imageWait{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};
                imageWait.timeout = XR_INFINITE_DURATION;
                if (XR_FAILED(xrWaitSwapchainImage(sc.handle, &imageWait))) {
                    XrSwapchainImageReleaseInfo failedRelease{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};
                    xrReleaseSwapchainImage(sc.handle, &failedRelease);
                    allViewsRendered = false;
                    continue;
                }

                glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0,
                    GL_TEXTURE_2D, swapchains[eye].images[imageIndex].image, 0);
                if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                    XrSwapchainImageReleaseInfo failedRelease{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};
                    xrReleaseSwapchainImage(sc.handle, &failedRelease);
                    allViewsRendered = false;
                    continue;
                }
                glViewport(0, 0, sc.width, sc.height);
                glClearColor(0.015f + eye * 0.01f, 0.04f, 0.08f + eye * 0.02f, 1.f);
                glClear(GL_COLOR_BUFFER_BIT);

                if (program) {
                    glUseProgram(program);
                    glActiveTexture(GL_TEXTURE0);
                    glBindTexture(GL_TEXTURE_EXTERNAL_OES, videoTexture);
                    glUniform1i(videoLoc, 0);
                    glUniformMatrix4fv(matrixLoc, 1, GL_FALSE, transform);
                    glUniform1f(eyeLoc, static_cast<float>(eye));
                    glUniform1f(packedStereoLoc, packedStereo ? 1.f : 0.f);
                    glUniform1f(videoAspectLoc, videoAspect);
                    glUniform1f(viewportAspectLoc, static_cast<float>(sc.width) / static_cast<float>(sc.height));
                    glUniform1f(useVideoLoc, hasVideo ? 1.f : 0.f);
                    glUniform1f(timeLoc, static_cast<float>(
                        frameState.predictedDisplayTime / 1.0e9));
                    glEnableVertexAttribArray(static_cast<GLuint>(positionLoc));
                    glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer);
                    glVertexAttribPointer(static_cast<GLuint>(positionLoc), 2, GL_FLOAT,
                        GL_FALSE, 0, nullptr);
                    glDrawArrays(GL_TRIANGLES, 0, 3);
                    glDisableVertexAttribArray(static_cast<GLuint>(positionLoc));
                }
                glFlush();
                XrSwapchainImageReleaseInfo releaseInfo{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};
                xrReleaseSwapchainImage(sc.handle, &releaseInfo);

                projectionViews[eye].pose = views[eye].pose;
                projectionViews[eye].fov = views[eye].fov;
                projectionViews[eye].subImage.swapchain = sc.handle;
                projectionViews[eye].subImage.imageRect.offset = {0, 0};
                projectionViews[eye].subImage.imageRect.extent = {sc.width, sc.height};
                projectionViews[eye].subImage.imageArrayIndex = 0;
            }
            projectionLayer.viewCount = viewCount;
            projectionLayer.views = projectionViews.data();
        }

        XrFrameEndInfo endInfo{XR_TYPE_FRAME_END_INFO};
        endInfo.displayTime = frameState.predictedDisplayTime;
        endInfo.environmentBlendMode = XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
        endInfo.layerCount = (frameState.shouldRender && XR_SUCCEEDED(result) &&
            allViewsRendered) ? 1u : 0u;
        endInfo.layers = endInfo.layerCount ? layers : nullptr;
        xrEndFrame(session, &endInfo);

        if (trackingCallback || !host.empty()) {
            const std::string sample = trackingJson(session, viewSpace, localSpace,
                frameState.predictedDisplayTime, locateHandJoints, leftTracker, rightTracker,
                controllerActions, viewState.viewStateFlags, frameState.predictedDisplayPeriod,
                views, viewConfigs);
            if (!host.empty()) trackingSender.enqueue(sample);
            if (trackingCallback) {
                jstring value = env->NewStringUTF(sample.c_str());
                env->CallVoidMethod(activity, trackingCallback, value);
                env->DeleteLocalRef(value);
                if (env->ExceptionCheck()) env->ExceptionClear();
            }
        }
    }

    if (sessionRunning) xrEndSession(session);
    trackingSender.stop();
    destroyControllerActions(controllerActions);
    if (leftTracker && destroyHandTracker) destroyHandTracker(leftTracker);
    if (rightTracker && destroyHandTracker) destroyHandTracker(rightTracker);
    if (videoTexture) glDeleteTextures(1, &videoTexture);
    if (vertexBuffer) glDeleteBuffers(1, &vertexBuffer);
    if (framebuffer) glDeleteFramebuffers(1, &framebuffer);
    if (program) glDeleteProgram(program);
    if (viewSpace) xrDestroySpace(viewSpace);
    if (localSpace) xrDestroySpace(localSpace);
    destroySwapchains(swapchains);
    xrDestroySession(session);
    destroyEgl(egl);
    xrDestroyInstance(instance);
    reportStatus(env, activity, statusCallback, "OpenXR session stopped.");
    finish();
}
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_androidvrhost_questclient_OpenXrProbe_startSession(
        JNIEnv* env, jobject, jobject activity, jstring hostAddress) {
    if (!activity || !hostAddress) return env->NewStringUTF("OpenXR: missing Activity or host address.");
    std::lock_guard<std::mutex> lock(gThreadMutex);
    if (gRunning) return env->NewStringUTF("OpenXR session is already running.");
    if (gSessionThread.joinable()) gSessionThread.join();
    const char* rawHost = env->GetStringUTFChars(hostAddress, nullptr);
    std::string host = rawHost ? rawHost : "";
    if (rawHost) env->ReleaseStringUTFChars(hostAddress, rawHost);
    JavaVM* vm = nullptr;
    if (env->GetJavaVM(&vm) != JNI_OK || !vm) return env->NewStringUTF("OpenXR: Java VM unavailable.");
    jobject globalActivity = env->NewGlobalRef(activity);
    { std::lock_guard<std::mutex> hapticLock(gHapticMutex); gPendingHaptics.clear(); }
    gRunning = true;
    gSessionThread = std::thread(runSession, vm, globalActivity, host);
    return env->NewStringUTF("OpenXR session start requested.");
}

extern "C" JNIEXPORT void JNICALL
Java_com_androidvrhost_questclient_OpenXrProbe_stopSession(JNIEnv*, jobject) {
    gRunning = false;
    { std::lock_guard<std::mutex> hapticLock(gHapticMutex); gPendingHaptics.clear(); }
    std::lock_guard<std::mutex> lock(gThreadMutex);
    if (gSessionThread.joinable()) gSessionThread.join();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_androidvrhost_questclient_OpenXrProbe_applyHaptic(
        JNIEnv* env, jobject, jstring handName, jfloat amplitude,
        jlong durationNs, jfloat frequencyHz) {
    if (!gRunning || handName == nullptr || !std::isfinite(amplitude) ||
        amplitude < 0.0f || amplitude > 1.0f || durationNs <= 0 ||
        durationNs > 2000000000LL || !std::isfinite(frequencyHz) ||
        (frequencyHz != 0.0f && (frequencyHz < 1.0f || frequencyHz > 320.0f))) {
        return JNI_FALSE;
    }
    const char* rawHand = env->GetStringUTFChars(handName, nullptr);
    if (rawHand == nullptr) return JNI_FALSE;
    const std::string hand(rawHand);
    env->ReleaseStringUTFChars(handName, rawHand);
    const int handIndex = hand == "left" ? 0 : (hand == "right" ? 1 : -1);
    if (handIndex < 0) return JNI_FALSE;

    {
        std::lock_guard<std::mutex> hapticLock(gHapticMutex);
        if (gPendingHaptics.size() >= 32) gPendingHaptics.erase(gPendingHaptics.begin());
        gPendingHaptics.push_back(PendingHaptic{
            handIndex, amplitude, static_cast<XrDuration>(durationNs), frequencyHz});
    }
    return JNI_TRUE;
}
