# AndroidVR SteamVR driver

This directory contains the SteamVR driver package metadata for the virtual AndroidVR headset. The manifest is groundwork only; the native driver DLL is not implemented yet.

## Required runtime architecture

The driver must register:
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

## Not yet implemented

- IServerTrackedDeviceProvider and HmdDriverFactory exports.
- HMD and controller ITrackedDeviceServerDriver implementations.
- IVRDisplayComponent HMD properties and display geometry.
- IVRVirtualDisplay implementation and shared-texture synchronization.
- Quest tracking JSON parser and coordinate conversion.
- Driver input component creation/update and haptic return.
- Network connection lifecycle between the driver and AndroidVR Host.
- Installer/registration and SteamVR runtime validation.

Do not register this package with SteamVR until the matching driver DLL exists. The manifest is not a working driver by itself.
