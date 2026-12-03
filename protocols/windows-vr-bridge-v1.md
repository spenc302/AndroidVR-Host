# Windows VR guest IPC protocol v1

## Transport and trust boundary

The Windows guest OpenXR/OpenVR compatibility component connects to the Android host at TCP `127.0.0.1:47900`. This is loopback only; the Android server must never bind to Wi-Fi, Ethernet or USB network interfaces.

The Android host creates a fresh 256-bit random token for each bridge process. The Winlator launch adapter must pass it only to the target guest process as `ANDROIDVR_VR_BRIDGE_TOKEN`. Do not write it to shared storage, game logs, crash reports or user-visible diagnostics. The guest authenticates before requesting any tracking or haptic operation.

The token injection step is not yet implemented because the Winlator engine is currently a separate app and has not yet exposed a headless launch API.

## Framing

UTF-8 JSON, one object per line, newline terminated. Maximum line size is 64 KiB. The connection is persistent. Every request has an integer `id`; the host echoes it in the response.

## Handshake

Guest sends:
```json
{"type":"hello","protocol_major":1,"token":"<per-session-token>"}
```

Host replies:
```json
{"type":"hello_ack","protocol_major":1,"protocol_minor":0,"capabilities":["tracking","actions","haptics"]}
```

An invalid token, major version or hello type receives `{"type":"error","code":"unauthorized"}` and the connection closes.

## Requests

- `{"type":"get_tracking","id":1}` — returns the latest fresh Quest tracking sample with `type:"tracking"`.
- `{"type":"get_actions","id":2}` — returns normalized left/right controller actions with `type:"action_state"`.
- `{"type":"haptic","id":3,"hand":"left","amplitude":0.5,"duration_ns":10000000,"frequency_hz":0}` — forwards a validated haptic request to Quest.
- `{"type":"ping","id":4}` — returns `pong`.

Haptic amplitude is 0..1, duration is 1 ns..2 s and frequency is 0 (runtime default) or 1..320 Hz. Invalid or stale requests return an error object.

## Runtime responsibilities

The guest Windows OpenXR/OpenVR runtime must translate these normalized messages into Windows ABI structures and semantics. It must implement predicted display timing, spaces, actions, swapchains and frame submission itself or via the native compositor bridge. This IPC service alone is not an OpenXR runtime and does not capture Windows game frames.
