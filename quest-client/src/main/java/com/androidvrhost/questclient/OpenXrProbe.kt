package com.androidvrhost.questclient

import android.content.Context

/**
 * Native OpenXR loader/runtime diagnostic.
 * This does not create an OpenXR session or render stereo frames yet.
 */
object OpenXrProbe {
    init {
        System.loadLibrary("androidvr_openxr")
    }

    external fun probe(context: Context): String
}
