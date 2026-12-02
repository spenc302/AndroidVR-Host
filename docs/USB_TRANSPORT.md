# USB transport: Android phone host to Quest 2

## Fixed physical topology

The RedMagic phone is the USB host. The Quest 2 is the downstream USB device.

- Adapter's built-in USB-C host cable -> RedMagic USB-C.
- Charger -> adapter USB-C PD-IN.
- Adapter USB-A 3.0 -> USB-A-to-USB-C data cable -> Quest 2.

Do not reverse these roles. The downstream charging behavior of the adapter is unverified; USB-C PD-IN must not be assumed to charge the Quest through the USB-A port.

## Direct ADB host

The phone app uses Kadb 2.1.5's Android USB Host API implementation. It:
- Detects the Quest ADB interface (USB class/subclass/protocol ff/42/01).
- Requests Android's USB device permission if needed.
- Uses a persisted Kadb host identity stored under the app-private files directory.
- Authenticates against the Quest's separate Allow USB debugging authorization.
- Keeps one Kadb instance alive and creates a TCP forward from phone localhost:47877 to Quest localhost:47877.

Kadb's Android USB API and TCP forwarding are documented by the library. The project toolchain was upgraded to AGP 9.4.0, Kotlin 2.4.20 and Gradle 9.6.0 to match the current library release. JDK 17 is used for the Android modules.

## Quest-side tunnel

AndroidVR Client starts a ServerSocket on Quest TCP 47877. The phone's ADB TCP forward connects to it. The full-duplex tunnel uses a 12-byte big-endian AVUT envelope:

- 4 bytes magic: AVUT
- 1 byte protocol version (1)
- 1 byte channel (1=ready, 2=video, 3=tracking, 4=control)
- 2 bytes reserved
- 4 bytes payload length (maximum 8 MiB)
- payload bytes

The ready channel sends ANDROIDVR_USB_READY. Video channel payloads contain complete AVRM H.264 packets. Tracking channel payloads contain UTF-8 JSON tracking samples. Phone-to-Quest video and Quest-to-phone tracking share the same ADB-forwarded socket.

The tunnel carries control, media and tracking. The phone sends a versioned hello; Quest replies with hello_ack and capability data. Ping/pong and OpenXR session_ready/session_stopped status messages are also supported over USB. Wi-Fi control TCP 47777 remains available in parallel.

## Bring-up order

1. Launch AndroidVR Client on Quest and wait for its USB tunnel endpoint to start.
2. Connect the phone as USB host using the agreed hub/cable arrangement.
3. Enable Quest Developer Mode and USB debugging.
4. On the phone, tap Connect Quest over USB (ADB).
5. Approve the phone's Android USB permission prompt.
6. Approve the Quest's Allow USB debugging prompt.
7. Wait for ADB authenticated and USB tunnel connected on the phone.
8. Start the stereo test stream. The phone sends H.264 through ADB forwarding; tracking returns through the same socket while immersive OpenXR is running.

This USB path is intended to carry frames from Android-hosted applications once the phone-side XR runtime and game compatibility bridge are implemented. The current test chart is only a diagnostic source.

If the Quest app is not running, the forwarded target port has no listener and the tunnel cannot connect. Reconnect after unplug/replug; USB permission and ADB authorization may need to be granted again.

## Generic USB bulk groundwork

UsbBulkTransport remains available for a future custom Quest USB gadget interface. The ADB tunnel is the current application-data path because a standard Quest debugging connection exposes ADB rather than a project-defined bulk protocol.

## Security

ADB authorization grants powerful debugging access to the Quest. Only authorize a trusted phone and revoke debugging authorization from Quest settings when no longer needed. The app stores its ADB private identity in app-private storage; do not copy or share that key.
