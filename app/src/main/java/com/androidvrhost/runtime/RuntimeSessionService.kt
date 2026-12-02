package com.androidvrhost.runtime

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.RemoteCallbackList
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * App-private Android-native session coordinator.
 * This exposes normalized session data to same-package adapters; it is not itself
 * a Khronos OpenXR runtime, loader target, or graphics compositor.
 */
class RuntimeSessionService : Service() {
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

    private val binder = object : IRuntimeSession.Stub() {
        override fun getProtocolInfo(): String = JSONObject()
            .put("name", "AndroidVR Host Runtime Session")
            .put("protocol_major", 1)
            .put("protocol_minor", 2)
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
                .put("tracking_age_ms", age)
                .put("clock_sync_available", questMinusHostOffsetNs != null)
                .put("quest_minus_host_offset_ns", questMinusHostOffsetNs ?: JSONObject.NULL)
                .put("clock_round_trip_ns", clockRoundTripNs ?: JSONObject.NULL)
                .put("clock_sync_age_ms", if (clockSyncAtMs == 0L) JSONObject.NULL else
                    (SystemClock.elapsedRealtime() - clockSyncAtMs).coerceAtLeast(0L))
                .put("supported_apis", JSONArray())
                .put("planned_api_targets", JSONArray().put("openxr").put("openvr").put("oculus"))
                .put("implemented", JSONObject()
                    .put("application_lifecycle", true)
                    .put("latest_tracking_sample", true)
                    .put("quest_view_configuration_samples", true)
                    .put("view_configuration_access", true)
                    .put("action_state_mapping", true)
                    .put("freshness_checked_tracking_access", true)
                    .put("haptics", true)
                    .put("eye_frame_submission", false))
                .toString()
        }

        override fun getLatestTrackingJson(): String = synchronized(lock) {
            val stored = latestTrackingJson ?: return@synchronized ""
            withClockMetadataLocked(JSONObject(stored)).toString()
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
                .put("time_source", sample.optString("time_source"))
                .put("coordinate_space", sample.optJSONObject("coordinate_space"))
                .put("actions", actions)
            questMinusHostOffsetNs?.let { offset ->
                result.put("host_time_ns", sample.optLong("time_ns") - offset)
                result.put("clock_offset_ns", offset)
            }
            result.toString()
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
        return JSONObject(stored)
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

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        callbacks.kill()
        super.onDestroy()
    }

    companion object {
        private val APPLICATION_STATES = setOf("idle", "starting", "running", "stopping", "error")
    }
}
