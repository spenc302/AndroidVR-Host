# Common XR session contract

OpenXR, OpenVR and Oculus PC API adapters share one phone-side XR session service. The Quest companion remains the physical headset client and provides tracking/input while presenting the phone's encoded stereo output.

## Implemented phone-local IPC slice

The Android host exposes a newline-delimited JSON control endpoint on **127.0.0.1:47780 only**. It is loopback-bound and is not exposed to the LAN or Quest transport.

The first message is:

```json
{"type":"hello","protocol_major":1,"api":"openxr","token":"<64-character pairing token>"}
```

Supported `api` values: `openxr`, `openvr`, `oculus`.

The host replies with `hello_ack`, a session ID and explicit capability flags. Every subsequent request is one JSON object per line and receives one JSON response per line. Optional `request_id` values are echoed.

Implemented requests:
- `ping` -> `pong` with the phone monotonic clock.
- `get_status` -> session ID, application state and tracking freshness.
- `get_tracking` -> latest valid Quest tracking sample or null.
- `set_application_state` -> set one of `idle`, `starting`, `running`, `stopping`, `error`.
- `close` -> acknowledge and close the client session.

The pairing token is generated once and stored in Android app-private preferences. The host UI displays it so a future Winlator integration can pass it to the adapter. Do not send it over Wi-Fi or expose it in logs.

Not implemented yet and explicitly reported as unsupported:
- Quest view/FOV configuration queries.
- Eye-image resource handles, synchronization and frame submission.
- Controller action state mapping beyond the raw tracking sample.
- Haptic and recenter commands.
- Multi-client sessions and adapter lifecycle arbitration.

## Session lifecycle model

The eventual API adapters map their API-specific calls onto shared service operations:
- create/destroy session;
- query system and view properties;
- wait/begin/end frame with predicted display timing;
- locate views and spaces;
- query action/input state;
- submit eye images with explicit ownership and synchronization;
- apply haptics and recenter.

## Tracking and input

The service stores timestamped Quest tracking samples. The sample contains head pose and validity, optional left/right hand joints, and controller data when supplied by the Quest client.

Coordinate conversion, clock-domain conversion, prediction and stale-sample policy still need implementation before using these samples as a precision application-facing tracking source.

## Eye-image submission

The API-specific bridge must provide the game-submitted left/right eye images with:
- graphics API and resource type;
- dimensions, format, array layer and sub-rectangle;
- image ownership/lifetime and synchronization primitive;
- predicted display timestamp and frame ID.

The host capture path must not assume every game submits one packed side-by-side texture. It should normalize two eye images into the Android encoder's selected format, using GPU sharing where possible and a controlled copy/readback fallback otherwise.

## API mapping rule

- OpenXR, OpenVR and Oculus API adapters all use this contract.
- API-specific differences remain in each adapter; do not force incompatible API semantics into one lowest-common-denominator call.
- OpenXR is the first end-to-end vertical slice, not the only planned API.
