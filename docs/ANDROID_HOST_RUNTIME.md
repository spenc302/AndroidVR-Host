# Android phone host runtime

## Goal

Run supported Windows games locally on the Android phone and present them on Quest 2. The Android app is the gaming dashboard, not a Windows desktop shell. The phone is the compute host; Quest is the headset and input endpoint.

## Intended runtime flow

```text
Android gaming dashboard
  |-- Steam / other library connectors
  |-- per-game profiles and launch controls
  v
Wine / Winlator + ARM64 translation
  v
Windows game process
  |-- Windows OpenXR / OpenVR compatibility bridge
  v
Native Android XR session + Monado compositor
  |<---- Quest tracking / actions / haptics
  v
MediaCodec stereo encoder
  v
USB or Wi-Fi
  v
Quest companion -> Quest OpenXR compositor -> displays
```

The Windows execution environment, game-library connectors and Windows-facing VR bridge are required product layers. They are not implemented merely by having the native Android Monado runtime.

## Existing source foundations

- Native Android dashboard and phone-host session services.
- Quest native OpenXR client with stereo swapchains, video decode-to-texture, head/controller/hand sampling and haptic output.
- Phone-host Wi-Fi and ADB-over-USB transport foundations, with USB-preferred video and Wi-Fi standby/failover.
- Android MediaCodec stereo diagnostic stream and user-consented mono screen mirror.
- Monado Android runtime integration patches for Quest head pose, view configuration, controller-state transport and compositor output.

## Required Windows gaming work

- Add a contained Wine/Winlator runtime integration suitable for ARM64 Android.
- Select and integrate the appropriate ARM64 x86/x86-64 translation path; Box64 is a candidate, not a guarantee for every title.
- Add a native Android game-library dashboard and adapters for Steam and other supported libraries.
- Implement per-game launch profiles, environment setup, storage mapping and controller mapping.
- Build a Windows-ABI OpenXR runtime/loader bridge for Windows games, plus OpenVR compatibility where required.
- Connect the Windows-facing XR bridge to the native Android XR session through a documented IPC protocol.
- Implement the graphics translation and eye-image handoff required for low-latency stereo output.

## Status and constraints

These are source-level foundations and architectural tasks only. Windows game execution, library access and Windows VR compatibility are not yet implemented or verified. No builds, tests or hardware verification have been performed. Phone-only development remains the target; USB and Wi-Fi are developed together, and the phone remains USB host.
