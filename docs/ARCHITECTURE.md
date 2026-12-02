# AndroidVR Host architecture

## Product goal

Run supported VR applications on the Android phone and use Quest 2 as the headset. The phone is the compute host; Quest is the stereo display, tracking and input endpoint. A desktop PC is not part of the product runtime.

## Device roles

### Android phone — application and XR host

- Runs Android-native host services and launches installed Android applications through the built-in app library.
- Native Android app launching does not require Winlator. A separate optional Wine/Winlator integration may be considered for selected Windows applications; it is not the default execution path.
- Hosts an app-private Binder/AIDL XR session service. The current slice handles application lifecycle state and latest Quest tracking data; it is not yet a complete OpenXR runtime or compositor.
- Native Android OpenXR is the first runtime target. OpenVR and Oculus PC API compatibility are separate Windows-ABI targets and are not native Android APIs.
- Receives Quest tracking and input, and forwards haptic commands. Application-facing poses/actions, real per-eye image capture and encoding integration remain to be implemented.

### Meta Quest — headset client

- Runs the AndroidVR companion as a native Quest application.
- Uses the Quest's own OpenXR runtime for local display/compositor presentation.
- Presents received left/right eye images.
- Samples head pose, controllers and supported hand joints.
- Sends tracking/input to the phone and receives haptic/session commands.

The Quest's native OpenXR runtime is responsible for the physical headset. It is not the phone's application compatibility runtime.

## Application compatibility on Android

Selected Windows PCVR applications may be run on the phone through its existing Wine/Winlator environment, subject to CPU translation, Windows API coverage, graphics translation, GPU driver capability, memory and per-application requirements. This is a target, not a guarantee of universal game support.

## Shared XR session design

Build one session service with API-specific adapters:
1. OpenXR compatibility adapter.
2. OpenVR compatibility adapter.
3. Oculus PC API compatibility adapter.

All adapters share session lifecycle, views, predicted timing, tracking, input, haptics, frame submission and transport. The Android host now exposes a private Binder/AIDL control boundary within its application. GPU resource sharing and the native OpenXR runtime entry point remain separate implementation tasks. Adapters must not require a remote PC, SteamVR installation or Oculus PC runtime.

## Rendering and media

Current usable source: a user-consented MediaProjection phone-screen mirror (mono 2D) or a synthetic packed-stereo diagnostic chart. True per-eye app rendering is still the target, not implemented.

1. The application renders or submits separate left/right eye images through its supported VR API.
2. The adapter transfers submitted images into the shared capture path, preferring GPU resource sharing and using a bounded synchronized copy fallback when needed.
3. Android MediaCodec encodes stereo frames.
4. Wi-Fi or USB transports frames to Quest.
5. Quest decodes and presents the eyes through its native OpenXR compositor.

The synthetic stereo chart remains a diagnostic source only. User-consented MediaProjection provides a mono 2D phone-screen mirror, not a real application stereo capture path.

## Tracking and input loop

Quest -> phone: timestamped head pose, controller poses/buttons/triggers/sticks, hand joints and tracking validity.

Phone -> application: the active API adapter answers view, pose and action queries using the latest valid Quest sample and predicted display timing. Coordinate transforms, clock synchronization, prediction and stale-sample handling are required.

Application -> Quest: haptic events, recenter and supported session commands.

## Transport

Wi-Fi and USB share the same logical media/control/tracking contract. Both are first-class paths. Transport selection must not change device roles.

The existing ADB USB tunnel is phone-hosted and full-duplex. Physical hub power and data behavior remain unverified.

## Performance and security

Initial target: stable 72 Hz presentation with quality scaling, frame pacing and latency instrumentation. This is a target, not a capability claim.

The current development transport is not authenticated or encrypted. Keep it on a trusted private network until pairing and secure transport are implemented.
