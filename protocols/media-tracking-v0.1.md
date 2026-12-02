# Media and tracking protocol — v0.3 implementation contract

This document describes the current source-level wire formats. It does not imply hardware validation.

## Logical channels

1. Control: session negotiation, capabilities, clock sync and errors.
2. Media: low-latency encoded stereo video, phone/PC -> Quest.
3. Tracking: head/hand/controller state, Quest -> phone/PC.

Wi-Fi uses separate TCP sockets:
- Control: 47777 (newline-delimited JSON)
- Video: 47778 (AVRM binary packets)
- Tracking: 47779 (newline-delimited UTF-8 JSON)
- PC runtime frame ingress: 47780 (JSON handshake followed by AVRM binary packets; reverse tracking uses AVTR packets)

USB uses a single full-duplex ADB-forwarded TCP tunnel on Quest port 47877. It carries video and tracking; the control handshake remains Wi-Fi-only for now.

## PC runtime ingress handshake

A PC runtime bridge connects to phone TCP 47780 and sends one UTF-8 JSON line:
- type: pc_runtime_hello
- protocol_major: 1
- backend: openxr, openvr or oculus_pc
- codec: h264
- eye_layout: packed_sbs

The phone replies with pc_runtime_ready, protocol_major 1 and the accepted backend. The connection then carries complete AVRM video packets. The phone forwards received frames to the Quest over Wi-Fi media or the ADB USB tunnel.

The same TCP connection carries reverse tracking messages from phone to PC using AVTR framing. This is full-duplex: PC sends encoded video; phone sends Quest tracking JSON back to the PC bridge.

The PC-side AvrmClient transport is implemented in pc-host. SDK-specific OpenXR/OpenVR/Oculus PC capture adapters are not implemented; each must obtain the game's stereo compositor output, encode H.264 and supply complete access units. The PC client exposes a tracking callback for incoming Quest samples.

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

## AVTR tracking packet

Big-endian fixed 12-byte envelope:
- 4 bytes magic: AVTR
- 1 byte version (1)
- 1 byte channel (3=tracking, 4=control)
- 2 bytes reserved
- 4 bytes payload length (maximum 32 KiB)
- UTF-8 JSON payload

Channel 3 carries Quest tracking samples from phone to PC. Channel 4 carries phone requests such as request_keyframe from phone to PC. The PC AvrmClient exposes separate tracking and control callbacks.

## AVUT USB tunnel packet

ADB forwards phone localhost:47877 to the Quest companion's local TCP 47877. The tunnel uses a big-endian 12-byte envelope:
- 4 bytes magic: AVUT
- 1 byte version (1)
- 1 byte channel (1=ready, 2=video, 3=tracking, 4=control)
- 2 bytes reserved
- 4 bytes payload length (maximum 8 MiB)
- payload

The Quest sends channel 1 with ANDROIDVR_USB_READY. Channel 2 payload is one complete AVRM packet. Channel 3 payload is one UTF-8 tracking JSON sample. Channel 4 carries UTF-8 control JSON in both directions, including hello/hello_ack, ping/pong and session_ready/session_stopped. The connection is full-duplex: phone sends video/control, Quest sends tracking/control.

## Tracking JSON

Each sample has type=tracking_sample, an OpenXR predicted display timestamp in time_ns, head pose, left/right hands and left/right controllers.

- Head: valid, position in metres, orientation quaternion x/y/z/w.
- Hands: active; array of every OpenXR hand joint with stable index, position, orientation, radius and position/orientation validity flags.
- Controllers: grip pose validity, position/orientation, trigger, squeeze, thumbstick x/y, primary/secondary/menu/stick-click states.

Positions and orientations use the Quest OpenXR local reference space. The phone must not use them for precision remote rendering until coordinate calibration and clock-offset synchronization are implemented.

## Scheduling and limitations

Tracking is sent at approximately 30 Hz. Video is not yet paced by measured network latency; bounded queues, stale-frame dropping, keyframe recovery and end-to-end timing are still required. Wi-Fi channels are not authenticated or encrypted. Use only a trusted private network.
