# Windows gaming runtime and library integration

## Product boundary

AndroidVR Host is a native Android gaming dashboard plus a phone-side Windows game execution and PCVR stack. It is not a Windows desktop environment. The user interacts with an Android console-style interface; Wine/Winlator and translation components run underneath it.

## Windows execution backend

The intended base is the user's maintained Winlator fork: [spenc302/winlator](https://github.com/spenc302/winlator). It already contains the Android Wine/Box64 runtime and component/rootfs management. AndroidVR should reuse that engine rather than reimplement Wine, Box64, rootfs extraction, graphics drivers and container setup.

**Integration requirement:** Winlator is currently a separate Android application with its own UI and lifecycle. Merely launching that app would expose the desktop/container interface and would not satisfy AndroidVR's product design. The required integration work is to extract or expose its runtime/container/shortcut execution path through a small headless Android service/API, then call that API from AndroidVR's native gaming dashboard. Do not embed a second desktop shell in AndroidVR.

The runtime adapter must report:
- installed Wine/rootfs version and architecture;
- selected Box64 version and preset;
- selected graphics translation stack;
- container readiness and storage mapping;
- game process start/exit state and exit code;
- per-game environment variables and command-line arguments.

The RedMagic 8S Pro+ is ARM64. Box64 is the x86-64 translation candidate; it does not guarantee that every game, launcher, anti-cheat or DRM system will run. 32-bit x86 support and dependencies must be evaluated separately.

## Game libraries

The Android dashboard will provide a common game-library model with adapters for Steam and other supported sources.

- Library connection and authentication are separate from game execution.
- The phone downloads/installs or locates game files locally where permitted.
- Launch requests are handed to the Windows execution manager with a per-title profile.
- The design must not depend on a remote Windows PC or Steam Link streaming.
- Steam library metadata discovery, Steam client execution, DRM and SteamVR are distinct compatibility tasks.
- Do not scrape credentials or store passwords in plain-text metadata. Use Android secure storage and official authorization flows where available.

## Windows VR ABI boundary

Windows games may expect Windows OpenXR or OpenVR interfaces. The native Android Monado runtime cannot simply be loaded into a Windows process. The planned design therefore needs:

1. A Windows-facing OpenXR loader/runtime implementation inside the Wine/Winlator environment.
2. An OpenVR compatibility path for games that require it.
3. A versioned IPC client in the Windows guest that connects to the Android host's loopback-only bridge.
4. Mapping for HMD pose, per-eye views, controller actions, hand tracking, haptics, frame timing and session lifecycle.
5. A graphics interop path from the Windows game's translated rendering output into the native phone compositor and encoder.

### Android-side IPC status

The Android app now contains `WindowsVrBridgeServer`, a loopback-only TCP endpoint on `127.0.0.1:47900`. It authenticates a guest hello with a random per-process token and supports tracking, action-state and haptic messages. It never binds to Wi-Fi or a LAN interface.

This is only the Android IPC host. The token still needs to be injected securely into the Winlator guest launch environment, and the Windows OpenXR/OpenVR loader/client DLLs still need to be written and packaged. The bridge is not yet a usable Windows OpenXR runtime.

## Repository organization

- `app/`: Android dashboard, runtime/container management and host services.
- `compat-runtime/openxr/`: native Android Monado integration.
- `compat-runtime/windows/`: Windows-facing OpenXR/OpenVR bridge (planned).
- `compat-runtime/common/`: shared session and transport contract.
- `quest-client/`: Quest headset client.

## Current implementation status

The repository has transport, Quest client, MediaCodec and native Monado integration foundations. It now has the Android-side authenticated loopback IPC host for Windows XR guest processes. It does **not** yet contain the headless Winlator engine API, ARM64 runtime adapter, Steam/other library adapters, Windows ABI runtime DLLs or Windows-game graphics handoff.

Do not treat the native Android OpenXR runtime, Android app launcher, or diagnostic stereo stream as evidence that Windows PCVR games already run.
