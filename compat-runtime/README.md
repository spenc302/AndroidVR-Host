# Phone-side compatibility runtime modules

This folder is the planned home for the **phone-hosted** VR API compatibility layer. These modules execute in or alongside the phone's Wine/Winlator environment. They are not Windows-PC capture adapters.

## Shared design from day one

All three API families are in scope from the beginning:

- `openxr/` — OpenXR runtime bridge loaded by an OpenXR application inside Wine.
- `openvr/` — OpenVR compatibility shim.
- `oculus/` — Oculus PC API compatibility shim.
- `common/` — shared XR session contract, virtual device/view model, tracking/input state, frame submission, haptics, timing and local IPC.

The three APIs must map to one common AndroidVR session service. Avoid implementing three independent headsets, compositors or transports.

## Implementation order

Scaffold and design all adapters together. OpenXR is the first complete vertical slice for validating runtime loading, Quest-derived 6DoF tracking, controller input and eye-image submission. OpenVR and Oculus API surfaces are developed against the same common contracts and validated with their own target applications.

## Host boundary

The Android app owns transport, Quest session coordination, native media encoding and phone-side XR session state. The first control-plane slice is an app-private Binder/AIDL service for application lifecycle state and latest Quest tracking samples. The old loopback JSON socket and pairing token have been removed. A separately packaged compatibility environment does not yet have a cross-package bridge; graphics-resource sharing and frame submission remain future work.

## Compatibility environment

Integrate with the existing spenc302/winlator fork and its Wine/Box64 environment as a separate layer. This repository should define the integration boundary and AndroidVR-specific components, not duplicate or replace the compatibility environment.
