# Android-hosted VR application runtime

## Goal

Run supported VR applications on the Android phone and present them on Quest 2. The phone is the compute host; Quest is the headset and input endpoint. No desktop PC participates in the runtime.

## Runtime flow

```text
Application on phone
  |-- Android-native application path
  |-- supported Windows application through existing Wine/Winlator environment
  v
OpenXR / OpenVR / Oculus PC API compatibility adapter
  v
Shared AndroidVR XR session service on phone
  |  ^ Quest tracking, actions and haptics
  |  |
  v  |
Phone GPU eye-image capture + Android MediaCodec
  |
  v
Wi-Fi or phone-host USB transport
  |
  v
Quest companion -> Quest OpenXR compositor -> displays
```

The Windows compatibility environment is an optional execution layer on the phone for supported Windows applications. It is not a remote PC and does not imply that all PCVR titles will work.

## Existing foundations

- Quest native OpenXR client source: immersive session, stereo swapchains, decoder texture sampling, head/controller/hand tracking.
- Android host transport source: Wi-Fi and phone-host ADB USB tunnel.
- Android MediaCodec stereo test encoder and synthetic chart.
- AVRM video and AVUT USB framing foundations.

These components are source-level foundations and have not been end-to-end verified.

## Missing implementation

### 1. Application execution integration

- Define a supported launch interface for Android-native applications and the existing phone-side Wine/Winlator environment.
- Define game/application lifecycle, environment selection and per-application configuration.
- Keep Winlator itself as a separate integration dependency; do not duplicate its Wine/Box64 implementation in this repository.

### 2. Shared XR session service

- Own session lifecycle, headset identity, view configuration, refresh rate and predicted display time.
- Maintain timestamped Quest head/controller/hand samples and validity.
- Expose the implemented authenticated loopback JSON-line endpoint on 127.0.0.1:47780 to compatibility adapters running in another process. The current endpoint serves session status and the latest Quest tracking sample.
- Route haptics, recenter and session commands to Quest.
- Still required: coordinate transforms, clock conversion, application-facing pose prediction, disconnect handling, stale-sample policy, view configuration, action-state mapping and haptics.

### 3. API adapters

Design all three adapters against the same service and implement incrementally:
- OpenXR runtime discovery/negotiation, system/view queries, frame timing, spaces, actions, swapchains and frame submission.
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
- Choose the local IPC mechanism based on actual Android process and Wine integration constraints.
- Evaluate whether an existing Android OpenXR runtime/service can be adapted or whether a purpose-built bridge is necessary.
- Select a narrow first application/API feature set before claiming broad compatibility.

Monado is a useful OpenXR reference and has Android support, but its documented built-in phone IMU path is primarily 3DoF; it does not automatically provide Quest-derived 6DoF or this phone-to-Quest presentation system. See [Monado's Android overview](https://monado.freedesktop.org/).

## Development constraints

- Phone-only development is the target workflow.
- Use Colab only for suitable portable or cross-compilation tasks; it cannot verify phone/Quest hardware.
- Do not run builds, tests or GitHub Actions unless explicitly requested.
- Develop USB and Wi-Fi in parallel. Phone is USB host; Quest is downstream USB device.
