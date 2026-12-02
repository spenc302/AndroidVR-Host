# Media and tracking protocol — v0.2 implementation contract

This document describes the current source-level wire formats. It does not imply hardware validation.

## Logical channels

1. Control: session negotiation, capabilities, clock sync and errors.
2. Media: low-latency encoded stereo video, phone -> Quest.
3. Tracking: head/hand/controller state, Quest -> phone.

Wi-Fi uses separate TCP sockets:
- Control: 47777 (newline-delimited JSON)
- Video: 47778 (AVRM binary packets)
- Tracking: 47779 (newline-delimited UTF-8 JSON)

USB uses a single full-duplex ADB-forwarded TCP tunnel on Quest port 47877. It carries video and tracking; the control handshake remains Wi-Fi-only for now.

## AVRM video packet

Big-endian fixed 20-byte envelope:
- 4 bytes magic: AVRM
- 1 byte version (1)
- 1 byte channel (2=video)
- 2 bytes flags (bit 0=keyframe, bit 1=codec config)
- 4 bytes payload length (maximum 8 MiB)
- 8 bytes transport sequence

The 28-byte video metadata follows:
- frame ID (8 bytes)
- presentation timestamp in nanoseconds (8 bytes)
- encoded width (4 bytes)
- encoded height (4 bytes)
- eye layout (1 byte; 2=packed side-by-side)
- codec (1 byte; 1=H.264)
- reserved (2 bytes)
- complete H.264 access unit

The phone's first source implementation encodes one packed side-by-side frame. The Quest OpenXR renderer samples the left half into the left eye and the right half into the right eye.

## AVUT USB tunnel packet

ADB forwards phone localhost:47877 to the Quest companion's local TCP 47877. The tunnel uses a big-endian 12-byte envelope:
- 4 bytes magic: AVUT
- 1 byte version (1)
- 1 byte channel (1=ready, 2=video, 3=tracking)
- 2 bytes reserved
- 4 bytes payload length (maximum 8 MiB)
- payload

The Quest sends channel 1 with ANDROIDVR_USB_READY. Channel 2 payload is one complete AVRM packet. Channel 3 payload is one UTF-8 tracking JSON sample. The connection is full-duplex: phone sends video, Quest sends tracking.

## Tracking JSON

Each sample has type=tracking_sample, an OpenXR predicted display timestamp in time_ns, head pose, left/right hands and left/right controllers.

- Head: valid, position in metres, orientation quaternion x/y/z/w.
- Hands: active; wrist and thumb/index/middle/ring/little fingertip positions with validity flags.
- Controllers: grip pose validity, position/orientation, trigger, squeeze, thumbstick x/y, primary/secondary/menu/stick-click states.

Positions and orientations use the Quest OpenXR local reference space. The phone must not use them for precise remote rendering until coordinate calibration and clock-offset synchronization are implemented.

## Scheduling and limitations

Tracking is sent at approximately 30 Hz. Video is not yet paced by measured network latency; bounded queues, stale-frame dropping, keyframe recovery and end-to-end timing are still required. Wi-Fi channels are not authenticated or encrypted. Use only a trusted private network.
