# Android-hosted VR application runtime

## Goal

Run supported VR applications on the Android phone and present them on Quest 2. The phone is the compute host; Quest is the headset and input endpoint. No desktop PC participates in the runtime.

## Runtime flow

```text
Application on phone
  |-- Android-native application path
  |-- optional selected Windows application through Wine/Winlator
  v
OpenXR / OpenVR / Oculus PC API compatibility adapter
  v
Shared AndroidVR XR session service on phone
  |  ^ Quest tracking, actions and haptics
  |  |
  v  |
Phone MediaProjection mono screen mirror today; future per-eye app capture + Android MediaCodec
  |
  v
Wi-Fi or phone-host USB transport
  |
  v
Quest companion -> Quest OpenXR compositor -> displays
```

The Windows compatibility environment is an optional execution layer on the phone for supported Windows applications. It is not a remote PC and does not imply that all PCVR titles will work.

## Existing foundations

- Quest native OpenXR client source: immersive session, stereo swapchains, decoder texture sampling, head/controller/hand tracking and haptic output.
- Native Android app library: installed-app search/launch and Khronos immersive-HMD category detection.
- Optional mono phone screen mirror: user-consented MediaProjection foreground capture.
- Android host transport source: Wi-Fi and phone-host ADB USB tunnel.
- Android MediaCodec stereo test encoder and synthetic chart.
- User-consented MediaProjection mono screen capture with aspect-ratio-aware Quest rendering.
- Bidirectional haptic command path from Binder service to Quest Touch controller output.
- AVRM video and AVUT USB framing foundations.

These components are source-level foundations and have not been end-to-end verified.

## Missing implementation

### 1. Application execution integration

- Implemented foundation: discover, search and launch installed Android apps from the host's native app library.
- Implemented: discover apps that explicitly advertise the Khronos immersive-HMD category. Still required: app-specific launch modes and lifecycle/configuration handoff.
- Native Android apps are the primary path and do not require Winlator. Treat Wine/Winlator as an optional separate integration for selected Windows applications; do not duplicate its Wine/Box64 implementation here.

### 2. Shared XR session service

- Own session lifecycle, headset identity, view configuration, refresh rate and predicted display time.
- Maintain timestamped Quest head/controller/hand samples and validity.
- Implemented first slice: app-private Binder/AIDL service for application lifecycle state and validated Quest-monotonic tracking with explicit LOCAL coordinate metadata, per-eye FOV and recommended swapchain-resolution samples. It also dispatches validated haptic requests through a Binder callback to the active Quest transport. It does not expose a loopback TCP port or pairing token.
- Still required: full adapter-facing session methods, durable background-session policy, recenter and session commands to Quest.
- Implemented foundation: four-timestamp NTP-style Quest/phone clock offset estimation over Wi-Fi and USB; tracking samples can be annotated with phone-clock time.
- Still required: coordinate transforms, clock drift estimation, application-facing pose prediction, disconnect handling, stale-sample policy, view configuration and action-state mapping.

### 3. API adapters

Design all three adapters against the same service and implement incrementally:
- OpenXR runtime library and Android runtime broker registration/discovery, system/view queries, frame timing, spaces, actions, swapchains and frame submission. Android discovery uses the Khronos runtime broker ContentProvider and the runtime service metadata; a private AIDL service alone is not enough.
- OpenVR device/pose/input/compositor/haptic subset.
- Oculus PC API compatibility subset.

These adapters execute on the phone in the relevant application environment. They must not depend on SteamVR, Oculus PC runtime, a remote Windows PC or PC-side capture software.

### 4. Real application frame path

- Receive left/right eye images from the adapter or application graphics path.
- Prefer GPU resource sharing; provide explicit synchronization and a bounded copy fallback.
- Handle resolution/format changes and frame ownership.
- Feed Android MediaCodec and the existing Quest transports.

## Technical decision gates

- Confirm how the target Winlator/Wine build loads Windows-ABI runtime libraries and exposes Vulkan/graphics resources.
- Extend Binder/AIDL for same-app native adapters. If a separately packaged compatibility environment is later required, design a narrowly permissioned bridge for that boundary rather than exposing an unauthenticated local socket.
- Use the Khronos `org.khronos.openxr.intent.category.IMMERSIVE_HMD` category to identify installed apps that explicitly advertise immersive OpenXR launch support; this is discovery only, not an app compatibility shim.
- Evaluate whether an existing Android OpenXR runtime/service can be adapted or whether a purpose-built bridge is necessary.
- Select a narrow first application/API feature set before claiming broad compatibility.

Monado is a useful OpenXR reference and has Android support, but its documented built-in phone IMU path is primarily 3DoF; it does not automatically provide Quest-derived 6DoF or this phone-to-Quest presentation system. See [Monado's Android overview](https://monado.freedesktop.org/) and the [Khronos Android runtime discovery specification](https://github.com/KhronosGroup/OpenXR-SDK-Source/blob/main/specification/loader/runtime.adoc).

## Development constraints

- Phone-only development is the target workflow.
- Use Colab only for suitable portable or cross-compilation tasks; it cannot verify phone/Quest hardware.
- Do not run builds, tests or GitHub Actions unless explicitly requested.
- Develop USB and Wi-Fi in parallel. Phone is USB host; Quest is downstream USB device.
