# Common phone-side XR runtime service

This module owns the shared AndroidVR session, Quest-derived tracking/input state, timing, coordinate transforms, eye-image submission contract, capability negotiation and haptic return.

The logical contract is defined in [COMMON_SESSION.md](../COMMON_SESSION.md). The implementation and the IPC mechanism between Android and Wine/Winlator are not yet written.

All three adapters — OpenXR, OpenVR and Oculus PC API — must use this shared service. Do not create a separate compositor, device model or transport implementation for each API.
