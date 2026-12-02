# AndroidVR Host

Experimental Android-phone-to-Meta-Quest VR streaming project. The RedMagic phone is the host; Quest 2 is the headset/client and remains the downstream USB device.

## Source implementation snapshot — v0.5.0

- **OpenXR on Quest:** native Android loader initialization, immersive session lifecycle, GLES graphics binding, per-eye stereo swapchains, frame loop and projection-layer submission.
- **Stereo video:** phone MediaCodec H.264 surface encoder, GLES packed-stereo test pattern, Wi-Fi media TCP transport, Quest MediaCodec decoder and SurfaceTexture output. The OpenXR renderer samples the left/right half of the decoded packed frame into the matching eye swapchain.
- **Tracking:** Quest head pose, Oculus Touch controller grip pose/trigger/squeeze/thumbstick/buttons, and all OpenXR hand-joint poses/validity flags are sampled and sent to the phone.
- **Wi-Fi:** control TCP 47777, video TCP 47778, tracking TCP 47779, and PC runtime H.264 ingress TCP 47780.
- **USB:** direct Android USB-host ADB through Kadb 2.1.5; the phone keeps an ADB session and forwards phone port 47877 to the Quest companion's local USB tunnel server. The tunnel carries control/session status, H.264 video phone-to-Quest and tracking Quest-to-phone; the PC bridge can receive Quest tracking and keyframe requests.
- **PC bridge:** Windows AVRM transport, tracking JSON parser, bounded frame queue and Media Foundation H.264 encoder source. An initial SteamVR virtual HMD/controller driver now connects Quest tracking and controller input to SteamVR and uses IVRVirtualDisplay to capture the final composited frame. An experimental OpenVR mirror-readback host and an Oculus in-process mirror-readback helper are also present. All PC sources remain unbuilt and unvalidated.
- **Build toolchain:** AGP 9.4.0, Kotlin 2.4.20, Gradle 9.6.0, JDK 17, Android SDK 36, NDK and CMake 3.22.1.

All of the above is source-level implementation. It has not yet been compiled or verified on the phone or headset. Do not treat the source as a tested APK.

## USB wiring target

- RedMagic USB-C -> adapter's built-in USB-C host cable (phone is USB host).
- Charger -> adapter USB-C PD-IN.
- Adapter USB-A 3.0 -> USB-A-to-USB-C data cable -> Quest 2 (USB device).

Do not reverse the host/device roles. Whether the adapter powers or charges the Quest through its downstream USB-A port remains unverified. PD-IN must not be assumed to charge the Quest. See docs/USB_TRANSPORT.md.

## First bring-up

The Android/Quest path and the PCVR path are separate bring-up stages.

1. Build and install both APKs using docs/BUILD_ON_ANDROID.md.
2. Launch AndroidVR Client on Quest first; it starts the local USB tunnel endpoint.
3. On the phone, either start Wi-Fi listeners or connect the ADB USB tunnel.
4. Start the phone's stereo test stream.
5. Start immersive OpenXR on Quest and verify the test chart and stereo eye separation.

The PCVR stage additionally needs the native Windows SteamVR driver build described in docs/BUILD_PC_HOST.md. OpenXR PC games must use SteamVR as their active OpenXR runtime for this driver path. The PC driver source has not yet been built or registered, so the test chart is currently the only source that can be prepared without the Windows driver.

The 2D video preview remains available as a diagnostic fallback. The built-in test chart is not a PC/game capture source. Colab currently prepares or cross-compiles only the portable PC transport; it does not build the Windows runtime driver.

## What is not implemented

- Build and validate the new SteamVR virtual HMD/controller driver, IVRVirtualDisplay capture, D3D11 shared-texture readback and Media Foundation encoding.
- Add haptic return and skeletal hand input to the SteamVR driver.
- Add native OpenXR runtime support beyond the SteamVR OpenXR runtime, and native Oculus PC runtime/device integration.
- Add Windows packaging, installation and runtime capability negotiation.
- Wi-Fi authentication/encryption and clock synchronization.
- Richer USB control commands beyond hello/ack, ping/pong and session status.
- Hardware verification, performance tuning, latency measurements and reconnect testing.

Use Wi-Fi only on a trusted private network; the TCP channels are not yet authenticated or encrypted. ADB debugging grants powerful access to the Quest: authorize only this phone and revoke debugging authorization when no longer needed.
