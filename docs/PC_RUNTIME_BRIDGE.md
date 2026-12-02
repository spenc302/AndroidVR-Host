# Legacy experiment: Windows PC-to-phone runtime bridge

> **Not part of the AndroidVR Host product architecture.** This was an earlier experiment in streaming frames from a separate Windows PC. The product goal is to run supported PCVR applications on the Android phone itself and use Quest 2 as the headset.

The old implementation accepts H.264 frames from a separate PC on phone TCP 47780 and returns Quest tracking over AVTR. It requires PC-side capture/runtime integration and therefore does not meet the phone-only runtime goal.

The code is retained under `pc-host/` for historical reference only. It must not be presented as a required component, used in the main Android host UI, or treated as a roadmap dependency.

The replacement design is documented in [ANDROID_HOST_RUNTIME.md](ANDROID_HOST_RUNTIME.md): Wine/Winlator compatibility environment on the phone, API bridges loaded inside that environment, one AndroidVR XR session service, and the existing Quest client/transport.
