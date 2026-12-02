#include "MediaFoundationH264Encoder.h"

#ifdef _WIN32
#include <codecapi.h>
#include <mferror.h>
#include <algorithm>
#include <cstring>
#include <limits>
#include <string>
#include <utility>

namespace androidvr {
namespace {
void setError(std::string* target, const char* message) {
    if (target) *target = message;
}

BYTE clampByte(float value) {
    return static_cast<BYTE>(std::max(0.0f, std::min(255.0f, value)));
}

HRESULT setVideoType(IMFMediaType* type, GUID subtype,
                     UINT32 width, UINT32 height,
                     UINT32 fps, UINT32 bitrate) {
    HRESULT hr = type->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Video);
    if (SUCCEEDED(hr)) hr = type->SetGUID(MF_MT_SUBTYPE, subtype);
    if (SUCCEEDED(hr)) hr = MFSetAttributeSize(type, MF_MT_FRAME_SIZE, width, height);
    if (SUCCEEDED(hr)) hr = MFSetAttributeRatio(type, MF_MT_FRAME_RATE, fps, 1);
    if (SUCCEEDED(hr)) hr = MFSetAttributeRatio(type, MF_MT_PIXEL_ASPECT_RATIO, 1, 1);
    if (SUCCEEDED(hr)) hr = type->SetUINT32(MF_MT_INTERLACE_MODE, MFVideoInterlace_Progressive);
    if (SUCCEEDED(hr)) hr = type->SetUINT32(MF_MT_YUV_MATRIX, MFVideoTransferMatrix_BT709);
    if (SUCCEEDED(hr)) hr = type->SetUINT32(MF_MT_VIDEO_PRIMARIES, MFVideoPrimaries_BT709);
    if (SUCCEEDED(hr)) hr = type->SetUINT32(MF_MT_TRANSFER_FUNCTION, MFVideoTransFunc_709);
    if (SUCCEEDED(hr)) hr = type->SetUINT32(MF_MT_VIDEO_NOMINAL_RANGE, MFNominalRange_16_235);
    if (SUCCEEDED(hr) && subtype == MFVideoFormat_H264)
        hr = type->SetUINT32(MF_MT_AVG_BITRATE, bitrate);
    return hr;
}
} // namespace

MediaFoundationH264Encoder::~MediaFoundationH264Encoder() { shutdown(); }

bool MediaFoundationH264Encoder::initialize(std::uint32_t width,
                                            std::uint32_t height,
                                            std::uint32_t fps,
                                            std::uint32_t bitrate,
                                            std::string* error) {
    shutdown();
    if (width == 0 || height == 0 || (width & 1U) || (height & 1U) ||
        width > 16384 || height > 8192 || fps == 0 || bitrate < 100000) {
        setError(error, "Invalid H.264 encoder dimensions, frame rate or bitrate");
        return false;
    }

    const HRESULT comHr = CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    if (FAILED(comHr) && comHr != RPC_E_CHANGED_MODE) {
        setError(error, "COM initialization failed for Media Foundation");
        return false;
    }
    comInitialized_ = SUCCEEDED(comHr);
    if (FAILED(MFStartup(MF_VERSION, MFSTARTUP_FULL))) {
        setError(error, "Media Foundation startup failed");
        shutdown();
        return false;
    }
    mfStarted_ = true;

    if (!configureTransform(width, height, fps, bitrate, error)) {
        shutdown();
        return false;
    }
    width_ = width;
    height_ = height;
    fps_ = fps;
    bitrate_ = bitrate;
    frameId_ = 0;
    sentCodecConfig_ = false;
    forceKeyFrame_.store(true);
    return true;
}

