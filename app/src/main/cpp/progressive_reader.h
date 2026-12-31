#pragma once

#include <atomic>
#include <condition_variable>
#include <cstddef>
#include <cstdint>
#include <mutex>
#include <string>

class ProgressiveReader {
public:
    ProgressiveReader() = default;
    ~ProgressiveReader();

    bool open(const std::string& path, uint64_t totalBytes, uint64_t downloadedBytes, bool completed);
    bool openFd(int fd, uint64_t totalBytes);
    void updateProgress(uint64_t downloadedBytes, uint64_t totalBytes, bool completed);
    void abort();
    void close();

    size_t read(void* dst, size_t bytesToRead);
    bool seek(int64_t offset, int origin);
    uint64_t tell() const;
    uint64_t totalSize() const;
    uint64_t downloadedSize() const;
    bool isCompleted() const;
    bool isAborted() const;

private:
    bool ensureFdOpenLocked();

    mutable std::mutex mutex_;
    std::condition_variable cv_;

    std::string path_;
    int fd_ = -1;
    uint64_t pos_ = 0;
    uint64_t totalBytes_ = 0;
    uint64_t downloadedBytes_ = 0;
    bool completed_ = false;
    bool aborted_ = false;
};
