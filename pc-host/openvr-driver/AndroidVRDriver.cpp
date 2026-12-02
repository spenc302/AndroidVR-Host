#define WIN32_LEAN_AND_MEAN
#define NOMINMAX
#include <windows.h>
#include <d3d11.h>
#include <dxgi.h>
#include <wrl/client.h>
#include <openvr_driver.h>

#include "AvrmClient.h"
#include "MediaFoundationH264Encoder.h"
#include "TrackingSample.h"

#include <atomic>
#include <chrono>
#include <cstdint>
#include <condition_variable>
#include <cstdlib>
#include <cstring>
#include <deque>
#include <mutex>
#include <memory>
#include <string>
#include <thread>
#include <utility>
#include <vector>

namespace androidvr {
namespace {

struct DriverConfig {
    std::uint32_t eyeWidth = 1832;
    std::uint32_t eyeHeight = 1920;
    std::uint32_t fps = 72;
    std::uint32_t bitrate = 24000000;
};

class TrackingState {
public:
    void update(const std::string& json) {
        TrackingSample next;
        if (!parseTrackingSample(json, next)) return;
        std::lock_guard<std::mutex> lock(mutex_);
        sample_ = next;
        receivedAt_ = std::chrono::steady_clock::now();
        valid_ = true;
    }

    TrackingSample snapshot(bool& valid) const {
        std::lock_guard<std::mutex> lock(mutex_);
        valid = valid_ && (std::chrono::steady_clock::now() - receivedAt_) < std::chrono::milliseconds(120);
        return sample_;
    }

private:
    mutable std::mutex mutex_;
    TrackingSample sample_{};
    std::chrono::steady_clock::time_point receivedAt_{};
    bool valid_ = false;
};

vr::DriverPose_t toDriverPose(const TrackedPose& source) {
    vr::DriverPose_t pose{};
    pose.qWorldFromDriverRotation.w = 1.0;
    pose.qDriverFromHeadRotation.w = 1.0;
    pose.qRotation.w = source.orientation[3];
    pose.qRotation.x = source.orientation[0];
    pose.qRotation.y = source.orientation[1];
    pose.qRotation.z = source.orientation[2];
    for (int i = 0; i < 3; ++i) pose.vecPosition[i] = source.position[i];
    pose.poseIsValid = source.valid;
    pose.result = source.valid ? vr::TrackingResult_Running_OK
                               : vr::TrackingResult_Uninitialized;
    pose.deviceIsConnected = true;
    pose.willDriftInYaw = false;
    pose.shouldApplyHeadModel = false;
    return pose;
}

class HmdDisplay final : public vr::IVRDisplayComponent {
public:
    explicit HmdDisplay(const DriverConfig& config) : config_(config) {}
    void GetWindowBounds(std::int32_t* x, std::int32_t* y,
                         std::uint32_t* width, std::uint32_t* height) override {
        *x = 0; *y = 0; *width = config_.eyeWidth * 2; *height = config_.eyeHeight;
    }
    bool IsDisplayOnDesktop() override { return false; }
    bool IsDisplayRealDisplay() override { return false; }
    void GetRecommendedRenderTargetSize(std::uint32_t* width,
                                        std::uint32_t* height) override {
        *width = config_.eyeWidth; *height = config_.eyeHeight;
    }
    void GetEyeOutputViewport(vr::EVREye eye, std::uint32_t* x,
                              std::uint32_t* y, std::uint32_t* width,
                              std::uint32_t* height) override {
        *x = eye == vr::Eye_Left ? 0 : config_.eyeWidth;
        *y = 0; *width = config_.eyeWidth; *height = config_.eyeHeight;
    }
    void GetProjectionRaw(vr::EVREye, float* left, float* right,
                          float* top, float* bottom) override {
        *left = -1.0f; *right = 1.0f; *top = -1.0f; *bottom = 1.0f;
    }
    vr::DistortionCoordinates_t ComputeDistortion(vr::EVREye, float u, float v) override {
        vr::DistortionCoordinates_t result{};
        result.rfRed[0] = result.rfGreen[0] = result.rfBlue[0] = u;
        result.rfRed[1] = result.rfGreen[1] = result.rfBlue[1] = v;
        return result;
    }
    bool ComputeInverseDistortion(vr::HmdVector2_t*, vr::EVREye,
                                  std::uint32_t, float, float) override {
        return false;
    }
private:
    const DriverConfig& config_;
};

class HmdDevice final : public vr::ITrackedDeviceServerDriver {
public:
    explicit HmdDevice(TrackingState& state, const DriverConfig& config) : state_(state), display_(config), config_(config) {}

