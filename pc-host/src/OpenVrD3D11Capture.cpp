#include "OpenVrD3D11Capture.h"

#include <chrono>
#include <cstring>
#include <string>

namespace androidvr {
namespace {
void setError(std::string* target, const char* message) {
    if (target) *target = message;
}

bool supportedFourByteFormat(DXGI_FORMAT format) {
    return format == DXGI_FORMAT_B8G8R8A8_UNORM ||
           format == DXGI_FORMAT_B8G8R8A8_UNORM_SRGB ||
           format == DXGI_FORMAT_R8G8B8A8_UNORM ||
           format == DXGI_FORMAT_R8G8B8A8_UNORM_SRGB;
}
} // namespace

OpenVrD3D11Capture::~OpenVrD3D11Capture() { shutdown(); }

bool OpenVrD3D11Capture::initialize(std::string* error) {
    if (initialized()) return true;

    vr::EVRInitError initError = vr::VRInitError_None;
    system_ = vr::VR_Init(&initError, vr::VRApplication_Utility);
    if (!system_ || initError != vr::VRInitError_None) {
        system_ = nullptr;
        setError(error, "SteamVR utility initialization failed");
        return false;
    }

    compositor_ = vr::VRCompositor();
    if (!compositor_) {
        setError(error, "SteamVR compositor interface is unavailable");
        shutdown();
        return false;
    }

    D3D_FEATURE_LEVEL selected{};
    const D3D_FEATURE_LEVEL levels[] = {
        D3D_FEATURE_LEVEL_11_1, D3D_FEATURE_LEVEL_11_0,
        D3D_FEATURE_LEVEL_10_1, D3D_FEATURE_LEVEL_10_0
    };
    HRESULT result = D3D11CreateDevice(
        nullptr, D3D_DRIVER_TYPE_HARDWARE, nullptr,
        D3D11_CREATE_DEVICE_BGRA_SUPPORT, levels,
        static_cast<UINT>(sizeof(levels) / sizeof(levels[0])),
        D3D11_SDK_VERSION, &device_, &selected, &context_);
    // Windows 7-era runtimes may reject the 11_1 enum with E_INVALIDARG.
    if (result == E_INVALIDARG) {
        const D3D_FEATURE_LEVEL fallbackLevels[] = {
            D3D_FEATURE_LEVEL_11_0, D3D_FEATURE_LEVEL_10_1,
            D3D_FEATURE_LEVEL_10_0
        };
        result = D3D11CreateDevice(
            nullptr, D3D_DRIVER_TYPE_HARDWARE, nullptr,
            D3D11_CREATE_DEVICE_BGRA_SUPPORT, fallbackLevels,
            static_cast<UINT>(sizeof(fallbackLevels) / sizeof(fallbackLevels[0])),
            D3D11_SDK_VERSION, &device_, &selected, &context_);
    }
    if (FAILED(result)) {
        setError(error, "Could not create a D3D11 device for SteamVR mirror capture");
        shutdown();
        return false;
    }
    return true;
}

bool OpenVrD3D11Capture::ensureStaging(std::uint32_t eyeWidth,
                                      std::uint32_t height,
                                      DXGI_FORMAT format,
                                      std::string* error) {
    if (staging_ && eyeWidth_ == eyeWidth && height_ == height && format_ == format)
        return true;

    staging_.Reset();
    D3D11_TEXTURE2D_DESC desc{};
    desc.Width = eyeWidth * 2;
    desc.Height = height;
    desc.MipLevels = 1;
    desc.ArraySize = 1;
    desc.Format = format;
    desc.SampleDesc.Count = 1;
    desc.Usage = D3D11_USAGE_STAGING;
    desc.BindFlags = 0;
    desc.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
    desc.MiscFlags = 0;
    const HRESULT result = device_->CreateTexture2D(&desc, nullptr, &staging_);
    if (FAILED(result)) {
        setError(error, "Could not create the packed-stereo D3D11 staging texture");
        return false;
    }
    eyeWidth_ = eyeWidth;
    height_ = height;
    format_ = format;
    return true;
}

bool OpenVrD3D11Capture::capture(OwnedStereoTextureFrame& frame,
                                std::string* error) {
    if (!initialized()) {
        setError(error, "SteamVR capture is not initialized");
        return false;
    }

    void* leftOpaque = nullptr;
    void* rightOpaque = nullptr;
    const auto leftResult = compositor_->GetMirrorTextureD3D11(
        vr::Eye_Left, device_.Get(), &leftOpaque);
    if (leftResult != vr::VRCompositorError_None || !leftOpaque) {
        setError(error, "SteamVR left-eye mirror texture is unavailable");
        return false;
    }

    const auto rightResult = compositor_->GetMirrorTextureD3D11(
        vr::Eye_Right, device_.Get(), &rightOpaque);
    if (rightResult != vr::VRCompositorError_None || !rightOpaque) {
        compositor_->ReleaseMirrorTextureD3D11(leftOpaque);
        setError(error, "SteamVR right-eye mirror texture is unavailable");
        return false;
    }

    auto* leftView = static_cast<ID3D11ShaderResourceView*>(leftOpaque);
    auto* rightView = static_cast<ID3D11ShaderResourceView*>(rightOpaque);
    Microsoft::WRL::ComPtr<ID3D11Resource> leftResource;
    Microsoft::WRL::ComPtr<ID3D11Resource> rightResource;
    leftView->GetResource(&leftResource);
    rightView->GetResource(&rightResource);

    Microsoft::WRL::ComPtr<ID3D11Texture2D> leftTexture;
    Microsoft::WRL::ComPtr<ID3D11Texture2D> rightTexture;
    HRESULT result = leftResource.As(&leftTexture);
    if (SUCCEEDED(result)) result = rightResource.As(&rightTexture);
    if (FAILED(result) || !leftTexture || !rightTexture) {
        compositor_->ReleaseMirrorTextureD3D11(leftOpaque);
        compositor_->ReleaseMirrorTextureD3D11(rightOpaque);
        setError(error, "SteamVR mirror resources are not D3D11 2D textures");
        return false;
    }

    D3D11_TEXTURE2D_DESC leftDesc{};
    D3D11_TEXTURE2D_DESC rightDesc{};
    leftTexture->GetDesc(&leftDesc);
    rightTexture->GetDesc(&rightDesc);
    if (leftDesc.Width == 0 || leftDesc.Height == 0 ||
        leftDesc.Width != rightDesc.Width || leftDesc.Height != rightDesc.Height ||
        leftDesc.Format != rightDesc.Format || leftDesc.SampleDesc.Count != 1 ||
        rightDesc.SampleDesc.Count != 1 || !supportedFourByteFormat(leftDesc.Format) ||
        leftDesc.Width > 4096 || leftDesc.Height > 8192) {
        compositor_->ReleaseMirrorTextureD3D11(leftOpaque);
        compositor_->ReleaseMirrorTextureD3D11(rightOpaque);
        setError(error, "SteamVR mirror textures have unsupported dimensions or format");
        return false;
    }

    if (!ensureStaging(leftDesc.Width, leftDesc.Height, leftDesc.Format, error)) {
        compositor_->ReleaseMirrorTextureD3D11(leftOpaque);
        compositor_->ReleaseMirrorTextureD3D11(rightOpaque);
        return false;
    }

    context_->CopySubresourceRegion(staging_.Get(), 0, 0, 0, 0,
                                    leftTexture.Get(), 0, nullptr);
    context_->CopySubresourceRegion(staging_.Get(), 0, leftDesc.Width, 0, 0,
                                    rightTexture.Get(), 0, nullptr);
    compositor_->ReleaseMirrorTextureD3D11(leftOpaque);
    compositor_->ReleaseMirrorTextureD3D11(rightOpaque);

    D3D11_MAPPED_SUBRESOURCE mapped{};
    result = context_->Map(staging_.Get(), 0, D3D11_MAP_READ, 0, &mapped);
    if (FAILED(result)) {
        setError(error, "Could not read back SteamVR mirror frame");
        return false;
    }

    const std::uint32_t packedWidth = leftDesc.Width * 2;
    const std::size_t rowBytes = static_cast<std::size_t>(packedWidth) * 4;
    frame.pixels.resize(rowBytes * leftDesc.Height);
    const auto* sourceBytes = static_cast<const std::uint8_t*>(mapped.pData);
    for (std::uint32_t row = 0; row < leftDesc.Height; ++row) {
        std::memcpy(frame.pixels.data() + static_cast<std::size_t>(row) * rowBytes,
                    sourceBytes + static_cast<std::size_t>(row) * mapped.RowPitch,
                    rowBytes);
    }
    context_->Unmap(staging_.Get(), 0);

    frame.width = packedWidth;
    frame.height = leftDesc.Height;
    frame.format = leftDesc.Format;
    frame.frameId = ++frameId_;
    frame.presentationTimeNs = static_cast<std::uint64_t>(
        std::chrono::duration_cast<std::chrono::nanoseconds>(
            std::chrono::steady_clock::now().time_since_epoch()).count());
    return true;
}

void OpenVrD3D11Capture::shutdown() {
    staging_.Reset();
    context_.Reset();
    device_.Reset();
    if (system_) {
        vr::VR_Shutdown();
        system_ = nullptr;
    }
    compositor_ = nullptr;
    eyeWidth_ = 0;
    height_ = 0;
    format_ = DXGI_FORMAT_UNKNOWN;
}

} // namespace androidvr
