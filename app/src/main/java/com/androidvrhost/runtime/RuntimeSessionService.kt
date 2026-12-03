package com.androidvrhost.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.RemoteCallbackList
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * App-private Android-native session coordinator.
 * This exposes normalized session data to same-package adapters; it is not itself
 * a Khronos OpenXR runtime, loader target, or graphics compositor.
 */
class RuntimeSessionService : Service() {
    private data class RecenterTransform(val origin: DoubleArray, val inverseYaw: DoubleArray)

    private val lock = Any()
    private val callbackLock = Any()
    private val callbacks = RemoteCallbackList<IRuntimeSessionCallback>()
    private val sessionId = UUID.randomUUID().toString()
    private var applicationState = "idle"
    private var latestTrackingJson: String? = null
    private var latestTrackingAtMs = 0L
    private var questMinusHostOffsetNs: Long? = null
    private var clockRoundTripNs: Long? = null
    private var clockSyncAtMs = 0L
    private var recenterTransform: RecenterTransform? = null

    private val binder = object : IRuntimeSession.Stub() {
        override fun getProtocolInfo(): String = JSONObject()
            .put("name", "AndroidVR Host Runtime Session")
            .put("protocol_major", 1)
            .put("protocol_minor", 3)
            .put("transport", "android-binder-aidl")
            .put("scope", "same-application")
            .put("openxr_runtime", false)
            .toString()

        override fun getStatusJson(): String = synchronized(lock) {
            val age: Any = if (latestTrackingAtMs == 0L) JSONObject.NULL
                else (SystemClock.elapsedRealtime() - latestTrackingAtMs).coerceAtLeast(0L)
            JSONObject()
                .put("session_id", sessionId)
                .put("application_state", applicationState)
                .put("tracking_available", latestTrackingJson != null)
                .put("tracking_fresh", latestTrackingAtMs != 0L &&
                    (SystemClock.elapsedRealtime() - latestTrackingAtMs) in 0L..1_000L)
                .put("tracking_age_ms", age)
                .put("tracking_recentered", recenterTransform != null)
                .put("clock_sync_available", questMinusHostOffsetNs != null)
                .put("quest_minus_host_offset_ns", questMinusHostOffsetNs ?: JSONObject.NULL)
                .put("clock_round_trip_ns", clockRoundTripNs ?: JSONObject.NULL)
                .put("clock_sync_age_ms", if (clockSyncAtMs == 0L) JSONObject.NULL else
                    (SystemClock.elapsedRealtime() - clockSyncAtMs).coerceAtLeast(0L))
                .put("supported_apis", JSONArray())
                .put("planned_api_targets", JSONArray()
                    .put("native_android_openxr")
                    .put("windows_openxr_guest_bridge")
                    .put("windows_openvr_compatibility"))
                .put("execution_scope", "phone_local_windows_games_with_quest_headset")
                .put("implemented", JSONObject()
                    .put("application_lifecycle", true)
                    .put("latest_tracking_sample", true)
                    .put("quest_view_configuration_samples", true)
                    .put("view_configuration_access", true)
                    .put("action_state_mapping", true)
                    .put("freshness_checked_tracking_access", true)
                    .put("yaw_recenter_and_origin_translation", true)
                    .put("quest_predicted_frame_metadata", true)
                    .put("normalized_controller_state_access", true)
                    .put("openxr_runtime_entry_point", false)
                    .put("openxr_action_bindings", false)
                    .put("windows_guest_abi_runtime", false)
                    .put("windows_guest_ipc_server", true)
                    .put("winlator_engine_embedded", false)
                    .put("steam_library_integration", false)
                    .put("host_predicted_display_time_model", false)
                    .put("haptics", true)
                    .put("eye_frame_submission", false))
                .toString()
        }

        override fun getLatestTrackingJson(): String = synchronized(lock) {
            val sample = freshTrackingSampleLocked(1_000L) ?: return@synchronized ""
            withClockMetadataLocked(sample).toString()
        }

        override fun getTrackingFrameJson(maxAgeMs: Long): String = synchronized(lock) {
            val sample = freshTrackingSampleLocked(maxAgeMs) ?: return@synchronized ""
            withClockMetadataLocked(sample).toString()
        }

        override fun getViewConfigurationJson(maxAgeMs: Long): String = synchronized(lock) {
            val sample = freshTrackingSampleLocked(maxAgeMs) ?: return@synchronized ""
            val configuration = sample.optJSONObject("view_configuration")
                ?: return@synchronized ""
            val result = JSONObject(configuration.toString())
                .put("sample_time_ns", sample.optLong("time_ns"))
                .put("predicted_display_time_ns", sample.optLong("predicted_display_time_ns"))
                .put("predicted_display_period_ns", sample.optLong("predicted_display_period_ns"))
                .put("time_source", sample.optString("time_source"))
                .put("coordinate_space", sample.optJSONObject("coordinate_space"))
            questMinusHostOffsetNs?.let { offset ->
                result.put("host_time_ns", sample.optLong("time_ns") - offset)
                result.put("clock_offset_ns", offset)
            }
            result.toString()
        }

        override fun getActionStateJson(maxAgeMs: Long): String = synchronized(lock) {
            val sample = freshTrackingSampleLocked(maxAgeMs) ?: return@synchronized ""
            val controllers = sample.optJSONObject("controllers")
                ?: return@synchronized ""
            val actions = JSONObject()
            for (hand in arrayOf("left", "right")) {
                val controller = controllers.optJSONObject(hand) ?: return@synchronized ""
                val handState = JSONObject()
                    .put("pose_valid", controller.optBoolean("pose_valid", false))
                    .put("grip_pose", JSONObject()
                        .put("position", copyArray(controller.optJSONArray("position")))
                        .put("orientation", copyArray(controller.optJSONArray("orientation"))))
                    .put("trigger", controller.optDouble("trigger", 0.0).coerceIn(0.0, 1.0))
                    .put("squeeze", controller.optDouble("squeeze", 0.0).coerceIn(0.0, 1.0))
                    .put("thumbstick", copyArray(controller.optJSONArray("stick")))
                    .put("primary", controller.optBoolean("primary", false))
                    .put("secondary", controller.optBoolean("secondary", false))
                    .put("menu", controller.optBoolean("menu", false))
                    .put("stick_click", controller.optBoolean("stick_click", false))
                actions.put(hand, handState)
            }
            val result = JSONObject()
                .put("type", "action_state")
                .put("sample_time_ns", sample.optLong("time_ns"))
                .put("predicted_display_time_ns", sample.optLong("predicted_display_time_ns"))
                .put("predicted_display_period_ns", sample.optLong("predicted_display_period_ns"))
                .put("time_source", sample.optString("time_source"))
                .put("coordinate_space", sample.optJSONObject("coordinate_space"))
                .put("actions", actions)
            questMinusHostOffsetNs?.let { offset ->
                result.put("host_time_ns", sample.optLong("time_ns") - offset)
                result.put("clock_offset_ns", offset)
            }
            result.toString()
        }

        override fun recenterTracking() {
            synchronized(lock) {
                val stored = latestTrackingJson ?: error("No Quest tracking sample is available")
                val age = SystemClock.elapsedRealtime() - latestTrackingAtMs
                require(age in 0L..1_000L) { "Quest tracking sample is too old to recenter" }
                val head = JSONObject(stored).optJSONObject("head")
                    ?: error("Tracking sample has no head pose")
                require(head.optBoolean("valid", false)) { "Head pose is not currently valid" }
                val origin = readArray(head.optJSONArray("position"), 3)
                val q = readArray(head.optJSONArray("orientation"), 4)
                val yaw = atan2(
                    2.0 * (q[3] * q[1] + q[0] * q[2]),
                    1.0 - 2.0 * (q[1] * q[1] + q[0] * q[0])
                )
                recenterTransform = RecenterTransform(
                    origin,
                    doubleArrayOf(0.0, -sin(yaw / 2.0), 0.0, cos(yaw / 2.0))
                )
            }
        }

        override fun clearTrackingRecenter() {
            synchronized(lock) { recenterTransform = null }
        }

        override fun updateTrackingSample(sampleJson: String) {
            val parsed = TrackingSampleValidator.parse(sampleJson)
            synchronized(lock) {
                val previous = latestTrackingJson?.let { JSONObject(it).optLong("time_ns", -1L) } ?: -1L
                require(parsed.optLong("time_ns") > previous) { "Tracking timestamps must increase" }
                latestTrackingJson = parsed.toString()
                latestTrackingAtMs = SystemClock.elapsedRealtime()
            }
        }

        override fun updateClockSync(questMinusHostOffsetNs: Long, roundTripNs: Long) {
            require(roundTripNs in 0L..500_000_000L) { "Clock-sync round trip is too large" }
            synchronized(lock) {
                val previous = this@RuntimeSessionService.questMinusHostOffsetNs
                this@RuntimeSessionService.questMinusHostOffsetNs =
                    if (previous == null) questMinusHostOffsetNs
                    else previous + (questMinusHostOffsetNs - previous) / 4L
                clockRoundTripNs = roundTripNs
                clockSyncAtMs = SystemClock.elapsedRealtime()
            }
        }

        override fun setApplicationState(state: String) {
            require(state in APPLICATION_STATES) { "Unsupported application state: $state" }
            synchronized(lock) { applicationState = state }
        }

        override fun registerCallback(callback: IRuntimeSessionCallback) {
            callbacks.register(callback)
        }

        override fun unregisterCallback(callback: IRuntimeSessionCallback) {
            callbacks.unregister(callback)
        }

        override fun requestHaptic(hand: String, amplitude: Float, durationNs: Long, frequencyHz: Float) {
            require(hand == "left" || hand == "right") { "Hand must be left or right" }
            require(amplitude.isFinite() && amplitude in 0f..1f) { "Invalid haptic amplitude" }
            require(durationNs in 1L..2_000_000_000L) { "Haptic duration must be between 1 ns and 2 s" }
            require(frequencyHz.isFinite() && (frequencyHz == 0f || frequencyHz in 1f..320f)) {
                "Haptic frequency must be zero (runtime default) or 1-320 Hz"
            }
            synchronized(callbackLock) {
                val count = callbacks.beginBroadcast()
                try {
                    for (index in 0 until count) {
                        callbacks.getBroadcastItem(index).onHapticRequest(
                            hand, amplitude, durationNs, frequencyHz
                        )
                    }
                } finally {
                    callbacks.finishBroadcast()
                }
            }
        }
    }

