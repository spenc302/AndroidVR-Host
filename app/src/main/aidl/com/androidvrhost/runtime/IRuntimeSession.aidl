package com.androidvrhost.runtime;

import com.androidvrhost.runtime.IRuntimeSessionCallback;

/** Private control-plane contract for phone-side XR adapters. */
interface IRuntimeSession {
    String getProtocolInfo();
    String getStatusJson();
    String getLatestTrackingJson();
    void updateTrackingSample(String sampleJson);
    void updateClockSync(long questMinusHostOffsetNs, long roundTripNs);
    void setApplicationState(String state);
    void registerCallback(IRuntimeSessionCallback callback);
    void unregisterCallback(IRuntimeSessionCallback callback);
    void requestHaptic(String hand, float amplitude, long durationNs, float frequencyHz);
}
