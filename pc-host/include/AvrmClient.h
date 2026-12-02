#pragma once

#include <cstddef>
#include <cstdint>
#include <atomic>
#include <functional>
#include <thread>
#include <utility>
#include <mutex>
#include <string>

#ifdef _WIN32
#include <winsock2.h>
using AvrmSocket = SOCKET;
#else
using AvrmSocket = int;
#endif

namespace androidvr {

enum class RuntimeBackend {
    OpenXR,
    OpenVR,
    OculusPc
};

struct EncodedFrameView {
    const std::uint8_t* bytes = nullptr;
    std::size_t length = 0;
    std::uint32_t width = 0;
    std::uint32_t height = 0;
    std::uint64_t frameId = 0;
    std::uint64_t presentationTimeNs = 0;
    bool keyFrame = false;
    bool codecConfig = false;
};

/**
 * Sends already-encoded packed-stereo H.264 frames to AndroidVR Host.
 * Runtime-specific capture adapters supply EncodedFrameView instances.
 */
class AvrmClient {
public:
    AvrmClient() = default;
    ~AvrmClient();

    AvrmClient(const AvrmClient&) = delete;
    AvrmClient& operator=(const AvrmClient&) = delete;

    bool connectToPhone(const std::string& phoneAddress,
                        std::uint16_t port,
                        RuntimeBackend backend);
    bool sendFrame(const EncodedFrameView& frame);
    void setTrackingCallback(std::function<void(const std::string&)> callback);
    void setControlCallback(std::function<void(const std::string&)> callback);
    void close();
    bool connected() const;

private:
    bool sendAll(const std::uint8_t* bytes, std::size_t length);
    bool receiveLine(std::string& line);
    bool receiveExact(std::uint8_t* bytes, std::size_t length);
    void readTrackingLoop();

    mutable std::mutex mutex_;
    std::atomic<AvrmSocket> socket_{
#ifdef _WIN32
        INVALID_SOCKET
#else
        -1
#endif
    };
    std::atomic<std::uint64_t> sequence_{0};
    bool winsockStarted_ = false;
    std::atomic<bool> running_{false};
    std::thread readerThread_;
    std::mutex callbackMutex_;
    std::function<void(const std::string&)> trackingCallback_;
    std::function<void(const std::string&)> controlCallback_;
};

} // namespace androidvr
