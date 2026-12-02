# AndroidVR Host architecture

## Product goal

Run supported PCVR applications on the Android phone and use the Quest 2 as the headset. A desktop Windows PC is not part of the intended runtime path.

The phone is the compute host. The Quest is the display, tracking and input endpoint. Develop USB and Wi-Fi together; the phone remains USB host and the Quest remains the downstream USB device.

## Device roles

### Android phone — game and runtime host

- Runs the selected compatibility environment for supported Windows applications.
- Hosts the shared AndroidVR XR session service.
- Provides OpenXR, OpenVR and Oculus PC API compatibility bridges to applications running inside the compatibility environment.
- Receives Quest tracking and input.
- Obtains stereo eye images from the running application, encodes them with Android-native media facilities and sends them to Quest.

### Meta Quest — headset client

- Runs the AndroidVR companion as a native Quest application.
- Uses the Quest's own OpenXR runtime for its local display/compositor session.
- Presents received left/right eye images.
- Samples head pose, controllers and supported hand joints.
- Sends tracking and input back to the phone.

The Quest OpenXR loader/runtime integration is for the headset client. It does not provide the phone with a Windows PCVR runtime.

## PC application compatibility on Android

The target is supported Windows PCVR software running on the phone through an Android compatibility environment (for example, Wine/Winlator with Box64/Box86 and a suitable graphics translation path).

This is a substantial compatibility project, not a guaranteed ability to run every PC game. CPU instruction translation, Windows API coverage, graphics translation, GPU driver capabilities, memory use and individual game protections/requirements all affect compatibility.

## Shared XR runtime design

Do not build three separate streaming products. Build one AndroidVR session service and expose it through API-specific adapters:

1. **OpenXR compatibility bridge** — first priority. Presents a virtual HMD and controllers to an OpenXR application running inside the phone's compatibility environment; obtains poses/actions from Quest and routes submitted eye images to the phone capture/encode pipeline.
2. **OpenVR compatibility bridge** — maps the OpenVR device, pose, action and compositor concepts onto the same session service.
3. **Oculus PC API compatibility bridge** — maps the supported Oculus PC API surface onto the same service. This is a compatibility shim, not an Oculus runtime or an Oculus PC installation.

All three adapter boundaries are designed from the beginning and share the same session, tracking, input, timing and frame-submission contracts. OpenXR is the first complete vertical slice, while OpenVR and Oculus PC API compatibility are scaffolded against the same common service rather than postponed as unrelated designs.

The bridges must execute where the game can load them (inside the phone's compatibility environment). They must not depend on a remote Windows PC, SteamVR installation, Windows Media Foundation, or a physical PC headset.

Monado is a possible source of OpenXR runtime/service ideas and should be evaluated before implementing a new runtime from scratch. Its Android runtime is real, but its documented built-in smartphone tracking path is primarily 3DoF; Quest-supplied 6DoF tracking and external headset presentation still need integration. See [Monado's requirements](https://monado.freedesktop.org/getting-started.html).

## Rendering and media

1. The game renders separate left/right eye images through its VR API.
2. The compatibility bridge exposes submitted eye images to a common capture path. Prefer GPU resource sharing; use a controlled copy/readback fallback when sharing is unavailable.
3. Android-native MediaCodec encodes stereo frames.
4. Wi-Fi or USB carries frames to Quest.
5. Quest decodes and presents the two eyes through its native OpenXR compositor.

The synthetic stereo chart remains a diagnostic source. It is not the real-game capture path.

## Tracking and input loop

Quest -> phone: head pose, controller pose/buttons/triggers/sticks, hand joints and timestamps.

Phone -> game: the active API adapter answers pose, view, action and input queries using the latest valid Quest sample and predicted display timing. Coordinate transforms, clock synchronization, prediction and stale-sample handling are required before precision use.

Haptic events from the game must travel in the reverse direction to Quest.

## Transport

Wi-Fi and USB share the same logical media/control/tracking contract. Both are first-class paths, and transport selection must not change device roles.

The existing ADB USB tunnel is phone-hosted and full-duplex. Its physical hub/power behavior still requires verification.

## Legacy PC experiment

`pc-host/`, the Windows SteamVR driver and PC runtime capture code are retained as an isolated experiment only. They are not dependencies, milestones or the intended way to run games. Do not add new product features to that path unless the user explicitly changes the goal.

## Performance and security

Initial target: stable 72 Hz presentation with quality scaling, frame pacing and latency instrumentation. This is a target, not a capability claim.

The current development transport is not authenticated or encrypted. Keep it on a trusted private network until pairing and secure transport are implemented.
