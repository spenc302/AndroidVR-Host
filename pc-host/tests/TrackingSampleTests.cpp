#include "TrackingSample.h"

#include <cassert>
#include <string>

int main() {
    const std::string valid = R"json({
      "type":"tracking_sample",
      "time_ns":123456789,
      "head":{"valid":true,"position":[0.0,1.6,0.0],"orientation":[0.0,0.0,0.0,1.0]},
      "hands":{"left":{"active":false},"right":{"active":false}},
      "controllers":{
        "left":{"pose_valid":true,"position":[-0.2,1.2,-0.3],"orientation":[0.0,0.0,0.0,1.0],"trigger":0.25,"squeeze":0.5,"stick":[0.1,-0.2],"primary":true,"secondary":false,"menu":false,"stick_click":true},
        "right":{"pose_valid":false,"position":[0.2,1.2,-0.3],"orientation":[0.0,0.0,0.0,1.0],"trigger":0.0,"squeeze":0.0,"stick":[0.0,0.0],"primary":false,"secondary":true,"menu":false,"stick_click":false}
      }
    })json";

    androidvr::TrackingSample sample;
    assert(androidvr::parseTrackingSample(valid, sample));
    assert(sample.timeNs == 123456789);
    assert(sample.head.valid);
    assert(sample.left.pose.valid);
    assert(sample.left.primary);
    assert(sample.left.stickClick);
    assert(!sample.right.pose.valid);
    assert(sample.right.secondary);

    assert(!androidvr::parseTrackingSample("{}", sample));
    assert(!androidvr::parseTrackingSample("{broken", sample));
    assert(!androidvr::parseTrackingSample(
        R"json({"type":"wrong","time_ns":1})json", sample));

    const std::string badQuaternion = R"json({
      "type":"tracking_sample","time_ns":1,
      "head":{"valid":true,"position":[0,0,0],"orientation":[0,0,0,0]},
      "controllers":{
        "left":{"pose_valid":false,"position":[0,0,0],"orientation":[0,0,0,1],"trigger":0,"squeeze":0,"stick":[0,0],"primary":false,"secondary":false,"menu":false,"stick_click":false},
        "right":{"pose_valid":false,"position":[0,0,0],"orientation":[0,0,0,1],"trigger":0,"squeeze":0,"stick":[0,0],"primary":false,"secondary":false,"menu":false,"stick_click":false}
      }
    })json";
    assert(!androidvr::parseTrackingSample(badQuaternion, sample));
    assert(!androidvr::parseTrackingSample(std::string(32769, 'x'), sample));

    const std::string unavailablePose = R"json({
      "type":"tracking_sample","time_ns":2,
      "head":{"valid":false,"position":[0,0,0],"orientation":[0,0,0,0]},
      "controllers":{
        "left":{"pose_valid":false,"position":[0,0,0],"orientation":[0,0,0,0],"trigger":0,"squeeze":0,"stick":[0,0],"primary":false,"secondary":false,"menu":false,"stick_click":false},
        "right":{"pose_valid":false,"position":[0,0,0],"orientation":[0,0,0,0],"trigger":0,"squeeze":0,"stick":[0,0],"primary":false,"secondary":false,"menu":false,"stick_click":false}
      }
    })json";
    assert(androidvr::parseTrackingSample(unavailablePose, sample));
    assert(!sample.head.valid);
    assert(sample.head.orientation[3] == 1.0f);
    return 0;
}
