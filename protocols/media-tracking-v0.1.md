# Media and tracking protocol v0.1

This document defines the phone-to-Quest media path and Quest-to-phone tracking path. The phone is always the host; Quest is the headset client.

## AVRM — media frame envelope

AVRM frames carry encoded stereo video from the phone to Quest. The fixed header identifies the payload length, frame sequence, dimensions, timestamp and codec flags. Eye-layout metadata is 1 for mono (the Quest samples the full image into both eyes) or 2 for packed side-by-side stereo (left and right halves are sampled separately). Codec 1 is H.264. The receiver must reject malformed lengths and stale frames, bound its queue and request a keyframe after decoder recovery.

## AVUT — USB tunnel envelope

AVUT carries full-duplex logical channels over the phone-hosted USB ADB tunnel:
- channel 1: tunnel readiness/handshake
- channel 2: phone-to-Quest encoded video
- channel 3: Quest-to-phone tracking/input
- channel 4: bidirectional control and haptics

The USB tunnel is a transport only. It does not change the phone-host/Quest-device roles.

## Tracking payload

Tracking samples contain a monotonic timestamp, coordinate-space identifier, head pose, controller poses and buttons, and optional hand-joint data. Consumers must validate finite values, tracking validity and sample age before using poses.

## Local application/runtime IPC

The phone-side application compatibility adapters use a separate loopback-only JSON-line IPC endpoint on 127.0.0.1:47780. It is not part of AVRM/AVUT and is never exposed on the LAN. The endpoint currently authenticates adapters and exposes session status and the latest Quest tracking sample. View configuration, eye-image resource transfer, haptics and full action-state mapping remain unimplemented; see [COMMON_SESSION.md](../compat-runtime/COMMON_SESSION.md).
