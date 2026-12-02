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
- [x] Add Khronos Android OpenXR loader dependency and CMake/Prefab integration
- [x] Add native loader initialization and runtime-extension diagnostic probe
- [x] Create/destroy an OpenXR instance and query HMD system/view configurations
- [ ] Create OpenXR session, stereo swapchains and frame loop
- [ ] Compile both APKs and install on target devices
- [ ] Verify real phone-to-Quest handshake
- [ ] Add authenticated pairing and encrypted transport

## v0.3 — Phone-host USB data
- [x] Fix topology: phone is USB host, Quest is USB peripheral
- [x] Inspect USB interfaces and endpoint directions
- [x] Add generic bidirectional USB bulk transport
- [ ] Request USB permission and select the actual Quest interface
- [ ] Implement matching Quest-side USB peripheral service
- [ ] Verify USB data in both directions
- [ ] Verify adapter downstream power is sufficient to charge Quest during use

## v0.4 — Stereo video foundation
- [x] Define binary channel envelope and stereo frame metadata
- [x] Define frame IDs, eye labels and presentation timestamps
- [x] Add phone-side surface-input H.264 encoder adapter
- [x] Add Quest-side H.264 decoder adapter with caller-supplied output Surface
- [ ] Phone-side stereo test scene/compositor and media transport
- [ ] OpenXR-backed Quest output Surface and immersive stereo presentation
- [ ] Measure frame pairing, dropped frames and end-to-end latency

## v0.5 — Tracking and hand input
- [x] Define tracking sample and coordinate-space requirements
- [ ] Native Quest OpenXR session, frame loop and clock synchronization
- [ ] Head pose and Touch controller streaming
- [ ] Hand-joint tracking and validity/confidence handling
- [ ] Feed tracking into phone-side renderer

## Later — Remote runtimes
- Remote OpenXR session lifecycle and swapchain bridge
- OpenVR and Oculus adapters
- Windows execution environment, Vulkan/D3D translation and game compatibility profiles

Milestone checkboxes distinguish design/source work from device-verified behavior. No USB, stereo-video or tracking milestone is considered device-tested yet.