    vr::EVRInitError Activate(std::uint32_t id) override {
        objectId_ = id;
        const auto properties = vr::VRProperties();
        const auto container = properties->TrackedDeviceToPropertyContainer(id);
        properties->SetStringProperty(container, vr::Prop_ManufacturerName_String, "AndroidVR");
        properties->SetStringProperty(container, vr::Prop_ModelNumber_String, "AndroidVR Virtual HMD");
        properties->SetStringProperty(container, vr::Prop_RegisteredDeviceType_String, "androidvr/hmd");
        properties->SetFloatProperty(container, vr::Prop_UserIpdMeters_Float, 0.064f);
        properties->SetFloatProperty(container, vr::Prop_DisplayFrequency_Float, static_cast<float>(config_.fps));
        properties->SetFloatProperty(container, vr::Prop_SecondsFromVsyncToPhotons_Float, 0.015f);
        active_ = true;
        return vr::VRInitError_None;
    }

    void Deactivate() override { active_ = false; objectId_ = vr::k_unTrackedDeviceIndexInvalid; }
    void EnterStandby() override {}
    void* GetComponent(const char* name) override {
        return name && std::strcmp(name, vr::IVRDisplayComponent_Version) == 0
            ? static_cast<vr::IVRDisplayComponent*>(&display_) : nullptr;
    }
    void DebugRequest(const char*, char* response, std::uint32_t size) override {
        if (response && size) response[0] = '\0';
    }
    vr::DriverPose_t GetPose() override {
        bool valid = false;
        const auto sample = state_.snapshot(valid);
        return toDriverPose(valid ? sample.head : TrackedPose{});
    }
    void update() {
        if (!active_) return;
        bool valid = false;
        const auto sample = state_.snapshot(valid);
        const auto pose = toDriverPose(valid ? sample.head : TrackedPose{});
        vr::VRServerDriverHost()->TrackedDevicePoseUpdated(objectId_, pose, sizeof(pose));
    }

private:
    TrackingState& state_;
    HmdDisplay display_;
    const DriverConfig& config_;
    std::uint32_t objectId_ = vr::k_unTrackedDeviceIndexInvalid;
    std::atomic<bool> active_{false};
};

class ControllerDevice final : public vr::ITrackedDeviceServerDriver {
public:
    ControllerDevice(TrackingState& state, bool left) : state_(state), left_(left) {}

