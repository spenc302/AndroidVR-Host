# AndroidVR Host

Android-first experimental PCVR host for Android phones and Meta Quest headsets.

## v0.1 scope

This is an architecture and Android dashboard scaffold, not yet a functioning PCVR streamer. It establishes the app shell, transport interfaces, protocol draft, and compatibility boundaries.

The Android phone is the execution/rendering host. The Quest runs a companion client and uses its own native runtime/compositor. Windows games and legacy VR APIs are later milestones.

## Build

Open in Android Studio or a compatible Android IDE with JDK 17, Android SDK Platform 35, Android Gradle Plugin 8.9.2 and Gradle 8.11.1.

## Current limitations

Wi-Fi and USB transports are interface stubs. Video, tracking, controller forwarding, remote OpenXR, Wine/Box64 and game compatibility are not implemented yet. The dashboard must not be mistaken for a working headset connection.
