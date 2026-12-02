# AndroidVR Host

Android-first experimental PCVR host for Android phones and Meta Quest headsets.

## Current development snapshot

The phone remains the USB host; the Quest is the USB peripheral. USB data is bidirectional: Quest-to-phone tracking/input and phone-to-Quest media can share a USB bulk link.

The phone app now includes USB descriptor inspection and a generic bidirectional bulk-endpoint transport. This is transport groundwork, not yet a verified Quest USB session: the Quest must expose a compatible peripheral interface. The Wi-Fi TCP control handshake remains the only verified end-to-end connection prototype. A separate framed TCP media sender/receiver has now been added on port 47778, but it has not been connected to the codec adapters or tested on devices.

The phone has a MediaCodec surface-input H.264 encoder adapter; the Quest has a MediaCodec H.264 decoder adapter; and the Wi-Fi media transport uses a bounded AVRM frame envelope with packed side-by-side stereo metadata. These are source-level building blocks only: no stereo renderer, OpenXR output Surface, or live stream is complete. Stereo-video and tracking packet contracts are documented in [protocols/media-tracking-v0.1.md](protocols/media-tracking-v0.1.md). They define the intended H.264 stereo frame metadata, timestamps, tracking samples and channel framing; capture, decode, immersive presentation and OpenXR hand tracking are not implemented yet.

## USB wiring target

- RedMagic USB-C -> adapter's built-in USB-C cable (phone is host).
- Charger -> adapter USB-C PD-IN.
- Adapter USB-A 3.0 -> USB-A-to-USB-C data cable -> Quest 2.

Whether the pictured adapter passes enough power to charge the Quest through its USB-A port is unverified. Its PD-IN should not be assumed to power the Quest.

## Build requirements

Phone-only build notes: see [docs/BUILD_ON_ANDROID.md](docs/BUILD_ON_ANDROID.md).

- JDK 17
- Android SDK Platform 35
- Android Gradle Plugin 8.9.2
- Gradle 8.11.1
- Android Studio or a compatible Android IDE

## Current limitations

This is not yet PCVR streaming. The Quest client is still a regular Android companion APK, not an immersive OpenXR application. A native Quest OpenXR client is required for low-latency stereo presentation and hand-joint tracking.

The development control and media TCP channels are unauthenticated and unencrypted. Use only a trusted private network and never expose ports 47777 or 47778 to the public internet.
