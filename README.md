# AndroidVR Host

**AndroidVR Host runs supported VR applications on an Android phone and uses Meta Quest 2 as the headset. A desktop PC is not part of the runtime.**

The RedMagic 8S Pro+ is the compute host. Quest is the stereo display, tracking and input endpoint. USB and Wi-Fi are first-class transports developed together.

## Product architecture

- **Phone execution:** Run supported applications in the phone's Android environment. Windows PCVR compatibility is a separate, substantial integration target through the existing Winlator/Wine environment; compatibility is game-, API-, driver- and GPU-dependent.
- **Shared XR service:** One phone-side session owns headset state, timing, poses, actions, haptics and eye-frame submission.
- **API adapters:** OpenXR, OpenVR and Oculus PC API adapters map applications in the phone compatibility environment onto that one session service. They do not require a Windows PC, SteamVR installation or Oculus PC runtime.
- **Phone media:** Capture the application's left/right eye images and encode them with Android-native MediaCodec.
- **Quest client:** A native Quest app decodes and presents stereo frames using Quest OpenXR, while sending head, controller and supported hand tracking back to the phone.
- **Bidirectional transport:** USB and Wi-Fi carry video toward Quest and tracking/input/haptics in the reverse direction.

## Source snapshot

- Quest client: native OpenXR session, stereo swapchains, H.264 decode-to-texture, controller and hand-joint sampling.
- Android host: Wi-Fi sockets and phone-hosted USB ADB tunnel foundations.
- Media: Android MediaCodec encoder and synthetic packed-stereo diagnostic source.
- Compatibility runtime: interface plans only; the phone-side game launcher, Wine integration, API bridges, shared XR service and real-game frame capture remain to be implemented.

Source code has not been built or hardware-verified. The synthetic chart proves neither game compatibility nor end-to-end VR operation.

## USB roles

- RedMagic USB-C connects to the adapter's built-in USB-C host cable. **The phone is USB host.**
- Charger connects to adapter USB-C PD-IN.
- Adapter USB-A 3.0 connects through a USB-A-to-USB-C data cable to Quest 2. **Quest is the downstream USB device.**

Do not reverse these roles. Downstream Quest charging and the complete physical data path still require device verification.

## Development bring-up

1. Build and install both Android apps using [docs/BUILD_ON_ANDROID.md](docs/BUILD_ON_ANDROID.md).
2. Start the Quest client and connect over Wi-Fi or the phone-host USB tunnel.
3. Start the synthetic stereo test stream.
4. Verify Quest presentation and reverse tracking transport when device testing is authorized.

The diagnostic chart is only a transport/display test source, not a game.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/ANDROID_HOST_RUNTIME.md](docs/ANDROID_HOST_RUNTIME.md) and [docs/ROADMAP.md](docs/ROADMAP.md). No Windows PC build, PC capture host or GitHub Actions run is required for the product runtime.
