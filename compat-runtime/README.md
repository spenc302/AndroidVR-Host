# Native phone-side OpenXR runtime

This directory contains the AndroidVR integration for a native Android OpenXR runtime. Windows-ABI compatibility layers, Wine/Winlator shims, OpenVR PC adapters and Oculus PC API adapters are intentionally out of scope.

## Runtime

- `openxr/` — native Android OpenXR runtime integration based on the pinned Monado v25.1.0 Android runtime.
- `common/` — shared AndroidVR session semantics for Quest tracking, controller/hand input, timing, recentering, frame submission and haptic return.

## Host boundary

The Android host uses an app-private Binder/AIDL session coordinator. Monado is pinned under `third_party/monado`; its Android runtime APK supplies the loader-visible runtime implementation and Khronos runtime metadata. AndroidVR's protected Quest bridge supplies head pose and view configuration and connects the compositor output surface to the phone's MediaCodec encoder.

Only native Android OpenXR applications are in scope. The phone remains the compute host and Quest remains the headset client.