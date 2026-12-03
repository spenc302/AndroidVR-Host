# Native Android OpenXR / Monado integration

This directory contains the phone-native XR runtime integration. Monado is the Android-side OpenXR implementation and compositor foundation used by AndroidVR Host.

Windows games do not load this Android runtime directly. A separate Windows-ABI OpenXR/OpenVR bridge is required inside the Wine/Winlator execution environment; see `compat-runtime/windows/README.md`.

The Quest remains the physical headset client. AndroidVR injects Quest tracking/view data into the phone runtime and routes compositor output to the MediaCodec/USB/Wi-Fi pipeline.
