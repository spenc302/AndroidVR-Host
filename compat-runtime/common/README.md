# Common phone-side XR session service

This module owns the shared AndroidVR session, Quest-derived tracking/input state, timing, coordinate transforms, eye-image submission contract, capability negotiation and haptic return.

The logical contract is defined in [COMMON_SESSION.md](../COMMON_SESSION.md) and is consumed by the native Android OpenXR runtime integration.