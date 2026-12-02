# Repository layout

```text
AndroidVR-Host/
├── app/                  # Android host dashboard and lifecycle
├── core/                 # Shared session models (future module)
├── transport/            # Wi-Fi and USB transports
├── runtime/
│   ├── openxr/           # OpenXR bridge
│   ├── openvr/           # OpenVR adapter
│   └── oculus/           # Oculus adapter
├── graphics/             # Vulkan, encoding and frame pipeline
├── execution/            # Native ARM64, Wine and Box64
├── quest-client/         # Quest-side companion application
├── protocols/            # Wire protocol definitions
├── docs/                 # Architecture and roadmap
└── tests/                # Protocol and runtime tests
```

v0.1 keeps the Android app in one Gradle module to simplify the first APK. Split modules after interfaces stabilize.
