# Monado Android runtime integration

## Pinned upstream source

AndroidVR Host vendors Monado as a Git submodule:

- Path: `third_party/monado`
- Upstream: https://gitlab.freedesktop.org/monado/monado.git
- Release: `v25.1.0`
- Pinned commit: `3b450e37b624f5edea366492ee2d267d673a35aa`
- License: preserve Monado's BSL-1.0 and all third-party license notices.

The pin is an immutable source snapshot. Do not update the submodule to a moving branch without reviewing Android target, driver, IPC and compositor changes.

## Existing upstream Android target

The Android runtime APK is the upstream Gradle project at:

`third_party/monado/`

Its installable runtime module is `src/xrt/targets/openxr_android`. The `outOfProcess` product flavor enables Monado's Android IPC service and builds both `openxr_monado` and `monado-service`. The manifest advertises the Khronos Android runtime service and the native library `libopenxr_monado.so`; this is the real loader-discovery mechanism, not an AndroidVR imitation.

Expected Android build requirements from the pinned upstream project:

- Android Gradle Plugin 8.6.0
- compile SDK 35, target SDK 31, minimum SDK 26
- Android NDK 26.3.11579264
- CMake 3.22.1
- Eigen 5.0.0; upstream downloads it during the build if no local Eigen CMake package is configured.

Build variant: `outOfProcessRelease` (Gradle task `assembleOutOfProcessRelease`). The resulting APK is a separate runtime package; it is not merged into the AndroidVR Host APK. AndroidIDE can open the nested `third_party/monado` Gradle project directly. The source-preparation command is `sh tools/prepare-monado.sh`; the separate build command, intentionally not run, is `sh tools/build-monado-runtime.sh`. Do not run the build until the source integration work is complete and the user authorizes it.

## What the upstream APK does and does not provide

Monado supplies the actual OpenXR API implementation, Android runtime discovery service, Binder IPC service, swapchain/compositor framework and Android application packaging.

The default Android device prober in this release is the Android sensor/Cardboard path. The upstream project documentation describes built-in phone IMU support as primarily 3DoF. A successful upstream APK build would therefore prove only that the base runtime packages; it would not prove Quest 6DoF, Quest controller input, stereo streaming or game compatibility.

## AndroidVR integration boundary

The phone host remains the application compute host. Quest remains the physical display, tracking and controller endpoint. The target data path is:

1. Quest companion samples head, eye, controller and hand data using Quest's OpenXR runtime.
2. AndroidVR Host validates and timestamps the sample, retaining the existing USB/Wi-Fi failover behavior.
3. A protected cross-package bridge transfers typed tracking/action data into the Monado runtime process. The current host-private `IRuntimeSession` Binder service is not that bridge and must not be advertised to third-party apps.
4. A custom Monado XRT device driver exposes the Quest-fed HMD and controller devices to Monado's OpenXR state tracker.
5. Monado's OpenXR client library runs in each native Android XR application process and connects to Monado's runtime service.
6. Application-submitted swapchain images enter Monado's compositor. The AndroidVR output bridge then transfers left/right images to the phone's MediaCodec encoder and the existing USB/Wi-Fi media transport.
7. Quest decodes the stream and presents it through its own OpenXR compositor.

## Required source integration tasks

These are deliberately not marked complete yet:

- [x] Add a first AndroidVR Quest head-pose injection patch to Monado's Android sensor HMD driver.
- Add Quest controller devices/actions, hand joints and haptic output interfaces to Monado's XRT driver layer.
- [x] Link the patched Android sensor driver into Monado's Android service library.
- [ ] Extend Monado's driver to consume Quest per-eye view configuration, controller poses/actions and hand joints.
- [x] Add a signature-protected AIDL service in the Monado runtime APK and a matching AndroidVR Host client for validated/recentered Quest head poses.
- [ ] Extend bridge validation and payloads to eye views, controllers, hand joints and haptics.
- [x] Convert host elapsed-realtime sample timestamps into Monado's monotonic clock domain for head-pose injection.
- [ ] Add pose history/interpolation and predicted samples at the requested OpenXR display time.
- Route Monado haptic output actions back to the Quest companion.
- [x] Add a protected Surface handoff from AndroidVR Host to Monado and prefer that Surface when Monado creates its Android compositor target.
- [x] Add a host H.264 encoder pipeline that exposes its input Surface to Monado and routes encoded frames through the existing USB/Wi-Fi transport.
- [ ] Verify Vulkan presentation to a MediaCodec input Surface, image ownership, GPU synchronization, format compatibility and failure recovery; no fallback compositor path is implemented yet.
- Register the runtime APK through the upstream Khronos Android runtime-broker service metadata. Do not ship placeholder metadata or a library name until the native library is present in the APK.
- Keep upstream source changes in a reviewable AndroidVR patch series or maintained fork; do not edit a checked-out submodule invisibly.

## Compatibility scope

This runtime integration targets native ARM64 Android OpenXR applications installed on the phone. It does not make Windows PCVR applications native Android apps. OpenVR and Oculus PC API support remain separate later compatibility targets and require an appropriate Windows-ABI environment.

## Verification gate

No build, test, emulator run, device test or GitHub Actions workflow has been started as part of this source-integration step. Once source integration is complete, build the Monado runtime APK and AndroidVR Host APK separately, install both on the phone, confirm the runtime broker lists Monado, and only then begin Quest transport/compositor verification.
