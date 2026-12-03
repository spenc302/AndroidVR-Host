# Windows-facing XR compatibility layer

This directory is reserved for the Windows ABI components required by Windows games running locally under Wine/Winlator.

## Required guest components

- Windows OpenXR loader/runtime implementation and manifest.
- OpenVR compatibility path for titles that require it.
- IPC client for the Android host's authenticated loopback bridge at `127.0.0.1:47900`.
- Translation for HMD pose, views, controller actions, hand tracking, haptics, predicted timing, swapchains and session lifecycle.
- Graphics handoff from the translated Windows game renderer to the native Android compositor/encoder.

The Android-side IPC server exists in `app/.../WindowsVrBridgeServer.kt`. Its random authentication token must be passed to the guest process through a protected launch environment, never placed in a world-readable file or log.

## Winlator backend

The intended engine source is the maintained [spenc302/winlator](https://github.com/spenc302/winlator) fork. AndroidVR should use its Wine/Box64 runtime and container machinery through a headless API. Do not launch the Winlator desktop UI as AndroidVR's normal game experience.

No Windows ABI guest DLL/runtime is implemented in this directory yet.
