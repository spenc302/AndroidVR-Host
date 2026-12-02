# Native Quest OpenXR integration

The Quest companion includes the Khronos Android OpenXR loader and a small JNI/C++ diagnostic probe.

## Current implementation

- Android Gradle Prefab is enabled for the OpenXR AAR.
- CMake links the native diagnostic library against `OpenXR::openxr_loader`.
- The Kotlin bridge passes the Android VM and Activity context to `xrInitializeLoaderKHR`.
- The probe enumerates runtime extensions, initializes the Android loader, creates an OpenXR instance, queries the HMD system and available view configurations, then destroys the instance.
- `XR_EXT_hand_tracking` is enabled at instance creation when the runtime advertises it.
- The Quest manifest declares `com.oculus.permission.HAND_TRACKING` and the optional `oculus.software.handtracking` feature, as required by Meta's hand-tracking documentation.

## Current limitations

This is still not a functioning immersive renderer. The diagnostic creates an OpenXR instance and discovers the HMD system, but does not create a session, configure stereo swapchains, render frames, decode video, or sample head/controller/hand tracking. The existing companion screen remains a regular Android activity. Enabling the hand-tracking permission and extension does not itself produce joint data; trackers must be created and sampled during a live OpenXR session.

## Build and verify

Build `:quest-client:assembleDebug` with Android SDK 35, NDK and CMake 3.22.1 installed. Install the resulting APK on Quest 2, open the companion screen, and run **Probe Quest OpenXR Runtime**. Record the complete status text and any build error before proceeding to session creation.

The OpenXR loader must be initialized with the Android VM and application context before instance creation. The project currently pins Khronos loader 1.1.65.
