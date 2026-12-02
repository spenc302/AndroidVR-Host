#include "AvrmClient.h"

#include <algorithm>
#include <cstring>
#include <string>
#include <vector>

#ifdef _WIN32
#include <ws2tcpip.h>
#pragma comment(lib, "Ws2_32.lib")
#else
#include <arpa/inet.h>
#include <netdb.h>
#include <sys/socket.h>
#include <unistd.h>
#include <fcntl.h>
#include <sys/select.h>
#include <sys/time.h>
#include <cerrno>
#endif

namespace androidvr {
namespace {
constexpr std::uint32_t kAvrmMagic = 0x4156524D; // AVRM
constexpr std::uint32_t kAvtrMagic = 0x41565452; // AVTR
constexpr std::uint8_t kVersion = 1;
constexpr std::uint8_t kVideoChannel = 2;
constexpr std::uint16_t kKeyFrameFlag = 1;
constexpr std::uint16_t kCodecConfigFlag = 2;
constexpr std::uint8_t kPackedStereo = 2;
constexpr std::uint8_t kH264 = 1;
constexpr std::size_t kEnvelopeBytes = 20;
constexpr std::size_t kVideoMetadataBytes = 28;
constexpr std::size_t kMaxPacketBytes = 8 * 1024 * 1024;
constexpr std::size_t kMaxTrackingBytes = 32 * 1024;

void put16(std::vector<std::uint8_t>& out, std::uint16_t value) {
    out.push_back(static_cast<std::uint8_t>((value >> 8) & 0xFF));
    out.push_back(static_cast<std::uint8_t>(value & 0xFF));
}
void put32(std::vector<std::uint8_t>& out, std::uint32_t value) {
    out.push_back(static_cast<std::uint8_t>((value >> 24) & 0xFF));
    out.push_back(static_cast<std::uint8_t>((value >> 16) & 0xFF));
    out.push_back(static_cast<std::uint8_t>((value >> 8) & 0xFF));
    out.push_back(static_cast<std::uint8_t>(value & 0xFF));
}
void put64(std::vector<std::uint8_t>& out, std::uint64_t value) {
    for (int shift = 56; shift >= 0; shift -= 8)
        out.push_back(static_cast<std::uint8_t>((value >> shift) & 0xFF));
}
std::uint32_t read32(const std::uint8_t* bytes) {
    return (static_cast<std::uint32_t>(bytes[0]) << 24) |
        (static_cast<std::uint32_t>(bytes[1]) << 16) |
        (static_cast<std::uint32_t>(bytes[2]) << 8) |
        static_cast<std::uint32_t>(bytes[3]);
}
const char* backendName(RuntimeBackend backend) {
    switch (backend) {
        case RuntimeBackend::OpenXR: return "openxr";
        case RuntimeBackend::OpenVR: return "openvr";
        case RuntimeBackend::OculusPc: return "oculus_pc";
    }
    return "unknown";
}
void closeSocket(AvrmSocket socket) {
#ifdef _WIN32
    if (socket != INVALID_SOCKET) closesocket(socket);
#else
    if (socket >= 0) ::close(socket);
#endif
}

bool connectWithTimeout(AvrmSocket socket, const sockaddr* address,
#ifdef _WIN32
                        int addressLength
#else
                        socklen_t addressLength
#endif
                        ) {
#ifdef _WIN32
    u_long nonBlocking = 1;
    if (ioctlsocket(socket, FIONBIO, &nonBlocking) != 0) return false;
    int result = ::connect(socket, address, addressLength);
    if (result == SOCKET_ERROR) {
        const int error = WSAGetLastError();
        if (error != WSAEWOULDBLOCK && error != WSAEINPROGRESS) return false;
        fd_set writeSet;
        FD_ZERO(&writeSet);
        FD_SET(socket, &writeSet);
        timeval timeout{3, 0};
        result = select(0, nullptr, &writeSet, nullptr, &timeout);
        if (result <= 0) return false;
        int socketError = 0;
        int errorLength = sizeof(socketError);
        if (getsockopt(socket, SOL_SOCKET, SO_ERROR,
                       reinterpret_cast<char*>(&socketError), &errorLength) != 0 ||
            socketError != 0) return false;
    }
    nonBlocking = 0;
    return ioctlsocket(socket, FIONBIO, &nonBlocking) == 0;
#else
    const int oldFlags = fcntl(socket, F_GETFL, 0);
    if (oldFlags < 0 || fcntl(socket, F_SETFL, oldFlags | O_NONBLOCK) < 0) return false;
    int result = ::connect(socket, address, addressLength);
    if (result < 0 && errno != EINPROGRESS) {
        fcntl(socket, F_SETFL, oldFlags);
        return false;
    }
    if (result < 0) {
        fd_set writeSet;
        FD_ZERO(&writeSet);
        FD_SET(socket, &writeSet);
        timeval timeout{3, 0};
        result = select(socket + 1, nullptr, &writeSet, nullptr, &timeout);
        if (result <= 0) {
            fcntl(socket, F_SETFL, oldFlags);
            return false;
        }
        int socketError = 0;
        socklen_t errorLength = sizeof(socketError);
        if (getsockopt(socket, SOL_SOCKET, SO_ERROR, &socketError, &errorLength) != 0 ||
            socketError != 0) {
            fcntl(socket, F_SETFL, oldFlags);
            return false;
        }
    }
    return fcntl(socket, F_SETFL, oldFlags) == 0;
#endif
}

void setHandshakeTimeout(AvrmSocket socket, bool enabled) {
#ifdef _WIN32
    const DWORD timeout = enabled ? 3000 : 0;
    setsockopt(socket, SOL_SOCKET, SO_RCVTIMEO,
               reinterpret_cast<const char*>(&timeout), sizeof(timeout));
    setsockopt(socket, SOL_SOCKET, SO_SNDTIMEO,
               reinterpret_cast<const char*>(&timeout), sizeof(timeout));
#else
    const timeval timeout = enabled ? timeval{3, 0} : timeval{0, 0};
    setsockopt(socket, SOL_SOCKET, SO_RCVTIMEO, &timeout, sizeof(timeout));
    setsockopt(socket, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof(timeout));
#endif
}
} // namespace

AvrmClient::~AvrmClient() { close(); }

bool AvrmClient::connectToPhone(const std::string& phoneAddress,
                                std::uint16_t port,
                                RuntimeBackend backend) {
    close();
#ifdef _WIN32
    WSADATA data{};
    if (WSAStartup(MAKEWORD(2, 2), &data) != 0) return false;
    winsockStarted_ = true;
#endif
    addrinfo hints{};
    hints.ai_family = AF_UNSPEC;
    hints.ai_socktype = SOCK_STREAM;
    addrinfo* addresses = nullptr;
    const std::string service = std::to_string(port);
    if (getaddrinfo(phoneAddress.c_str(), service.c_str(), &hints, &addresses) != 0) {
        close();
        return false;
    }

    AvrmSocket connectedSocket =
#ifdef _WIN32
        INVALID_SOCKET;
#else
        -1;
#endif
    for (addrinfo* address = addresses; address; address = address->ai_next) {
        AvrmSocket candidate = ::socket(address->ai_family, address->ai_socktype, address->ai_protocol);
#ifdef _WIN32
        if (candidate == INVALID_SOCKET) continue;
#else
        if (candidate < 0) continue;
#endif
        if (connectWithTimeout(candidate, address->ai_addr,
#ifdef _WIN32
                               static_cast<int>(address->ai_addrlen)
#else
                               address->ai_addrlen
#endif
                               )) {
            connectedSocket = candidate;
            break;
        }
        closeSocket(candidate);
    }
    freeaddrinfo(addresses);
#ifdef _WIN32
    if (connectedSocket == INVALID_SOCKET) { close(); return false; }
#else
    if (connectedSocket < 0) { close(); return false; }
#endif
    socket_ = connectedSocket;
    setHandshakeTimeout(connectedSocket, true);

    const std::string hello =
        std::string("{\"type\":\"pc_runtime_hello\",\"protocol_major\":1,\"backend\":\"") +
        backendName(backend) + "\",\"codec\":\"h264\",\"eye_layout\":\"packed_sbs\"}\n";
    if (!sendAll(reinterpret_cast<const std::uint8_t*>(hello.data()), hello.size())) {
        close();
        return false;
    }
    std::string response;
    if (!receiveLine(response) ||
        response.find("\"type\":\"pc_runtime_ready\"") == std::string::npos ||
        response.find("\"protocol_major\":1") == std::string::npos) {
        close();
        return false;
    }
    setHandshakeTimeout(connectedSocket, false);
    sequence_ = 0;
    running_ = true;
    readerThread_ = std::thread(&AvrmClient::readTrackingLoop, this);
    return true;
}

void AvrmClient::setTrackingCallback(
    std::function<void(const std::string&)> callback) {
    std::lock_guard<std::mutex> lock(callbackMutex_);
    trackingCallback_ = std::move(callback);
}

void AvrmClient::setControlCallback(
    std::function<void(const std::string&)> callback) {
    std::lock_guard<std::mutex> lock(callbackMutex_);
    controlCallback_ = std::move(callback);
}

bool AvrmClient::sendFrame(const EncodedFrameView& frame) {
    if (!frame.bytes || frame.length == 0 || frame.width == 0 || frame.height == 0 ||
        (frame.width % 2) != 0 || (frame.height % 2) != 0 || frame.width > 16384 || frame.height > 16384)
        return false;
    // Subtract before comparing so an attacker-controlled size_t cannot wrap.
    if (frame.length > kMaxPacketBytes - kVideoMetadataBytes) return false;

    std::vector<std::uint8_t> packet;
    packet.reserve(kEnvelopeBytes + kVideoMetadataBytes + frame.length);
    put32(packet, kAvrmMagic);
    packet.push_back(kVersion);
    packet.push_back(kVideoChannel);
    std::uint16_t flags = 0;
    if (frame.keyFrame) flags |= kKeyFrameFlag;
    if (frame.codecConfig) flags |= kCodecConfigFlag;
    put16(packet, flags);
    put32(packet, static_cast<std::uint32_t>(kVideoMetadataBytes + frame.length));
    put64(packet, sequence_.fetch_add(1));
    put64(packet, frame.frameId);
    put64(packet, frame.presentationTimeNs);
    put32(packet, frame.width);
    put32(packet, frame.height);
    packet.push_back(kPackedStereo);
    packet.push_back(kH264);
    put16(packet, 0);
    packet.insert(packet.end(), frame.bytes, frame.bytes + frame.length);

    std::lock_guard<std::mutex> lock(mutex_);
    if (!running_) return false;
    if (sendAll(packet.data(), packet.size())) return true;
    running_ = false;
#ifdef _WIN32
    if (socket_.load() != INVALID_SOCKET) ::shutdown(socket_.load(), SD_BOTH);
#else
    if (socket_.load() >= 0) ::shutdown(socket_.load(), SHUT_RDWR);
#endif
    return false;
}

bool AvrmClient::sendAll(const std::uint8_t* bytes, std::size_t length) {
    std::size_t sent = 0;
    while (sent < length) {
#ifdef _WIN32
        const int result = ::send(socket_.load(), reinterpret_cast<const char*>(bytes + sent),
                                  static_cast<int>(length - sent), 0);
#else
        const auto result = ::send(socket_.load(), bytes + sent, length - sent, MSG_NOSIGNAL);
#endif
        if (result <= 0) return false;
        sent += static_cast<std::size_t>(result);
    }
    return true;
}

bool AvrmClient::receiveLine(std::string& line) {
    line.clear();
    char value = 0;
    while (line.size() <= 4096) {
#ifdef _WIN32
        const int count = ::recv(socket_.load(), &value, 1, 0);
#else
        const auto count = ::recv(socket_.load(), &value, 1, 0);
#endif
        if (count <= 0) return false;
        if (value == '\n') return true;
        if (value != '\r') line.push_back(value);
    }
    return false;
}

bool AvrmClient::receiveExact(std::uint8_t* bytes, std::size_t length) {
    std::size_t received = 0;
    while (received < length && running_) {
#ifdef _WIN32
        const int count = ::recv(socket_.load(), reinterpret_cast<char*>(bytes + received),
                                 static_cast<int>(length - received), 0);
#else
        const auto count = ::recv(socket_.load(), bytes + received, length - received, 0);
#endif
        if (count <= 0) return false;
        received += static_cast<std::size_t>(count);
    }
    return received == length;
}

void AvrmClient::readTrackingLoop() {
    while (running_) {
        std::uint8_t header[12]{};
        if (!receiveExact(header, sizeof(header))) break;
        const std::uint32_t magic = read32(header);
        const std::uint8_t version = header[4];
        const std::uint8_t channel = header[5];
        const std::uint32_t length = read32(header + 8);
        if (magic != kAvtrMagic || version != kVersion ||
            (channel != 3 && channel != 4) || length > kMaxTrackingBytes) break;
        std::string json(length, '\0');
        if (length && !receiveExact(reinterpret_cast<std::uint8_t*>(&json[0]), length)) break;
        std::function<void(const std::string&)> callback;
        {
            std::lock_guard<std::mutex> lock(callbackMutex_);
            callback = channel == 3 ? trackingCallback_ : controlCallback_;
        }
        if (callback) {
            try { callback(json); } catch (...) { /* keep the transport reader alive */ }
        }
    }
    running_ = false;
}

void AvrmClient::close() {
    running_ = false;
#ifdef _WIN32
    const AvrmSocket invalidSocket = INVALID_SOCKET;
#else
    const AvrmSocket invalidSocket = -1;
#endif
    const AvrmSocket activeSocket = socket_.load();
#ifdef _WIN32
    if (activeSocket != INVALID_SOCKET) ::shutdown(activeSocket, SD_BOTH);
#else
    if (activeSocket >= 0) ::shutdown(activeSocket, SHUT_RDWR);
#endif
    AvrmSocket oldSocket;
    {
        // Shutdown first to unblock a pending send, then serialize destruction.
        std::lock_guard<std::mutex> lock(mutex_);
        oldSocket = socket_.exchange(invalidSocket);
        closeSocket(oldSocket);
    }
    if (readerThread_.joinable() &&
        readerThread_.get_id() != std::this_thread::get_id()) {
        readerThread_.join();
    }
#ifdef _WIN32
    if (winsockStarted_) {
        WSACleanup();
        winsockStarted_ = false;
    }
#endif
}

bool AvrmClient::connected() const {
    std::lock_guard<std::mutex> lock(mutex_);
#ifdef _WIN32
    return running_ && socket_.load() != INVALID_SOCKET;
#else
    return running_ && socket_.load() >= 0;
#endif
}

} // namespace androidvr
