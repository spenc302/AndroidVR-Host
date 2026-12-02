#pragma once

#include <cstdint>
#include <vector>
#include <dxgi.h>

namespace androidvr {

/** Owned packed side-by-side stereo image copied out of a runtime mirror. */
struct OwnedStereoTextureFrame {
    std::vector<std::uint8_t> pixels;
    std::uint32_t width = 0;
    std::uint32_t height = 0;
    DXGI_FORMAT format = DXGI_FORMAT_UNKNOWN;
    std::uint64_t frameId = 0;
    std::uint64_t presentationTimeNs = 0;
};

} // namespace androidvr
