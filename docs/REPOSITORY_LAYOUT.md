# Repository layout

```text
AndroidVR-Host/
├── app/                  # Native Android gaming dashboard, session and host services
├── compat-runtime/
│   ├── common/           # Shared Quest tracking, input, timing and haptic contract
│   ├── openxr/           # Native Android OpenXR / Monado integration
│   └── windows/          # Planned Windows-ABI OpenXR/OpenVR bridge for Wine/Winlator
├── quest-client/         # Native Quest companion application
├── protocols/            # Versioned control, media and tracking protocols
├── third_party/monado/   # Pinned native Android Monado runtime source
├── tools/                # Phone-side Monado preparation/build scripts
└── docs/                 # Architecture, Windows gaming runtime, integration and roadmap
```

The phone is the Windows game and XR compute host. Quest is the headset, tracking and input endpoint. The Android UI is a purpose-built gaming dashboard, not a desktop environment. Windows compatibility and Windows-facing VR ABI components are in scope; a separate PC host is not.
