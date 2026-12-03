# AndroidVR Host architecture

## Product goal

Run supported Windows games locally on an Android phone and use Quest 2 as the PCVR headset. The phone is the compute host; Quest is the stereo display, tracking and input endpoint. No separate desktop PC participates in the runtime.

The user-facing experience is a purpose-built Android gaming dashboard. It is not a Windows desktop environment and does not attempt to reproduce a desktop shell.

## Device roles

### Android phone — game and XR host

- Presents the native Android gaming dashboard for library management, launch and VR session control.
- Runs Windows games inside a phone-side Wine/Winlator compatibility environment with suitable ARM64 translation.
- Hosts library connectors for Steam and other supported storefronts. These provide access to games and launch metadata; they are not remote-PC streaming clients.
- Hosts the Quest-connected XR session, compositor, video encoder and USB/Wi-Fi transports.
- Hosts the Windows-facing OpenXR/OpenVR compatibility bridge needed by Windows game processes. This bridge must communicate with the native Android XR runtime; the Android runtime alone is not a Windows ABI runtime.

### Meta Quest — headset client

- Runs AndroidVR as a native Quest companion application.
- Uses Quest OpenXR for local display/compositor presentation.
- Presents received left/right eye images.
- Samples head pose, controllers and supported hand joints.
- Sends tracking/input to the phone and receives haptic/session commands.

The Quest's native OpenXR runtime is responsible for the physical headset. It is not the phone's game execution environment.

## Runtime layers

1. **Gaming shell (Android):** Native dashboard, game library, profiles, launch controls and session status. No desktop shell.
2. **Library integration:** Steam and other supported account/library sources, with per-library authentication and launch adapters.
3. **Windows execution:** Wine/Winlator plus ARM64 translation for Windows game binaries. Compatibility is per-game and cannot be assumed universally.
4. **Windows VR ABI:** Windows OpenXR loader/runtime interface and OpenVR compatibility as required by target games. These components translate Windows game calls into the phone-side XR session; they are not desktop-PC host code.
5. **Native XR runtime/compositor:** Monado Android runtime and AndroidVR driver/output integration.
6. **Quest transport/client:** Encoded stereo video to Quest; tracking, actions and haptics back to phone over USB or Wi-Fi.

## Critical process boundary

A Windows game running under Wine expects Windows ABI libraries and a Windows-facing XR runtime. Monado's Android runtime is a native Android implementation and cannot simply be loaded into that Windows process. AndroidVR therefore needs a Windows-ABI-facing runtime/loader bridge inside the compatibility environment and a defined IPC boundary to the native Android runtime service. Keep this distinction explicit in code, packaging and documentation.

## Rendering and media

The intended path is Windows game -> Windows graphics/VR compatibility -> phone GPU/compositor -> Android MediaCodec -> USB/Wi-Fi -> Quest decoder/compositor. The exact graphics interop path (Vulkan/DXVK translation, OpenXR swapchain ownership and encoder surface sharing) must be selected and implemented without assuming every game submits the same image layout.

Current sources include a synthetic packed-stereo diagnostic stream and a user-consented mono MediaProjection screen mirror. Neither is a working Windows-game capture path.

## Tracking and input loop

Quest -> phone: predicted display timing, timestamped head pose, controller poses/buttons/triggers/sticks, hand joints, per-eye view poses/FOV/resolution and validity.

Phone -> Windows game: Windows-facing OpenXR/OpenVR actions, poses, spaces and timing through the compatibility bridge.

Windows game -> Quest: rendered eye images and haptic events through the phone compositor and reverse control route.

## Transport

Wi-Fi and USB share the same logical media/control/tracking contract. Both are first-class paths. USB is preferred for video, while Wi-Fi remains a live standby path and takes over when USB video becomes stale. Transport selection must not change device roles.

The existing ADB USB tunnel is phone-hosted and full-duplex. Physical hub power and data behavior remain unverified.

## Performance and security

Stable 72 Hz presentation is a target, not a capability claim. Frame pacing, latency instrumentation, adaptive bitrate, audio transport, authenticated library credentials and secure transport remain future work.