bool MediaFoundationH264Encoder::configureTransform(
    std::uint32_t width, std::uint32_t height,
    std::uint32_t fps, std::uint32_t bitrate, std::string* error) {
    const MFT_REGISTER_TYPE_INFO outputInfo{MFMediaType_Video, MFVideoFormat_H264};

    auto tryTransforms = [&](UINT32 flags) -> bool {
        IMFActivate** activations = nullptr;
        UINT32 count = 0;
        const HRESULT enumerateResult = MFTEnumEx(
            MFT_CATEGORY_VIDEO_ENCODER, flags, nullptr, &outputInfo,
            &activations, &count);
        if (FAILED(enumerateResult) || !activations || count == 0) {
            if (activations) {
                for (UINT32 i = 0; i < count; ++i) activations[i]->Release();
                CoTaskMemFree(activations);
            }
            return false;
        }

        bool configured = false;
        for (UINT32 i = 0; i < count && !configured; ++i) {
            Microsoft::WRL::ComPtr<IMFTransform> candidate;
            HRESULT hr = activations[i]->ActivateObject(IID_PPV_ARGS(&candidate));
            Microsoft::WRL::ComPtr<IMFMediaType> output;
            Microsoft::WRL::ComPtr<IMFMediaType> input;
            if (SUCCEEDED(hr)) hr = MFCreateMediaType(&output);
            if (SUCCEEDED(hr)) hr = setVideoType(
                output.Get(), MFVideoFormat_H264, width, height, fps, bitrate);
            if (SUCCEEDED(hr)) hr = candidate->SetOutputType(0, output.Get(), 0);
            if (SUCCEEDED(hr)) hr = MFCreateMediaType(&input);
            if (SUCCEEDED(hr)) hr = setVideoType(
                input.Get(), MFVideoFormat_NV12, width, height, fps, bitrate);
            if (SUCCEEDED(hr)) hr = candidate->SetInputType(0, input.Get(), 0);

            if (SUCCEEDED(hr)) {
                transform_ = candidate;
                outputType_ = output;
                configured = true;
            }
        }

        for (UINT32 i = 0; i < count; ++i) activations[i]->Release();
        CoTaskMemFree(activations);
        return configured;
    };

    // Prefer hardware encoders; fall back to a local software transform.
    if (!tryTransforms(MFT_ENUM_FLAG_HARDWARE | MFT_ENUM_FLAG_SORTANDFILTER) &&
        !tryTransforms(MFT_ENUM_FLAG_SYNCMFT | MFT_ENUM_FLAG_LOCALMFT |
                       MFT_ENUM_FLAG_SORTANDFILTER)) {
        setError(error, "No Media Foundation H.264 encoder accepted the requested NV12/H.264 types");
        return false;
    }

    transform_->ProcessMessage(MFT_MESSAGE_NOTIFY_BEGIN_STREAMING, 0);
    transform_->ProcessMessage(MFT_MESSAGE_NOTIFY_START_OF_STREAM, 0);
    return true;
}

bool MediaFoundationH264Encoder::convertToNv12(
    const OwnedStereoTextureFrame& frame,
    std::vector<std::uint8_t>& nv12, std::string* error) const {
    if (frame.width != width_ || frame.height != height_ ||
        frame.pixels.empty() ||
        (frame.format != DXGI_FORMAT_B8G8R8A8_UNORM &&
         frame.format != DXGI_FORMAT_B8G8R8A8_UNORM_SRGB &&
         frame.format != DXGI_FORMAT_R8G8B8A8_UNORM &&
         frame.format != DXGI_FORMAT_R8G8B8A8_UNORM_SRGB)) {
        setError(error, "Input frame dimensions or DXGI pixel format changed");
        return false;
    }
    const std::size_t pixelCount = static_cast<std::size_t>(width_) * height_;
    if (pixelCount > (std::numeric_limits<std::size_t>::max() / 3) * 2 ||
        frame.pixels.size() != pixelCount * 4) {
        setError(error, "Input frame byte count is invalid");
        return false;
    }

    nv12.resize(pixelCount + pixelCount / 2);
    auto* yPlane = nv12.data();
    auto* uvPlane = yPlane + pixelCount;
    const bool bgra = frame.format == DXGI_FORMAT_B8G8R8A8_UNORM ||
                      frame.format == DXGI_FORMAT_B8G8R8A8_UNORM_SRGB;

    for (std::uint32_t y = 0; y < height_; ++y) {
        for (std::uint32_t x = 0; x < width_; ++x) {
            const auto offset = (static_cast<std::size_t>(y) * width_ + x) * 4;
            const float b = frame.pixels[offset + (bgra ? 0 : 2)];
            const float g = frame.pixels[offset + 1];
            const float r = frame.pixels[offset + (bgra ? 2 : 0)];
            yPlane[static_cast<std::size_t>(y) * width_ + x] =
                clampByte(0.183f * r + 0.614f * g + 0.062f * b + 16.0f);
        }
    }

    for (std::uint32_t y = 0; y < height_; y += 2) {
        for (std::uint32_t x = 0; x < width_; x += 2) {
            float r = 0, g = 0, b = 0;
            for (std::uint32_t dy = 0; dy < 2; ++dy) {
                for (std::uint32_t dx = 0; dx < 2; ++dx) {
                    const auto offset = (static_cast<std::size_t>(y + dy) * width_ + x + dx) * 4;
                    b += frame.pixels[offset + (bgra ? 0 : 2)];
                    g += frame.pixels[offset + 1];
                    r += frame.pixels[offset + (bgra ? 2 : 0)];
                }
            }
            r *= 0.25f; g *= 0.25f; b *= 0.25f;
            const auto uv = static_cast<std::size_t>(y / 2) * width_ + x;
            uvPlane[uv] = clampByte(-0.101f * r - 0.339f * g + 0.439f * b + 128.0f);
            uvPlane[uv + 1] = clampByte(0.439f * r - 0.399f * g - 0.040f * b + 128.0f);
        }
    }
    return true;
}

