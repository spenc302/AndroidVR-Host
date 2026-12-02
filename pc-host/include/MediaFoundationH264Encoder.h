#pragma once

#include "FrameQueue.h"
#include "StereoFrame.h"

#include <cstdint>
#include <atomic>
#include <memory>
#include <string>
#include <vector>

#ifdef _WIN32
#include <mfapi.h>
#include <mfidl.h>
#include <mftransform.h>
#include <wrl/client.h>
#endif

namespace androidvr {

/** Windows Media Foundation H.264 encoder for packed BGRA/RGBA stereo frames. */
class MediaFoundationH264Encoder {
public:
    MediaFoundationH264Encoder() = default;
    ~MediaFoundationH264Encoder();

    MediaFoundationH264Encoder(const MediaFoundationH264Encoder&) = delete;
    MediaFoundationH264Encoder& operator=(const MediaFoundationH264Encoder&) = delete;

    bool initialize(std::uint32_t width, std::uint32_t height,
                    std::uint32_t fps, std::uint32_t bitrate,
                    std::string* error = nullptr);
    bool encode(const OwnedStereoTextureFrame& frame,
                std::vector<OwnedEncodedFrame>& output,
                std::string* error = nullptr);
    void requestKeyFrame();
    void shutdown();
    bool initialized() const noexcept {
#ifdef _WIN32
        return transform_ != nullptr;
#else
        return false;
#endif
    }

private:
#ifdef _WIN32
    bool configureTransform(std::uint32_t width, std::uint32_t height,
                            std::uint32_t fps, std::uint32_t bitrate,
                            std::string* error);
    bool convertToNv12(const OwnedStereoTextureFrame& frame,
                       std::vector<std::uint8_t>& nv12,
                       std::string* error) const;
    bool drainOutput(std::vector<OwnedEncodedFrame>& output,
                     std::string* error);
    Microsoft::WRL::ComPtr<IMFTransform> transform_;
    Microsoft::WRL::ComPtr<IMFMediaType> outputType_;
#endif
    std::uint32_t width_ = 0;
    std::uint32_t height_ = 0;
    std::uint32_t fps_ = 0;
    std::uint32_t bitrate_ = 0;
    std::uint64_t frameId_ = 0;
    bool sentCodecConfig_ = false;
    std::atomic<bool> forceKeyFrame_{true};
    bool comInitialized_ = false;
    bool mfStarted_ = false;
};

} // namespace androidvr
