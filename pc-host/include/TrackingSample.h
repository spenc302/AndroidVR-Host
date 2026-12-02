#pragma once

#include <cstdint>
#include <string>

namespace androidvr {

struct TrackedPose {
    bool valid = false;
    float position[3]{0.0f, 0.0f, 0.0f};
    float orientation[4]{0.0f, 0.0f, 0.0f, 1.0f};
};

struct TrackedController {
    TrackedPose pose;
    float trigger = 0.0f;
    float squeeze = 0.0f;
    float stickX = 0.0f;
    float stickY = 0.0f;
    bool primary = false;
    bool secondary = false;
    bool menu = false;
    bool stickClick = false;
};

struct TrackingSample {
    std::uint64_t timeNs = 0;
    TrackedPose head;
    TrackedController left;
    TrackedController right;
};

/** Strict, bounded parser for the Quest tracking_sample JSON schema. */
bool parseTrackingSample(const std::string& json, TrackingSample& sample);

} // namespace androidvr
