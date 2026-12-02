# OpenVR compatibility bridge

Target: OpenVR applications running inside the phone's Winlator/Wine environment.

This adapter maps the required OpenVR device, pose, input, compositor and haptic behavior onto [the common XR session contract](../COMMON_SESSION.md). It is not a SteamVR driver and must not require a Windows PC or SteamVR installation.

The API boundary is scaffolded from the beginning alongside OpenXR and Oculus PC API. Its first supported interface subset will be selected from target games. This bridge is not implemented yet.
