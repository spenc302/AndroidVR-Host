# Roadmap

## v0.1 — Foundation
- [x] Android host application scaffold and dashboard
- [x] Wi-Fi and USB transport contracts
- [x] Versioned control-protocol draft
- [x] OpenXR/OpenVR/Oculus compatibility boundaries

## v0.2 — Control connection prototype
- [x] Separate Quest companion Android application
- [x] Phone TCP listener on port 47777
- [x] Manual host-IP connection from Quest
- [x] Protocol v1.0 hello/ack/session-ready handshake
- [x] Heartbeat ping/pong
- [x] USB device enumeration diagnostics
- [ ] Compile both APKs and install on target devices
- [ ] Verify real phone-to-Quest handshake
- [ ] Add authenticated pairing and encrypted transport

## v0.3 — Stereo test
- Phone-rendered test scene
- Hardware video encoder and Quest decoder
- Stereo timestamps and presentation metrics

## v0.4 — Tracking/input
- Head pose and Touch controller state
- Clock synchronization
- Haptic return channel

## v0.5 — Remote OpenXR
- Remote session lifecycle
- Frame timing and swapchain bridge
- OpenXR test applications

## Later
- Windows execution environment
- Vulkan/D3D translation
- OpenVR and Oculus adapters
- Game compatibility profiles
