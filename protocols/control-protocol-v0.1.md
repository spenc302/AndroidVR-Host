# AndroidVR Host control protocol — draft v0.1

Control messages are versioned UTF-8 JSON. Media uses a separate binary channel.

## Handshake
Host -> Quest:
`{"type":"hello","protocol_major":1,"protocol_minor":0,"host_name":"AndroidVR Host"}`

Quest -> Host:
`{"type":"hello_ack","protocol_major":1,"protocol_minor":0,"client_name":"Quest Client","capabilities":["pose_6dof","touch_input","haptics"]}`

## Session lifecycle
- create_session
- session_ready
- start_stream
- stop_stream
- session_error
- ping / pong

## Tracking (planned)
Pose packets include monotonic timestamp, coordinate-space ID, head pose, left/right controller poses and validity flags. Units are meters; coordinate convention and conversion rules must be fixed in the Quest client before implementation.

## Media (planned)
Negotiate codec, dimensions, refresh rate, color format and timestamps. H.264 is the first interoperability target, subject to device hardware encoder/decoder testing.

## Security
Pairing code or QR-based key exchange; authenticated session establishment; no unauthenticated listener exposed to the wider network.
