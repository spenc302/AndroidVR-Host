# Roadmap

Checkboxes distinguish source implementation from physical verification. Checked source items are not claims that the feature has been built or tested.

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
- [x] Quest-side controller action sampling and haptic output
- [ ] Verify stereo separation, frame pacing and tracking on Quest 2

## v0.3 — Phone transport and media
- [x] Wi-Fi control/video/tracking source
- [x] Phone-host ADB USB tunnel source (phone host, Quest downstream device)
- [x] Full-duplex USB video and tracking framing
- [x] USB-preferred video with live Wi-Fi standby and stale-USB failover logic
- [x] Android MediaCodec synthetic stereo diagnostic stream
- [x] User-consented mono phone-screen mirror source
- [x] Clock offset estimation over Wi-Fi and USB
- [ ] Verify USB topology, data flow and downstream power
- [ ] Verify Wi-Fi/USB reconnect and simultaneous readiness
- [ ] Add authenticated pairing, encryption, adaptive bitrate and robust frame pacing

## v0.4 — Native gaming dashboard and libraries
- [x] Native Android host dashboard and session controls
- [ ] Game-library abstraction and local game metadata database
- [ ] Steam account/library integration and launch adapter
- [ ] Additional library connectors through a common adapter interface
- [ ] Per-game launch profiles, storage mapping and controller configuration
- [ ] Remove remaining diagnostic-only UI from the normal gaming flow

## v0.5 — Windows execution environment
- [ ] Integrate Wine/Winlator as a managed phone-side runtime (not a desktop shell)
- [ ] Integrate ARM64 translation for supported Windows game binaries
- [ ] Runtime install/update lifecycle and container/profile management
- [ ] Game launch, process monitoring, suspend/resume and cleanup
- [ ] Controller and input mapping from Quest to Windows games
- [ ] Define supported game compatibility tiers and per-title profiles

## v0.6 — Windows VR compatibility
- [ ] Windows-ABI OpenXR loader/runtime bridge inside the compatibility environment
- [ ] OpenVR compatibility path for titles that require it
- [ ] IPC protocol from Windows VR ABI bridge to native Android XR session
- [ ] Forward Quest HMD pose, views, controllers, hand tracking and haptics
- [ ] Connect Windows game graphics output to native compositor/encoder
- [ ] Handle frame timing, swapchain ownership, synchronization and recovery

## v0.7 — Native XR runtime integration
- [x] Add initial Quest-fed 6DoF HMD head-pose injection into Monado's Android HMD driver
- [x] Add Quest per-eye FOV/resolution/frame-period configuration to Monado's Android HMD driver patch
- [x] Forward Quest controller pose and action samples into Monado's Android driver state
- [ ] Expose Quest controller devices/actions through Monado's XRT driver layer
- [ ] Bridge hand joints into Monado's hand-tracking device interface
- [ ] Connect Monado haptic output to the Quest vibration route
- [ ] Expose Quest-derived 6DoF poses through the actual OpenXR API
- [ ] Implement OpenXR spaces, actions, timing, swapchains and frame submission
- [x] Add protected Monado compositor Surface override and phone H.264 encoder handoff
- [ ] Verify Vulkan presentation to MediaCodec Surface and correct packed-stereo output

## Later — compatibility, performance and security
- [ ] Validate Windows games individually; do not imply universal Windows or PCVR compatibility
- [ ] GPU-sharing fast path and safe copy/readback fallback
- [ ] Dynamic resolution, adaptive bitrate and audio transport
- [ ] Authenticated pairing, encrypted transport and secure library credential storage
- [ ] Robust session recovery, telemetry and per-game compatibility profiles
