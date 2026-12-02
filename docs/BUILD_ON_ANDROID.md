# Building AndroidVR Host on Android

This project is intended to be editable and buildable from an Android device. Use an Android IDE that supports Kotlin DSL Gradle projects, Android Gradle Plugin 8.9.2, JDK 17 and Android SDK 35.

## Import

1. Install/update the Android IDE and its JDK/SDK components.
2. Clone `https://github.com/spenc302/AndroidVR-Host` into the IDE's project workspace.
3. Open the repository root (the folder containing `settings.gradle.kts`).
4. Allow Gradle sync to complete. If the IDE asks for a Gradle version, use 8.11.1.
5. Install Android SDK Platform 35 and Build Tools through the IDE's SDK manager.
6. Install Android NDK and CMake 3.22.1 through SDK Tools; the Quest module builds native C++ OpenXR code.
7. Allow Maven Central dependencies to download, including Kadb and Kotlin coroutines.

## Build the phone host

Run `:app:assembleDebug`.

Expected APK: `app/build/outputs/apk/debug/app-debug.apk`.

Install that APK on the RedMagic 8S Pro+.

## Build the Quest companion

Run `:quest-client:assembleDebug`.

Expected APK: `quest-client/build/outputs/apk/debug/quest-client-debug.apk`.

Transfer and sideload the Quest APK onto Quest 2. The companion Activity currently provides control connection, a 2D packed-stereo video preview and an OpenXR runtime probe; it does not yet start an immersive session.

## First Wi-Fi control and video test

1. Connect phone and Quest to the same trusted Wi-Fi network.
2. Open AndroidVR Host on the phone and choose **Wi-Fi**.
3. Tap **Start selected transport**.
4. Note the phone IPv4 address shown in the dashboard.
5. Tap **Start stereo test stream** on the phone.
6. Open AndroidVR Client on Quest and enter the phone address.
7. Tap **Connect to AndroidVR Host** to verify the control handshake.
8. Tap **Connect video receiver** to open the packed-stereo preview.

The test chart is a diagnostic source, not a PC/game capture source or immersive renderer. The control protocol and media socket are unauthenticated and unencrypted; use only a trusted private network and do not expose either port publicly.

## First USB ADB probe

1. Enable Developer Mode and USB debugging for Quest 2.
2. Connect the Quest through the downstream USB-A port on the hub. The phone remains the USB host through the hub's built-in USB-C lead.
3. Open AndroidVR Host and tap **Connect Quest over USB (ADB)**.
4. Approve the Android USB access prompt on the phone.
5. Approve the separate RSA debugging authorization prompt in the Quest.
6. A successful probe reports the Quest model and `ANDROIDVR_USB_OK`.

This confirms ADB USB access only. The persistent USB control/media tunnel is not implemented yet.

## OpenXR diagnostics

On Quest, open AndroidVR Client and tap **Probe Quest OpenXR Runtime**. A successful result should report that an OpenXR runtime instance was created and destroyed and should identify the HMD system. This diagnostic does not prove session creation, stereo rendering, or hand tracking. Record the complete status text and any build error before further changes.
