# Media and tracking protocol — v0.3 implementation contract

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

## Local game-runtime bridge — planned, not implemented

The intended Windows-game compatibility bridge runs **on the phone inside the Wine/Winlator environment** and communicates with the AndroidVR host service through local IPC. It does not connect from a separate Windows PC.

The local IPC contract still needs to be designed. It must carry:
- session creation/destruction and capability negotiation;
- Quest-derived predicted head/view poses and controller/hand actions;
- game-submitted left/right eye images or graphics-resource handles;
- frame timestamps, format changes and keyframe/control requests;
- haptic events and session errors.

Port 47780 is no longer a PC ingress and is not currently used by the main Android host app. Do not expose a future local runtime IPC endpoint on the LAN by default.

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

## AVTR — legacy PC experiment only

The 12-byte AVTR envelope (channel 3 tracking, channel 4 control) was used by the retired separate-PC bridge. It is not required by the phone-hosted runtime architecture. A future local IPC contract should be designed for the actual Android/Wine process boundary rather than assuming this old network envelope is the right interface.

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

Positions and orientations use the Quest OpenXR local reference space. The phone-side XR session service must convert them into the coordinate space and clock domain expected by the game API bridge.

## Scheduling and limitations

Tracking is sent at approximately 30 Hz. Video is not yet paced by measured network latency; bounded queues, stale-frame dropping, keyframe recovery and end-to-end timing are still required. Wi-Fi channels are not authenticated or encrypted. Use only a trusted private network.
