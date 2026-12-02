# Media pipeline implementation notes

## Phone encoder and test source

The phone uses Android MediaCodec surface-input AVC/H.264. PhoneMediaPipeline drains encoded access units and forwards them to the Wi-Fi media server and, when connected, the ADB USB tunnel. Codec-specific data is cached and replayed to late USB clients.

StereoTestPatternRenderer uses EGL/GLES to draw a moving packed-stereo test chart into the encoder input Surface. Left and right halves use different patterns so eye order and stereo packing can be inspected. This is a synthetic source, not a game capture source.

## Intended real-game source

The product goal is for a supported VR game to execute on the phone inside its compatibility environment. An OpenXR/OpenVR/Oculus API bridge loaded in that environment will submit or expose the game's two eye images to a shared AndroidVR session service. The phone then captures the eye images and uses Android-native MediaCodec to encode them.

This real-game path is **not implemented yet**. In particular, the repository does not yet contain:
- the phone-side Winlator/Wine/Box64 game launch integration;
- a Wine-loadable OpenXR runtime bridge;
- OpenVR or Oculus PC API compatibility shims;
- real-game stereo swapchain capture or GPU sharing into the Android encoder.

Do not use the old Windows PC ingress as a substitute. It belonged to a separate-PC streaming experiment and has been removed from the main host UI.

## Quest decoder and OpenXR presentation

The Quest receives H.264 access units through either:
- Wi-Fi TCP 47778 using the AVRM envelope; or
- the ADB-forwarded AVUT tunnel on port 47877, where the AVUT video payload contains a complete AVRM packet.

The Quest MediaCodec decoder renders to a Surface backed by a SurfaceTexture. Native OpenXR GLES code updates that texture on the render thread and samples the left or right half into the corresponding OpenXR eye swapchain. A 2D SurfaceView preview remains available as a diagnostic mode.

The Quest OpenXR session is the headset presentation client. It is not the Windows-compatible runtime for games running on the phone.

## Wi-Fi bring-up

1. Build and install both APKs.
2. Connect phone and Quest to the same trusted Wi-Fi network.
3. On the phone choose Wi-Fi and tap Start selected transport. This starts control 47777, media 47778 and tracking 47779.
4. Tap Start stereo test stream for the synthetic source.
5. On Quest enter the phone's local IP and tap Connect video preview (2D) for fallback or Start immersive OpenXR for stereo presentation.

## USB bring-up

1. Launch AndroidVR Client on Quest and wait until the USB tunnel endpoint is listening.
2. Connect the phone as USB host with the agreed adapter/cable topology.
3. Enable Quest Developer Mode and USB debugging; approve both permission prompts.
4. Tap Connect Quest over USB (ADB) on the phone and wait for the tunnel-connected status.
5. Tap Start stereo test stream.
6. On Quest tap Start immersive OpenXR. The client selects the USB tunnel for video and tracking when the tunnel is connected.

The USB tunnel also carries a lightweight control handshake, ping/pong and OpenXR session status. Richer remote control commands remain future work.

## Packed-stereo convention

One H.264 frame contains both eyes side-by-side: total encoded width is twice the per-eye width. Left eye occupies the left half; right eye occupies the right half. The OpenXR shader samples the matching half per eye. The AVRM metadata declares eye layout 2 (packed side-by-side) and codec 1 (H.264).

## Remaining engineering work

- Implement the phone-side compatibility environment and game launch integration.
- Implement the shared XR session service and local IPC contract for compatibility bridges.
- Implement OpenXR first, then OpenVR and Oculus PC API bridges inside the phone's compatibility environment.
- Capture actual game eye images on the phone and feed Android MediaCodec.
- Add clock synchronization, timestamp conversion, keyframe requests and bounded stale-frame dropping.
- Measure frame pacing, dropped frames, decode delay and motion-to-photon latency.
- Add authenticated/encrypted Wi-Fi transport and a USB control channel.
- Verify codec formats, EGL sharing, OpenXR swapchain behavior and reconnect handling on actual devices.

No physical build or device test has been performed yet.
