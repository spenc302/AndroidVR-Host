# OpenVR compatibility bridge

Target: selected Windows-ABI OpenVR applications running on the phone through an optional Wine/Winlator compatibility environment.

This adapter maps the required OpenVR device, pose, input, compositor and haptic behavior onto [the common XR session contract](../COMMON_SESSION.md). It is not a SteamVR driver and must not require a Windows PC or SteamVR installation.

OpenVR is not a native Android application API. Its compatibility layer is therefore separate from the native Android OpenXR path and depends on a suitable Windows-ABI execution environment. The API boundary is scaffolded in the shared design, but the bridge is not implemented yet.
