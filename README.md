# AndroidVR Host

Android-first experimental PCVR host for Android phones and Meta Quest headsets.

## Current development snapshot

The repository now contains two Android applications:
- `app`: AndroidVR Host for the phone.
- `quest-client`: AndroidVR Client companion for Quest 2.

The v0.2 prototype implements a real TCP control-channel handshake over a shared Wi-Fi network. The phone listens on TCP port 47777; the Quest client connects using the phone's local IPv4 address. The host sends heartbeat messages and the Quest replies.

USB work is progressing in parallel through device-enumeration diagnostics and transport design. USB is not yet a working network/data tunnel.

## Build requirements

Phone-only build notes: see [docs/BUILD_ON_ANDROID.md](docs/BUILD_ON_ANDROID.md).


- JDK 17
- Android SDK Platform 35
- Android Gradle Plugin 8.9.2
- Gradle 8.11.1
- Android Studio or a compatible Android IDE

## Test the control channel

1. Build and install `app` on the RedMagic phone.
2. Build and sideload `quest-client` onto Quest 2.
3. Put both devices on the same trusted Wi-Fi network.
4. Open AndroidVR Host and start the Wi-Fi listener.
5. Read the phone's local IPv4 address shown in the dashboard.
6. Open AndroidVR Client on Quest and enter that address.
7. Connect. Both sides should report an active control channel.

Keep both applications open during this foreground-session prototype.

## Current limitations

This is not yet PCVR streaming. Stereo video, head/controller tracking, haptics, remote OpenXR, OpenVR/Oculus runtime adapters, Wine/Box64 and game compatibility remain future milestones. The Quest client is currently a regular Android companion APK, not an immersive OpenXR application.

The development TCP handshake does not yet authenticate peers or encrypt traffic. Use only a trusted private network and never expose port 47777 to the public internet.
