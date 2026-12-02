# Building the AndroidVR PC bridge

This is a preparation guide. No build is run by editing or opening this document.

## What Colab can build

The Colab notebook at colab/AndroidVR_Host_PC_Bridge.ipynb installs Linux and MinGW-w64 toolchains and builds the portable transport executable. That verifies only the cross-platform AVRM/AVTR transport source.

Colab does not provide the Windows runtime environment needed to validate the SteamVR driver, Windows Media Foundation encoder, D3D11 shared-texture capture or SteamVR registration. Do not treat the transport-only EXE as the complete PCVR host.

## Native Windows SteamVR driver build

Required:
- Windows 10/11 x64.
- Visual Studio 2022 with Desktop development with C++.
- A current Windows 10/11 SDK.
- CMake 3.22 or newer.
- Valve OpenVR SDK headers and x64 library.
- AndroidVR Host running on the phone with Start PC runtime bridge enabled.

Set the OpenVR SDK root in PowerShell:

    $env:ANDROIDVR_OPENVR_SDK_ROOT = "C:\path\to\openvr"

Configure and build:

    cmake --preset windows-openvr
    cmake --build --preset windows-openvr-release --parallel

The SteamVR driver package is staged under:

    build/windows-openvr/steamvr-driver/androidvr

To create a separate package folder:

    .\pc-host\scripts\package-openvr-driver.ps1 -BuildDirectory .\build\windows-openvr

The package script copies files only; it does not register the driver with SteamVR or change the active OpenXR runtime.

## Phone address

The driver reads driver_androidvr.phoneAddress from its default SteamVR settings. The environment variable ANDROIDVR_PHONE_IP overrides that value. Set it to the phone's current Wi-Fi address while both devices are on the same trusted private network.

The USB path is separate: the phone remains USB host and the Quest remains USB device. The PC-to-phone connection still uses the phone's TCP 47780 ingress.

## Runtime selection

- OpenVR games use the SteamVR driver directly.
- OpenXR games can use this driver through SteamVR only when SteamVR is selected as the active OpenXR runtime.
- Native Oculus PC runtime applications are not supported by this SteamVR driver. The Oculus mirror helper is only an in-process readback helper and does not create a virtual Oculus headset.

## Before a real test

The current driver and encoder are source-level implementations only. The first native build must resolve compile errors before installation. After it builds, validate driver registration, HMD detection, controller input paths, D3D11 shared-handle access, frame layout, H.264 codec configuration and keyframe recovery. Do not expose the unauthenticated TCP ingress to the public internet.
