#include "OculusPcMirrorCapture.h"

#include <chrono>
#include <cstring>

namespace androidvr {
namespace {
void setError(std::string* target, const char* message) {
    if (target) *target = message;
}

bool supportedFormat(DXGI_FORMAT format) {
    return format == DXGI_FORMAT_B8G8R8A8_UNORM ||
           format == DXGI_FORMAT_B8G8R8A8_UNORM_SRGB ||
           format == DXGI_FORMAT_R8G8B8A8_UNORM ||
           format == DXGI_FORMAT_R8G8B8A8_UNORM_SRGB;
}
}

bool OculusPcMirrorCapture::attach(
    ovrSession session, ovrTextureSwapChain mirrorTexture,
    ID3D11Device* device, ID3D11DeviceContext* context, std::string* error) {
    detach();
    if (!session || !mirrorTexture || !device || !context) {
        setError(error, "Oculus mirror attachment requires the owning session, mirror swapchain and D3D11 device");
        return false;
    }
    session_ = session;
    mirrorTexture_ = mirrorTexture;
    device_ = device;
    context_ = context;
    return true;
}

bool OculusPcMirrorCapture::capture(
    OwnedStereoTextureFrame& frame, std::string* error) {
    if (!attached() || !device_ || !context_) {
        setError(error, "Oculus PC mirror capture is not attached to an active application session");
        return false;
    }

    ID3D11Texture2D* rawTexture = nullptr;
    const ovrResult result = ovr_GetMirrorTextureBufferDX(
        session_, mirrorTexture_, 0, &rawTexture);
    if (OVR_FAILURE(result) || !rawTexture) {
        setError(error, "Oculus PC runtime did not provide its mirror texture buffer");
        return false;
    }
    Microsoft::WRL::ComPtr<ID3D11Texture2D> mirror;
    mirror.Attach(rawTexture);

    D3D11_TEXTURE2D_DESC desc{};
    mirror->GetDesc(&desc);
    if (desc.Width == 0 || desc.Height == 0 || (desc.Width & 1U) ||
        desc.Width > 16384 || desc.Height > 8192 || desc.SampleDesc.Count != 1 ||
        !supportedFormat(desc.Format)) {
        setError(error, "Oculus mirror texture dimensions or format are unsupported");
        return false;
    }

    if (!staging_ || width_ != desc.Width || height_ != desc.Height ||
        format_ != desc.Format) {
        staging_.Reset();
        D3D11_TEXTURE2D_DESC stagingDesc = desc;
        stagingDesc.MipLevels = 1;
        stagingDesc.ArraySize = 1;
        stagingDesc.Usage = D3D11_USAGE_STAGING;
        stagingDesc.BindFlags = 0;
        stagingDesc.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
        stagingDesc.MiscFlags = 0;
        const HRESULT createResult = device_->CreateTexture2D(
            &stagingDesc, nullptr, &staging_);
        if (FAILED(createResult)) {
            setError(error, "Could not create Oculus mirror staging texture");
            return false;
        }
        width_ = desc.Width;
        height_ = desc.Height;
        format_ = desc.Format;
    }

    context_->CopyResource(staging_.Get(), mirror.Get());
    D3D11_MAPPED_SUBRESOURCE mapped{};
    const HRESULT mapResult = context_->Map(
        staging_.Get(), 0, D3D11_MAP_READ, 0, &mapped);
    if (FAILED(mapResult)) {
        setError(error, "Could not read back Oculus mirror texture");
        return false;
    }

    const std::size_t rowBytes = static_cast<std::size_t>(desc.Width) * 4;
    frame.pixels.resize(rowBytes * desc.Height);
    const auto* source = static_cast<const std::uint8_t*>(mapped.pData);
    for (std::uint32_t row = 0; row < desc.Height; ++row) {
        std::memcpy(frame.pixels.data() + static_cast<std::size_t>(row) * rowBytes,
                    source + static_cast<std::size_t>(row) * mapped.RowPitch,
                    rowBytes);
    }
    context_->Unmap(staging_.Get(), 0);

    frame.width = desc.Width;
    frame.height = desc.Height;
    frame.format = desc.Format;
    frame.frameId = ++frameId_;
    frame.presentationTimeNs = static_cast<std::uint64_t>(
        std::chrono::duration_cast<std::chrono::nanoseconds>(
            std::chrono::steady_clock::now().time_since_epoch()).count());
    return true;
}

void OculusPcMirrorCapture::detach() {
    staging_.Reset();
    context_.Reset();
    device_.Reset();
    session_ = nullptr;
    mirrorTexture_ = nullptr;
    width_ = height_ = 0;
    format_ = DXGI_FORMAT_UNKNOWN;
    frameId_ = 0;
}

} // namespace androidvr
