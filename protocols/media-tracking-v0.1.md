# Media and tracking protocol — v0.1 design

This document defines message boundaries and metadata for the first stereo-video and tracking milestone. This is a design contract, not a claim that capture, encoding, decoding or OpenXR integration is implemented.

## Channel separation

1. Control channel: session negotiation, capabilities, clock sync and errors.
2. Media channel: low-latency encoded stereo video, phone -> Quest.
3. Tracking channel: head/hand/controller state, Quest -> phone.

USB bulk is bidirectional and may carry all three logical channels. Wi-Fi may use separate sockets for control and media. Implementations must prioritize tracking and control over queued video frames and discard stale video rather than build latency.

## Capability negotiation

The Quest client advertises supported codecs, maximum eye dimensions, refresh rates, tracking features and transport capabilities. The host selects a mutually supported configuration and returns it in stream_config.

Initial codec target: H.264, subject to hardware encoder/decoder support tests. The protocol must permit future HEVC/AV1 additions without changing packet framing.

## Stereo video frame

Each encoded access unit is associated with session_id, monotonically increasing frame_id, capture_time_ns in the sender's monotonic clock domain, presentation_time_ns after clock-offset conversion, eye (left, right, or packed_stereo), width, height, codec, keyframe, payload byte length and optional color-space metadata.

The initial bring-up implementation uses one encoded access unit containing packed side-by-side stereo: left eye in the left half and right eye in the right half. A later mode may send separate per-eye access units with matching frame IDs and presentation timestamps. Receivers must not assume left/right frames arrive in network order; pair separate-eye frames by frame ID.

Binary packet envelope (network byte order):
- 4 bytes magic: AVRM
- 1 byte protocol version
- 1 byte channel (1=control, 2=video, 3=tracking)
- 2 bytes flags
- 4 bytes payload length
- 8 bytes sequence number
- payload bytes

The envelope is followed by channel-specific payload. Control payloads are UTF-8 JSON. Video payloads carry a compact metadata header followed by encoded bytes. Tracking payloads use compact binary or CBOR after a versioned schema is selected. Receivers must reject oversized lengths and unsupported versions.

## Tracking sample

Tracking is sent Quest -> phone and includes sample_time_ns (Quest monotonic clock), sequence, coordinate_space and reference_space; head pose (position in metres, orientation quaternion x,y,z,w, validity); left/right hand tracking state and joint arrays when available; left/right controller state when hands are not active or controllers are used; buttons, trigger/grip values and validity flags.

Joint records include a stable joint identifier, position, orientation and confidence/validity. The schema must identify the Quest/OpenXR joint convention and define coordinate handedness before consuming poses in a renderer.

## Clock synchronization and latency

Use a four-timestamp request/response exchange to estimate clock offset and round-trip time. Keep sender timestamps in their original clock domain and convert only at the receiver. Record capture, encode, transport, decode and presentation timestamps to calculate motion-to-photon latency.

## Quest implementation dependency

A regular Android Activity cannot provide immersive stereo presentation or OpenXR hand-joint data. The Quest companion must become a native OpenXR-capable client using the Quest runtime, swapchains and hand-tracking extension support. The current companion remains a control-channel prototype.


## Current Wi-Fi media transport framing

The implementation uses a dedicated TCP socket on port 47778. The fixed 20-byte envelope is big-endian:
- magic `AVRM` (4 bytes)
- protocol version (1 byte; currently 1)
- channel (1 byte; 2 = video)
- flags (2 bytes; bit 0 = keyframe, bit 1 = codec configuration)
- payload length (4 bytes; maximum 8 MiB)
- transport sequence (8 bytes)

The video payload begins with 28 bytes of metadata: frame ID (8), presentation timestamp in nanoseconds (8), encoded frame width and height (4 each), eye layout (1; 2 = packed side-by-side), codec (1; 1 = H.264), reserved (2), followed by one complete H.264 access unit. The receiver validates magic, version, channel, dimensions, layout, codec and payload length before delivering the access unit.

The TCP media classes are source-level and not yet connected to the encoder/decoder automatically. TCP is used as the initial correctness-first transport; latency optimization and a USB media backend remain future work.
