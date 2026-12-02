#pragma once

#include "AvrmClient.h"
#include <condition_variable>
#include <cstddef>
#include <cstdint>
#include <deque>
#include <mutex>
#include <vector>
#include <utility>

namespace androidvr {

struct OwnedEncodedFrame {
    std::vector<std::uint8_t> bytes;
    std::uint32_t width = 0;
    std::uint32_t height = 0;
    std::uint64_t frameId = 0;
    std::uint64_t presentationTimeNs = 0;
    bool keyFrame = false;
    bool codecConfig = false;

    EncodedFrameView view() const noexcept {
        return {bytes.data(), bytes.size(), width, height, frameId,
                presentationTimeNs, keyFrame, codecConfig};
    }
};

/** Bounded low-latency queue. Runtime callbacks never wait for network I/O. */
class FrameQueue {
public:
    explicit FrameQueue(std::size_t capacity = 3)
        : capacity_(capacity == 0 ? 1 : capacity) {}

    bool push(OwnedEncodedFrame frame) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (closed_) return false;

        if (frames_.size() >= capacity_) {
            auto stale = frames_.begin();
            while (stale != frames_.end() &&
                   (stale->codecConfig || stale->keyFrame)) ++stale;
            if (stale == frames_.end()) {
                if (!frame.codecConfig && !frame.keyFrame) {
                    ++dropped_;
                    return false;
                }
                stale = frames_.begin();
            }
            frames_.erase(stale);
            ++dropped_;
        }
        frames_.push_back(std::move(frame));
        condition_.notify_one();
        return true;
    }

    bool pop(OwnedEncodedFrame& frame) {
        std::unique_lock<std::mutex> lock(mutex_);
        condition_.wait(lock, [this] { return closed_ || !frames_.empty(); });
        if (frames_.empty()) return false;
        frame = std::move(frames_.front());
        frames_.pop_front();
        return true;
    }

    void close() {
        std::lock_guard<std::mutex> lock(mutex_);
        closed_ = true;
        condition_.notify_all();
    }

    void clear() {
        std::lock_guard<std::mutex> lock(mutex_);
        frames_.clear();
    }

    std::uint64_t droppedFrames() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return dropped_;
    }

    std::size_t size() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return frames_.size();
    }

private:
    const std::size_t capacity_;
    mutable std::mutex mutex_;
    std::condition_variable condition_;
    std::deque<OwnedEncodedFrame> frames_;
    std::uint64_t dropped_ = 0;
    bool closed_ = false;
};

} // namespace androidvr
