package com.androidvrhost.apps

import android.graphics.drawable.Drawable

data class InstalledAndroidApp(
    val packageName: String,
    val label: String,
    val icon: Drawable,
    val advertisesOpenXr: Boolean
)
