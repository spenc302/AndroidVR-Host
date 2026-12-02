package com.androidvrhost.runtime

import android.app.Service
import android.content.Intent
import android.os.IBinder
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
    private val sessionId = UUID.randomUUID().toString()
    private var applicationState = "idle"
    private var latestTrackingJson: String? = null
    private var latestTrackingAtMs = 0L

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
                .put("supported_apis", JSONArray())
                .put("planned_api_targets", JSONArray().put("openxr").put("openvr").put("oculus"))
                .put("implemented", JSONObject()
                    .put("application_lifecycle", true)
                    .put("latest_tracking_sample", true)
                    .put("view_configuration", false)
                    .put("action_state_mapping", false)
                    .put("haptics", false)
                    .put("eye_frame_submission", false))
                .toString()
        }

        override fun getLatestTrackingJson(): String = synchronized(lock) {
            latestTrackingJson ?: ""
        }

        override fun updateTrackingSample(sampleJson: String) {
            val parsed = JSONObject(sampleJson)
            synchronized(lock) {
                latestTrackingJson = parsed.toString()
                latestTrackingAtMs = SystemClock.elapsedRealtime()
            }
        }

        override fun setApplicationState(state: String) {
            require(state in APPLICATION_STATES) { "Unsupported application state: $state" }
            synchronized(lock) { applicationState = state }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    companion object {
        private val APPLICATION_STATES = setOf("idle", "starting", "running", "stopping", "error")
    }
}
