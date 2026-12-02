#include "AvrmClient.h"
#include "FrameQueue.h"
#include "MediaFoundationH264Encoder.h"
#include "OpenVrD3D11Capture.h"

#include <atomic>
#include <chrono>
#include <cstdlib>
#include <iostream>
#include <string>
#include <thread>
#include <utility>
#include <vector>
#include <windows.h>

namespace {
std::atomic<bool> running{true};

BOOL WINAPI consoleHandler(DWORD event) {
    if (event == CTRL_C_EVENT || event == CTRL_BREAK_EVENT ||
        event == CTRL_CLOSE_EVENT || event == CTRL_SHUTDOWN_EVENT) {
        running.store(false);
        return TRUE;
    }
    return FALSE;
}
}

int main(int argc, char** argv) {
    if (argc < 2) {
        std::cerr << "Usage: androidvr_openvr_host <phone-ip> [fps] [bitrate-bps]\n";
        return 2;
    }

    const std::uint32_t fps = argc > 2
        ? static_cast<std::uint32_t>(std::strtoul(argv[2], nullptr, 10)) : 72;
    const std::uint32_t bitrate = argc > 3
        ? static_cast<std::uint32_t>(std::strtoul(argv[3], nullptr, 10)) : 24000000;
    if (fps < 30 || fps > 144 || bitrate < 1000000 || bitrate > 100000000) {
        std::cerr << "FPS must be 30-144 and bitrate 1,000,000-100,000,000.\n";
        return 2;
    }

    SetConsoleCtrlHandler(consoleHandler, TRUE);

    androidvr::AvrmClient client;
    androidvr::MediaFoundationH264Encoder encoder;
    client.setTrackingCallback([](const std::string& json) {
        // Runtime-specific Quest pose/action mapping is the next integration layer.
        (void)json;
    });
    client.setControlCallback([&encoder](const std::string& json) {
        if (json.find("request_keyframe") != std::string::npos)
            encoder.requestKeyFrame();
    });

    if (!client.connectToPhone(argv[1], 47780, androidvr::RuntimeBackend::OpenVR)) {
        std::cerr << "Could not connect to AndroidVR Host on TCP 47780.\n";
        return 1;
    }

    androidvr::OpenVrD3D11Capture capture;
    std::string error;
    if (!capture.initialize(&error)) {
        std::cerr << "OpenVR capture initialization failed: " << error << "\n";
        client.close();
        return 1;
    }

    androidvr::FrameQueue outgoing(4);
    std::thread sender([&] {
        androidvr::OwnedEncodedFrame frame;
        while (outgoing.pop(frame)) {
            const auto view = frame.view();
            if (!client.sendFrame(view)) {
                if (running.load()) std::cerr << "PC-to-phone frame send failed.\n";
                running.store(false);
                break;
            }
        }
    });

    std::cout << "OpenVR capture active. Press Ctrl+C to stop.\n";
    const auto framePeriod = std::chrono::nanoseconds(1000000000LL / fps);
    auto nextFrame = std::chrono::steady_clock::now();
    std::uint32_t activeWidth = 0;
    std::uint32_t activeHeight = 0;

    while (running.load() && client.connected()) {
        nextFrame += framePeriod;
        androidvr::OwnedStereoTextureFrame raw;
        if (!capture.capture(raw, &error)) {
            std::cerr << "OpenVR capture: " << error << "\n";
            std::this_thread::sleep_for(std::chrono::milliseconds(50));
            nextFrame = std::chrono::steady_clock::now();
            continue;
        }

        if (!encoder.initialized() || raw.width != activeWidth || raw.height != activeHeight) {
            encoder.shutdown();
            if (!encoder.initialize(raw.width, raw.height, fps, bitrate, &error)) {
                std::cerr << "H.264 encoder initialization failed: " << error << "\n";
                running.store(false);
                break;
            }
            activeWidth = raw.width;
            activeHeight = raw.height;
        }

        std::vector<androidvr::OwnedEncodedFrame> encoded;
        if (!encoder.encode(raw, encoded, &error)) {
            std::cerr << "H.264 encoding failed: " << error << "\n";
            running.store(false);
            break;
        }
        for (auto& packet : encoded) outgoing.push(std::move(packet));

        std::this_thread::sleep_until(nextFrame);
        if (std::chrono::steady_clock::now() - nextFrame > framePeriod * 2)
            nextFrame = std::chrono::steady_clock::now();
    }

    running.store(false);
    outgoing.close();
    if (sender.joinable()) sender.join();
    capture.shutdown();
    encoder.shutdown();
    client.close();
    return 0;
}
