# Media pipeline implementation notes

## Codec adapters

The phone module contains `H264SurfaceEncoder`. It configures Android MediaCodec for surface-input AVC/H.264 and exposes the encoder input Surface for a future GLES/Vulkan compositor. Encoded access units are delivered with presentation timestamps and MediaCodec flags. `extractCodecSpecificData` combines the encoder format's AVC CSD buffers, which can be sent before the first keyframe using `MediaTcpServer.sendCodecConfig`. The class does not create the stereo scene.

The Quest module contains `H264SurfaceDecoder`. It accepts complete H.264 access units and renders decoded output to a caller-provided Android Surface. It does not create that Surface, OpenXR swapchains, or the stereo compositor.

## Initial packed-stereo convention

For the first video bring-up, use one side-by-side packed frame: total encoded width is twice the per-eye width, left eye occupies the left half, and right eye occupies the right half. The OpenXR compositor must crop/sample the corresponding half for each eye. This is a bring-up convention, not a claim that the renderer is implemented.

## Required next integration

1. Create a phone-side stereo test renderer that draws two distinct eye patterns into the encoder Surface.
2. Add a bounded media transport with length validation, frame IDs and monotonic timestamps.
3. Feed received access units into the Quest decoder.
4. Replace the temporary decoder output Surface with a Surface/texture path owned by the OpenXR renderer.
5. Measure frame pacing, decode delay, dropped frames and end-to-end latency.

Do not queue unbounded frames. If the receiver falls behind, discard stale non-key frames and request a fresh keyframe.
