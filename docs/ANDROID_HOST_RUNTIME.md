# Android-hosted PCVR runtime plan

## Goal

Run supported Windows PCVR applications on the Android phone and present them on Quest 2. The user should not need access to a desktop PC to play. A desktop PC is not part of the product's runtime architecture.

## Runtime flow

```text
Windows VR game/application
        |
        v
Wine / Winlator + Box64/Box86 + graphics translation
        |
        v
API compatibility bridge loaded inside that environment
(OpenXR first; OpenVR and Oculus PC API adapters share the same service)
        |
        v
AndroidVR XR session service on the phone
   |                 ^
   | eye images      | Quest tracking/actions/haptics
   v                 |
Android GPU capture + MediaCodec
        |
        v
Wi-Fi or phone-host USB/ADB
        |
        v
Quest companion -> Quest OpenXR compositor -> displays
```

## What is already present

- Quest native OpenXR client source: immersive session, stereo swapchains, decoder texture sampling, head/controller/hand tracking.
- Android host transport source: Wi-Fi and phone-host ADB USB tunnel.
- Android MediaCodec stereo test encoder and synthetic chart.
- AVRM video and AVUT USB framing foundations.

These are useful foundations, but they do not yet run a PCVR game on Android.

## Missing core layers

### 1. Compatibility environment integration

- Identify the actual Winlator/Wine/Box64 environment and ABI variants the project will target.
- Define how the AndroidVR host launches an installed game inside that environment.
- Define per-game runtime selection, environment variables, library paths and graphics translation configuration.
- Integrate with the existing Winlator/Wine environment as a separate compatibility layer. Do not duplicate or replace that environment inside this repository; define a clean integration boundary.

### 2. Common XR session service

- Own headset identity, view configuration, refresh rate, predicted display time and session lifecycle.
- Maintain the latest Quest head/controller/hand samples.
- Expose a local IPC contract to API bridges loaded by Wine.
- Route game haptics and recenter/session commands back to Quest.
- Handle disconnects, invalid poses and clock conversion.

### 3. API compatibility bridges — designed together from the beginning

Create the common adapter contract and scaffold all three API families together. OpenXR is the first end-to-end implementation target because it gives us a standards-based vertical slice, but OpenVR and Oculus PC must not be designed as unrelated later add-ons.

#### OpenXR bridge — first vertical slice

- Provide a Windows-ABI-compatible OpenXR runtime interface that the OpenXR loader inside Wine can discover and load.
- Implement the required loader/runtime negotiation and a deliberately scoped first feature set.
- Provide virtual HMD views and Quest-derived poses/actions.
- Receive submitted swapchain eye images and hand them to the Android capture pipeline.
- Start with a narrow graphics path and explicit unsupported-feature errors; expand only after a working vertical slice.

#### OpenVR adapter

- Implement the subset of OpenVR interfaces required by the targeted games.
- Map virtual devices, poses, input actions, compositor submissions and haptics onto the common session service.
- Do not use a SteamVR driver or remote SteamVR installation as a dependency.

#### Oculus PC API adapter

- Implement a compatibility shim for the required Oculus PC API calls on top of the same session service.
- Prioritize the API surface used by selected games; document unsupported calls.
- Do not require the Oculus PC runtime or a PC installation.

### 6. Real game image path

- Capture both submitted eye images from the compatibility bridge.
- Prefer GPU sharing between the game's translated graphics path and the Android-native encoder.
- Provide a bounded copy/readback fallback, frame ownership rules and resolution-change handling.
- Feed Android MediaCodec, then the existing Wi-Fi/USB Quest paths.

## Research decisions before implementation

- Whether to adapt Monado's Android runtime/service or implement a smaller purpose-built Windows-ABI bridge for Wine.
- How Wine's OpenXR loader locates a runtime on Android and how the runtime library is loaded across ABI boundaries.
- Which graphics API path Winlator exposes for the target games (Vulkan/DXVK/VKD3D/Turnip) and how eye images can be shared or copied.
- Which first games/API features define the minimum viable compatibility target.

Monado is an Android OpenXR runtime and a useful reference, but its default phone IMU support is not equivalent to Quest 6DoF tracking or a complete PCVR streaming host. See [Monado getting started](https://monado.freedesktop.org/getting-started.html) and [its Android IPC design](https://monado.pages.freedesktop.org/monado/ipc-design.html).

## Development constraints

- Phone-only development remains the target workflow.
- Use Colab for suitable source generation, portable builds and Windows-ABI cross-compilation where dependencies permit.
- Do not run GitHub Actions or builds unless explicitly requested.
- Do not make a Windows PC, SteamVR, Windows Media Foundation or an Oculus PC runtime a required component.
- Develop Wi-Fi and USB in parallel. Phone is USB host; Quest is downstream USB device.

## Explicit non-goal

A Windows PC streaming host that captures SteamVR/Oculus/OpenXR output and sends it to the phone is not the product goal. The old `pc-host/` folder is retained only as a clearly separated historical experiment.
