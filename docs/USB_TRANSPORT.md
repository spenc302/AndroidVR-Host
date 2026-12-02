# USB transport: phone-host topology and ADB research

## Fixed physical topology

The RedMagic phone is the USB host. The Quest 2 is the downstream USB device.

- Adapter's built-in USB-C host cable -> RedMagic USB-C.
- Charger -> adapter USB-C PD-IN.
- Adapter USB-A 3.0 -> USB-A-to-USB-C data cable -> Quest 2.

Do not reverse these roles. PD-IN is not assumed to charge the Quest through the adapter's downstream USB-A port.

## Current implementation

- USB descriptor diagnostics enumerate attached devices, interfaces and endpoint direction/type.
- `UsbBulkTransport` opens a selected interface with one bulk IN and one bulk OUT endpoint, after Android USB permission has been granted.
- The generic bulk transport is groundwork only. A standard Quest USB connection may expose ADB/MTP interfaces rather than an application-defined bulk gadget interface.
- No ADB-over-USB connection or persistent USB stream is currently integrated in AndroidVR Host.

## ADB library research

Kadb 2.1.5 documents direct ADB-over-USB support using Android's USB Host API, including interface discovery, Android USB permission, device-side debugging authorization and shell commands. However, its 2.1.5 release is built with Kotlin 2.4.20, while this repository currently uses Kotlin 2.0.21 and an Android Gradle Plugin 8.9.2 / Gradle 8.11.1 toolchain. I removed the dependency rather than leave the project in a likely Kotlin metadata/toolchain conflict or upgrade the phone-only build environment without validating compatibility.

A future USB ADB implementation should either use a library release compatible with the project's toolchain or deliberately upgrade and test the full Android build toolchain. After ADB is connected, a persistent USB transport still needs a Quest-side listener and ADB port-forwarded control/media sockets.

## USB data framing

The USB bulk channel should carry the same versioned application messages as Wi-Fi, but binary media packets use the framing in ../protocols/media-tracking-v0.1.md. Control and media must be independently scheduled so video cannot starve tracking/control traffic.

## Security and permissions

ADB authorization grants powerful debugging access to the Quest. Only authorize a trusted host device and revoke debugging authorization from Quest settings when no longer needed.
