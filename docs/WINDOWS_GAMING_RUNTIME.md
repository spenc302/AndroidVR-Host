# Windows gaming runtime and library integration

## Product boundary

AndroidVR Host is a native Android gaming dashboard plus a phone-side Windows game execution and PCVR stack. It is not a Windows desktop environment. The user interacts with an Android console-style interface; Wine/Winlator and translation components run underneath it.

## Execution environment

The phone is ARM64 Android hardware. The planned execution stack is:

- Wine/Winlator for Windows API compatibility and game process/container management.
- ARM64 translation components (Box64 is a candidate for x86-64 workloads) where the game binary requires them.
- Per-game runtime profiles for graphics, audio, input, storage, environment variables and compatibility overrides.

No Windows game compatibility is implied until a title is individually tested. Some titles may fail because of CPU translation, graphics APIs, DRM, anti-cheat, launchers or memory/performance limits.

## Library integration

The Android dashboard will provide a common game-library model with adapters for Steam and other supported sources.

- Library connection and authentication are separate from game execution.
- The phone downloads/installs or locates game files locally where permitted.
- Launch requests are handed to the Windows execution manager with a per-title profile.
- The design must not depend on a remote Windows PC or Steam Link streaming.
- Steam client/library support and SteamVR support are separate compatibility targets. A game appearing in a library does not mean its launcher, DRM or runtime will work under Wine.

Credentials must be stored using Android secure storage and must never be written to logs or plain-text game metadata.

## Windows VR ABI boundary

Windows games may expect Windows OpenXR or OpenVR interfaces. The native Android Monado runtime cannot simply be loaded into a Windows process. The planned design therefore needs:

1. A Windows-facing OpenXR loader/runtime implementation inside the Wine/Winlator environment.
2. An OpenVR compatibility path for games that require it.
3. A versioned IPC bridge from those Windows ABI components to AndroidVR's native Android XR session.
4. Mapping for HMD pose, per-eye views, controller actions, hand tracking, haptics, frame timing and session lifecycle.
5. A graphics interop path from the Windows game's translated rendering output into the native phone compositor and encoder.

OpenVR and Oculus-related compatibility components are in scope only where required to support Windows VR games. They must be implemented as guest-process ABI components, not as a separate PC host.

## Repository organization

- `app/`: Android dashboard, runtime/container management and host services.
- `compat-runtime/openxr/`: native Android Monado integration.
- `compat-runtime/windows/`: Windows-facing OpenXR/OpenVR bridge (planned).
- `compat-runtime/common/`: shared session and transport contract.
- `quest-client/`: Quest headset client.

## Current implementation status

The repository currently has transport, Quest client, MediaCodec and native Monado integration foundations. It does **not** yet contain the Wine/Winlator runtime manager, ARM64 translation integration, Steam/other library adapters, Windows ABI runtime bridge or Windows-game graphics handoff. Those are the next major implementation stages.

Do not treat the native Android OpenXR runtime, Android app launcher, or diagnostic stereo stream as evidence that Windows PCVR games already run.
