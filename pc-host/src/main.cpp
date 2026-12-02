#include "AvrmClient.h"

#include <atomic>
#include <chrono>
#include <iostream>
#include <thread>

int main(int argc, char** argv) {
    if (argc < 3) {
        std::cerr << "Usage: androidvr_pc_bridge <phone-ip> <openxr|openvr|oculus_pc>\n";
        return 2;
    }

    androidvr::RuntimeBackend backend;
    const std::string backendName = argv[2];
    if (backendName == "openxr") backend = androidvr::RuntimeBackend::OpenXR;
    else if (backendName == "openvr") backend = androidvr::RuntimeBackend::OpenVR;
    else if (backendName == "oculus_pc") backend = androidvr::RuntimeBackend::OculusPc;
    else {
        std::cerr << "Unsupported runtime backend.\n";
        return 2;
    }

    androidvr::AvrmClient client;
    client.setTrackingCallback([](const std::string& sample) {
        // Runtime adapters should parse this sample and map pose/input into
        // the active PC runtime's input/action system.
        std::cout << "Quest tracking sample: " << sample.size() << " bytes\n";
    });
    client.setControlCallback([](const std::string& message) {
        // Runtime adapters should request an encoder sync frame when asked.
        std::cout << "Phone control request: " << message << "\n";
    });
    if (!client.connectToPhone(argv[1], 47780, backend)) {
        std::cerr << "Could not connect to AndroidVR Host PC ingress.\n";
        return 1;
    }

    std::cout << "Connected. Attach a RuntimeCaptureAdapter to supply H.264 frames.\n";
    std::cout << "This transport demo has no runtime capture adapter built in.\n";
    std::cout << "Press Enter to disconnect.\n";
    std::string line;
    std::getline(std::cin, line);
    client.close();
    return 0;
}