    private fun freshTrackingSampleLocked(maxAgeMs: Long): JSONObject? {
        require(maxAgeMs in 1L..1_000L) { "Tracking freshness window must be 1-1000 ms" }
        val stored = latestTrackingJson ?: return null
        val age = SystemClock.elapsedRealtime() - latestTrackingAtMs
        if (age < 0L || age > maxAgeMs) return null
        return applyRecenterLocked(JSONObject(stored))
    }

    private fun applyRecenterLocked(sample: JSONObject): JSONObject {
        val transform = recenterTransform ?: return sample
        val origin = transform.origin
        val inverse = transform.inverseYaw
        sample.optJSONObject("head")?.let {
            transformPose(it, origin, inverse, "valid", "valid")
        }
        val controllers = sample.optJSONObject("controllers")
        for (hand in arrayOf("left", "right")) {
            controllers?.optJSONObject(hand)?.let {
                transformPose(it, origin, inverse, "pose_valid", "pose_valid")
            }
        }
        val hands = sample.optJSONObject("hands")
        for (hand in arrayOf("left", "right")) {
            val joints = hands?.optJSONObject(hand)?.optJSONArray("joints") ?: continue
            for (index in 0 until joints.length()) {
                joints.optJSONObject(index)?.let {
                    transformPose(it, origin, inverse, "position_valid", "orientation_valid")
                }
            }
        }
        val views = sample.optJSONObject("view_configuration")?.optJSONArray("views")
        if (views != null) {
            for (index in 0 until views.length()) {
                val view = views.optJSONObject(index) ?: continue
                val viewPose = view.optJSONObject("pose") ?: continue
                if (view.optBoolean("pose_valid", false)) {
                    transformPose(viewPose, origin, inverse)
                }
            }
        }
        sample.optJSONObject("coordinate_space")?.put("name", "local_recentered")
        return sample
    }

