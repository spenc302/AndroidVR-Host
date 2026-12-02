# AndroidVR Host

Android-first experimental PCVR host for Android phones and Meta Quest headsets.

## Current development snapshot

The RedMagic phone remains the USB host and the Quest 2 remains the downstream USB device. The phone app includes USB descriptor diagnostics and generic bidirectional bulk-endpoint transport groundwork. A persistent Quest USB connection is not implemented yet. I researched direct ADB-over-USB libraries, but the current Kadb release is built with Kotlin 2.4.20 while this project uses Kotlin 2.0.21; I have not forced an incompatible dependency or upgraded the phone-only build toolchain just to add it.

The Wi-Fi control listener uses TCP 47777 and the separate framed media listener uses TCP 47778. The phone now has a source-level **stereo test-video path**: a GLES test chart draws different left/right images into the MediaCodec H.264 input Surface, the encoder feeds the media server, and the Quest companion receives and decodes the stream into an Android SurfaceView preview. This is a 2D diagnostic preview, not immersive VR. The code has not yet been compiled or tested on the phone and headset.

The Quest manifest declares Meta's hand-tracking permission and feature. The native OpenXR probe can discover and enable `XR_EXT_hand_tracking` when advertised, but a live OpenXR session, stereo swapchains and hand-joint sampling are not implemented yet.

## USB wiring target

- RedMagic USB-C -> adapter's built-in USB-C cable (phone is host).
- Charger -> adapter USB-C PD-IN.
- Adapter USB-A 3.0 -> USB-A-to-USB-C data cable -> Quest 2.

Whether the pictured adapter passes enough power to charge the Quest through its USB-A port is unverified. Its PD-IN should not be assumed to power the Quest. See [docs/USB_TRANSPORT.md](docs/USB_TRANSPORT.md).

## Build requirements

Phone-only build notes: see [docs/BUILD_ON_ANDROID.md](docs/BUILD_ON_ANDROID.md).

- JDK 17
- Android SDK Platform 35
- Android Gradle Plugin 8.9.2
- Gradle 8.11.1
- Android Studio or a compatible Android IDE

## Current limitations

This is not yet PCVR streaming. The Quest companion remains a regular Android diagnostic/control activity, not a functioning immersive OpenXR renderer. OpenXR session creation, stereo swapchains, frame submission, head/controller/hand tracking, persistent USB tunnelling and a real PC/game frame source are still required. The test chart only proves the intended encode/transport/decode preview path once built and run.

The development control and media TCP channels are unauthenticated and unencrypted. Use only a trusted private network and never expose ports 47777 or 47778 to the public internet.
