#pragma once

#include "StereoFrame.h"

#include <string>
#include <d3d11.h>
#include <wrl/client.h>
#include <OVR_CAPI.h>
#include <OVR_CAPI_D3D.h>

namespace androidvr {

/**
 * Captures an Oculus PC application's existing mirror texture.
 *
 * This adapter does not create an Oculus session or mirror texture. It must
 * be attached by an in-process integration that already owns the active
 * ovrSession and mirror swapchain.
 */
class OculusPcMirrorCapture {
public:
    OculusPcMirrorCapture() = default;

    bool attach(ovrSession session, ovrTextureSwapChain mirrorTexture,
                ID3D11Device* device, ID3D11DeviceContext* context,
                std::string* error = nullptr);
    bool capture(OwnedStereoTextureFrame& frame, std::string* error = nullptr);
    void detach();
    bool attached() const noexcept { return session_ != nullptr && mirrorTexture_ != nullptr; }

private:
    ovrSession session_ = nullptr;                 // borrowed from owning application
    ovrTextureSwapChain mirrorTexture_ = nullptr;  // borrowed from owning application
    Microsoft::WRL::ComPtr<ID3D11Device> device_;
    Microsoft::WRL::ComPtr<ID3D11DeviceContext> context_;
    Microsoft::WRL::ComPtr<ID3D11Texture2D> staging_;
    std::uint32_t width_ = 0;
    std::uint32_t height_ = 0;
    DXGI_FORMAT format_ = DXGI_FORMAT_UNKNOWN;
    std::uint64_t frameId_ = 0;
};

} // namespace androidvr
