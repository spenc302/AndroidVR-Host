# AndroidVR Host

**AndroidVR Host turns an Android phone into a portable Windows gaming and PCVR host, with Meta Quest 2 as the headset.** The phone runs the games locally; a separate PC is not part of the runtime.

The product is a purpose-built Android gaming console interface, not a Windows desktop shell and not a generic Android-app streamer.

## Product architecture

- **Android gaming interface:** A native Android dashboard for game discovery, library connections, launch, per-game settings and VR session control. It does not present a Windows desktop.
- **Windows game execution:** A phone-side compatibility environment based on Wine/Winlator and suitable ARM64 translation (for example Box64 where applicable). Windows game processes execute locally on the phone. This layer is planned; it is not implemented or verified yet.
- **Game libraries:** Steam and other supported libraries are account/library integrations for discovery and launching. Library integration does not mean streaming games from a PC. Steam client, DRM, launcher and game compatibility must be handled individually.
- **Windows VR compatibility:** Windows-facing OpenXR and, where required, OpenVR/SteamVR compatibility components must run inside or alongside the Windows compatibility environment and bridge into the phone-side XR runtime. These interfaces are intentional project components, not unwanted desktop-PC support.
- **Phone XR runtime/compositor:** Monado is retained as the native Android runtime/compositor foundation. A Windows-ABI bridge is required so Windows games can reach the same Quest-backed session; Android's native OpenXR runtime cannot directly satisfy a Windows process.
- **Quest client:** A native Quest app uses Quest OpenXR for stereo presentation, decodes incoming video and sends head, controller and supported hand tracking to the phone.
- **Bidirectional transport:** USB and Wi-Fi are first-class paths. USB is preferred for video; Wi-Fi remains a live standby path and can take over after USB video becomes stale. Tracking/input/haptics travel in the reverse direction.

## Source snapshot

The repository currently contains foundations for:
- Android host dashboard, session services, USB/Wi-Fi transport and MediaCodec output.
- Quest OpenXR stereo client, video decode, head/controller sampling and optional hand-joint sampling.
- Monado Android runtime integration patches for Quest head pose, view configuration, controller-state transport and compositor output.
- A synthetic stereo diagnostic source and a consent-based mono screen mirror.

The old installed-Android-app catalog/drawer has been removed because it does not serve the Windows gaming-library goal. The Android dashboard remains the control surface.

**Important status:** Windows compatibility execution, Steam/other library integration, and the Windows OpenXR/OpenVR bridge are architectural targets, not completed features. The source has not been built or hardware-verified. The diagnostic chart proves neither game compatibility nor end-to-end VR operation.

## USB roles

- RedMagic USB-C connects to the adapter's built-in USB-C host cable. **The phone is USB host.**
- Charger connects to adapter USB-C PD-IN.
- Adapter USB-A 3.0 connects through a USB-A-to-USB-C data cable to Quest 2. **Quest is the downstream USB device.**

Do not reverse these roles. Downstream Quest charging and the complete physical data path still require device verification.

## Development constraints

- Phone-only development is the target workflow.
- USB and Wi-Fi are developed together; no PC host is required.
- Do not run builds, tests or GitHub Actions until explicitly authorized.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/WINDOWS_GAMING_RUNTIME.md](docs/WINDOWS_GAMING_RUNTIME.md), [docs/MONADO_INTEGRATION.md](docs/MONADO_INTEGRATION.md) and [docs/ROADMAP.md](docs/ROADMAP.md).
