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
 * This first Binder slice owns lifecycle and latest tracking state; it is not yet
 * a complete OpenXR runtime, graphics compositor or frame-submission implementation.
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
            .put("name", "AndroidVR Host Runtime Service")
            .put("protocol_major", 1)
            .put("protocol_minor", 1)
            .put("transport", "android-binder-aidl")
            .put("scope", "same-application")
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
                    .put("view_configuration", false)
                    .put("action_state_mapping", false)
                    .put("haptics", true)
                    .put("eye_frame_submission", false))
                .toString()
        }

        override fun getLatestTrackingJson(): String = synchronized(lock) {
            val stored = latestTrackingJson ?: return@synchronized ""
            val sample = JSONObject(stored)
            val offset = questMinusHostOffsetNs
            if (offset != null) {
                sample.put("host_time_ns", sample.optLong("time_ns") - offset)
                sample.put("clock_offset_ns", offset)
            }
            sample.toString()
        }

        override fun updateTrackingSample(sampleJson: String) {
            val parsed = TrackingSampleValidator.parse(sampleJson)
            synchronized(lock) {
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

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        callbacks.kill()
        super.onDestroy()
    }

    companion object {
        private val APPLICATION_STATES = setOf("idle", "starting", "running", "stopping", "error")
    }
}
