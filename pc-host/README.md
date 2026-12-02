# AndroidVR PC runtime bridge

This is the PC-side transport boundary for a future Windows capture companion. It is deliberately separate from the Android APKs.

## Implemented here

- A cross-platform C++ AVRM client that connects to the phone's TCP 47780 ingress.
- A reverse AVTR reader with separate callbacks for Quest tracking samples and phone control requests such as keyframe requests.
- A versioned JSON handshake identifying one of three runtime backends: openxr, openvr or oculus_pc.
- Big-endian AVRM H.264 packed-stereo packet framing.
- A RuntimeCaptureAdapter interface for runtime-specific capture/encoding modules.

## Not implemented here

The actual OpenXR, OpenVR/SteamVR and Oculus PC SDK capture adapters are not implemented. Each requires its corresponding PC runtime/SDK integration and a way to obtain the game's stereo compositor output. The Android Quest client cannot implement these PC APIs on its own.

A future Windows adapter must implement RuntimeCaptureAdapter, obtain the runtime's stereo image, encode H.264, and pass complete access units to AvrmClient. The phone then forwards those frames to Quest over Wi-Fi media or the ADB USB tunnel.

## Build

Configure this folder with CMake 3.22 or newer on Windows. The transport library links Winsock2. Linux builds are also supported for transport development. No SDK-specific runtime adapter or executable is provided yet.


## Important virtual-device gap

The OpenVR mirror capture helper is an experimental readback path, not the complete wireless-headset architecture. A PC with no attached HMD also needs a SteamVR virtual HMD/controller driver and a virtual display redirect. The package manifest groundwork is in pc-host/openvr-driver, but its driver DLL is not implemented. The intended wireless final-frame interface is IVRVirtualDisplay::Present, which receives the final composited backbuffer and must queue work without blocking the compositor.

OpenXR compatibility through this shared driver path requires SteamVR to be selected as the active OpenXR runtime. Native Oculus PC runtime support remains separate and incomplete.