    vr::EVRInitError Activate(std::uint32_t id) override {
        objectId_ = id;
        const auto properties = vr::VRProperties();
        const auto container = properties->TrackedDeviceToPropertyContainer(id);
        properties->SetStringProperty(container, vr::Prop_ManufacturerName_String, "AndroidVR");
        properties->SetStringProperty(container, vr::Prop_ModelNumber_String,
            left_ ? "AndroidVR Left Controller" : "AndroidVR Right Controller");
        properties->SetStringProperty(container, vr::Prop_ControllerType_String, "oculus_touch");
        properties->SetInt32Property(container, vr::Prop_ControllerRoleHint_Int32,
            left_ ? vr::TrackedControllerRole_LeftHand : vr::TrackedControllerRole_RightHand);
        properties->SetStringProperty(container, vr::Prop_InputProfilePath_String,
            "{androidvr}/resources/input/androidvr_controller_profile.json");

        const auto input = vr::VRDriverInput();
        if (!input ||
            input->CreateScalarComponent(container, "/input/trigger/value", &trigger_,
                vr::VRScalarType_Absolute, vr::VRScalarUnits_NormalizedOneSided) != vr::VRInputError_None ||
            input->CreateScalarComponent(container, "/input/grip/value", &grip_,
                vr::VRScalarType_Absolute, vr::VRScalarUnits_NormalizedOneSided) != vr::VRInputError_None ||
            input->CreateScalarComponent(container, "/input/thumbstick/x", &stickX_,
                vr::VRScalarType_Absolute, vr::VRScalarUnits_NormalizedTwoSided) != vr::VRInputError_None ||
            input->CreateScalarComponent(container, "/input/thumbstick/y", &stickY_,
                vr::VRScalarType_Absolute, vr::VRScalarUnits_NormalizedTwoSided) != vr::VRInputError_None ||
            input->CreateBooleanComponent(container, "/input/trigger/click", &triggerClick_) != vr::VRInputError_None ||
            input->CreateBooleanComponent(container, "/input/grip/click", &gripClick_) != vr::VRInputError_None ||
            input->CreateBooleanComponent(container, left_ ? "/input/x/click" : "/input/a/click", &primary_) != vr::VRInputError_None ||
            input->CreateBooleanComponent(container, left_ ? "/input/y/click" : "/input/b/click", &secondary_) != vr::VRInputError_None ||
            input->CreateBooleanComponent(container, left_ ? "/input/menu/click" : "/input/system/click", &menu_) != vr::VRInputError_None ||
            input->CreateBooleanComponent(container, "/input/thumbstick/click", &stickClick_) != vr::VRInputError_None)
            return vr::VRInitError_Driver_Failed;

        active_ = true;
        return vr::VRInitError_None;
    }

