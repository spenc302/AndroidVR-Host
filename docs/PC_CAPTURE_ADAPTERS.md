# Legacy experiment: PC capture adapters

> **Deprecated for the product goal.** This document described Windows-PC capture adapters for a separate PC streaming host. AndroidVR Host is intended to execute supported PCVR applications on the phone; it must not depend on a desktop PC, SteamVR driver, Windows Media Foundation or Oculus PC runtime.

The old Windows capture/driver source is retained under `pc-host/` for reference. It is not the active implementation plan.

The current plan is [Android-hosted PCVR runtime](ANDROID_HOST_RUNTIME.md):
- Run selected Windows games inside the phone's compatibility environment.
- Load OpenXR/OpenVR/Oculus API compatibility bridges inside that environment.
- Feed one shared AndroidVR XR session service with Quest tracking and input.
- Capture the game's eye images on the phone and encode them with Android-native MediaCodec.
- Send video over Wi-Fi or the phone-host USB tunnel to the Quest client.
