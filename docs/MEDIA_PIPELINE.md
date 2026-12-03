# Media pipeline implementation notes

## Phone encoder and diagnostic source

The phone uses Android MediaCodec surface-input AVC/H.264. PhoneMediaPipeline drains encoded access units and forwards them to the Wi-Fi media server and, when connected, the ADB USB tunnel. Codec-specific data is cached and replayed to late USB clients.

StereoTestPatternRenderer uses EGL/GLES to draw a moving packed-stereo diagnostic chart into the encoder input Surface. Left and right halves use different patterns so eye order and stereo packing can be inspected. This is a synthetic source, not an application capture source.

## Native phone screen mirroring

The host can request Android MediaProjection consent and then capture the phone display into the same H.264 encoder. The capture runs in a dedicated foreground service with the required media-projection service type. The display is scaled to a bounded 1280x720 envelope while preserving its current aspect ratio. AVRM eye-layout value 1 marks this as mono content; the Quest renderer samples the full image into both eye swapchains. This is a 2D screen mirror, not stereoscopic rendering of an Android app's internal scene. Protected content and apps that block screen capture may appear blank or be unavailable, according to Android's capture rules.

The user must approve the system screen-sharing prompt each time a new capture session is started. The user can stop it from AndroidVR Host or Android's screen-sharing controls.

## Intended Windows game source

A supported Windows VR game executes locally on the phone under Wine/Winlator and the required ARM64 translation layer. Its Windows-facing OpenXR or OpenVR compatibility component communicates with the native AndroidVR XR session. The translated game graphics must be handed to the native compositor/encoder with explicit synchronization and eye metadata.

The Windows-facing runtime bridge is **not implemented yet**. In particular, the repository does not yet contain:
- the managed Wine/Winlator execution environment or ARM64 translation integration;
- Steam and other game-library connectors and launch adapters;
- the Windows-ABI OpenXR runtime bridge and required OpenVR compatibility path;
- the IPC bridge from Windows guest processes to the native Android XR session;
- real Windows-game stereo swapchain capture or graphics sharing into the Android encoder.

Monado is the native Android runtime/compositor foundation; it is not itself a Windows DLL/runtime that can be loaded directly into a Wine game process.

## Quest decoder and OpenXR presentation

The Quest receives H.264 access units through either:
- Wi-Fi TCP 47778 using the AVRM envelope; or
- the ADB-forwarded AVUT tunnel on port 47877, where the AVUT video payload contains a complete AVRM packet.

The Quest MediaCodec decoder renders to a Surface backed by a SurfaceTexture. Native OpenXR GLES code updates that texture on the render thread. AVRM eye-layout 2 samples the left or right half into the corresponding OpenXR eye swapchain; eye-layout 1 samples the full mono image into both eyes. A 2D SurfaceView preview remains available as a diagnostic mode.

The Quest OpenXR session is the headset presentation client. It is not the phone-side application compatibility runtime.

## Wi-Fi bring-up

1. Build and install both APKs.
2. Connect phone and Quest to the same trusted Wi-Fi network.
3. On the phone choose Wi-Fi and tap Start selected transport. This starts control 47777, media 47778 and tracking 47779.
4. Choose Mirror phone screen to Quest for user-consented 2D phone mirroring, or Start stereo test stream for the synthetic stereo source.
5. On Quest enter the phone's local IP and tap Connect video preview (2D) for fallback or Start immersive OpenXR for stereo presentation.

## USB bring-up

1. Launch AndroidVR Client on Quest and wait until the USB tunnel endpoint is listening.
2. Connect the phone as USB host with the agreed adapter/cable topology.
3. Enable Quest Developer Mode and USB debugging; approve both permission prompts.
4. Tap Connect Quest over USB (ADB) on the phone and wait for the tunnel-connected status.
5. Choose Mirror phone screen to Quest for 2D mirroring, or Start stereo test stream for the synthetic stereo source.
6. On Quest tap Start immersive OpenXR. The client selects the USB tunnel for video and tracking when the tunnel is connected.

The USB tunnel also carries a lightweight control handshake, ping/pong, OpenXR session status and haptic commands. Recenter and richer session-control commands remain future work.

## Packed-stereo convention

One H.264 frame contains both eyes side-by-side: total encoded width is twice the per-eye width. Left eye occupies the left half; right eye occupies the right half. The OpenXR shader samples the matching half per eye. The AVRM metadata declares eye layout 2 (packed side-by-side) and codec 1 (H.264).

## Remaining engineering work

- Integrate Windows game launch/lifecycle with the phone-side Wine/Winlator compatibility environment and game-library adapters.
- Extend the Binder/AIDL session service with view configuration, action state, recenter and predicted frame timing; the haptic return path is now implemented.
- Implement the Windows-ABI OpenXR bridge and OpenVR compatibility where required, then connect them to the native Android Monado session through IPC.
- Complete the native phone-side Monado runtime integration and true per-eye Windows-game image submission; MediaProjection only supplies mono 2D screen content.
- Transfer real application eye images into the phone capture/encode path with explicit synchronization and bounded buffering.
- Add clock synchronization, timestamp conversion, keyframe requests and bounded stale-frame dropping.
- Measure frame pacing, dropped frames, decode delay and motion-to-photon latency.
- Add authenticated/encrypted Wi-Fi transport.
- Verify codec formats, EGL sharing, OpenXR swapchain behavior and reconnect handling on actual devices.

No physical build or device test has been performed yet.
