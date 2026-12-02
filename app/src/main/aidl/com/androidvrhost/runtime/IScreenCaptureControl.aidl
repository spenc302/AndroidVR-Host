package com.androidvrhost.runtime;

import android.view.Surface;

/** Private control interface for user-consented phone screen mirroring. */
interface IScreenCaptureControl {
    void attachSurface(in Surface surface, int width, int height, int densityDpi);
    void stopCapture();
    boolean isCapturing();
}
