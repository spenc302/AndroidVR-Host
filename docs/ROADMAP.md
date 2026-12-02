# Roadmap

Checkboxes distinguish source implementation from physical verification. A checked source item is not a claim that the feature has been built or tested.

## v0.1 — Android/Quest foundation
- [x] Android phone host and Quest companion project structure
- [x] Wi-Fi and phone-host USB transport foundations
- [x] Versioned control/media protocol drafts
- [x] Quest native OpenXR loader/session source
- [ ] Compile and install both APKs
- [ ] Verify Wi-Fi and USB on actual devices

## v0.2 — Quest headset client
- [x] Quest OpenXR session lifecycle and stereo swapchains
- [x] H.264 decode-to-SurfaceTexture path
- [x] Packed side-by-side stereo presentation
- [x] Head/controller tracking and optional hand-joint sampling
- [ ] Verify stereo separation, frame pacing and tracking on Quest 2
- [ ] Add synchronized clocks and coordinate calibration
- [ ] Add haptic return path

## v0.3 — Phone transport and media
- [x] Wi-Fi control/video/tracking source
- [x] Phone-host ADB USB tunnel source (phone host, Quest downstream device)
- [x] Full-duplex video and tracking tunnel framing
- [x] Android MediaCodec H.264 synthetic test stream
- [ ] Verify USB topology, data flow and downstream power
- [ ] Verify Wi-Fi/USB reconnect and simultaneous readiness
- [ ] Add authenticated pairing and encrypted transport
- [ ] Add bitrate adaptation, telemetry and robust frame pacing

## v0.4 — Android game compatibility foundation
- [ ] Document and integrate the chosen Winlator/Wine/Box64 environment
- [ ] Define game launch/session lifecycle and per-game configuration
- [ ] Establish a local IPC protocol between compatibility processes and Android host
- [ ] Define common XR session service, clock model and coordinate spaces
- [ ] Establish a first real-game graphics capture path

## v0.5 — Shared VR API bridge foundation
- [ ] Define common adapter contracts for OpenXR, OpenVR and Oculus PC API together
- [ ] Scaffold all three API compatibility modules against the shared session service
- [ ] Choose Monado adaptation versus a purpose-built Wine-loadable OpenXR runtime bridge
- [ ] Implement OpenXR runtime discovery/loading inside the compatibility environment
- [ ] Expose virtual HMD views and Quest-derived 6DoF poses
- [ ] Implement shared controller/action/haptic mapping
- [ ] Receive real eye swapchain images and route them to Android MediaCodec
- [ ] Run one selected OpenXR PCVR title on the phone and present it on Quest
- [ ] Map the first required OpenVR device, pose, input and compositor APIs onto the same service
- [ ] Map the first required Oculus PC API calls onto the same service
- [ ] Validate selected OpenVR and Oculus-API titles as separate compatibility milestones

## Later — performance and broad compatibility
- [ ] GPU-sharing fast path and safe copy/readback fallback
- [ ] Dynamic resolution and adaptive bitrate
- [ ] Audio transport
- [ ] Robust session recovery and per-game profiles
- [ ] Expand graphics/API/game compatibility based on measured results

## Legacy experiment — not on the product critical path

The `pc-host/` Windows capture/SteamVR driver work is retained for reference only. It is not required, is not a dependency, and is not the intended way to run PCVR games. No new Windows-PC streaming work should be added unless the product goal changes.
