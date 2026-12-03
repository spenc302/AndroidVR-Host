package org.freedesktop.monado.androidvr;

import android.view.Surface;

interface IAndroidVRQuestBridge {
    oneway void updateHeadPose(
        long hostMonotonicTimeNs,
        float positionX,
        float positionY,
        float positionZ,
        float orientationX,
        float orientationY,
        float orientationZ,
        float orientationW,
        boolean positionValid,
        boolean orientationValid
    );

    oneway void updateViewConfiguration(
        int viewCount,
        in float[] fovAngles,
        in int[] widths,
        in int[] heights,
        long displayPeriodNs
    );

    oneway void updateControllerState(
        int handIndex,
        long hostMonotonicTimeNs,
        float positionX,
        float positionY,
        float positionZ,
        float orientationX,
        float orientationY,
        float orientationZ,
        float orientationW,
        boolean poseValid,
        float trigger,
        float squeeze,
        float stickX,
        float stickY,
        boolean primary,
        boolean secondary,
        boolean menu,
        boolean stickClick
    );

    void setOutputSurface(in Surface surface);
    void clearOutputSurface();
}
