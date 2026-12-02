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
- [x] Khronos Android OpenXR loader dependency and CMake/Prefab integration
- [x] Native loader initialization and runtime-extension diagnostic probe
- [x] Create/destroy an OpenXR instance and query HMD system/view configurations
- [ ] Create OpenXR session, stereo swapchains and frame loop
- [ ] Compile both APKs and install on target devices
- [ ] Verify real phone-to-Quest Wi-Fi handshake
- [ ] Add authenticated pairing and encrypted transport

## v0.3 — Phone-host USB data
- [x] Fix topology: phone is USB host, Quest is USB peripheral
- [x] Inspect USB interfaces and endpoint directions
- [x] Add generic bidirectional USB bulk transport groundwork
- [x] Add ADB-over-USB library dependency
- [x] Add ADB interface discovery and Android USB permission request
- [x] Add authenticated ADB shell probe UI
- [ ] Keep one ADB session alive and add USB control/media port forwarding
- [ ] Add Quest-side local control/media listeners for the forwarded USB connection
- [ ] Verify USB data in both directions on the actual adapter/headset
- [ ] Verify adapter downstream power is sufficient to charge Quest during use

## v0.4 — Stereo video foundation
- [x] Define binary channel envelope and stereo frame metadata
- [x] Define frame IDs, eye layout and presentation timestamps
- [x] Add phone-side surface-input H.264 encoder adapter
- [x] Add Quest-side H.264 decoder adapter with caller-supplied output Surface
- [x] Wire encoder draining and encoded access units into the phone media server
- [x] Add a GLES packed-stereo test chart as an encoder input source
- [x] Add Quest media TCP receiver and H.264 SurfaceView preview path
- [x] Cache codec configuration so late media clients can initialize decoding
- [ ] Compile and test the complete Wi-Fi test-video path on both devices
- [ ] Replace the test chart with a real PC/game frame source and stereo compositor
- [ ] Connect decoded images to an OpenXR-owned output Surface and stereo swapchains
- [ ] Measure frame pacing, dropped frames and end-to-end latency

## v0.5 — Tracking and hand input
- [x] Define tracking sample and coordinate-space requirements
- [x] Declare Quest hand-tracking permission and feature in the manifest
- [x] Enable `XR_EXT_hand_tracking` at instance creation when the runtime advertises it
- [ ] Create native Quest OpenXR session, frame loop and clock synchronization
- [ ] Sample head pose and Touch controller state
- [ ] Create hand trackers and sample all hand joints with validity/confidence handling
- [ ] Feed tracking into phone-side renderer

## Later — Remote runtimes
- Remote OpenXR session lifecycle and swapchain bridge
- OpenVR and Oculus adapters
- Windows execution environment, Vulkan/D3D translation and game compatibility profiles

Milestone checkboxes distinguish design/source work from device-verified behavior. No USB, stereo-video or tracking milestone is considered device-tested yet.
