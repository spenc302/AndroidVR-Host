# Building AndroidVR Host on Android

This project is intended to be editable and buildable from an Android device. Use an Android IDE that supports Kotlin DSL Gradle projects, Android Gradle Plugin 8.9.2, JDK 17 and Android SDK 35 (for example, a current AndroidIDE release that supports those versions).

## Import

1. Install/update the Android IDE and its JDK/SDK components.
2. Clone `https://github.com/spenc302/AndroidVR-Host` into the IDE's project workspace.
3. Open the repository root (the folder containing `settings.gradle.kts`).
4. Allow Gradle sync to complete. If the IDE asks for a Gradle version, use 8.11.1.
5. Install Android SDK Platform 35 and Build Tools through the IDE's SDK manager.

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

Transfer and sideload the Quest APK onto Quest 2. This is currently a normal Android companion app, not an immersive OpenXR application.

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

The current protocol is a development prototype without peer authentication or encryption. Do not expose TCP port 47777 to the public internet.
