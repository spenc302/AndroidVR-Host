package com.androidvrhost.runtime

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Surface

/**
 * Owns the user-consented Android screen-capture session.
 * This produces mono display video, not native stereo eye buffers.
 */
class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            releaseVirtualDisplay()
            projection = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private val binder = object : IScreenCaptureControl.Stub() {
        override fun attachSurface(surface: Surface, width: Int, height: Int, densityDpi: Int) {
            require(width > 0 && height > 0 && densityDpi > 0) { "Invalid screen capture dimensions" }
            val activeProjection = checkNotNull(projection) { "MediaProjection is not ready" }
            releaseVirtualDisplay()
            virtualDisplay = checkNotNull(activeProjection.createVirtualDisplay(
                "AndroidVR-Phone-Screen",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                null,
                mainHandler
            )) { "Unable to create phone screen virtual display" }
        }

        override fun stopCapture() = stopProjection()
        override fun isCapturing(): Boolean = projection != null && virtualDisplay != null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val resultData = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA) as? Intent
        }
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        return try {
            createNotificationChannel()
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }

            if (projection == null) {
                val manager = getSystemService(MediaProjectionManager::class.java)
                projection = checkNotNull(manager.getMediaProjection(resultCode, resultData)) {
                    "Android did not provide a MediaProjection session"
                }.also { it.registerCallback(projectionCallback, mainHandler) }
            }
            START_NOT_STICKY
        } catch (_: Exception) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            START_NOT_STICKY
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Phone screen streaming", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(): Notification =
        if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("AndroidVR screen mirroring")
                .setContentText("Phone display is being streamed to the Quest.")
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("AndroidVR screen mirroring")
                .setContentText("Phone display is being streamed to the Quest.")
                .setOngoing(true)
                .build()
        }

    private fun releaseVirtualDisplay() {
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
    }

    private fun stopProjection() {
        releaseVirtualDisplay()
        val active = projection
        projection = null
        if (active != null) {
            try { active.unregisterCallback(projectionCallback) } catch (_: Exception) {}
            try { active.stop() } catch (_: Exception) {}
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        releaseVirtualDisplay()
        val active = projection
        projection = null
        if (active != null) {
            try { active.unregisterCallback(projectionCallback) } catch (_: Exception) {}
            try { active.stop() } catch (_: Exception) {}
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESULT_CODE = "androidvr.screen_capture.result_code"
        const val EXTRA_RESULT_DATA = "androidvr.screen_capture.result_data"
        private const val CHANNEL_ID = "androidvr_screen_capture"
        private const val NOTIFICATION_ID = 5102
    }
}
