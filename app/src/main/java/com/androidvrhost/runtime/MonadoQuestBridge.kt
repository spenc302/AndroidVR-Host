package com.androidvrhost.runtime

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.SystemClock
import org.freedesktop.monado.androidvr.IAndroidVRQuestBridge
import org.json.JSONObject

/**
 * One-way bridge from the phone host to the separately installed Monado runtime APK.
 *
 * The runtime APK protects this service with a signature permission. Both APKs must therefore
 * be signed with the same signing certificate for this bridge to connect.
 */
class MonadoQuestBridge(
    context: Context,
    private val onStatus: (String) -> Unit = {}
) : AutoCloseable {
    private val appContext = context.applicationContext
    @Volatile private var remote: IAndroidVRQuestBridge? = null
    @Volatile private var bound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            remote = IAndroidVRQuestBridge.Stub.asInterface(service)
            onStatus("Monado runtime Quest tracking bridge connected.")
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remote = null
            onStatus("Monado runtime Quest tracking bridge disconnected.")
        }

        override fun onBindingDied(name: ComponentName?) {
            remote = null
            onStatus("Monado runtime bridge binding died; reconnect after restarting the runtime.")
        }

        override fun onNullBinding(name: ComponentName?) {
            remote = null
            onStatus("Monado runtime did not expose the AndroidVR Quest bridge.")
        }
    }

    fun bind(): Boolean {
        if (bound) return true
        val intent = Intent(ACTION_QUEST_BRIDGE).setPackage(MONADO_RUNTIME_PACKAGE)
        return try {
            appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE).also {
                bound = it
                if (!it) onStatus("Monado runtime APK is not installed or its Quest bridge is unavailable.")
            }
        } catch (error: SecurityException) {
            onStatus("Monado bridge permission denied. Build both APKs with the same signing key.")
            false
        } catch (error: Exception) {
            onStatus("Unable to bind to Monado runtime: ${error.message ?: "unknown error"}")
            false
        }
    }

    /**
     * Publishes the validated, recentered head pose. The host timestamp from the existing clock
     * synchronizer is in elapsed-realtime nanoseconds; convert it to System.nanoTime's monotonic
     * clock domain before passing it to Monado.
     */
    fun publishTrackingSample(json: String) {
        val target = remote ?: return
        try {
            val sample = JSONObject(json)
            val head = sample.optJSONObject("head") ?: return
            val position = head.optJSONArray("position") ?: return
            val orientation = head.optJSONArray("orientation") ?: return
            if (position.length() != 3 || orientation.length() != 4) return

            val elapsedNow = SystemClock.elapsedRealtimeNanos()
            val monotonicNow = System.nanoTime()
            val elapsedSample = sample.optLong("host_time_ns", -1L)
            val monotonicSample = if (elapsedSample > 0L) {
                monotonicNow + (elapsedSample - elapsedNow)
            } else {
                monotonicNow
            }

            target.updateHeadPose(
                monotonicSample,
                position.optDouble(0).toFloat(),
                position.optDouble(1).toFloat(),
                position.optDouble(2).toFloat(),
                orientation.optDouble(0).toFloat(),
                orientation.optDouble(1).toFloat(),
                orientation.optDouble(2).toFloat(),
                orientation.optDouble(3).toFloat(),
                head.optBoolean("position_valid", false),
                head.optBoolean("orientation_valid", head.optBoolean("valid", false))
            )
        } catch (_: Exception) {
            // Tracking transport is best-effort; never block the media or Quest control path.
        }
    }

    override fun close() {
        remote = null
        if (bound) {
            runCatching { appContext.unbindService(connection) }
            bound = false
        }
    }

    companion object {
        const val MONADO_RUNTIME_PACKAGE =
            "org.freedesktop.monado.openxr_runtime.out_of_process"
        const val ACTION_QUEST_BRIDGE =
            "org.freedesktop.monado.androidvr.QUEST_BRIDGE"
    }
}
