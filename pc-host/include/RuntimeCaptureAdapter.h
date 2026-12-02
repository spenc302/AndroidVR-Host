#pragma once

#include "AvrmClient.h"

namespace androidvr {

/**
 * Runtime adapters obtain the active game's stereo image, encode it as H.264,
 * and expose complete access units through pollEncodedFrame().
 *
 * The adapter must preserve packed side-by-side layout and use a monotonic
 * presentation timestamp. SDK-specific implementations are separate modules.
 */
class RuntimeCaptureAdapter {
public:
    virtual ~RuntimeCaptureAdapter() = default;
    virtual RuntimeBackend backend() const = 0;
    virtual bool initialize() = 0;
    virtual bool pollEncodedFrame(EncodedFrameView& frame) = 0;
    virtual void shutdown() = 0;
};

} // namespace androidvr
