package com.androidvrhost.runtime;

/** Callback channel for asynchronous phone-to-Quest runtime commands. */
oneway interface IRuntimeSessionCallback {
    void onHapticRequest(String hand, float amplitude, long durationNs, float frequencyHz);
}
