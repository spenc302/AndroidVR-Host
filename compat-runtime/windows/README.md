# Windows-facing XR compatibility layer

This directory is reserved for the Windows ABI components required by Windows games running locally under Wine/Winlator.

Planned components:
- Windows OpenXR loader/runtime bridge.
- OpenVR compatibility path for games that require it.
- Versioned IPC client to the native AndroidVR XR session.
- Windows-side pose, action, haptic, timing and swapchain translation.

This is not a desktop-PC host and does not contain a Windows desktop shell. The components execute in the phone-side compatibility environment. No implementation is present yet; see `docs/WINDOWS_GAMING_RUNTIME.md`.
