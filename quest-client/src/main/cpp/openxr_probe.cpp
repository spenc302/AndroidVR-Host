#include <jni.h>
#include <android/log.h>
#define XR_USE_PLATFORM_ANDROID
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>

#include <sstream>
#include <string>
#include <vector>

#define LOG_TAG "AndroidVR-OpenXR"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static std::string resultString(const std::string& value) {
    return value;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_androidvrhost_questclient_OpenXrProbe_probe(
        JNIEnv* env, jobject /* receiver */, jobject context) {
    JavaVM* vm = nullptr;
    if (env->GetJavaVM(&vm) != JNI_OK || vm == nullptr || context == nullptr) {
        return env->NewStringUTF("OpenXR: Android VM/context unavailable.");
    }

    PFN_xrInitializeLoaderKHR initializeLoader = nullptr;
    XrResult xr = xrGetInstanceProcAddr(
        XR_NULL_HANDLE,
        "xrInitializeLoaderKHR",
        reinterpret_cast<PFN_xrVoidFunction*>(&initializeLoader));
    if (XR_FAILED(xr) || initializeLoader == nullptr) {
        return env->NewStringUTF("OpenXR loader init function unavailable.");
    }

    XrLoaderInitInfoAndroidKHR loaderInfo{
        XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR
    };
    loaderInfo.applicationVM = vm;
    loaderInfo.applicationContext = context;

    xr = initializeLoader(
        reinterpret_cast<const XrLoaderInitInfoBaseHeaderKHR*>(&loaderInfo));
    if (XR_FAILED(xr)) {
        std::ostringstream out;
        out << "OpenXR loader initialization failed (XrResult "
            << static_cast<int>(xr) << ").";
        return env->NewStringUTF(resultString(out.str()).c_str());
    }

    uint32_t count = 0;
    xr = xrEnumerateInstanceExtensionProperties(nullptr, 0, &count, nullptr);
    if (XR_FAILED(xr)) {
        return env->NewStringUTF("Loader initialized, but extension enumeration failed.");
    }

    std::vector<XrExtensionProperties> extensions(count);
    for (auto& extension : extensions) {
        extension.type = XR_TYPE_EXTENSION_PROPERTIES;
        extension.next = nullptr;
    }
    if (count > 0) {
        xr = xrEnumerateInstanceExtensionProperties(
            nullptr, count, &count, extensions.data());
        if (XR_FAILED(xr)) {
            return env->NewStringUTF("Loader initialized, but extension list could not be read.");
        }
    }

    bool handTracking = false;
    bool androidCreateInstance = false;
    for (const auto& extension : extensions) {
        const std::string name(extension.extensionName);
        handTracking = handTracking || name == XR_EXT_HAND_TRACKING_EXTENSION_NAME;
        androidCreateInstance =
            androidCreateInstance || name == XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME;
    }

    std::ostringstream out;
    out << "OpenXR loader initialized. Runtime extensions: " << count
        << ". Hand tracking extension: " << (handTracking ? "available" : "not listed")
        << ". Android instance extension: "
        << (androidCreateInstance ? "available" : "not listed")
        << ". No XR session/rendering started yet.";
    return env->NewStringUTF(out.str().c_str());
}
