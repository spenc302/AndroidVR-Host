# Media pipeline implementation notes

## Codec adapters and transport wiring

The phone module contains `H264SurfaceEncoder`. It configures Android MediaCodec for surface-input AVC/H.264 and exposes the encoder input Surface for a future GLES/Vulkan compositor. Encoded access units are delivered with presentation timestamps and MediaCodec flags. `extractCodecSpecificData` combines the encoder format's AVC CSD buffers.

`PhoneMediaPipeline` now starts the encoder, drains output on a dedicated worker, sends codec configuration through `MediaTcpServer.sendCodecConfig`, and forwards encoded access units to `MediaTcpServer.sendFrame`. The returned Surface is where the future phone-side stereo renderer must draw. The pipeline is source-level integration only; no renderer currently feeds that Surface.

The Quest module contains `H264SurfaceDecoder`. It accepts complete H.264 access units and renders decoded output to a caller-provided Android Surface. It does not create that Surface, OpenXR swapchains, or the stereo compositor, and the media client/decoder are not yet connected to the Quest Activity.

## Initial packed-stereo convention

For the first video bring-up, use one side-by-side packed frame: total encoded width is twice the per-eye width, left eye occupies the left half, and right eye occupies the right half. The OpenXR compositor must crop/sample the corresponding half for each eye. This is a bring-up convention, not a claim that the renderer is implemented.

## Required next integration

1. Create a phone-side stereo test renderer that draws two distinct eye patterns into the encoder Surface.
2. Connect the Quest media client to the phone media listener and pass codec configuration/access units into the decoder.
3. Replace the temporary decoder output Surface with a Surface/texture path owned by the OpenXR renderer.
4. Submit the decoded left/right images through OpenXR stereo swapchains.
5. Measure frame pacing, decode delay, dropped frames and end-to-end latency.

Do not queue unbounded frames. If the receiver falls behind, discard stale non-key frames and request a fresh keyframe.
