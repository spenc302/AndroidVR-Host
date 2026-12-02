#pragma once

#include <cstdint>
#include <functional>
#include <memory>
#include <string>
#include <vector>
#include <dxgi.h>
#include <d3d11.h>
#include <wrl/client.h>
#include <openvr.h>

namespace androidvr {

struct OwnedStereoTextureFrame {
    std::vector<std::uint8_t> pixels;
    std::uint32_t width = 0;   // packed side-by-side width
    std::uint32_t height = 0;
    DXGI_FORMAT format = DXGI_FORMAT_UNKNOWN;
    std::uint64_t frameId = 0;
    std::uint64_t presentationTimeNs = 0;
};

/**
 * Reads the SteamVR compositor's undistorted per-eye D3D11 mirror textures.
 * capture() returns an owned packed-SBS CPU frame; no runtime-owned texture
 * escapes the call. The encoder can consume this frame on another thread.
 */
class OpenVrD3D11Capture {
public:
    OpenVrD3D11Capture() = default;
    ~OpenVrD3D11Capture();

    OpenVrD3D11Capture(const OpenVrD3D11Capture&) = delete;
    OpenVrD3D11Capture& operator=(const OpenVrD3D11Capture&) = delete;

    bool initialize(std::string* error = nullptr);
    bool capture(OwnedStereoTextureFrame& frame, std::string* error = nullptr);
    void shutdown();
    bool initialized() const noexcept { return compositor_ != nullptr && device_ != nullptr; }

private:
    bool ensureStaging(std::uint32_t eyeWidth, std::uint32_t height,
                       DXGI_FORMAT format, std::string* error);

    vr::IVRSystem* system_ = nullptr;
    vr::IVRCompositor* compositor_ = nullptr;
    Microsoft::WRL::ComPtr<ID3D11Device> device_;
    Microsoft::WRL::ComPtr<ID3D11DeviceContext> context_;
    Microsoft::WRL::ComPtr<ID3D11Texture2D> staging_;
    std::uint32_t eyeWidth_ = 0;
    std::uint32_t height_ = 0;
    DXGI_FORMAT format_ = DXGI_FORMAT_UNKNOWN;
    std::uint64_t frameId_ = 0;
};

} // namespace androidvr