    void Deactivate() override { active_ = false; objectId_ = vr::k_unTrackedDeviceIndexInvalid; }
    void EnterStandby() override {}
    void* GetComponent(const char*) override { return nullptr; }
    void DebugRequest(const char*, char* response, std::uint32_t size) override {
        if (response && size) response[0] = '\0';
    }
    vr::DriverPose_t GetPose() override {
        bool valid = false;
        const auto sample = state_.snapshot(valid);
        const auto& value = left_ ? sample.left : sample.right;
        return toDriverPose(valid ? value.pose : TrackedPose{});
    }
    void update() {
        if (!active_) return;
        bool valid = false;
        const auto sample = state_.snapshot(valid);
        const TrackedController value = valid
            ? (left_ ? sample.left : sample.right) : TrackedController{};
        const auto pose = toDriverPose(value.pose);
        vr::VRServerDriverHost()->TrackedDevicePoseUpdated(objectId_, pose, sizeof(pose));
        const auto input = vr::VRDriverInput();
        if (!input) return;
        input->UpdateScalarComponent(trigger_, value.trigger, 0.0);
        input->UpdateScalarComponent(grip_, value.squeeze, 0.0);
        input->UpdateScalarComponent(stickX_, value.stickX, 0.0);
        input->UpdateScalarComponent(stickY_, value.stickY, 0.0);
        input->UpdateBooleanComponent(triggerClick_, value.trigger > 0.5f, 0.0);
        input->UpdateBooleanComponent(gripClick_, value.squeeze > 0.5f, 0.0);
        input->UpdateBooleanComponent(primary_, value.primary, 0.0);
        input->UpdateBooleanComponent(secondary_, value.secondary, 0.0);
        input->UpdateBooleanComponent(menu_, value.menu, 0.0);
        input->UpdateBooleanComponent(stickClick_, value.stickClick, 0.0);
    }

private:
    TrackingState& state_;
    bool left_ = false;
    std::uint32_t objectId_ = vr::k_unTrackedDeviceIndexInvalid;
    std::atomic<bool> active_{false};
    vr::VRInputComponentHandle_t trigger_ = 0, grip_ = 0, stickX_ = 0, stickY_ = 0;
    vr::VRInputComponentHandle_t triggerClick_ = 0, gripClick_ = 0;
    vr::VRInputComponentHandle_t primary_ = 0, secondary_ = 0, menu_ = 0, stickClick_ = 0;
};

class VirtualDisplayDevice final : public vr::ITrackedDeviceServerDriver,
                                   public vr::IVRVirtualDisplay {
public:
    explicit VirtualDisplayDevice(AvrmClient& client, DriverConfig config) : client_(client), config_(config) {
        worker_ = std::thread(&VirtualDisplayDevice::workerLoop, this);
    }
    ~VirtualDisplayDevice() override { shutdown(); }

    vr::EVRInitError Activate(std::uint32_t id) override {
        objectId_ = id;
        const auto container = vr::VRProperties()->TrackedDeviceToPropertyContainer(id);
        vr::VRProperties()->SetStringProperty(container, vr::Prop_ManufacturerName_String, "AndroidVR");
        vr::VRProperties()->SetStringProperty(container, vr::Prop_ModelNumber_String, "AndroidVR Wireless Display");
        active_ = true;
        return vr::VRInitError_None;
    }
    void Deactivate() override { active_ = false; }
    void EnterStandby() override {}
    void* GetComponent(const char* name) override {
        return name && std::strcmp(name, vr::IVRVirtualDisplay_Version) == 0
            ? static_cast<vr::IVRVirtualDisplay*>(this) : nullptr;
    }
    void DebugRequest(const char*, char* response, std::uint32_t size) override {
        if (response && size) response[0] = '\0';
    }
    vr::DriverPose_t GetPose() override {
        vr::DriverPose_t pose{};
        pose.qRotation.w = pose.qWorldFromDriverRotation.w = pose.qDriverFromHeadRotation.w = 1.0;
        pose.deviceIsConnected = true;
        return pose;
    }

    void requestKeyFrame() { encoder_.requestKeyFrame(); }

    void Present(const vr::PresentInfo_t* info, std::uint32_t size) override {
        if (!active_.load() || workerFailed_.load() || !info || size < sizeof(vr::PresentInfo_t) ||
            !info->backbufferTextureHandle || stopping_.load()) return;
        HANDLE duplicate = nullptr;
        if (!DuplicateHandle(GetCurrentProcess(),
            reinterpret_cast<HANDLE>(static_cast<std::uintptr_t>(info->backbufferTextureHandle)), GetCurrentProcess(),
            &duplicate, 0, FALSE, DUPLICATE_SAME_ACCESS)) return;

        std::lock_guard<std::mutex> lock(queueMutex_);
        if (queue_.size() >= 2) {
            CloseHandle(queue_.front().handle);
            queue_.pop_front();
            ++dropped_;
        }
        queue_.push_back({duplicate, info->nFrameId});
        lastSubmitted_ = info->nFrameId;
        lastVsync_ = std::chrono::steady_clock::now();
        queueCondition_.notify_one();
    }

    void WaitForPresent() override {
        std::unique_lock<std::mutex> lock(queueMutex_);
        const auto target = lastSubmitted_;
        processedCondition_.wait_for(lock, std::chrono::milliseconds(40), [&] {
            return stopping_.load() || workerFailed_.load() || processed_ >= target;
        });
    }

    bool GetTimeSinceLastVsync(float* seconds, std::uint64_t* counter) override {
        if (!seconds || !counter) return false;
        std::lock_guard<std::mutex> lock(queueMutex_);
        *seconds = static_cast<float>(std::chrono::duration<double>(
            std::chrono::steady_clock::now() - lastVsync_).count());
        *counter = lastSubmitted_;
        return lastSubmitted_ != 0 && !workerFailed_.load();
    }

    void shutdown() {
        if (stopping_.exchange(true)) return;
        {
            std::lock_guard<std::mutex> lock(queueMutex_);
            for (auto& item : queue_) if (item.handle) CloseHandle(item.handle);
            queue_.clear();
        }
        queueCondition_.notify_all();
        processedCondition_.notify_all();
        if (worker_.joinable()) worker_.join();
    }

private:
    struct FrameHandle { HANDLE handle = nullptr; std::uint64_t frameId = 0; };

    void workerLoop() {
        D3D_FEATURE_LEVEL selected{};
        const D3D_FEATURE_LEVEL levels[] = {
            D3D_FEATURE_LEVEL_11_1, D3D_FEATURE_LEVEL_11_0,
            D3D_FEATURE_LEVEL_10_1, D3D_FEATURE_LEVEL_10_0
        };
        HRESULT hr = D3D11CreateDevice(nullptr, D3D_DRIVER_TYPE_HARDWARE, nullptr,
            D3D11_CREATE_DEVICE_BGRA_SUPPORT, levels,
            static_cast<UINT>(sizeof(levels) / sizeof(levels[0])),
            D3D11_SDK_VERSION, &device_, &selected, &context_);
        if (hr == E_INVALIDARG) {
            const D3D_FEATURE_LEVEL fallback[] = {
                D3D_FEATURE_LEVEL_11_0, D3D_FEATURE_LEVEL_10_1, D3D_FEATURE_LEVEL_10_0
            };
            hr = D3D11CreateDevice(nullptr, D3D_DRIVER_TYPE_HARDWARE, nullptr,
                D3D11_CREATE_DEVICE_BGRA_SUPPORT, fallback,
                static_cast<UINT>(sizeof(fallback) / sizeof(fallback[0])),
                D3D11_SDK_VERSION, &device_, &selected, &context_);
        }
        if (FAILED(hr)) { workerFailed_.store(true); processedCondition_.notify_all(); return; }

        bool encoderReady = false;
        bool wasConnected = false;
        std::uint32_t width = 0, height = 0;
        DXGI_FORMAT format = DXGI_FORMAT_UNKNOWN;

        while (!stopping_.load()) {
            FrameHandle item;
            {
                std::unique_lock<std::mutex> lock(queueMutex_);
                queueCondition_.wait(lock, [&] { return stopping_.load() || !queue_.empty(); });
                if (stopping_.load()) break;
                item = queue_.front();
                queue_.pop_front();
            }

            if (!client_.connected()) {
                if (encoderReady) { encoder_.shutdown(); encoderReady = false; }
                wasConnected = false;
                CloseHandle(item.handle);
                markProcessed(item.frameId);
                continue;
            }
            if (!wasConnected) {
                if (encoderReady) { encoder_.shutdown(); encoderReady = false; }
                wasConnected = true;
            }

            Microsoft::WRL::ComPtr<ID3D11Texture2D> source;
            hr = device_->OpenSharedResource(item.handle, IID_PPV_ARGS(&source));
            CloseHandle(item.handle);
            if (FAILED(hr) || !source) { markProcessed(item.frameId); continue; }

            D3D11_TEXTURE2D_DESC desc{};
            source->GetDesc(&desc);
            if (desc.Width == 0 || desc.Height == 0 || (desc.Width & 1U) ||
                (desc.Height & 1U) || desc.Width > 16384 || desc.Height > 8192 ||
                desc.ArraySize != 1 || desc.SampleDesc.Count != 1 ||
                (desc.Format != DXGI_FORMAT_B8G8R8A8_UNORM &&
                 desc.Format != DXGI_FORMAT_B8G8R8A8_UNORM_SRGB &&
                 desc.Format != DXGI_FORMAT_R8G8B8A8_UNORM &&
                 desc.Format != DXGI_FORMAT_R8G8B8A8_UNORM_SRGB)) {
                markProcessed(item.frameId);
                continue;
            }

            if (!staging_ || width != desc.Width || height != desc.Height || format != desc.Format) {
                staging_.Reset();
                D3D11_TEXTURE2D_DESC stagingDesc = desc;
                stagingDesc.MipLevels = 1;
                stagingDesc.Usage = D3D11_USAGE_STAGING;
                stagingDesc.BindFlags = 0;
                stagingDesc.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
                stagingDesc.MiscFlags = 0;
                hr = device_->CreateTexture2D(&stagingDesc, nullptr, &staging_);
                if (FAILED(hr)) { markProcessed(item.frameId); continue; }
                width = desc.Width; height = desc.Height; format = desc.Format;
                encoder_.shutdown();
                encoderReady = false;
            }

            context_->CopyResource(staging_.Get(), source.Get());
            D3D11_MAPPED_SUBRESOURCE mapped{};
            hr = context_->Map(staging_.Get(), 0, D3D11_MAP_READ, 0, &mapped);
            if (FAILED(hr)) { markProcessed(item.frameId); continue; }

            OwnedStereoTextureFrame raw;
            raw.width = width; raw.height = height; raw.format = format;
            raw.frameId = item.frameId;
            raw.presentationTimeNs = static_cast<std::uint64_t>(
                std::chrono::duration_cast<std::chrono::nanoseconds>(
                    std::chrono::steady_clock::now().time_since_epoch()).count());
            const std::size_t rowBytes = static_cast<std::size_t>(width) * 4;
            raw.pixels.resize(rowBytes * height);
            const auto* pixels = static_cast<const std::uint8_t*>(mapped.pData);
            for (std::uint32_t row = 0; row < height; ++row)
                std::memcpy(raw.pixels.data() + static_cast<std::size_t>(row) * rowBytes,
                    pixels + static_cast<std::size_t>(row) * mapped.RowPitch, rowBytes);
            context_->Unmap(staging_.Get(), 0);
            markProcessed(item.frameId);

            if (!encoderReady) {
                std::string error;
                encoderReady = encoder_.initialize(width, height, config_.fps, config_.bitrate, &error);
            }
            if (encoderReady) {
                std::vector<OwnedEncodedFrame> packets;
                std::string error;
                if (encoder_.encode(raw, packets, &error)) {
                    for (const auto& packet : packets) client_.sendFrame(packet.view());
                }
            }
        }
        if (encoderReady) encoder_.shutdown();
    }

    void markProcessed(std::uint64_t frameId) {
        {
            std::lock_guard<std::mutex> lock(queueMutex_);
            if (frameId > processed_) processed_ = frameId;
        }
        processedCondition_.notify_all();
    }

    AvrmClient& client_;
    const DriverConfig config_;
    std::atomic<bool> stopping_{false};
    std::atomic<bool> workerFailed_{false};
    std::mutex queueMutex_;
    std::condition_variable queueCondition_;
    std::condition_variable processedCondition_;
    std::deque<FrameHandle> queue_;
    std::thread worker_;
    std::uint64_t lastSubmitted_ = 0;
    std::uint64_t processed_ = 0;
    std::uint64_t dropped_ = 0;
    std::chrono::steady_clock::time_point lastVsync_{};
    Microsoft::WRL::ComPtr<ID3D11Device> device_;
    Microsoft::WRL::ComPtr<ID3D11DeviceContext> context_;
    Microsoft::WRL::ComPtr<ID3D11Texture2D> staging_;
    MediaFoundationH264Encoder encoder_;
    std::uint32_t objectId_ = vr::k_unTrackedDeviceIndexInvalid;
    std::atomic<bool> active_{false};
};

class DriverProvider final : public vr::IServerTrackedDeviceProvider {
public:
    vr::EVRInitError Init(vr::IVRDriverContext* context) override {
        stopping_.store(false);
        VR_INIT_SERVER_DRIVER_CONTEXT(context);
        char configuredAddress[256]{};
        if (vr::VRSettings()) {
            vr::VRSettings()->GetString("driver_androidvr", "phoneAddress",
                configuredAddress, sizeof(configuredAddress));
        }
        phoneAddress_ = configuredAddress[0] ? configuredAddress : "192.168.1.2";
        if (vr::VRSettings()) {
            const auto width = vr::VRSettings()->GetInt32("driver_androidvr", "renderWidth");
            const auto height = vr::VRSettings()->GetInt32("driver_androidvr", "renderHeight");
            const auto fps = vr::VRSettings()->GetInt32("driver_androidvr", "refreshRate");
            const auto bitrate = vr::VRSettings()->GetInt32("driver_androidvr", "bitrateBps");
            if (width >= 640 && width <= 4096 && (width % 2) == 0)
                config_.eyeWidth = static_cast<std::uint32_t>(width);
            if (height >= 720 && height <= 4096 && (height % 2) == 0)
                config_.eyeHeight = static_cast<std::uint32_t>(height);
            if (fps >= 30 && fps <= 144)
                config_.fps = static_cast<std::uint32_t>(fps);
            if (bitrate >= 1000000 && bitrate <= 100000000)
                config_.bitrate = static_cast<std::uint32_t>(bitrate);
        }
        const char* environmentAddress = std::getenv("ANDROIDVR_PHONE_IP");
        if (environmentAddress && *environmentAddress) phoneAddress_ = environmentAddress;

        client_.setTrackingCallback([this](const std::string& json) { tracking_.update(json); });
        client_.setControlCallback([this](const std::string& json) {
            if (json.find("request_keyframe") != std::string::npos && display_)
                display_->requestKeyFrame();
        });

        if (!vr::VRServerDriverHost() || !vr::VRProperties() || !vr::VRDriverInput()) {
            VR_CLEANUP_SERVER_DRIVER_CONTEXT();
            return vr::VRInitError_Driver_Failed;
        }

        hmd_ = std::make_unique<HmdDevice>(tracking_, config_);
        left_ = std::make_unique<ControllerDevice>(tracking_, true);
        right_ = std::make_unique<ControllerDevice>(tracking_, false);
        display_ = std::make_unique<VirtualDisplayDevice>(client_, config_);

        if (!vr::VRServerDriverHost()->TrackedDeviceAdded(
                "ANDROIDVR-HMD", vr::TrackedDeviceClass_HMD, hmd_.get()) ||
            !vr::VRServerDriverHost()->TrackedDeviceAdded(
                "ANDROIDVR-LEFT", vr::TrackedDeviceClass_Controller, left_.get()) ||
            !vr::VRServerDriverHost()->TrackedDeviceAdded(
                "ANDROIDVR-RIGHT", vr::TrackedDeviceClass_Controller, right_.get()) ||
            !vr::VRServerDriverHost()->TrackedDeviceAdded(
                "ANDROIDVR-DISPLAY", vr::TrackedDeviceClass_DisplayRedirect, display_.get()))
            return vr::VRInitError_Driver_Failed;

        connectionThread_ = std::thread([this] {
            while (!stopping_.load()) {
                if (!client_.connected())
                    client_.connectToPhone(phoneAddress_, 47780, RuntimeBackend::OpenVR);
                std::this_thread::sleep_for(std::chrono::milliseconds(500));
            }
        });
        return vr::VRInitError_None;
    }

