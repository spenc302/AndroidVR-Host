# Legacy experiment: Windows PC-to-Quest streaming

**This folder is not part of the AndroidVR Host product path.**

It contains an earlier experiment that expected a separate Windows PC to capture VR frames and send them to the Android phone. That is not the intended product: supported PCVR applications must execute on the Android phone, with Quest 2 as the headset.

Do not use this folder as a dependency for the Android host, do not require a Windows PC to build or run the product, and do not add new features here unless the user explicitly changes the goal.

The active architecture is documented in [../docs/ANDROID_HOST_RUNTIME.md](../docs/ANDROID_HOST_RUNTIME.md). The existing Android/Quest media transport and headset client are retained as useful foundations.
