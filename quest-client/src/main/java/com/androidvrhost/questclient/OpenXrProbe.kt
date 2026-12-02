package com.androidvrhost.questclient

import android.content.Context

/**
 * Native OpenXR runtime diagnostic. Creates and destroys an instance and
 * verifies HMD system/view configuration discovery; it does not start a session.
 */
object OpenXrProbe {
    init {
        System.loadLibrary("androidvr_openxr")
    }

    external fun probe(context: Context): String
}
