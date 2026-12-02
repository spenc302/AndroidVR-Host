# PC capture and encoding implementation plan

This document separates the shared PC pipeline from the three runtime-specific capture mechanisms. It is a source-development checklist, not a claim that the adapters are already implemented.

## Shared pipeline

1. Runtime adapter obtains a stereo compositor image without modifying the application's submitted image.
2. Graphics adapter copies the two eye images into an owned packed side-by-side frame.
3. Encoder converts the packed frame to H.264 and emits codec configuration before dependent access units.
4. A bounded queue decouples compositor timing from socket writes.
5. AvrmClient sends AVRM frames and receives Quest tracking/control over AVTR.

FrameQueue.h is the bounded queue implementation. It owns encoded bytes, drops stale ordinary frames under pressure, and protects keyframes/codec configuration where possible. Runtime callbacks must never wait for network I/O.

## OpenVR / SteamVR

The primary SteamVR path is now an in-process driver, not a mirror-texture sidecar. The driver registers a virtual HMD and controllers, then implements IVRVirtualDisplay to receive the final composited backbuffer. The earlier GetMirrorTextureD3D11 helper remains an experimental sidecar/diagnostic path.

Official interface: https://github.com/ValveSoftware/openvr/blob/master/headers/openvr.h

## OpenXR

Use a Windows OpenXR API layer, registered through the OpenXR loader layer manifest. The layer must negotiate the loader interface, forward all unhandled calls, track swapchain handles and graphics bindings, and intercept frame submission. A first implementation should explicitly support D3D11 only and reject unsupported graphics bindings cleanly.

Important limitation: xrEndFrame describes submitted composition layers, not a universal final compositor mirror. A layer must retain the application's swapchain image references safely and copy the relevant eye images before they can be reused. Array swapchains, projection sub-images, image rectangles, multiple layers and alpha composition need deliberate handling. Do not assume every OpenXR application uses one side-by-side texture.

Khronos rendering/swapchain specification: https://github.com/KhronosGroup/OpenXR-Docs/blob/main/specification/sources/chapters/rendering.adoc

## Oculus PC

Use the Oculus PC SDK mirror-texture path for the active session, copy the left/right mirror image into owned graphics resources, then release the SDK mirror texture according to the SDK lifetime rules. Keep this adapter behind a separate optional SDK build flag because the SDK headers and runtime are not part of the common transport project.

## Encoding

The initial Windows encoder target is Media Foundation H.264 with hardware transforms preferred and a software fallback. The adapter must:
- negotiate a supported even packed width and height;
- emit SPS/PPS codec configuration before dependent frames;
- mark IDR frames as keyframes;
- respond to request_keyframe control messages;
- use monotonic presentation timestamps;
- expose encoder failures and device removal to the host state machine.

A later hardware-specific encoder can replace Media Foundation without changing AVRM transport.

## Threading and ownership

- Runtime/compositor callbacks only acquire/copy or enqueue work; never send TCP packets there.
- Every queued frame owns its bytes or graphics resource references.
- Release OpenVR/Oculus mirror resources on the documented owning API path.
- Stop capture before destroying the graphics device or encoder.
- On resolution changes, drain/recreate the encoder and send new codec configuration followed by an IDR frame.

## Current implementation boundary

The transport client, bounded frame queue, tracking parser, Media Foundation encoder source and initial SteamVR virtual driver source are present. Build validation, shared-texture adapter/device selection, capture timing, haptics, skeletal hands, audio, authentication, adaptive bitrate and clock synchronization remain. No build or hardware test has been run as part of this source work.


## Essential SteamVR virtual-device layer

A capture-only sidecar is not enough when the PC has no headset connected. The PC runtime must first expose a virtual HMD and controllers so VR applications can start and receive Quest tracking. The intended common PC path is a SteamVR driver that registers:
- a virtual HMD and left/right controller devices through IServerTrackedDeviceProvider;
- head/controller poses and controller input through IVRServerDriverHost and IVRDriverInput;
- a virtual display redirect implementing IVRVirtualDisplay, which receives the final composited backbuffer.

The SteamVR driver source, manifest, input profile, settings and packaging script are in pc-host/openvr-driver. It has not been built or validated. The first implementation maps head/controller poses and basic Touch buttons, triggers, grip and thumbstick; haptics and skeletal hands remain.

OpenXR applications can use this route when SteamVR is selected as their active OpenXR runtime. This is not the same as supporting every native OpenXR runtime. Native Oculus PC applications still need a distinct Oculus runtime/device integration; the mirror readback helper only accepts an existing application-owned session.