    private fun transformPose(
        pose: JSONObject,
        origin: DoubleArray,
        inverse: DoubleArray,
        positionValidityFlag: String? = null,
        orientationValidityFlag: String? = null
    ) {
        pose.optJSONArray("position")?.let { values ->
            if (values.length() == 3 &&
                (positionValidityFlag == null || pose.optBoolean(positionValidityFlag, false))) {
                val relative = doubleArrayOf(
                    values.optDouble(0) - origin[0],
                    values.optDouble(1) - origin[1],
                    values.optDouble(2) - origin[2]
                )
                val rotated = rotateVector(inverse, relative)
                pose.put("position", JSONArray().put(rotated[0]).put(rotated[1]).put(rotated[2]))
            }
        }
        pose.optJSONArray("orientation")?.let { values ->
            if (values.length() == 4 &&
                (orientationValidityFlag == null || pose.optBoolean(orientationValidityFlag, false))) {
                val q = readArray(values, 4)
                val rotated = multiplyQuaternion(inverse, q)
                pose.put("orientation", JSONArray().put(rotated[0]).put(rotated[1])
                    .put(rotated[2]).put(rotated[3]))
            }
        }
    }

    private fun rotateVector(q: DoubleArray, v: DoubleArray): DoubleArray {
        val ux = q[0]; val uy = q[1]; val uz = q[2]; val s = q[3]
        val dot = ux * v[0] + uy * v[1] + uz * v[2]
        val uu = ux * ux + uy * uy + uz * uz
        val crossX = uy * v[2] - uz * v[1]
        val crossY = uz * v[0] - ux * v[2]
        val crossZ = ux * v[1] - uy * v[0]
        return doubleArrayOf(
            2.0 * dot * ux + (s * s - uu) * v[0] + 2.0 * s * crossX,
            2.0 * dot * uy + (s * s - uu) * v[1] + 2.0 * s * crossY,
            2.0 * dot * uz + (s * s - uu) * v[2] + 2.0 * s * crossZ
        )
    }

    private fun multiplyQuaternion(a: DoubleArray, b: DoubleArray): DoubleArray =
        doubleArrayOf(
            a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
            a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
            a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
            a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
        )

    private fun readArray(values: JSONArray?, size: Int): DoubleArray {
        require(values != null && values.length() == size) { "Unexpected tracking vector length" }
        return DoubleArray(size) { values.optDouble(it) }
    }

    private fun withClockMetadataLocked(sample: JSONObject): JSONObject {
        questMinusHostOffsetNs?.let { offset ->
            sample.put("host_time_ns", sample.optLong("time_ns") - offset)
            sample.put("clock_offset_ns", offset)
        }
        return sample
    }

    private fun copyArray(source: JSONArray?): JSONArray =
        if (source == null) JSONArray() else JSONArray(source.toString())

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "AndroidVR runtime",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the phone-side XR session coordinator available while the headset is connected."
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }.setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("AndroidVR Host")
            .setContentText("Phone-side XR session service is active")
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        callbacks.kill()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "androidvr_runtime"
        private const val NOTIFICATION_ID = 7301
        private val APPLICATION_STATES = setOf("idle", "starting", "running", "stopping", "error")
    }
}
