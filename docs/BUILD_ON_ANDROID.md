# Building AndroidVR Host on Android

This repository targets AGP 9.4.0, Kotlin 2.4.20, Gradle 9.6.0, JDK 17 and Android SDK 36. The Quest companion pins Android NDK 28.2.13676358 and CMake 3.22.1 for native OpenXR/GLES code. The phone host includes a MediaProjection foreground service for optional user-approved 2D screen mirroring; Android displays a system screen-sharing consent prompt and an ongoing notification. The project opts out of AGP's built-in Kotlin and new DSL because it applies the external Kotlin Android plugin explicitly.

## Import and sync

1. Install/update an Android IDE with JDK 17 support.
2. Clone https://github.com/spenc302/AndroidVR-Host.
3. Open the repository root (the folder containing settings.gradle.kts).
4. Install Android SDK Platform 36 and Build Tools through the SDK manager.
5. Install Android NDK 28.2.13676358 and CMake 3.22.1.
6. Use Gradle 9.6.0 when prompted. The repository pins this version in gradle/wrapper/gradle-wrapper.properties. If your mobile IDE cannot launch a wrapper because wrapper launcher files are not present, select its installed Gradle 9.6.0 distribution for project sync and task execution.
7. Allow Maven Central dependencies to download, including Khronos OpenXR 1.1.65, Kadb Android 2.1.5 and coroutines 1.11.0.

## Build phone host

Run :app:assembleDebug.

Expected APK: app/build/outputs/apk/debug/app-debug.apk.

Install on the RedMagic phone.

## Build Quest companion

Run :quest-client:assembleDebug.

Expected APK: quest-client/build/outputs/apk/debug/quest-client-debug.apk.

Sideload onto Quest 2. The app provides a 2D diagnostic preview, an immersive OpenXR headset session, mono screen-mirror and packed-stereo video decoding, head/controller/hand sampling, haptic output and a USB tunnel listener. These source paths have not yet been built or device-tested.

## Wi-Fi bring-up

1. Connect phone and Quest to the same trusted Wi-Fi network.
2. On phone choose Wi-Fi and tap Start selected transport.
3. Note the phone IP and confirm ports 47777, 47778 and 47779 are listening.
4. Choose Mirror phone screen to Quest for 2D phone mirroring, or Start stereo test stream for synthetic stereo diagnostics.
5. On Quest enter the phone IP and use Connect video preview (2D) or Start immersive OpenXR.

## USB bring-up

1. Open AndroidVR Client on Quest first and wait for the USB tunnel listener status.
2. Connect Quest as the downstream USB device; the RedMagic phone remains the USB host.
3. Enable Quest Developer Mode and USB debugging.
4. On phone tap Connect Quest over USB (ADB).
5. Approve Android USB access on the phone and Allow USB debugging on Quest.
6. Wait for ADB authentication and the forwarded tunnel connection.
7. Choose Mirror phone screen to Quest for 2D mirroring, or Start stereo test stream, then Start immersive OpenXR on Quest.

The ADB private key is stored in the phone app's private files directory. Only authorize a trusted phone.

## Important scope note

These APKs currently prove only the phone-to-Quest transport and Quest display-client source paths. They do not yet launch Windows PCVR games on Android. The shared XR service currently provides only app lifecycle, validated tracking storage and haptic dispatch. The native Android Monado runtime integration is present as source patches but has not been applied/built/verified. Real Windows-game execution, Steam/other library integration, a Windows-ABI OpenXR bridge, OpenVR compatibility where required, and real per-eye game-image submission are not implemented. These Windows-facing components are required parts of the target product, not optional desktop-PC support. See [ANDROID_HOST_RUNTIME.md](ANDROID_HOST_RUNTIME.md) and [WINDOWS_GAMING_RUNTIME.md](WINDOWS_GAMING_RUNTIME.md). A separate Windows PC is not part of the intended runtime architecture.

## Source-only status

Do not assume a successful APK exists yet. The first build may reveal Kotlin/Gradle/NDK integration issues; capture the complete Gradle output before making follow-up changes. No GitHub Actions workflow has been run for this update.
