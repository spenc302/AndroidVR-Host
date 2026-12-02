# PC runtime bridge

The Android phone exposes a generic H.264 frame ingress so a Windows runtime adapter can feed the same Quest video pipeline regardless of which PC VR API the game uses. Quest tracking is returned to the PC over the same socket.

## Phone ingress

The phone listens on TCP 47780 after the user taps Start PC runtime bridge. The PC client first sends a UTF-8 JSON line:

- type: pc_runtime_hello
- protocol_major: 1
- backend: openxr, openvr or oculus_pc
- codec: h264
- eye_layout: packed_sbs

The phone responds with pc_runtime_ready. The socket then carries complete AVRM packets. The phone validates the envelope and stereo metadata, then forwards access units to the Quest through Wi-Fi media TCP 47778 and/or the ADB USB tunnel.

## Reverse tracking

Quest tracking arrives at the phone over Wi-Fi TCP 47779 or the ADB USB tunnel. When a PC bridge client is connected, the phone forwards each tracking sample back over the PC ingress socket using a 12-byte AVTR envelope (magic AVTR, version 1, channel 3, reserved 2 bytes, payload length 4 bytes, UTF-8 JSON). The Windows AvrmClient reader thread delivers these samples through its tracking callback so the runtime adapter can map them to PC runtime input actions.

The phone also sends AVTR channel 4 control JSON, including request_keyframe when a Quest media receiver connects. The PC AvrmClient exposes a separate control callback; a runtime adapter should respond by requesting a fresh sync frame from its encoder.

## Windows transport client

The pc-host folder contains:
- AvrmClient: cross-platform TCP connection with bounded connect/handshake timeouts, AVRM H.264 sender and AVTR tracking/control receiver.
- TrackingSample parser and optional parser tests.
- Bounded owned-frame queue and Windows Media Foundation H.264 encoder source.
- SteamVR virtual HMD/controller driver source using IVRVirtualDisplay for final compositor output.
- Experimental OpenVR mirror readback host and an Oculus PC mirror readback helper requiring the owning application's session.
- Colab transport-only notebook and native Windows CMake preset.

The runtime adapter is responsible for obtaining the game's stereo compositor output, converting it to packed side-by-side stereo, encoding H.264 and calling AvrmClient::sendFrame for each access unit. Codec-specific data must be sent before dependent frames; keyframe and codec-config flags must be set correctly.

## Runtime APIs

The phone ingress accepts three backend identifiers, but this does not mean their capture adapters are complete:

- OpenXR: needs a Windows runtime capture/API-layer integration that can access the application's stereo swapchain images.
- OpenVR/SteamVR: needs a Windows OpenVR compositor/mirror-texture capture implementation.
- Oculus PC: needs the Oculus PC SDK compositor mirror-texture capture implementation.

The SteamVR driver source is the intended common path for OpenVR games and OpenXR games when SteamVR is selected as the active OpenXR runtime. It remains unbuilt and unvalidated. Native Oculus PC runtime applications and other native OpenXR runtimes still need separate integrations.

## Current limits

- No native OpenXR API layer for non-SteamVR runtimes.
- No standalone native Oculus PC virtual-device integration.
- No haptic return or skeletal hand input in the SteamVR driver.
- The phone ingress is one-client-at-a-time and uses unauthenticated TCP.
- Frame clock synchronization, color-space negotiation, adaptive bitrate, end-to-end latency metrics and haptic return are not implemented.
- Do not expose TCP 47780 to the public internet.


## Virtual PC headset requirement

The PC-side transport alone does not make a headset available to the PC runtime. The intended shared SteamVR path also needs a virtual HMD/controller driver and an IVRVirtualDisplay device to receive the final composited backbuffer. The driver package manifest groundwork is in pc-host/openvr-driver, but the actual driver DLL and pose/input implementation are not yet present. OpenXR games can use this route only when SteamVR is selected as the active OpenXR runtime. Native Oculus PC runtime applications need a separate runtime integration.
