# Native Quest OpenXR integration

The Quest companion now contains a source-level immersive OpenXR renderer, not only a loader probe.

## Runtime and session

- Khronos Android OpenXR loader 1.1.65 is included through Prefab.
- Native code initializes the loader with the Android VM and Activity.
- The instance enables Android create-instance and OpenGL ES graphics extensions; hand tracking is enabled when the runtime advertises XR_EXT_hand_tracking.
- The native session queries OpenGL ES graphics requirements, creates an EGL/GLES context, creates a local reference space and view space, and handles session-state events.
- A primary stereo view configuration creates one color swapchain per eye.
- The frame loop calls xrWaitFrame, xrBeginFrame, xrLocateViews, acquires/waits/releases swapchain images, and submits an XrCompositionLayerProjection through xrEndFrame.

## Video presentation

The native renderer creates an OpenGL ES external texture and supplies its texture name to the Kotlin Activity. The Activity creates a SurfaceTexture/Surface and configures the H.264 decoder to render into that Surface. On each new decoded frame, SurfaceTexture supplies its transform matrix. The native renderer samples the left or right half of the packed side-by-side video into the corresponding OpenXR eye swapchain.

When no video frame is available, the renderer draws a moving diagnostic pattern. This proves only the source-level render path; it has not yet been compiled or displayed on a headset.

## Tracking and controllers

- Head pose is located from the OpenXR view space relative to the local reference space.
- XR_EXT_hand_tracking creates left and right hand trackers and samples every joint's position, orientation, radius and validity flags.
- The Oculus Touch interaction profile binds grip pose, trigger, squeeze, thumbstick, primary/secondary buttons, menu and thumbstick click.
- Samples are sent at approximately 30 Hz to the phone over Wi-Fi TCP 47779 or the ADB USB tunnel.

The current tracking packet includes OpenXR predicted display time. A synchronized phone/Quest clock-offset exchange and coordinate-space calibration are still required before using these samples for precision remote rendering.

## Important limitations

- No PC/game capture source is included in the Android app. It receives H.264 from the synthetic phone test chart or a future PC runtime bridge.
- The renderer uses a GLES pbuffer context and a simple full-screen shader; runtime-specific compositor requirements and frame pacing need hardware verification.
- Hand/controller availability depends on Quest runtime support, permissions and user settings.
- OpenVR and Oculus PC API support requires separate PC-side adapters and is not implemented in this Android client.

## Build

Build :quest-client:assembleDebug with Android SDK 36, JDK 17, NDK and CMake 3.22.1 installed. Run Probe Quest OpenXR Runtime for loader diagnostics or Start immersive OpenXR to request the native session. The latter has not yet been tested on Quest 2.
