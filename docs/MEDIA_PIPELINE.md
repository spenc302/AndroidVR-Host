# Media pipeline implementation notes

## Codec adapters and transport wiring

The phone module contains `H264SurfaceEncoder`. It configures Android MediaCodec for surface-input AVC/H.264 and exposes the encoder input Surface. Encoded access units carry presentation timestamps and MediaCodec flags. `extractCodecSpecificData` combines the encoder format's AVC CSD buffers.

`PhoneMediaPipeline` starts the encoder, drains output on a dedicated worker, caches/sends codec configuration, and forwards encoded access units to `MediaTcpServer`. `StereoTestPatternRenderer` creates a recordable EGL/GLES window surface for the encoder and draws a moving packed-stereo chart with visibly different left and right halves. This is a diagnostic source, not a game renderer.

The Quest module contains `MediaTcpClient` and `H264SurfaceDecoder`. The Quest Activity can connect to TCP 47778, configure the decoder from the received codec configuration, and render decoded packed-stereo frames to an Android SurfaceView. The preview displays the two eye images side-by-side in a 2D app surface. It is not yet an OpenXR stereo presentation path.

## Wi-Fi test-video procedure

1. Build and install both APKs.
2. Connect the phone and Quest to the same trusted Wi-Fi network.
3. On the phone, start the Wi-Fi transport. This starts the control and media listeners.
4. Tap **Start stereo test stream** on the phone.
5. On Quest, enter the phone's local IP and tap **Connect video receiver**.
6. The Quest preview should show a moving side-by-side chart with different left/right colors.

This procedure has not yet been run on physical devices. If it fails, capture the phone status text, Quest status text and Gradle build output.

## Initial packed-stereo convention

One H.264 frame contains both eyes side-by-side: total encoded width is twice the per-eye width, left eye occupies the left half, and right eye occupies the right half. The current preview shows both halves together. A future OpenXR compositor must crop/sample the corresponding half for each eye.

## Required next integration

1. Verify the test-video path on hardware and measure encoder/transport/decoder timing.
2. Replace the test chart with a real PC/game frame source and a stereo compositor.
3. Replace the temporary SurfaceView with a Surface/texture path owned by the OpenXR renderer.
4. Submit the decoded left/right images through OpenXR stereo swapchains.
5. Measure frame pacing, decode delay, dropped frames and end-to-end latency.

Do not queue unbounded frames. If the receiver falls behind, discard stale non-key frames and request a fresh keyframe.
