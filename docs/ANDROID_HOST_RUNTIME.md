# Android-hosted VR application runtime

## Goal

Run supported VR applications on the Android phone and present them on Quest 2. The phone is the compute host; Quest is the headset and input endpoint. No desktop PC participates in the runtime.

## Runtime flow

```text
Android-native or supported phone-side application
  v
Real application API adapter (OpenXR first; others later)
  v
AndroidVR session service on phone <---- Quest tracking/actions/haptics
  v
Per-eye application frame source -> Android MediaCodec
  v
Wi-Fi or phone-host USB transport
  v
Quest companion -> Quest OpenXR compositor -> displays
```

The Windows compatibility environment is optional and only applies to selected Windows applications. It is not a remote PC and does not imply universal PCVR compatibility.

## Implemented source foundations

- Native Android app discovery, search and launch.
- Khronos immersive-HMD category detection for apps that advertise it.
- Quest native OpenXR client with stereo swapchains, video decode-to-texture, head/controller/hand tracking and haptic output.
- Phone-host Wi-Fi and ADB-over-USB transport foundations, with USB-preferred video and a live Wi-Fi standby receiver that takes over when USB video goes stale.
- Android MediaCodec stereo diagnostic stream and user-consented mono MediaProjection mirror.
- Started/bound connected-device foreground Binder service with lifecycle state, validated Quest-monotonic samples, clock offset estimation and haptic dispatch.
- Freshness-checked tracking-frame access (1-1000 ms), monotonic sample timestamp rejection and view-configuration access.
- Normalized left/right controller action state: grip pose, trigger, squeeze, thumbstick, primary/secondary/menu and stick-click.
- Yaw-only recenter plus translation of head, controller and hand-joint poses into a recentered local coordinate space.

These are source-level foundations only. No builds, tests or hardware verification have been performed. The Binder coordinator is not a Khronos OpenXR runtime and is not discoverable by third-party OpenXR applications.

## Remaining runtime work

### OpenXR runtime and broker
- Integrate a real Android OpenXR runtime library and its supported service architecture.
- Register it through the Khronos Android runtime broker only after the actual shared library and service are present.
- Implement OpenXR system/view queries, frame timing, spaces, action sets, swapchains, frame submission and lifecycle.
- Connect the runtime's HMD driver to the Quest-fed tracking stream and its compositor to the phone encoder.

### Graphics and media
- Capture actual left/right eye swapchain images from an application.
- Prefer GPU resource sharing with explicit synchronization; retain a bounded copy/readback fallback.
- Feed MediaCodec and existing USB/Wi-Fi transport with per-eye layout and frame timing.

### Other compatibility APIs
- OpenVR device/pose/input/compositor/haptic support is a later adapter.
- Oculus PC API support is a later compatibility adapter for supported Windows apps running in a suitable phone-side compatibility environment.
- Windows PCVR executables are not native Android applications; no blanket compatibility claim is made.

### Session hardening
- Extend recenter to explicit app reference-space offsets and persist/reconcile them across reconnects.
- Add clock drift estimation and predicted display-time/pose prediction.
- Add robust controller/hand validity, stale-sample and transport-loss policies.
- Add audio transport, authentication, encryption, adaptive bitrate and telemetry.

## Development constraints

- Phone-only development is the target workflow.
- USB and Wi-Fi are developed together. Phone is USB host; Quest is downstream USB device.
- Do not run builds, tests or GitHub Actions until explicitly authorized.
- Colab may help with portable cross-compilation, but cannot verify phone/Quest hardware.
