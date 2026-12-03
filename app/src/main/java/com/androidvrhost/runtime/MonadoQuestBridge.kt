package com.androidvrhost.runtime

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.SystemClock
import android.view.Surface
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
    @Volatile private var lastViewConfigSignature: String? = null
    @Volatile private var recommendedOutputWidth = 2560
    @Volatile private var recommendedOutputHeight = 1440
    @Volatile private var questViewConfigAvailable = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            remote = IAndroidVRQuestBridge.Stub.asInterface(service)
            lastViewConfigSignature = null
            questViewConfigAvailable = false
            onStatus("Monado runtime Quest tracking bridge connected.")
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remote = null
            lastViewConfigSignature = null
            questViewConfigAvailable = false
            onStatus("Monado runtime Quest tracking bridge disconnected.")
        }

        override fun onBindingDied(name: ComponentName?) {
            remote = null
            lastViewConfigSignature = null
            questViewConfigAvailable = false
            if (bound) runCatching { appContext.unbindService(this) }
            bound = false
            onStatus("Monado runtime bridge binding died; reconnect after restarting the runtime.")
        }

        override fun onNullBinding(name: ComponentName?) {
            remote = null
            lastViewConfigSignature = null
            questViewConfigAvailable = false
            if (bound) runCatching { appContext.unbindService(this) }
            bound = false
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

            val viewConfiguration = sample.optJSONObject("view_configuration")
            val views = viewConfiguration?.optJSONArray("views")
            if (views != null && views.length() == 2) {
                val fovAngles = FloatArray(8)
                val widths = IntArray(2)
                val heights = IntArray(2)
                var validViews = true
                for (index in 0 until 2) {
                    val view = views.optJSONObject(index)
                    if (view == null) {
                        validViews = false
                        break
                    }
                    val fov = view.optJSONObject("fov")
                    if (fov == null) {
                        validViews = false
                        break
                    }
                    fovAngles[index * 4] = fov.optDouble("left", Double.NaN).toFloat()
                    fovAngles[index * 4 + 1] = fov.optDouble("right", Double.NaN).toFloat()
                    fovAngles[index * 4 + 2] = fov.optDouble("up", Double.NaN).toFloat()
                    fovAngles[index * 4 + 3] = fov.optDouble("down", Double.NaN).toFloat()
                    val resolution = view.optJSONObject("resolution")
                    if (resolution == null) {
                        validViews = false
                        break
                    }
                    widths[index] = resolution.optInt("width", -1)
                    heights[index] = resolution.optInt("height", -1)
                    if (widths[index] !in 64..8192 || heights[index] !in 64..8192 ||
                        !fovAngles.slice(index * 4 until index * 4 + 4).all { it.isFinite() }) {
                        validViews = false
                    }
                }
                if (validViews) {
                    val periodNs = sample.optLong("predicted_display_period_ns", 0L)
                    recommendedOutputWidth = widths.sum()
                    recommendedOutputHeight = maxOf(heights[0], heights[1])
                    val signature = views.toString() + ":" + periodNs
                    val delivered = if (signature == lastViewConfigSignature) {
                        true
                    } else {
                        runCatching {
                            target.updateViewConfiguration(2, fovAngles, widths, heights, periodNs)
                            lastViewConfigSignature = signature
                        }.isSuccess
                    }
                    if (delivered) questViewConfigAvailable = true
                }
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
                head.optBoolean("valid", false),
                head.optBoolean("valid", false)
            )

            val controllers = sample.optJSONObject("controllers")
            val handNames = arrayOf("left", "right")
            for (handIndex in handNames.indices) {
                val controller = controllers?.optJSONObject(handNames[handIndex]) ?: continue
                val controllerPosition = controller.optJSONArray("position") ?: continue
                val controllerOrientation = controller.optJSONArray("orientation") ?: continue
                val stick = controller.optJSONArray("stick") ?: continue
                if (controllerPosition.length() != 3 ||
                    controllerOrientation.length() != 4 || stick.length() != 2) continue
                val values = FloatArray(9) { index ->
                    when (index) {
                        0 -> controllerPosition.optDouble(0).toFloat()
                        1 -> controllerPosition.optDouble(1).toFloat()
                        2 -> controllerPosition.optDouble(2).toFloat()
                        3 -> controllerOrientation.optDouble(0).toFloat()
                        4 -> controllerOrientation.optDouble(1).toFloat()
                        5 -> controllerOrientation.optDouble(2).toFloat()
                        6 -> controllerOrientation.optDouble(3).toFloat()
                        7 -> stick.optDouble(0).toFloat()
                        else -> stick.optDouble(1).toFloat()
                    }
                }
                if (!values.all { it.isFinite() }) continue
                target.updateControllerState(
                    handIndex,
                    monotonicSample,
                    values[0], values[1], values[2],
                    values[3], values[4], values[5], values[6],
                    controller.optBoolean("pose_valid", false),
                    controller.optDouble("trigger", 0.0).toFloat().coerceIn(0f, 1f),
                    controller.optDouble("squeeze", 0.0).toFloat().coerceIn(0f, 1f),
                    values[7], values[8],
                    controller.optBoolean("primary", false),
                    controller.optBoolean("secondary", false),
                    controller.optBoolean("menu", false),
                    controller.optBoolean("stick_click", false)
                )
            }
        } catch (_: Exception) {
            // Tracking transport is best-effort; never block the media or Quest control path.
        }
    }

    fun hasQuestViewConfiguration(): Boolean = questViewConfigAvailable

    fun recommendedPackedOutputSize(): Pair<Int, Int> =
        Pair(recommendedOutputWidth, recommendedOutputHeight)

    fun isConnected(): Boolean = remote != null

    fun setOutputSurface(surface: Surface): Boolean {
        val target = remote ?: return false
        return runCatching {
            target.setOutputSurface(surface)
            true
        }.getOrDefault(false)
    }

    fun clearOutputSurface() {
        runCatching { remote?.clearOutputSurface() }
    }

    override fun close() {
        remote = null
        questViewConfigAvailable = false
        lastViewConfigSignature = null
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
