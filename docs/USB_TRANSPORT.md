# USB transport — phone-host topology

## Fixed device roles

The RedMagic phone is the USB host. The Quest 2 is the USB peripheral/device. The phone remains the host regardless of the direction in which application data travels. USB bulk endpoints provide simultaneous bidirectional application data:
- USB IN means data travelling from the peripheral (Quest) to the phone host.
- USB OUT means data travelling from the phone host to the peripheral (Quest).

## Intended adapter wiring

1. Adapter's built-in USB-C cable -> RedMagic USB-C port.
2. External charger -> adapter USB-C PD-IN.
3. Adapter USB-A 3.0 port -> USB-A-to-USB-C data cable -> Quest 2 USB-C port.

The charger/PD path is intended to power the phone through the adapter. Whether this particular adapter also supplies useful charging current to the Quest through its USB-A downstream port is not established by its appearance or port labels. Verify its power-path specifications before relying on simultaneous headset charging. A powered hub with documented downstream charging may be needed.

## Software status

- USB descriptor diagnostics enumerate attached devices, interfaces and endpoint direction/type.
- UsbBulkTransport opens a selected interface with one bulk IN and one bulk OUT endpoint, after Android USB permission has been granted.
- The generic bulk transport is implemented but is not yet a working Quest link. The Quest must expose a compatible USB peripheral/gadget interface. A normal Quest USB connection may expose only standard Android functions (such as ADB or MTP); an ordinary Quest application cannot assume it can create arbitrary gadget endpoints.
- Do not select an interface by guessed VID/PID or endpoint numbers. Discover the actual descriptors on the target headset and implement the matching Quest-side endpoint service.

## USB data framing

The USB bulk channel will carry the same versioned application messages as Wi-Fi, but binary media packets will use the framing in ../protocols/media-tracking-v0.1.md. Control and media must be independently scheduled so video cannot starve tracking/control traffic.
