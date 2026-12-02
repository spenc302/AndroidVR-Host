package com.androidvrhost.questclient

import android.app.Activity
import android.content.Context

/** Native OpenXR runtime diagnostics and immersive-session controls. */
object OpenXrProbe {
    init {
        System.loadLibrary("androidvr_openxr")
    }

    external fun probe(context: Context): String
    external fun startSession(activity: Activity, hostAddress: String): String
    external fun stopSession()
    external fun applyHaptic(hand: String, amplitude: Float, durationNs: Long, frequencyHz: Float): Boolean
}
