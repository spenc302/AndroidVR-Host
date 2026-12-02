package com.androidvrhost.runtime;

/** Private control-plane contract for phone-side XR adapters. */
interface IRuntimeSession {
    String getProtocolInfo();
    String getStatusJson();
    String getLatestTrackingJson();
    void updateTrackingSample(String sampleJson);
    void setApplicationState(String state);
}
