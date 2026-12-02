# Oculus PC API compatibility bridge

Target: applications using the Oculus PC API while running inside the phone's Winlator/Wine environment.

This adapter provides a compatibility shim for the API calls used by selected applications and maps them onto [the common XR session contract](../COMMON_SESSION.md). It is not the Oculus PC runtime, does not require an Oculus PC installation and does not connect to a desktop PC.

The API boundary is scaffolded from the beginning alongside OpenXR and OpenVR. The initial supported API subset will be selected from target games. This bridge is not implemented yet.
