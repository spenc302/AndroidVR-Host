# Architecture decisions

## Device roles
**Android phone:** executes supported workload, owns compatibility and graphics translation, produces stereo frames, receives headset tracking and controller state.

**Quest:** runs a companion client, uses its native OpenXR runtime and compositor, sends tracking/input and receives stereo frames.

## Compatibility strategy
Expose shared services through adapters for:
1. OpenXR
2. OpenVR
3. Oculus PC SDK

Adapters share session, tracking, swapchain, timing and input services. They are not three independent implementations of the entire VR stack. Implement interfaces from the beginning, validate incrementally.

## Rendering
Start with a phone-rendered test scene and Quest-side receiver. Prove transport, timestamps, stereo presentation and tracking before Windows game execution.

## Transport
Wi-Fi and USB implement the same transport contract. Develop both at the interface level. Verify the physical USB topology before selecting a networking method.

## Performance
Initial target: stable 72 Hz presentation with quality scaling and latency instrumentation. This is a target, not a capability claim.
