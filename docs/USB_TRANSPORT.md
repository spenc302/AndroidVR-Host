# USB transport investigation

Wi-Fi control-channel work and USB discovery are being developed in parallel, but a reliable USB data path is not assumed merely because both devices have USB-C ports.

Candidate approaches to validate on the actual RedMagic 8S Pro+ and Quest 2:
- USB tethering / RNDIS or equivalent network interface, if both device roles and firmware expose it.
- Android USB host/accessory mode with a dedicated framed protocol.
- ADB-based development tunnel as a developer-only fallback, not a consumer transport.

The host currently includes a USB device enumeration diagnostic. It does not claim a USB network connection or data tunnel. Record the device VID/PID, Android USB role, Quest prompt behavior and whether an IP interface appears before selecting an implementation.
