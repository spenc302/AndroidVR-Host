# Media and tracking protocol v0.1

This document defines the phone-to-Quest media path and Quest-to-phone tracking path. The phone is always the host; Quest is the headset client.

## AVRM — media frame envelope

AVRM frames carry encoded stereo video from the phone to Quest. The fixed header identifies the payload length, frame sequence, dimensions, timestamp and codec flags. The receiver must reject malformed lengths and stale frames, bound its queue and request a keyframe after decoder recovery.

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

The phone-side application compatibility adapters need a separate local IPC contract to exchange session state, tracking, actions, haptics, timing and submitted eye-image handles with the Android host. This IPC is not the LAN media protocol and must not listen on an externally reachable network interface by default.

The IPC wire format and image-resource ownership/synchronization rules remain implementation work.
