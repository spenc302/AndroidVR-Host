# USB transport: ADB over USB Host

## Fixed physical topology

The RedMagic phone is the USB host. The Quest 2 is the downstream USB device.

- Adapter's built-in USB-C host cable -> RedMagic USB-C.
- Charger -> adapter USB-C PD-IN.
- Adapter USB-A 3.0 -> USB-A-to-USB-C data cable -> Quest 2.

Do not reverse these roles. PD-IN is not assumed to charge the Quest through the adapter's downstream USB-A port.

## USB transport strategy

AndroidVR Host includes Kadb (`com.flyfishxu:kadb:2.1.5`) as its ADB host implementation. It uses Android's USB Host API and does not require an `adb` executable. The host app scans for the standard ADB interface descriptor (class `0xFF`, subclass `0x42`, protocol `0x01`), requests Android USB permission, then runs a shell identity probe after the user approves the separate Quest USB-debugging authorization prompt.

Required Quest setup:

1. Enable Developer Mode for the headset.
2. Enable USB debugging in Quest developer settings.
3. Connect the Quest through the downstream data port while the phone remains USB host.
4. Approve AndroidVR Host's Android USB permission.
5. Approve the Quest's separate RSA debugging authorization prompt.

The in-app ADB probe verifies USB enumeration, interface access, ADB authentication and a shell round trip. It is not yet the persistent streaming tunnel.

## Why ADB rather than a custom bulk interface

The Quest normally exposes its standard Android debugging interface rather than an application-defined bulk gadget interface. Kadb handles ADB USB framing and authentication. The generic `UsbBulkTransport` remains available for a future dedicated gadget interface, but it is not the normal Quest ADB path.

## Remaining USB integration

The next transport step is to keep one authenticated Kadb session alive and establish ADB port forwarding to a Quest-side local control/media receiver. The current control/media socket roles are still Wi-Fi client-to-phone-server; the USB tunnel needs a Quest-side listener and phone-side forwarded client. USB ADB authentication is implemented as a probe, not yet the complete bidirectional media tunnel.

## Security and permissions

ADB authorization grants powerful debugging access to the Quest. Only authorize the user's own trusted phone and revoke debugging authorization from Quest settings when no longer needed. Do not expose the debugging interface to untrusted networks.
