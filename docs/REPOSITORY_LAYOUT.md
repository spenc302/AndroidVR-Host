# Repository layout

```text
AndroidVR-Host/
├── app/                  # Android phone host dashboard, runtime session and services
├── compat-runtime/
│   ├── common/           # Shared Quest tracking, input, timing and haptic contract
│   └── openxr/           # Native Android OpenXR / Monado integration
├── quest-client/         # Native Quest companion application
├── protocols/            # Versioned control, media and tracking protocols
├── third_party/monado/   # Pinned upstream Monado runtime source
├── tools/                # Phone-side Monado preparation/build scripts
└── docs/                 # Architecture, integration and roadmap
```

The phone is the compute host. The Quest is the headset, tracking and input endpoint. The project targets native Android applications through OpenXR; it does not include a desktop PC host or Windows-ABI compatibility environment.