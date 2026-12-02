# Building AndroidVR Host on Android

This project is intended to be editable and buildable from an Android device. Use an Android IDE that supports Kotlin DSL Gradle projects, Android Gradle Plugin 8.9.2, JDK 17 and Android SDK 35 (for example, a current AndroidIDE release that supports those versions).

## Import

1. Install/update the Android IDE and its JDK/SDK components.
2. Clone `https://github.com/spenc302/AndroidVR-Host` into the IDE's project workspace.
3. Open the repository root (the folder containing `settings.gradle.kts`).
4. Allow Gradle sync to complete. If the IDE asks for a Gradle version, use 8.11.1.
5. Install Android SDK Platform 35 and Build Tools through the IDE's SDK manager.
6. Install Android NDK and CMake 3.22.1 through SDK Tools; the Quest module builds native C++ OpenXR code.

## Build the phone host

Run the Gradle task:

```text
:app:assembleDebug
```

Expected APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Install that APK on the RedMagic 8S Pro+.

## Build the Quest companion

Run:

```text
:quest-client:assembleDebug
```

Expected APK:

```text
quest-client/build/outputs/apk/debug/quest-client-debug.apk
```

Transfer and sideload the Quest APK onto Quest 2. The companion Activity is still a diagnostic/control screen; it can probe the native OpenXR runtime, but it does not yet start an immersive session.

## If Gradle sync fails

- Confirm JDK 17 is selected.
- Confirm Gradle 8.11.1 is selected.
- Confirm Android SDK Platform 35 is installed.
- Check that the IDE supports Android Gradle Plugin 8.9.2 and Kotlin 2.0.21.
- Do not change SDK or plugin versions just to silence an error; capture the complete sync/build log first.

## First connection test

1. Connect phone and Quest to the same trusted Wi-Fi network.
2. Open AndroidVR Host on the phone and choose **Wi-Fi**.
3. Tap **Start selected transport**.
4. Note the phone IPv4 address shown in the dashboard.
5. Open AndroidVR Client on Quest and enter the phone address.
6. Tap **Connect to AndroidVR Host**.
7. Confirm both apps report an active control channel.

The host starts control TCP 47777 and media TCP 47778. The media socket currently has no authentication and is not yet connected to a live encoder feed. The control protocol is also unauthenticated and unencrypted. Use only a trusted private network and do not expose either port to the public internet.

## OpenXR and media diagnostics

On Quest, open AndroidVR Client and tap **Probe Quest OpenXR Runtime**. A successful result should report that an OpenXR runtime instance was created and destroyed and should identify the HMD system. This diagnostic does not prove session creation, stereo rendering, or hand tracking. Record the complete status text and any build error before further changes.

The codec adapters are not wired to a renderer yet. Do not expect the media port to display video until a phone-side stereo renderer feeds the encoder and the Quest has an OpenXR-backed output Surface.
