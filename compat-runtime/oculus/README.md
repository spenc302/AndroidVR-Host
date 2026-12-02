# Oculus PC API compatibility bridge

Target: selected Windows-ABI applications using the Oculus PC API while running on the phone through an optional Wine/Winlator compatibility environment.

This adapter provides a compatibility shim for the API calls used by selected applications and maps them onto [the common XR session contract](../COMMON_SESSION.md). It is not the Oculus PC runtime, does not require an Oculus PC installation and does not connect to a desktop PC.

The Oculus PC API is not a native Android application API. Its compatibility layer is separate from the native Android OpenXR path and depends on a suitable Windows-ABI execution environment. The API boundary is scaffolded in the shared design, but the bridge is not implemented yet.
