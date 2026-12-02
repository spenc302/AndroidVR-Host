# AndroidVR Client (Quest companion)

This is the first Quest-side connection client. It is a regular Android APK intended for sideloading onto Meta Quest 2. It is **not yet an immersive OpenXR application** and does not render stereo frames.

## v0.2 prototype
- Manually enter the Android host's local Wi-Fi IP address.
- Connect to TCP port 47777.
- Perform protocol v1.0 handshake.
- Reply to host heartbeat messages.

## Test
1. Put the phone and Quest on the same trusted Wi-Fi network.
2. Start the Wi-Fi listener in AndroidVR Host.
3. Enter the phone's local IPv4 address in AndroidVR Client.
4. Connect and confirm both apps show an active control channel.

Do not expose port 47777 to the public internet. This development handshake does not yet authenticate peers or encrypt traffic.
