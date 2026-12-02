# AndroidVR Host

**AndroidVR Host is a phone-powered PCVR host. It is designed to run supported VR games and applications on the Android phone and use the Meta Quest 2 as the headset — without requiring a desktop PC.**

The RedMagic 8S Pro+ is the host computer. The Quest is the display, tracking and input device. USB and Wi-Fi are both first-class transports and are being developed together.

## Intended architecture

- **Phone game execution:** Run supported Windows PCVR applications on Android through a compatibility environment such as Winlator/Wine, Box64/Box86 and graphics translation. Compatibility is game- and driver-dependent; this is not a claim that every Windows game will run.
- **VR API compatibility:** Provide OpenXR, OpenVR and Oculus PC API compatibility bridges inside the phone's game-compatibility environment. These bridges feed one shared AndroidVR session service rather than requiring a Windows PC runtime.
- **Phone rendering and encoding:** The phone GPU renders the game. The host captures the two eye images and uses Android-native encoding for transport.
- **Quest headset client:** The Quest companion uses the Quest's native OpenXR runtime for presentation, stereo display, tracking, controllers and hand input. It is a headset client, not the phone's PC-game runtime.
- **Bidirectional transport:** Wi-Fi and the phone-host USB ADB tunnel carry stereo video toward Quest and tracking/input back to the phone.

## Current source snapshot

- **Quest client:** Native OpenXR session, GLES stereo swapchains, H.264 decode-to-texture, head/controller tracking and optional hand-joint sampling.
- **Android transport:** Wi-Fi control/video/tracking sockets and full-duplex ADB USB tunnel groundwork.
- **Phone media path:** Android MediaCodec H.264 encoder and a synthetic packed-stereo test chart.
- **Not yet implemented:** The phone-side Windows game compatibility runtime, the in-environment OpenXR/OpenVR/Oculus API bridges, capture of real game eye images, and the common runtime/session service that joins game calls to Quest tracking.
- **Legacy experiments:** `pc-host/` contains an abandoned optional Windows-PC streaming experiment. It is not part of the intended product architecture and is not required to run AndroidVR Host.

Everything remains source-level until built and tested. No APK or end-to-end hardware operation is claimed as verified.

## Device and USB roles

- RedMagic USB-C -> adapter's built-in USB-C host cable. **The phone is USB host.**
- Charger -> adapter USB-C PD-IN.
- Adapter USB-A 3.0 -> USB-A-to-USB-C data cable -> Quest 2. **The Quest is the downstream USB device.**

Do not reverse these roles. Downstream Quest charging through the adapter remains unverified.

## Current development bring-up

1. Build and install both Android APKs using [docs/BUILD_ON_ANDROID.md](docs/BUILD_ON_ANDROID.md).
2. Launch AndroidVR Client on Quest.
3. Connect over Wi-Fi or the agreed phone-host USB/ADB topology.
4. Start the synthetic stereo test stream on the phone.
5. Verify Quest video presentation and tracking transport when device testing becomes available.

The test chart verifies the transport and display pipeline only. It is not a game source.

## Roadmap and constraints

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/ANDROID_HOST_RUNTIME.md](docs/ANDROID_HOST_RUNTIME.md) and [docs/ROADMAP.md](docs/ROADMAP.md).

The primary development path is Android/Quest source plus phone-side compatibility work. Colab can be used for suitable portable or cross-compiled source tasks; a Windows PC is not a runtime dependency. USB debugging should be authorized only for the user's own Quest and revoked when no longer needed.
