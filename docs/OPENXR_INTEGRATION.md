# Native Quest OpenXR integration

The Quest companion now includes the Khronos Android OpenXR loader and a small JNI/C++ diagnostic probe.

## Current implementation

- Android Gradle Prefab is enabled for the OpenXR AAR.
- CMake links the native diagnostic library against `OpenXR::openxr_loader`.
- The Kotlin bridge passes the Android VM and application context to `xrInitializeLoaderKHR`.
- The probe enumerates runtime extensions, initializes the Android loader, creates an OpenXR instance, queries the HMD system and available view configurations, then destroys the instance. It also enables `XR_EXT_hand_tracking` at instance creation when the runtime advertises it.

## Current limitations

This is still not a functioning immersive renderer. The diagnostic creates an OpenXR instance and discovers the HMD system, but does not create a session, configure stereo swapchains, render frames, decode video, or sample head/controller/hand tracking. The existing companion screen remains a regular Android activity.

## Build and verify

Build `:quest-client:assembleDebug` with Android SDK 35, NDK and CMake 3.22.1 installed. Install the resulting APK on Quest 2, open the companion screen, and run **Probe Quest OpenXR Runtime**. Record the complete status text and any build error before proceeding to session creation.

The OpenXR loader must be initialized with the Android VM and application context before instance creation. Meta's Quest documentation requires Khronos loader 1.0.34 or newer; this project currently pins 1.1.65.