bool MediaFoundationH264Encoder::encode(
    const OwnedStereoTextureFrame& frame,
    std::vector<OwnedEncodedFrame>& output, std::string* error) {
    if (!initialized()) {
        setError(error, "H.264 encoder is not initialized");
        return false;
    }
    std::vector<std::uint8_t> nv12;
    if (!convertToNv12(frame, nv12, error)) return false;

    Microsoft::WRL::ComPtr<IMFSample> sample;
    Microsoft::WRL::ComPtr<IMFMediaBuffer> buffer;
    HRESULT hr = MFCreateSample(&sample);
    if (SUCCEEDED(hr)) hr = MFCreateMemoryBuffer(static_cast<DWORD>(nv12.size()), &buffer);
    BYTE* destination = nullptr;
    DWORD maximumLength = 0, currentLength = 0;
    if (SUCCEEDED(hr)) hr = buffer->Lock(&destination, &maximumLength, &currentLength);
    if (SUCCEEDED(hr)) {
        if (maximumLength < nv12.size()) hr = E_OUTOFMEMORY;
        else std::memcpy(destination, nv12.data(), nv12.size());
        buffer->Unlock();
    }
    if (SUCCEEDED(hr)) hr = buffer->SetCurrentLength(static_cast<DWORD>(nv12.size()));
    if (SUCCEEDED(hr)) hr = sample->AddBuffer(buffer.Get());
    if (SUCCEEDED(hr)) hr = sample->SetSampleTime(
        static_cast<LONGLONG>(frame.presentationTimeNs / 100));
    if (SUCCEEDED(hr)) hr = sample->SetSampleDuration(10000000LL / fps_);
    if (FAILED(hr)) {
        setError(error, "Could not prepare NV12 sample for Media Foundation");
        return false;
    }

    if (forceKeyFrame_.load()) {
        Microsoft::WRL::ComPtr<ICodecAPI> codecApi;
        if (SUCCEEDED(transform_.As(&codecApi))) {
            VARIANT value;
            VariantInit(&value);
            value.vt = VT_UI4;
            value.ulVal = 1;
            const HRESULT keyFrameResult =
                codecApi->SetValue(&CODECAPI_AVEncVideoForceKeyFrame, &value);
            VariantClear(&value);
            if (SUCCEEDED(keyFrameResult)) forceKeyFrame_.store(false);
        }
    }

    hr = transform_->ProcessInput(0, sample.Get(), 0);
    if (hr == MF_E_NOTACCEPTING) {
        if (!drainOutput(output, error)) return false;
        hr = transform_->ProcessInput(0, sample.Get(), 0);
    }
    if (FAILED(hr)) {
        setError(error, "Media Foundation rejected an input video frame");
        return false;
    }
    return drainOutput(output, error);
}

