# Android-hosted VR application runtime

## Goal

Run supported VR applications on the Android phone and present them on Quest 2. The phone is the compute host; Quest is the headset and input endpoint. No desktop PC participates in the runtime.

## Runtime flow

```text
Application on phone
  |-- Android-native application path
  |-- optional selected Windows application through Wine/Winlator
  v
OpenXR / OpenVR / Oculus PC API compatibility adapter
  v
Shared AndroidVR XR session service on phone
  |  ^ Quest tracking, actions and haptics
  |  |
  v  |
Phone per-eye frame source -> Android MediaCodec
  |
  v
Wi-Fi or phone-host USB transport
  |
  v
Quest companion -> Quest OpenXR compositor -> displays
```

The Windows compatibility environment is an optional execution layer on the phone for supported Windows applications. It is not a remote PC and does not imply that all PCVR titles will work.

## Existing foundations

- Quest native OpenXR client: immersive session, stereo swapchains, decode-to-texture, head/controller/hand tracking and haptic output.
- Native Android app library: installed-app search/launch and Khronos immersive-HMD category detection.
- Optional mono phone screen mirror: user-consented MediaProjection foreground capture.
- Android host transport: Wi-Fi and phone-host ADB USB tunnel.
- Android MediaCodec stereo diagnostic source.
- Bidirectional haptic command path from Binder service to Quest.
- Versioned AVRM video and AVUT USB framing foundations.
- Binder session service now exposes freshness-checked tracking frames, view-configuration samples and normalized left/right controller action-state JSON to same-package adapters.

These are source-level foundations and have not been built or end-to-end verified. The Binder service is not a Khronos OpenXR runtime and is not discoverable by third-party OpenXR applications.

## Missing implementation

### 1. Application execution integration

- Discover, search and launch installed Android apps from the native app library.
- Detect apps that explicitly advertise the Khronos immersive-HMD category. This is discovery only, not a compatibility shim.
- Native Android apps are the primary path and do not require Winlator. Wine/Winlator remains a separate optional execution layer for selected Windows applications.

### 2. Shared XR session service

Implemented:
- App-private Binder/AIDL service for lifecycle state and validated Quest-monotonic tracking.
- Tracking freshness gate (caller-selected 1-1000 ms window) and monotonic timestamp rejection.
- View-configuration access with per-eye FOV, recommended resolution and clock metadata.
- Normalized left/right controller action-state access for grip pose, trigger, squeeze, thumbstick, primary/secondary/menu and stick-click.
- Four-timestamp clock offset estimate and haptic dispatch to Quest.

Still required:
- Recenter and coordinate transforms, predicted display-time model, clock drift estimation and pose prediction.
- Explicit validity/active-state handling for all tracked components and robust stale/disconnect policy.
- Application-facing runtime API and graphics frame submission.

### 3. API adapters

- **OpenXR:** actual runtime library, Khronos Android runtime-broker discovery, system/view queries, frame timing, spaces, actions, swapchains and frame submission.
- **OpenVR:** device/pose/input/compositor/haptic subset.
- **Oculus PC API:** compatibility subset for applications running in a suitable phone-side Windows compatibility environment.

The private AIDL service is only an internal session contract. It must not be advertised to the Khronos loader as an OpenXR runtime until a real runtime shared library and compositor are integrated. Do not ship a fake `org.khronos.openxr.OpenXRRuntimeService` marker.

### 4. Real application frame path

- Receive left/right eye images from the adapter or application graphics path.
- Prefer GPU resource sharing; provide explicit synchronization and a bounded copy fallback.
- Handle resolution/format changes and frame ownership.
- Feed Android MediaCodec and the existing Quest transports.

### 5. Compatibility boundaries

- Android-native apps can run directly on the phone, but only apps designed for immersive rendering can produce a true VR scene.
- A mono MediaProjection mirror is 2D content shown to both eyes, not stereo VR.
- Windows PCVR binaries are not native Android apps. They require a suitable Windows-ABI compatibility layer and graphics translation, and broad compatibility cannot be promised.
- OpenVR and Oculus PC compatibility remain separate later adapters; they are not implemented by the current Quest-side OpenXR client.

## Development constraints

- Phone-only development is the target workflow.
- USB and Wi-Fi are developed together. Phone is USB host; Quest is downstream USB device.
- Do not run builds, tests or GitHub Actions until explicitly authorized.
- Colab may help with portable cross-compilation, but cannot verify phone/Quest hardware.
