# Android-native OpenXR runtime

Target: native Android OpenXR applications installed on the phone (ARM64). This is the first phone-side application API target and does not require Winlator or a Windows PC.

The eventual implementation must be a real OpenXR runtime shared library loaded by the Khronos Android OpenXR loader inside each client application's process. Android runtime discovery is not a Linux-style `active_runtime.json` lookup: the loader queries the Khronos runtime-broker ContentProvider (`org.khronos.openxr.runtime_broker` or the system broker), which finds runtime APK services advertising `org.khronos.openxr.OpenXRRuntimeService` and metadata such as `org.khronos.openxr.OpenXRRuntime.SoFilename` and `MajorVersion`. See the [Khronos Android loader specification](https://github.com/KhronosGroup/OpenXR-SDK-Source/blob/main/specification/loader/runtime.adoc). The app-private Binder service currently in AndroidVR Host is only an internal control-plane foundation; it is non-exported and is not yet the cross-application runtime service.

Monado v25.1.0 is now pinned at `third_party/monado` as the runtime base. Its `src/xrt/targets/openxr_android` out-of-process APK provides the native OpenXR runtime, Khronos Android runtime-service metadata, and Monado's Android Binder/AIDL client service. Its default Android sensor driver is primarily a 3DoF Cardboard path; it is not yet the AndroidVR Quest-fed 6DoF runtime. AndroidVR must add a Quest device driver, protected tracking/action bridge, haptic return path and compositor-to-MediaCodec output sink. The app-private AndroidVR Binder service is not exposed as an OpenXR runtime.

The exact upstream pin, Android build variant, patch application and remaining integration work are documented in [docs/MONADO_INTEGRATION.md](../../docs/MONADO_INTEGRATION.md).\n\nInitial end-to-end slice:
- implement the OpenXR runtime entry points and loader/runtime negotiation;
- register and expose the runtime through the Android runtime discovery/broker path;
- expose virtual HMD/system properties and stereo view configuration;
- provide predicted frame timing and Quest-derived view/space poses;
- map basic action sets and controller states;
- create swapchains and define submitted eye-image ownership/synchronization;
- submit eye images into the phone-side Android capture/encoder path.

The Quest companion's native OpenXR runtime remains responsible for the physical headset display and tracking. The phone-side runtime is a separate runtime for applications executing on the phone.

A Windows-ABI OpenXR application inside Wine would be a separate later compatibility target; it is not the baseline OpenXR implementation. This bridge is not implemented yet.
