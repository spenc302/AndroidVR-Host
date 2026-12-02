# Common XR session contract — design draft

All API bridges (OpenXR, OpenVR and Oculus PC API) use one phone-side XR session service. This is a logical contract, not an implemented ABI or IPC protocol.

## Session lifecycle

- `createSession(clientApi, requestedCapabilities)`
- `destroySession(sessionId)`
- `getSystemProperties(sessionId)`
- `getViewConfiguration(sessionId)`
- `waitFrame(sessionId)` -> predicted display time, period and should-render
- `beginFrame(sessionId, frameId)`
- `endFrame(sessionId, frameId, submittedLayers)`

## Tracking and input

- `locateViews(sessionId, predictedDisplayTime)`
- `locateSpace(sessionId, space, baseSpace, predictedDisplayTime)`
- `getActionState(sessionId, action)`
- `getHandJoints(sessionId, hand, predictedDisplayTime)`
- `applyHaptic(sessionId, handOrController, amplitude, duration, frequency)`
- `recenter(sessionId, referenceSpace)`

The source data is Quest tracking. The service owns coordinate conversion, timestamp-domain conversion, stale-sample rejection and prediction policy. API-specific adapters translate the common data into the exact structures and semantics each game API expects.

## Eye-image submission

The API-specific bridge must provide the game-submitted left/right eye images with:
- graphics API and resource type;
- dimensions, format, array layer and sub-rectangle;
- image ownership/lifetime and synchronization primitive;
- predicted display timestamp and frame ID.

The host capture path must not assume every game submits one packed side-by-side texture. It should normalize two eye images into the Android encoder's selected format, using GPU sharing where possible and a controlled copy/readback fallback otherwise.

## Capability negotiation

Every adapter reports supported and unsupported capabilities explicitly. The common service must not claim features it cannot provide. Initial target: stereo views, 6DoF head pose, two controllers, basic buttons/triggers/sticks, frame submission and session lifecycle. Hand tracking and haptics are negotiated independently.

## IPC is still an open design decision

The service/bridge boundary must work between Android app code and the Windows-ABI compatibility modules loaded by Wine/Winlator. Decide between loopback sockets, Binder-mediated service access or another mechanism only after validating process/network namespace behavior and the Wine loading model. The retired TCP 47780 PC ingress is not the protocol.

## API mapping rule

- OpenXR, OpenVR and Oculus API adapters must all be represented in the architecture and share this contract from the beginning.
- API-specific differences remain in each adapter; do not force incompatible API semantics into one lowest-common-denominator call.
- OpenXR is the first end-to-end vertical slice, not the only planned API.
