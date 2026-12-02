# AndroidVR PC runtime bridge

This is the PC-side transport boundary for a future Windows capture companion. It is deliberately separate from the Android APKs.

## Implemented here

- A cross-platform C++ AVRM client that connects to the phone's TCP 47780 ingress.
- A reverse AVTR reader with separate callbacks for Quest tracking samples and phone control requests such as keyframe requests.
- A versioned JSON handshake identifying one of three runtime backends: openxr, openvr or oculus_pc.
- Big-endian AVRM H.264 packed-stereo packet framing.
- A RuntimeCaptureAdapter interface for runtime-specific capture/encoding modules.

## Not implemented here

The initial SteamVR virtual driver source is now in openvr-driver/AndroidVRDriver.cpp. It registers a virtual HMD, left/right Touch-compatible controllers, accepts Quest tracking/input, and implements IVRVirtualDisplay to queue final compositor frames for D3D11 readback, Media Foundation H.264 encoding and AvrmClient transport. The Oculus mirror helper can only attach to an existing app-owned session; it is not a standalone runtime. The OpenVR mirror sidecar is an experimental diagnostic path. None of these sources have been built or validated.

## Build

Configure with CMake 3.22 or newer. Linux and Colab presets build the portable transport only. On native Windows, set ANDROIDVR_OPENVR_SDK_ROOT and use the windows-openvr preset to build the SteamVR driver, Media Foundation encoder and optional mirror-readback host. ANDROIDVR_ENABLE_OCULUS_PC optionally builds the Oculus in-process mirror helper. The driver has not been compiled or validated.


## Important virtual-device gap

The OpenVR mirror capture helper is an experimental readback path, not the complete wireless-headset architecture. A PC with no attached HMD also needs a SteamVR virtual HMD/controller driver and a virtual display redirect. The package manifest groundwork is in pc-host/openvr-driver, but its driver DLL is not implemented. The intended wireless final-frame interface is IVRVirtualDisplay::Present, which receives the final composited backbuffer and must queue work without blocking the compositor.

OpenXR compatibility through this shared driver path requires SteamVR to be selected as the active OpenXR runtime. Native Oculus PC runtime support remains separate and incomplete.
