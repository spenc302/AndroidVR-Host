# AndroidVR Host control protocol — v1.0 draft

Transport: TCP, default port 47777.
Framing: one UTF-8 JSON object per line. Each message ends with LF.
This control channel is separate from the future low-latency media channel.

## Handshake

Host -> Quest:
`{"type":"hello","protocol_major":1,"protocol_minor":0,"host_name":"AndroidVR Host"}`

Quest -> Host:
`{"type":"hello_ack","protocol_major":1,"protocol_minor":0,"client_name":"Meta Quest Client","capabilities":["pose_6dof","touch_input","haptics"]}`

Host -> Quest:
`{"type":"session_ready","protocol_major":1,"protocol_minor":0}`

Both sides reject an unsupported protocol major version.

## Heartbeat

Host -> Quest:
`{"type":"ping","timestamp_ms":1730000000000}`

Quest -> Host:
`{"type":"pong","timestamp_ms":1730000000000}`

## Session lifecycle and output control
- create_session
- session_ready
- start_stream
- stop_stream
- session_error
- goodbye
- haptic: `{\"type\":\"haptic\",\"hand\":\"left|right\",\"amplitude\":0.0,\"duration_ns\":10000000,\"frequency_hz\":0.0}`. Amplitude is 0-1, duration is nanoseconds (maximum 2 seconds), and frequency 0 requests the runtime default.

## Reserved future commands
## Tracking (planned)
Pose packets include monotonic timestamp, coordinate-space ID, head pose, left/right controller poses and validity flags. Units are meters; coordinate convention and conversion rules must be fixed in the Quest client before implementation.

## Media (planned)
Negotiate codec, dimensions, refresh rate, color format and timestamps. H.264 is the first interoperability target, subject to device hardware encoder/decoder testing.

## Security status
The current v1.0 development handshake is unauthenticated and unencrypted. Use only a trusted private LAN. Do not expose TCP port 47777 to the public internet. Next security milestone: QR/pairing-code key exchange and authenticated encrypted sessions.
