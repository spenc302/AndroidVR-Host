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
- [x] Quest Wi-Fi tracking sender with bounded latest-sample queue and automatic reconnect
- [ ] Verify USB topology, data flow and downstream power
- [ ] Verify Wi-Fi/USB reconnect and simultaneous readiness
- [ ] Add authenticated pairing, encryption, adaptive bitrate and robust frame pacing

## v0.4 — Phone application execution and session service
- [x] Native installed-Android-app discovery, search and launch drawer
- [x] Detect apps advertising the Khronos immersive-HMD category
- [x] Started/bound connected-device foreground Binder/AIDL lifecycle and tracking service
- [x] Freshness-checked tracking-frame access and monotonic timestamp rejection
- [x] Per-eye view-configuration access including eye poses
- [x] Quest predicted display timestamp and display-period metadata, sent at frame cadence
- [x] Normalized controller action-state mapping for both hands
- [x] Yaw-only recenter and origin translation for head, controllers and hand joints
- [x] Haptic dispatch back to Quest
- [ ] Host-side predicted display-time model, clock drift and full reference-space management
- [ ] Real application graphics capture path

## v0.5 — Real application API adapters
- [ ] Integrate a real Android OpenXR runtime library and Android runtime broker discovery
- [x] Add initial Quest-fed 6DoF HMD head-pose injection into Monado's Android HMD driver
- [x] Add Quest per-eye FOV/resolution/frame-period configuration to Monado's Android HMD driver patch
- [ ] Add Quest controller devices/actions to Monado's XRT driver layer\n- [ ] Expose Quest-derived 6DoF poses through the actual OpenXR API
- [ ] Implement OpenXR spaces, actions, timing, swapchains and frame submission
- [x] Add protected Monado compositor Surface override and phone H.264 encoder handoff
- [ ] Verify Vulkan presentation to MediaCodec Surface and correct packed-stereo output
- [ ] Run a selected Android OpenXR application on the phone and present it on Quest
- [ ] Map the first required OpenVR device, pose, input and compositor APIs
- [ ] Map the first required Oculus PC API calls in a suitable Windows compatibility environment
- [ ] Validate supported applications in each API family

## Later — performance and broad compatibility
- [ ] GPU-sharing fast path and safe copy/readback fallback
- [ ] Dynamic resolution and adaptive bitrate
- [ ] Audio transport
- [ ] Robust session recovery and per-application profiles
- [ ] Expand compatibility based on measured results
