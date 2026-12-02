# Phone-side XR runtime modules

This folder defines the phone-hosted VR API compatibility architecture. The primary path is native Android execution; a Windows-ABI compatibility environment is optional and separate.

## API targets

- `openxr/` — native Android OpenXR runtime loaded by the Khronos Android loader. This is the first end-to-end target and does not require Winlator.
- `openvr/` — OpenVR compatibility shim for selected Windows-ABI applications in an optional Wine/Winlator environment.
- `oculus/` — Oculus PC API compatibility shim for selected Windows-ABI applications in an optional Wine/Winlator environment.
- `common/` — shared XR session semantics: virtual device/view model, tracking/input state, frame submission, haptics, timing and service boundary.

All three API families are in the architecture from the beginning, but they do not have equal platform requirements. Native Android OpenXR is the first implementation target. OpenVR and Oculus PC API are Windows compatibility targets, not Android-native APIs.

## Host boundary

The Android host currently has an app-private Binder/AIDL control service for app lifecycle state and latest Quest tracking samples. It is non-exported and is not yet the cross-application service required by a real Android OpenXR runtime. The eventual runtime needs a proper loader-visible native library, Android runtime discovery/broker registration, and a narrowly protected service/resource-sharing design for client applications.

The old loopback JSON socket and pairing token have been removed. GPU resource sharing and frame submission remain future work.

## Optional Windows compatibility

Integrate with the existing spenc302/winlator fork only if selected Windows-ABI applications are pursued. This repository should define AndroidVR-specific adapters and the shared XR contract, not duplicate or replace Wine/Box64.
