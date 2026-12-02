# Common XR session contract

OpenXR, OpenVR and Oculus PC API adapters are intended to share one phone-side XR session service. The Quest companion remains the physical headset client and provides tracking/input while presenting the phone's encoded stereo output.

## Android-native service boundary

The Android host now exposes an app-private Binder/AIDL service:

- AIDL interface: `com.androidvrhost.runtime.IRuntimeSession`
- Service: `com.androidvrhost.runtime.RuntimeSessionService`
- Access: bound explicitly by components in the AndroidVR Host application; the manifest keeps the service non-exported.
- Protocol version: 1.1.

The current interface supports:
- `getProtocolInfo()` — service identity, protocol version and Binder transport.
- `getStatusJson()` — session ID, application lifecycle state, tracking freshness and implemented-capability flags.
- `getLatestTrackingJson()` — most recently received Quest tracking sample.
- `updateTrackingSample(json)` — update the sample from either Wi-Fi or USB tracking input.
- `setApplicationState(state)` — set `idle`, `starting`, `running`, `stopping` or `error`.
- `requestHaptic(hand, amplitude, durationNs, frequencyHz)` — validated haptic request dispatched through a registered Binder callback to the active USB or Wi-Fi Quest control route.

The old loopback JSON-line server on 127.0.0.1:47780 and its pairing token have been removed. Binder is the Android-native control boundary; this first slice is app-private and is not yet a public cross-package API for a separately installed compatibility environment.

## Explicitly not implemented

- Android OpenXR runtime registration/discovery and a native runtime library.
- Application-facing OpenXR system/view/FOV queries and predicted display timing.
- Application-facing pose prediction, coordinate transforms, clock drift estimation and predicted display-time mapping.
- Controller action-state mapping and recenter.
- Eye-image resource handles, synchronization and frame submission.
- GPU sharing, compositor and real-application frame capture.
- Multi-client arbitration and durable background-session policy.

## Session lifecycle model

The eventual API adapters map their API-specific calls onto shared service operations:
- create/destroy session;
- query system and view properties;
- wait/begin/end frame with predicted display timing;
- locate views and spaces;
- query action/input state;
- submit eye images with explicit ownership and synchronization;
- apply haptics through the Quest OpenXR vibration-output action; recenter remains unimplemented.

OpenXR is the first end-to-end vertical slice. OpenVR and Oculus PC API targets remain separate adapters over the same session semantics; the shared service does not imply that all three APIs are already supported.

## Tracking and input

Quest -> phone: Quest-monotonic timestamp, explicit right-handed LOCAL coordinate metadata (meters, +Y up, -Z forward), per-eye FOV/resolution, controller poses/buttons/triggers/sticks, hand joints and tracking validity.

The service validates and stores the latest JSON sample and receipt time, including the Quest's per-eye FOV angles and recommended swapchain resolutions when available. A four-timestamp NTP-style offset estimate is collected over both Wi-Fi and USB, and the service can annotate samples with an estimated phone-clock timestamp. Coordinate conversion, clock drift estimation, prediction, stale-sample policy and typed action mapping are still required before these samples are a precision application-facing tracking source.

## Eye-image submission

The API-specific bridge must provide game-submitted left/right eye images with:
- graphics API and resource type;
- dimensions, format, array layer and sub-rectangle;
- image ownership/lifetime and synchronization primitive;
- predicted display timestamp and frame ID.

The host capture path must not assume every game submits one packed side-by-side texture. It should normalize two eye images into the Android encoder's selected format, using GPU sharing where possible and a controlled copy/readback fallback otherwise.
