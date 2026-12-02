# Roadmap

Checkboxes distinguish source implementation from physical verification. A checked source item is not a claim that the feature has been built or tested on hardware.

## v0.1 — Foundation
- [x] Android host and Quest companion project structure
- [x] Wi-Fi and USB transport contracts
- [x] Versioned control/media protocol drafts
- [x] OpenXR/OpenVR/Oculus compatibility boundaries

## v0.2 — Control and runtime discovery
- [x] Phone TCP control listener on port 47777
- [x] Quest hello/ack/session-ready handshake and heartbeat
- [x] USB device enumeration diagnostics
- [x] Khronos Android OpenXR loader and CMake/Prefab integration
- [x] Native Android loader initialization and HMD/view discovery
- [ ] Compile and install both APKs
- [ ] Verify Wi-Fi control handshake on the actual devices
- [ ] Add authenticated pairing and encrypted Wi-Fi transport

## v0.3 — Phone-host USB data
- [x] Fixed topology: phone is USB host; Quest is downstream USB device
- [x] Direct Android USB-host ADB integration using Kadb 2.1.5
- [x] Persist ADB host identity in app-private storage
- [x] Request Android USB permission and authenticate against Quest debugging authorization
- [x] Keep ADB session open and forward phone TCP 47877 to Quest TCP 47877
- [x] Quest-side USB tunnel listener and versioned AVUT envelope
- [x] H.264 video phone-to-Quest over ADB forwarding
- [x] Tracking Quest-to-phone over the same full-duplex ADB tunnel
- [x] Add USB control handshake, ping/pong and OpenXR session-state messages
- [ ] Verify USB tunnel on the actual hub/cables/headset
- [ ] Verify adapter downstream power is sufficient to charge Quest during use

## v0.4 — Stereo video and immersive presentation
- [x] H.264 surface-input encoder and decoder adapters
- [x] Packed side-by-side stereo metadata and AVRM packet envelope
- [x] Phone GLES test chart with distinct left/right images
- [x] Wi-Fi media TCP server/client on port 47778
- [x] ADB USB media tunnel
- [x] Quest decoder output to SurfaceTexture
- [x] OpenXR GLES session, frame loop and per-eye color swapchains
- [x] Render decoded left/right halves into matching OpenXR eye swapchains
- [x] PC H.264 ingress on phone TCP 47780
- [x] Windows-side AVRM transport client and runtime-capture adapter interface
- [x] Quest tracking return channel to PC bridge over AVTR
- [ ] Implement SDK-specific OpenXR/OpenVR/Oculus PC capture adapters
- [ ] Compile and test the complete Wi-Fi and USB paths
- [ ] Add frame pacing, keyframe recovery, clock sync and latency metrics

## v0.5 — Tracking and input
- [x] Enable XR_EXT_hand_tracking when advertised
- [x] Create left/right hand trackers and locate all hand joints
- [x] Sample head pose from the OpenXR view space
- [x] Create Oculus Touch interaction profile bindings
- [x] Sample grip pose, trigger, squeeze, thumbstick and button states
- [x] Send tracking samples to phone over Wi-Fi or USB
- [ ] Verify head/controller/hand data on Quest 2
- [ ] Validate coordinate transforms and clock offset on device

## Later — PC runtime compatibility
- [ ] SteamVR virtual HMD and left/right controller driver\n- [ ] IVRVirtualDisplay final-composited-frame capture and transport\n- [ ] Quest pose/controller input injection into SteamVR\n- [ ] Windows PC capture/streaming companion
- [ ] OpenXR API-layer capture for runtimes other than SteamVR (SteamVR OpenXR can use the virtual driver path)
- [ ] Complete SteamVR virtual driver and compositor output pipeline (manifest groundwork exists; mirror readback helper is experimental)
- [ ] Native Oculus PC runtime/device integration (mirror readback helper alone is insufficient)
- [ ] Runtime selection and capability negotiation
- [ ] Windows graphics capture, encoder and transport integration

The Quest Android client is an OpenXR runtime client. OpenVR and Oculus PC API support requires separate PC-side adapters/runtime bridge; the common transport is present, but SDK-specific capture is not.
