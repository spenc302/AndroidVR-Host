# AndroidVR compatibility runtime

This directory contains the XR compatibility boundary between Windows games running under Wine/Winlator and the phone's native Android XR runtime.

## Runtime layers

- `openxr/` — native Android OpenXR runtime integration based on pinned Monado v25.1.0.
- `windows/` — planned Windows-ABI OpenXR/OpenVR loader and runtime bridge for Windows processes inside the compatibility environment.
- `common/` — shared AndroidVR session semantics for Quest tracking, controller/hand input, timing, recentering, frame submission and haptic return.

## Host boundary

Monado remains the native Android runtime/compositor foundation. It is not directly loadable by a Windows game process. The Windows-facing bridge must translate the expected Windows ABI into a versioned IPC contract consumed by the Android host/runtime.

The product does not include a separate desktop PC host or a full Windows desktop shell. The Android dashboard manages games and sessions.
