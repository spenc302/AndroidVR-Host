# AndroidVR Host

Android-first experimental PCVR host for Android phones and Meta Quest headsets.

## Current development snapshot

The RedMagic phone remains the USB host and the Quest 2 remains the downstream USB device. The host app now includes an ADB-over-USB connection probe using the Kadb Kotlin library: it detects the standard ADB interface, requests Android USB permission, and performs an authenticated shell round trip after the Quest's debugging authorization is approved. This verifies the USB host/device roles and ADB path when tested on hardware; the current source has not yet been compiled or physically tested. The persistent USB control/media tunnel is still pending.

The Wi-Fi control listener remains on TCP 47777 and the separate framed media listener remains on TCP 47778. The phone now has a source-level H.264 pipeline that connects MediaCodec encoder output to the media server and exposes an input Surface for a future stereo renderer. The Quest has a matching H.264 decoder adapter. No stereo scene is currently drawing into the encoder Surface, and the Quest decoder is not yet connected to an OpenXR swapchain, so this is not yet live PCVR streaming.

The Quest manifest now declares Meta's hand-tracking permission and feature. The native OpenXR probe can discover and enable `XR_EXT_hand_tracking` when advertised, but a live OpenXR session and hand-joint sampling are not implemented yet.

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

This is not yet PCVR streaming. The Quest companion remains a regular Android diagnostic/control activity, not a functioning immersive OpenXR renderer. OpenXR session creation, stereo swapchains, frame submission, head/controller/hand tracking, persistent USB tunnelling and a real phone-side stereo source are still required.

The development control and media TCP channels are unauthenticated and unencrypted. Use only a trusted private network and never expose ports 47777 or 47778 to the public internet.
