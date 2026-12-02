# AndroidVR Host

**AndroidVR Host runs supported VR applications on an Android phone and uses Meta Quest 2 as the headset. A desktop PC is not part of the runtime.**

The RedMagic 8S Pro+ is the compute host. Quest is the stereo display, tracking and input endpoint. USB and Wi-Fi are first-class transports developed together.

## Product architecture

- **Phone execution:** Launch installed Android apps directly through the native app library. Android-native apps do not require Winlator. Windows PCVR compatibility is optional and separate, with substantial per-game/API/driver/GPU constraints.
- **Shared XR service:** An app-private Android Binder/AIDL service is the control-plane foundation for one phone-side session. View configuration, predicted timing, action-state mapping and eye-frame submission remain to be implemented; the haptic return path is in place.
- **API adapters:** OpenXR is the first planned end-to-end adapter; OpenVR and Oculus PC API compatibility remain later targets. A shared service alone does not make ordinary Android apps VR-capable.
- **Phone media:** Capture the application's left/right eye images and encode them with Android-native MediaCodec.
- **Quest client:** A native Quest app decodes and presents stereo frames using Quest OpenXR, while sending head, controller and supported hand tracking back to the phone.
- **Bidirectional transport:** USB and Wi-Fi carry video toward Quest and tracking/input/haptics in the reverse direction.

## Source snapshot

- Quest client: native OpenXR session, stereo swapchains, H.264 decode-to-texture, controller and hand-joint sampling.
- Android host: Wi-Fi sockets and phone-hosted USB ADB tunnel foundations.
- Media: Android MediaCodec encoder and synthetic packed-stereo diagnostic source.
- Android app library: native installed-app discovery, OpenXR immersive-category detection, search and launch are implemented. Apps launch normally; immersive rendering still requires an XR-capable app and a compatible runtime path.
- Screen mirroring: user-consented MediaProjection capture streams mono 2D phone content to both Quest eyes; this does not synthesize stereo.
- Runtime service: app-private Binder/AIDL control service implements lifecycle state, validated Quest tracking storage and haptic command dispatch. It is not yet an OpenXR runtime or compositor.
- Windows compatibility: optional future integration only; Winlator is not required for the native Android app path.

Source code has not been built or hardware-verified. The synthetic chart proves neither game compatibility nor end-to-end VR operation.

## USB roles

- RedMagic USB-C connects to the adapter's built-in USB-C host cable. **The phone is USB host.**
- Charger connects to adapter USB-C PD-IN.
- Adapter USB-A 3.0 connects through a USB-A-to-USB-C data cable to Quest 2. **Quest is the downstream USB device.**

Do not reverse these roles. Downstream Quest charging and the complete physical data path still require device verification.

## Development bring-up

1. Build and install both Android apps using [docs/BUILD_ON_ANDROID.md](docs/BUILD_ON_ANDROID.md).
2. Start the Quest client and connect over Wi-Fi or the phone-host USB tunnel.
3. Start user-consented phone screen mirroring for 2D Android apps, or start the synthetic stereo test stream for diagnostics.
4. Verify Quest presentation and reverse tracking transport when device testing is authorized.

The diagnostic chart is only a transport/display test source, not a game. Screen mirroring shows ordinary Android apps as mono 2D content; it does not make them stereoscopic VR applications.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/ANDROID_HOST_RUNTIME.md](docs/ANDROID_HOST_RUNTIME.md) and [docs/ROADMAP.md](docs/ROADMAP.md). No Windows PC build, PC capture host or GitHub Actions run is required for the product runtime.
