package com.androidvrhost.runtime

import org.json.JSONArray
import org.json.JSONObject

/** Validates the Quest tracking envelope before it enters the shared session state. */
object TrackingSampleValidator {
    fun parse(json: String): JSONObject {
        require(json.length in 2..32 * 1024) { "Tracking sample size is outside the allowed range" }
        val sample = JSONObject(json)
        require(sample.optString("type") == "tracking_sample") { "Unexpected tracking sample type" }
        val sampleTimeNs = sample.optLong("time_ns", -1L)
        require(sampleTimeNs >= 0L) { "Tracking timestamp is missing or invalid" }
        require(sample.optLong("predicted_display_time_ns", -1L) == sampleTimeNs) {
            "Predicted display time must match the sample's Quest clock timestamp"
        }
        require(sample.optLong("predicted_display_period_ns", -1L) in 1L..100_000_000L) {
            "Predicted display period is missing or outside the supported range"
        }
        require(sample.optString("time_source") == "quest_monotonic") { "Unsupported tracking time source" }
        val coordinateSpace = sample.optJSONObject("coordinate_space")
            ?: error("Tracking sample has no coordinate-space metadata")
        require(coordinateSpace.optString("name") == "local" &&
            coordinateSpace.optString("handedness") == "right" &&
            coordinateSpace.optString("units") == "meters" &&
            coordinateSpace.optString("up") == "+y" &&
            coordinateSpace.optString("forward") == "-z") {
            "Unsupported tracking coordinate space"
        }

        val head = sample.optJSONObject("head") ?: error("Tracking sample has no head pose")
        validateBoolean(head, "valid")
        validateVector(head, "position", 3)
        validateQuaternion(head, "orientation", "valid")

        val hands = sample.optJSONObject("hands") ?: error("Tracking sample has no hands object")
        validateHand(hands, "left")
        validateHand(hands, "right")

        val controllers = sample.optJSONObject("controllers") ?: error("Tracking sample has no controllers object")
        validateController(controllers, "left")
        validateController(controllers, "right")

        sample.optJSONObject("view_configuration")?.let { configuration ->
            val views = configuration.optJSONArray("views") ?: error("View configuration has no views array")
            val count = configuration.optInt("view_count", -1)
            require(count == views.length() && count in 0..4) { "Invalid view configuration count" }
            if (count > 0) require(count >= 2) { "A stereo headset requires at least two views" }
            for (index in 0 until views.length()) {
                val view = views.optJSONObject(index) ?: error("Invalid eye view")
                val fov = view.optJSONObject("fov") ?: error("Eye view has no FOV")
                val left = fov.optDouble("left", Double.NaN)
                val right = fov.optDouble("right", Double.NaN)
                val up = fov.optDouble("up", Double.NaN)
                val down = fov.optDouble("down", Double.NaN)
                require(left.isFinite() && right.isFinite() && up.isFinite() && down.isFinite() &&
                    left < 0.0 && right > 0.0 && up > 0.0 && down < 0.0) {
                    "Invalid eye FOV angles"
                }
                validateBoolean(view, "pose_valid")
                val pose = view.optJSONObject("pose") ?: error("Eye view has no pose")
                validateVector(pose, "position", 3)
                validateQuaternion(pose, "orientation", "pose_valid")
                val resolution = view.optJSONObject("resolution") ?: error("Eye view has no resolution")
                val width = resolution.optInt("width", -1)
                val height = resolution.optInt("height", -1)
                require(width in 64..8192 && height in 64..8192 && width % 2 == 0 && height % 2 == 0) {
                    "Invalid eye swapchain resolution"
                }
            }
        }
        return sample
    }

    private fun validateHand(parent: JSONObject, name: String) {
        val hand = parent.optJSONObject(name) ?: error("Missing $name hand state")
        validateBoolean(hand, "active")
        if (!hand.optBoolean("active")) return
        val joints = hand.optJSONArray("joints") ?: error("Active $name hand has no joint array")
        require(joints.length() in 1..26) { "Invalid $name hand joint count" }
        for (index in 0 until joints.length()) {
            val joint = joints.optJSONObject(index) ?: error("Invalid $name hand joint")
            validateBoolean(joint, "position_valid")
            validateBoolean(joint, "orientation_valid")
            validateVector(joint, "position", 3)
            validateQuaternion(joint, "orientation", "orientation_valid")
            val radius = joint.optDouble("radius", Double.NaN)
            require(radius.isFinite() && radius >= 0.0) { "Invalid hand joint radius" }
        }
    }

    private fun validateController(parent: JSONObject, name: String) {
        val controller = parent.optJSONObject(name) ?: error("Missing $name controller state")
        validateBoolean(controller, "pose_valid")
        validateVector(controller, "position", 3)
        validateQuaternion(controller, "orientation", "pose_valid")
        val trigger = controller.optDouble("trigger", Double.NaN)
        val squeeze = controller.optDouble("squeeze", Double.NaN)
        require(trigger.isFinite() && trigger in 0.0..1.0) { "Invalid $name trigger value" }
        require(squeeze.isFinite() && squeeze in 0.0..1.0) { "Invalid $name squeeze value" }
        val stick = controller.optJSONArray("stick") ?: error("Missing $name thumbstick state")
        validateArray(stick, 2)
        for (button in arrayOf("primary", "secondary", "menu", "stick_click")) {
            validateBoolean(controller, button)
        }
    }

    private fun validateQuaternion(parent: JSONObject, key: String = "orientation", validFlag: String? = null) {
        val values = parent.optJSONArray(key) ?: error("Missing quaternion $key")
        validateArray(values, 4)
        if (validFlag != null && !parent.optBoolean(validFlag, false)) return
        val magnitude = kotlin.math.sqrt((0 until 4).sumOf { values.optDouble(it) * values.optDouble(it) })
        require(magnitude in 0.95..1.05) { "Quaternion $key is not normalized" }
    }

    private fun validateVector(parent: JSONObject, key: String, size: Int) {
        val values = parent.optJSONArray(key) ?: error("Missing vector $key")
        validateArray(values, size)
    }

    private fun validateBoolean(parent: JSONObject, key: String) {
        require(parent.has(key) && parent.opt(key) is Boolean) { "Missing or invalid boolean $key" }
    }

    private fun validateArray(values: JSONArray, size: Int) {
        require(values.length() == size) { "Unexpected vector length" }
        for (index in 0 until size) {
            val value = values.optDouble(index, Double.NaN)
            require(value.isFinite()) { "Non-finite tracking value" }
        }
    }
}