    void Cleanup() override {
        stopping_.store(true);
        if (connectionThread_.joinable()) connectionThread_.join();
        if (display_) display_->shutdown();
        client_.close();
        display_.reset();
        right_.reset(); left_.reset(); hmd_.reset();
        VR_CLEANUP_SERVER_DRIVER_CONTEXT();
    }

    const char* const* GetInterfaceVersions() override { return vr::k_InterfaceVersions; }
    void RunFrame() override {
        if (hmd_) hmd_->update();
        if (left_) left_->update();
        if (right_) right_->update();
    }
    bool ShouldBlockStandbyMode() override { return false; }
    void EnterStandby() override {}
    void LeaveStandby() override {}

private:
    TrackingState tracking_;
    DriverConfig config_;
    AvrmClient client_;
    std::string phoneAddress_;
    std::atomic<bool> stopping_{false};
    std::thread connectionThread_;
    std::unique_ptr<HmdDevice> hmd_;
    std::unique_ptr<ControllerDevice> left_, right_;
    std::unique_ptr<VirtualDisplayDevice> display_;
};

DriverProvider provider;

} // namespace
} // namespace androidvr

extern "C" __declspec(dllexport) void* HmdDriverFactory(const char* name, int* returnCode) {
    if (name && std::strcmp(name, vr::IServerTrackedDeviceProvider_Version) == 0)
        return &androidvr::provider;
    if (returnCode) *returnCode = vr::VRInitError_Init_InterfaceNotFound;
    return nullptr;
}