bool MediaFoundationH264Encoder::drainOutput(
    std::vector<OwnedEncodedFrame>& output, std::string* error) {
    MFT_OUTPUT_STREAM_INFO streamInfo{};
    HRESULT hr = transform_->GetOutputStreamInfo(0, &streamInfo);
    if (FAILED(hr)) {
        setError(error, "Could not query H.264 encoder output stream");
        return false;
    }

    for (;;) {
        MFT_OUTPUT_DATA_BUFFER data{};
        Microsoft::WRL::ComPtr<IMFSample> sample;
        Microsoft::WRL::ComPtr<IMFMediaBuffer> buffer;
        if ((streamInfo.dwFlags & MFT_OUTPUT_STREAM_PROVIDES_SAMPLES) == 0) {
            hr = MFCreateSample(&sample);
            if (SUCCEEDED(hr)) hr = MFCreateMemoryBuffer(streamInfo.cbSize, &buffer);
            if (SUCCEEDED(hr)) hr = sample->AddBuffer(buffer.Get());
            if (FAILED(hr)) {
                setError(error, "Could not allocate H.264 output buffer");
                return false;
            }
            data.pSample = sample.Get();
        }

        DWORD status = 0;
        hr = transform_->ProcessOutput(0, 1, &data, &status);
        if (hr == MF_E_TRANSFORM_NEED_MORE_INPUT) {
            if (data.pSample && data.pSample != sample.Get()) data.pSample->Release();
            if (data.pEvents) data.pEvents->Release();
            break;
        }
        if (FAILED(hr)) {
            if (data.pSample && data.pSample != sample.Get()) data.pSample->Release();
            if (data.pEvents) data.pEvents->Release();
            setError(error, "Media Foundation H.264 output failed");
            return false;
        }
        if (data.pSample && data.pSample != sample.Get()) sample.Attach(data.pSample);
        if (data.pEvents) data.pEvents->Release();
        if (!sample) continue;

        Microsoft::WRL::ComPtr<IMFMediaBuffer> contiguous;
        hr = sample->ConvertToContiguousBuffer(&contiguous);
        if (FAILED(hr)) {
            setError(error, "Could not collect encoded H.264 output");
            return false;
        }
        BYTE* bytes = nullptr;
        DWORD maxLength = 0, length = 0;
        hr = contiguous->Lock(&bytes, &maxLength, &length);
        if (FAILED(hr)) {
            setError(error, "Could not lock encoded H.264 output");
            return false;
        }

        if (!sentCodecConfig_ && outputType_) {
            UINT32 configSize = 0;
            if (SUCCEEDED(outputType_->GetBlobSize(MF_MT_MPEG_SEQUENCE_HEADER, &configSize)) &&
                configSize > 0 && configSize <= 1024 * 1024) {
                OwnedEncodedFrame config;
                config.width = width_;
                config.height = height_;
                config.frameId = frameId_;
                config.presentationTimeNs = 0;
                config.codecConfig = true;
                config.bytes.resize(configSize);
                if (SUCCEEDED(outputType_->GetBlob(MF_MT_MPEG_SEQUENCE_HEADER,
                    config.bytes.data(), configSize, &configSize))) {
                    config.bytes.resize(configSize);
                    output.push_back(std::move(config));
                    sentCodecConfig_ = true;
                }
            }
        }

        if (length > 0) {
            OwnedEncodedFrame encoded;
            encoded.width = width_;
            encoded.height = height_;
            encoded.frameId = ++frameId_;
            LONGLONG time100ns = 0;
            if (SUCCEEDED(sample->GetSampleTime(&time100ns)) && time100ns > 0)
                encoded.presentationTimeNs = static_cast<std::uint64_t>(time100ns) * 100;
            UINT32 cleanPoint = 0;
            encoded.keyFrame = SUCCEEDED(sample->GetUINT32(MFSampleExtension_CleanPoint, &cleanPoint)) &&
                               cleanPoint != 0;
            encoded.bytes.assign(bytes, bytes + length);
            output.push_back(std::move(encoded));
        }
        contiguous->Unlock();
    }
    return true;
}

void MediaFoundationH264Encoder::requestKeyFrame() { forceKeyFrame_.store(true); }

void MediaFoundationH264Encoder::shutdown() {
    if (transform_) {
        transform_->ProcessMessage(MFT_MESSAGE_NOTIFY_END_OF_STREAM, 0);
        transform_->ProcessMessage(MFT_MESSAGE_COMMAND_DRAIN, 0);
        transform_->ProcessMessage(MFT_MESSAGE_NOTIFY_END_STREAMING, 0);
    }
    outputType_.Reset();
    transform_.Reset();
    if (mfStarted_) {
        MFShutdown();
        mfStarted_ = false;
    }
    if (comInitialized_) {
        CoUninitialize();
        comInitialized_ = false;
    }
    width_ = height_ = fps_ = bitrate_ = 0;
    frameId_ = 0;
    sentCodecConfig_ = false;
    forceKeyFrame_ = true;
}

} // namespace androidvr
#else
namespace androidvr {
MediaFoundationH264Encoder::~MediaFoundationH264Encoder() = default;
bool MediaFoundationH264Encoder::initialize(std::uint32_t, std::uint32_t,
    std::uint32_t, std::uint32_t, std::string* error) {
    if (error) *error = "Media Foundation H.264 encoding is Windows-only";
    return false;
}
bool MediaFoundationH264Encoder::encode(const OwnedStereoTextureFrame&,
    std::vector<OwnedEncodedFrame>&, std::string* error) {
    if (error) *error = "Media Foundation H.264 encoding is Windows-only";
    return false;
}
void MediaFoundationH264Encoder::requestKeyFrame() {}
void MediaFoundationH264Encoder::shutdown() {}
} // namespace androidvr
#endif
