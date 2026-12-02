# AndroidVR SteamVR driver

This directory contains the SteamVR driver package metadata and initial native source for the virtual AndroidVR headset. The source has not been built or validated.

## Required runtime architecture

The driver source registers:
- a virtual HMD device that reports the Quest display geometry and receives head pose;
- left and right controller devices that receive Quest controller poses and inputs;
- a virtual display redirect device implementing IVRVirtualDisplay so SteamVR can deliver the final composited backbuffer for wireless transport.

The virtual display is the correct final-frame path for a wireless driver. Its Present callback must enqueue work and return quickly; texture readback, H.264 encoding and network transmission belong on worker threads. WaitForPresent is the place for any necessary synchronization.

Valve's driver documentation:
https://github.com/ValveSoftware/openvr/blob/master/docs/Driver_API_Documentation.md

Valve's IVRVirtualDisplay example:
https://github.com/ValveSoftware/virtual_display

ALVR's architecture is a useful reference for the virtual-device pattern: its SteamVR driver submits tracking through IVRServerDriverHost and obtains Windows compositor frames through the driver display path:
https://github.com/alvr-org/ALVR/wiki/How-ALVR-works

## Runtime compatibility

- OpenVR games can use this SteamVR driver directly.
- OpenXR games can use it when SteamVR is selected as the active OpenXR runtime.
- Native Oculus PC runtime applications require a separate supported device/runtime integration; the Oculus mirror readback helper alone does not create a virtual Oculus headset.

## Not yet implemented or validated

- Native Windows build and compile fixes for the current driver source.
- Validation of IVRVirtualDisplay shared-handle lifetime, D3D11 adapter selection and frame synchronization.
- Accurate Quest display FOV/IPD calibration and coordinate/prediction tuning.
- Haptic return and SteamVR skeletal hand input.
- Input binding/default-binding validation with real SteamVR games.
- Installer/registration and SteamVR runtime validation.

Do not register this package with SteamVR until the matching driver DLL exists. The manifest is not a working driver by itself.
