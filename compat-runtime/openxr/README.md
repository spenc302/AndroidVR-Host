# OpenXR compatibility bridge

Target: Windows-ABI OpenXR applications running inside the phone's Winlator/Wine environment.

This adapter must be discoverable and loadable by the OpenXR loader used by the application inside Wine. It maps the required OpenXR runtime calls onto [the common XR session contract](../COMMON_SESSION.md).

Initial end-to-end slice:
- runtime discovery and loader/runtime negotiation;
- virtual HMD/system properties and stereo view configuration;
- predicted frame timing and Quest-derived view/space poses;
- basic action sets and controller states;
- swapchain creation and submitted eye-image ownership/synchronization;
- frame submission into the phone-side Android capture path.

The Quest companion's native OpenXR runtime is separate and remains responsible for the physical headset display and tracking. This bridge is not implemented yet.
