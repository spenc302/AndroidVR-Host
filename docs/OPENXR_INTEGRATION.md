# Native Quest OpenXR integration

The Quest companion contains a source-level immersive OpenXR renderer. This is the **headset client** path; it is separate from the OpenXR compatibility runtime that must eventually be loaded by applications executing on the Android phone.

## Runtime and session

- Khronos Android OpenXR loader 1.1.65 is included through Prefab.
- Native code initializes the loader with the Android VM and Activity.
- The instance enables Android create-instance and OpenGL ES graphics extensions; hand tracking is enabled when the runtime advertises XR_EXT_hand_tracking.
- The native session queries OpenGL ES graphics requirements, creates an EGL/GLES context, creates a local reference space and view space, and handles session-state events.
- A primary stereo view configuration creates one color swapchain per eye.
- The frame loop calls xrWaitFrame, xrBeginFrame, xrLocateViews, acquires/waits/releases swapchain images, and submits an XrCompositionLayerProjection through xrEndFrame.

## Video presentation

The native renderer creates an OpenGL ES external texture and supplies its texture name to the Kotlin Activity. The Activity creates a SurfaceTexture/Surface and configures the H.264 decoder to render into that Surface. On each new decoded frame, SurfaceTexture supplies its transform matrix. The native renderer samples the left or right half of the packed side-by-side video into the corresponding OpenXR eye swapchain.

When no video frame is available, the renderer draws a moving diagnostic pattern. AVRM eye-layout 2 selects packed stereo halves; eye-layout 1 sends mono screen content to both eyes with aspect-ratio letterboxing. This proves only the source-level render path; it has not yet been compiled or displayed on a headset.

## Tracking and controllers

- Head pose is located from the OpenXR view space relative to the local reference space.
- XR_EXT_hand_tracking creates left and right hand trackers and samples every joint's position, orientation, radius and validity flags.
- The Oculus Touch interaction profile binds grip pose, trigger, squeeze, thumbstick, primary/secondary buttons, menu and thumbstick click.
- Samples are sent at approximately 30 Hz to the phone over Wi-Fi TCP 47779 or the ADB USB tunnel.

The current tracking packet includes OpenXR predicted display time. A synchronized phone/Quest clock-offset exchange and coordinate-space calibration are still required before using these samples for precision application rendering.

## Architecture distinction

The Quest's OpenXR runtime drives the physical headset display and obtains headset/controller/hand tracking. It does not execute applications on the phone. The phone requires its own Android OpenXR runtime library, runtime discovery/broker registration and shared session/compositor path to expose Quest poses/actions and receive submitted eye images. The Android Host app's current private Binder service is only an internal prototype and is not the client-facing OpenXR runtime.

## Current limitations

- No application currently supplies true per-eye frames. Built-in sources are the synthetic stereo chart and the user-consented mono MediaProjection phone-screen mirror.
- The phone-side native Android OpenXR runtime library and Android runtime discovery/broker registration are not implemented. The current app-private Binder service stores validated tracking samples and dispatches haptic requests, but is not a client-facing runtime.
- The renderer uses a GLES pbuffer context and an aspect-aware GLES shader; runtime-specific compositor requirements and frame pacing need hardware verification.
- Monado is the leading integration candidate rather than reimplementing the OpenXR API from scratch. It has an Android APK/runtime target and an Android Binder/AIDL service, but its built-in phone IMU driver is primarily 3DoF. AndroidVR would still need a Quest-fed device driver and a compositor output path that reaches the phone's MediaCodec encoder. See [Monado's Android overview](https://monado.freedesktop.org/) and [its Android IPC design](https://monado.pages.freedesktop.org/monado/ipc-design.html).
- Hand/controller availability depends on Quest runtime support, permissions and user settings.

## Build

Build :quest-client:assembleDebug with Android SDK 36, JDK 17, NDK and CMake 3.22.1 installed. Run Probe Quest OpenXR Runtime for loader diagnostics or Start immersive OpenXR to request the native session. The latter has not yet been tested on Quest 2.
