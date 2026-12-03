# AndroidVR Host

**AndroidVR Host is a phone-first project for running supported applications on an Android phone and using Meta Quest 2 as the headset. A desktop PC is not part of the intended runtime.**

The Android phone is the compute host. Quest is the stereo display, tracking and input endpoint. USB and Wi-Fi are first-class transports developed together.

## Product architecture

- **Phone execution:** Discover and launch installed Android apps through the native app library. Android-native apps do not require Winlator. Windows PCVR compatibility is optional and separate, with substantial per-game/API/driver/GPU constraints.
- **Shared XR session:** A foreground Android Binder/AIDL coordinator provides lifecycle, freshness-checked Quest tracking, per-eye view configuration/poses, normalized controller action states, yaw recentering and haptic dispatch. It is not yet an OpenXR runtime or compositor.
- **OpenXR runtime base:** Monado v25.1.0 is pinned as an upstream submodule and provides the Android runtime APK, loader discovery metadata, OpenXR API implementation and compositor framework. AndroidVR now has a signature-protected Quest tracking bridge, Quest view-configuration injection and a Monado compositor output-surface path feeding the phone's H.264 encoder. Controller/action integration and verification remain in progress.
- **API adapters:** OpenXR is the first end-to-end target. OpenVR and Oculus PC API compatibility are later, separate targets.
- **Phone media:** The current sources are a synthetic stereo diagnostic stream and a consent-based mono screen mirror. Capturing real left/right application eye images and encoding them with MediaCodec remains to be implemented.
- **Quest client:** A native Quest app uses Quest OpenXR for stereo presentation, decodes incoming video and sends head, controller and supported hand tracking to the phone.
- **Bidirectional transport:** USB is preferred for video when connected; Wi-Fi remains a live standby path and can take over after USB video becomes stale. Tracking/input/haptics travel in the reverse direction.

## Source snapshot

- Quest client: native OpenXR session, stereo swapchains, H.264 decode-to-texture, per-frame predicted timing, controller and hand-joint sampling.
- Android host: Wi-Fi sockets and phone-hosted USB ADB tunnel foundations.
- Media: Android MediaCodec encoder and synthetic packed-stereo diagnostic source.
- Android app library: native installed-app discovery, OpenXR immersive-category detection, search and launch. App discovery does not guarantee immersive compatibility.
- Screen mirroring: user-consented MediaProjection capture streams mono 2D phone content to both Quest eyes; this does not synthesize stereo.
- Runtime session service: validated tracking, freshness checks, per-eye view metadata, normalized controller action states, yaw recenter/origin translation and haptic dispatch. It remains an internal same-app contract; the separately packaged Monado runtime is the application-facing OpenXR implementation. The first bridge slice forwards the validated, recentered Quest head pose into Monado's Android HMD driver.
- Windows compatibility: optional future integration only; Winlator is not required for the native Android app path.

**The source has not been built or hardware-verified.** The diagnostic chart proves neither game compatibility nor end-to-end VR operation.

## USB roles

- RedMagic USB-C connects to the adapter's built-in USB-C host cable. **The phone is USB host.**
- Charger connects to adapter USB-C PD-IN.
- Adapter USB-A 3.0 connects through a USB-A-to-USB-C data cable to Quest 2. **Quest is the downstream USB device.**

Do not reverse these roles. Downstream Quest charging and the complete physical data path still require device verification.

## Development constraints

- Phone-only development is the target workflow.
- USB and Wi-Fi are developed together; no PC host is required.
- Do not run builds, tests or GitHub Actions until explicitly authorized.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/ANDROID_HOST_RUNTIME.md](docs/ANDROID_HOST_RUNTIME.md), [docs/MONADO_INTEGRATION.md](docs/MONADO_INTEGRATION.md) and [docs/ROADMAP.md](docs/ROADMAP.md).
