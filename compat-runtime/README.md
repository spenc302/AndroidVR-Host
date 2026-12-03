# Phone-side XR runtime modules

This folder defines the phone-hosted VR API compatibility architecture. The primary path is native Android execution; a Windows-ABI compatibility environment is optional and separate.

## API targets

- `openxr/` — native Android OpenXR runtime based on the pinned Monado v25.1.0 upstream Android APK. The Quest-fed driver and compositor output bridge are the remaining AndroidVR integration work.
- `openvr/` — OpenVR compatibility shim for selected Windows-ABI applications in an optional Wine/Winlator environment.
- `oculus/` — Oculus PC API compatibility shim for selected Windows-ABI applications in an optional Wine/Winlator environment.
- `common/` — shared XR session semantics: virtual device/view model, tracking/input state, frame submission, haptics, timing and service boundary.

All three API families are in the architecture from the beginning, but they do not have equal platform requirements. Native Android OpenXR is the first implementation target. OpenVR and Oculus PC API are Windows compatibility targets, not Android-native APIs.

## Host boundary

The Android host has an app-private Binder/AIDL control service for app lifecycle state and latest Quest tracking samples. It remains private. Monado is now pinned under `third_party/monado`; its upstream Android target supplies the loader-visible runtime APK, native OpenXR library and Khronos runtime-service metadata. AndroidVR now includes a signature-protected AIDL Quest head-pose bridge client and a patch that adds the matching runtime service and feeds Monado's Android HMD driver. Quest per-eye view configuration, controller/action data and a compositor output sink connected to MediaCodec remain to be implemented.

The old loopback JSON socket and pairing token have been removed. Do not reintroduce an unauthenticated loopback bridge. GPU resource sharing and frame submission remain future work. See [the Monado integration notes](../docs/MONADO_INTEGRATION.md).

## Optional Windows compatibility

Integrate with the existing spenc302/winlator fork only if selected Windows-ABI applications are pursued. This repository should define AndroidVR-specific adapters and the shared XR contract, not duplicate or replace Wine/Box64.
