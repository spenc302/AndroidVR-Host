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
- [x] Mono phone-screen presentation to both eyes with aspect-ratio correction
- [x] Head/controller tracking and optional hand-joint sampling
- [ ] Verify stereo separation, frame pacing and tracking on Quest 2
- [ ] Add synchronized clocks and coordinate calibration
- [x] Add haptic return path over USB ADB tunnel and Wi-Fi control socket

## v0.3 — Phone transport and media
- [x] Wi-Fi control/video/tracking source
- [x] Phone-host ADB USB tunnel source (phone host, Quest downstream device)
- [x] Full-duplex video and tracking tunnel framing
- [x] Android MediaCodec synthetic test stream
- [x] User-consented MediaProjection phone-screen mirror source
- [ ] Verify USB topology, data flow and downstream power
- [ ] Verify Wi-Fi/USB reconnect and simultaneous readiness
- [ ] Add authenticated pairing and encrypted transport
- [ ] Add bitrate adaptation, telemetry and robust frame pacing

## v0.4 — Phone application execution and session service
- [x] Add native installed-Android-app discovery, search and launch drawer
- [x] Detect apps advertising the Khronos immersive-HMD category
- [x] Add app-private Binder/AIDL service for lifecycle state, validated Quest tracking and haptic dispatch
- [ ] Define the OpenXR runtime entry point and Android runtime discovery/broker integration
- [ ] Add optional Wine/Winlator integration only for selected Windows applications
- [ ] Implement full common XR session, clock model, view configuration and coordinate spaces
- [ ] Implement application-facing pose and action-state mapping (haptic request dispatch is implemented)
- [ ] Establish a first real-application graphics capture path

## v0.5 — Shared VR API adapters
- [ ] Define common adapter contract for OpenXR, OpenVR and Oculus PC API
- [ ] Implement OpenXR runtime discovery/loading and a minimal supported feature set
- [ ] Expose virtual HMD views and Quest-derived 6DoF poses
- [ ] Implement shared controller/action-state mapping (Quest haptic output path is implemented)
- [ ] Receive real eye swapchain images and route them to Android MediaCodec
- [ ] Run one selected OpenXR application on the phone and present it on Quest
- [ ] Map the first required OpenVR device, pose, input and compositor APIs
- [ ] Map the first required Oculus PC API calls
- [ ] Validate supported applications in each API family

## Later — performance and broad compatibility
- [ ] GPU-sharing fast path and safe copy/readback fallback
- [ ] Dynamic resolution and adaptive bitrate
- [ ] Audio transport
- [ ] Robust session recovery and per-application profiles
- [ ] Expand graphics/API/application compatibility based on measured results
