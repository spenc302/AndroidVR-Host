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

The phone host runs Windows games locally under the planned Wine/Winlator compatibility environment and hosts the native XR runtime. Quest remains the physical display, tracking and controller endpoint. The target data path is:

1. Quest companion samples head, eye, controller and hand data using Quest's OpenXR runtime.
2. AndroidVR Host validates and timestamps the sample, retaining the existing USB/Wi-Fi failover behavior.
3. A signature-protected cross-package AIDL bridge transfers validated Quest head pose, per-eye FOV/resolution/frame period, both controller poses/action states and the host encoder Surface into the Monado runtime process. The host-private `IRuntimeSession` Binder service remains separate and is not advertised to third-party apps.
4. The pinned Android sensor HMD driver consumes Quest head pose and Quest view metadata when the device is created; phone IMU orientation remains the fallback. Quest controller samples now cross the AIDL/JNI boundary and are stored in the Android driver state, but they are not yet exposed as Monado XRT controller devices/actions. Hand joints are sampled by the Quest client but are not yet bridged into Monado.
5. Monado's OpenXR client library runs in each native Android XR application process and connects to Monado's runtime service.
6. Application-submitted swapchain images enter Monado's compositor. The patched Android compositor prefers the host's MediaCodec input Surface; the encoder sends its H.264 output through the existing USB/Wi-Fi media transport.
7. Quest decodes the packed-stereo stream and presents it through its own OpenXR compositor.

## Compositor output-surface bridge

The host's **Start Monado OpenXR output** action creates a `MediaCodec` H.264 encoder input `Surface`, then passes that `Surface` through the signature-protected Monado AIDL bridge. The runtime converts it to an `ANativeWindow`; the patched Android compositor prefers this AndroidVR window over the phone display or the ordinary client surface. The encoder output then follows the existing USB-preferred/Wi-Fi-standby media route.

This uses Monado's Vulkan Android window path rather than reading application swapchain images back to the CPU. Vulkan's Android surface extension accepts an `ANativeWindow` for buffer-queue consumers such as video encoders, and a successful `vkCreateAndroidSurfaceKHR` retains its own native-window reference until the Vulkan surface is destroyed. The same native window must not be used simultaneously by an EGL surface. <https://docs.vulkan.org/refpages/latest/refpages/source/VK_KHR_android_surface.html> <https://docs.vulkan.org/refpages/latest/refpages/source/vkCreateAndroidSurfaceKHR.html>

**Required order:** connect Quest tracking and wait for eye configuration; start Monado OpenXR output; then launch the OpenXR app. Close the OpenXR app before stopping the host video source so Monado destroys its Vulkan surface before the host releases the encoder window.

This is source integration only. Vulkan presentation to the phone's actual MediaCodec input surface, encoder size support, synchronization and frame cadence still require a future build and device verification. The host tries the Quest-recommended packed size first, then 2560×1440 and 1920×1080 encoder fallbacks.
## Required source integration tasks

The following source changes are present in the AndroidVR patch and host project. They have not been applied to a local Monado checkout or built:

- [x] Add Quest head-pose injection to Monado's Android sensor HMD driver, with a phone-IMU 3DoF fallback.
- [x] Pass Quest per-eye FOV, recommended resolution and display period into the Monado HMD driver at device creation.
- [x] Link the patched Android sensor driver into Monado's Android service library.
- [x] Add a signature-protected AIDL bridge service in the Monado runtime APK and matching AndroidVR Host client.
- [x] Convert host elapsed-realtime timestamps into Monado's monotonic clock domain.
- [x] Keep a bounded 32-sample Quest head-pose history and interpolate orientation/position for Monado's requested monotonic display timestamp (clamped to available samples; no future extrapolation).
- [x] Hand the host MediaCodec input Surface to Monado and prefer it when creating the Android compositor target.
- [x] Add the phone H.264 output pipeline and route its encoded frames through USB-preferred/Wi-Fi-standby transport.
- [x] Keep the upstream Khronos Android runtime service metadata and native library discovery; no placeholder runtime provider is added.
- [x] Keep all Monado modifications in a reviewable patch file with a preparation script.
- [ ] Apply the patch to the pinned submodule and confirm it applies cleanly.
- [ ] Build the Monado APK and verify that the Quest-fed HMD driver initializes correctly.
- [ ] Verify Vulkan presentation to the MediaCodec input Surface, encoder compatibility, GPU synchronization, frame pacing and recovery; no fallback compositor path is implemented yet.
- [x] Forward validated left/right controller poses, triggers, squeeze, thumbsticks and buttons across AIDL/JNI into Monado's Android driver state.
- [ ] Expose the stored Quest controller state as Monado XRT controller devices/actions.
- [ ] Bridge hand joints into Monado's hand-tracking device interface.
- [ ] Connect Monado haptic output to the Quest vibration route.
- [ ] Add bounded future pose prediction at the requested OpenXR display time; current history interpolation only uses samples already received.

## Application scope

Monado is the native Android XR runtime/compositor foundation. Windows game processes running under Wine/Winlator require a separate Windows-ABI OpenXR/OpenVR bridge; Monado's Android runtime is not directly loadable by those processes. The bridge-to-Monado IPC path remains to be implemented.

## Verification gate

No build, test, emulator run, device test or GitHub Actions workflow has been started as part of this source-integration step. Once source integration is complete, build the Monado runtime APK and AndroidVR Host APK separately, install both on the phone, confirm the runtime broker lists Monado, and only then begin Quest transport/compositor verification.
