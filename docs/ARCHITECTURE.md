# AndroidVR Host architecture

## Product goal

Run supported applications on the Android phone and use Quest 2 as the headset. The phone is the compute host; Quest is the stereo display, tracking and input endpoint. A desktop PC is not part of the product runtime.

## Device roles

### Android phone — application and XR host

- Runs Android-native host services and launches installed Android applications through the built-in app library.
- Native Android app launching does not require Winlator. A separate optional Wine/Winlator integration may be considered for selected Windows applications; it is not the default execution path.
- Hosts a started/bound connected-device foreground Binder/AIDL XR session coordinator. The current contract exposes lifecycle state, freshness-checked tracking, per-eye view metadata, normalized controller actions, yaw recenter/origin translation and haptic dispatch.
- The coordinator is not a Khronos OpenXR runtime, loader target or compositor. Monado v25.1.0 is now pinned as the Android runtime base, with its upstream Android runtime APK and broker metadata; AndroidVR's Quest-fed driver and output bridge remain to be integrated.
- OpenXR is the first runtime target. OpenVR and Oculus PC API compatibility are separate Windows-ABI targets, not native Android APIs.

### Meta Quest — headset client

- Runs the AndroidVR companion as a native Quest application.
- Uses the Quest's own OpenXR runtime for local display/compositor presentation.
- Presents received left/right eye images.
- Samples head pose, controllers and supported hand joints.
- Sends tracking/input to the phone and receives haptic/session commands.

The Quest's native OpenXR runtime is responsible for the physical headset. It is not the phone's application compatibility runtime.

## Application compatibility on Android

Native Android applications can be launched directly. Only applications designed for immersive rendering and supported by the eventual phone-side runtime can provide true VR scenes. The current mono MediaProjection path mirrors ordinary phone content to both eyes; it does not create stereoscopic output.

Selected Windows applications may be considered through a separate phone-side Wine/Winlator environment, subject to CPU translation, Windows API coverage, graphics translation, GPU driver capability, memory and per-application requirements. This is not a guarantee of universal PCVR support.

## Shared XR session design

The private Binder contract currently provides:
1. Application lifecycle state.
2. Validated Quest tracking samples with monotonic timestamps and explicit coordinate metadata.
3. Freshness-checked tracking-frame reads.
4. Per-eye FOV, recommended swapchain resolution and current per-eye pose reads.
5. Quest predicted display timestamp and period metadata, preserved with tracking/action snapshots.
6. Normalized left/right controller grip pose, trigger, squeeze, thumbstick and button states.
7. Yaw-only recenter and translation of head, eye, controller and hand-joint poses.
8. Haptic dispatch back to Quest.

The first OpenXR integration slice now forwards validated, recentered Quest head poses and per-eye FOV/resolution/frame-period data through a signature-protected AIDL service into Monado's Android HMD driver. The next work must add controller/action devices, then verify the new Monado compositor-to-MediaCodec Surface path on the phone. The private Binder contract alone cannot be advertised to the Khronos loader as a runtime.

## Rendering and media

Current sources: user-consented MediaProjection phone-screen mirror (mono 2D) and a synthetic packed-stereo diagnostic chart. True per-eye application rendering is not implemented.

1. The application renders or submits separate left/right eye images through a supported VR API.
2. The runtime adapter transfers submitted images into the shared capture path, preferring GPU resource sharing and using a bounded synchronized copy fallback when needed.
3. Android MediaCodec encodes stereo frames.
4. Wi-Fi or USB transports frames to Quest.
5. Quest decodes and presents the eyes through its native OpenXR compositor.

The synthetic stereo chart remains a diagnostic source only. MediaProjection provides mono 2D phone-screen mirroring, not real application stereo capture.

## Tracking and input loop

Quest -> phone at the OpenXR frame cadence: predicted display time/period, timestamped head pose, controller poses/buttons/triggers/sticks, hand joints, per-eye view poses/FOV/resolution and tracking validity.

Phone-side adapter -> application: freshness-checked tracking, view configuration and normalized action-state data are available through the internal session contract. A real OpenXR runtime must still implement API-level pose/view/action queries, host-side frame prediction, reference spaces and swapchains.

Application -> Quest: haptic events are routed. Recenter is currently applied by the phone-side session service to subsequent tracking reads.

## Transport

Wi-Fi and USB share the same logical media/control/tracking contract. Both are first-class paths. USB is preferred for video, while the Quest keeps its Wi-Fi media receiver connected as a standby path and only decodes Wi-Fi frames when recent USB video is absent. Transport selection must not change device roles.

The existing ADB USB tunnel is phone-hosted and full-duplex. Physical hub power and data behavior remain unverified.

## Performance and security

Stable 72 Hz presentation is a target, not a capability claim. Frame pacing, latency instrumentation, adaptive bitrate and audio transport remain future work.

The current development transport is not authenticated or encrypted. Keep it on a trusted private network until pairing and secure transport are implemented.
