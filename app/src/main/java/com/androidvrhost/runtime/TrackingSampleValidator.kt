package com.androidvrhost.runtime

import org.json.JSONArray
import org.json.JSONObject

/** Validates the Quest tracking envelope before it enters the shared session state. */
object TrackingSampleValidator {
    fun parse(json: String): JSONObject {
        require(json.length in 2..32 * 1024) { "Tracking sample size is outside the allowed range" }
        val sample = JSONObject(json)
        require(sample.optString("type") == "tracking_sample") { "Unexpected tracking sample type" }
        require(sample.optLong("time_ns", -1L) >= 0L) { "Tracking timestamp is missing or invalid" }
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
        validateVector(head, "position", 3)
        validateVector(head, "orientation", 4)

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
        if (!hand.optBoolean("active", false)) return
        val joints = hand.optJSONArray("joints") ?: error("Active $name hand has no joint array")
        require(joints.length() in 1..26) { "Invalid $name hand joint count" }
        for (index in 0 until joints.length()) {
            val joint = joints.optJSONObject(index) ?: error("Invalid $name hand joint")
            validateVector(joint, "position", 3)
            validateVector(joint, "orientation", 4)
            val radius = joint.optDouble("radius", Double.NaN)
            require(radius.isFinite() && radius >= 0.0) { "Invalid hand joint radius" }
        }
    }

    private fun validateController(parent: JSONObject, name: String) {
        val controller = parent.optJSONObject(name) ?: error("Missing $name controller state")
        validateVector(controller, "position", 3)
        validateVector(controller, "orientation", 4)
        val trigger = controller.optDouble("trigger", Double.NaN)
        val squeeze = controller.optDouble("squeeze", Double.NaN)
        require(trigger.isFinite() && trigger in 0.0..1.0) { "Invalid $name trigger value" }
        require(squeeze.isFinite() && squeeze in 0.0..1.0) { "Invalid $name squeeze value" }
        val stick = controller.optJSONArray("stick") ?: error("Missing $name thumbstick state")
        validateArray(stick, 2)
    }

    private fun validateVector(parent: JSONObject, key: String, size: Int) {
        val values = parent.optJSONArray(key) ?: error("Missing vector $key")
        validateArray(values, size)
    }

    private fun validateArray(values: JSONArray, size: Int) {
        require(values.length() == size) { "Unexpected vector length" }
        for (index in 0 until size) {
            val value = values.optDouble(index, Double.NaN)
            require(value.isFinite()) { "Non-finite tracking value" }
        }
    }
}
