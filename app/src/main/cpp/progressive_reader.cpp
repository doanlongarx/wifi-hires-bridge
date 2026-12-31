#include "progressive_reader.h"

#include <algorithm>
#include <chrono>
#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>

ProgressiveReader::~ProgressiveReader() {
    close();
}

bool ProgressiveReader::open(const std::string& path, uint64_t totalBytes, uint64_t downloadedBytes, bool completed) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (fd_ >= 0) {
        ::close(fd_);
        fd_ = -1;
    }
    path_ = path;
    pos_ = 0;
    totalBytes_ = totalBytes;
    downloadedBytes_ = downloadedBytes;
    completed_ = completed;
    aborted_ = false;
    return ensureFdOpenLocked() || !completed;
}

bool ProgressiveReader::openFd(int fd, uint64_t totalBytes) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (fd_ >= 0) {
        ::close(fd_);
        fd_ = -1;
    }
    if (fd < 0) return false;
    path_.clear();
    fd_ = fd;
    pos_ = 0;
    struct stat st {};
    if (totalBytes == 0 && ::fstat(fd_, &st) == 0 && st.st_size > 0) {
        totalBytes = static_cast<uint64_t>(st.st_size);
    }
    totalBytes_ = totalBytes;
    downloadedBytes_ = totalBytes;
    completed_ = true;
    aborted_ = false;
    return true;
}

bool ProgressiveReader::ensureFdOpenLocked() {
    if (fd_ >= 0) return true;
    if (path_.empty()) return false;
    fd_ = ::open(path_.c_str(), O_RDONLY);
    return fd_ >= 0;
}

void ProgressiveReader::updateProgress(uint64_t downloadedBytes, uint64_t totalBytes, bool completed) {
    {
        std::lock_guard<std::mutex> lock(mutex_);
        if (totalBytes > 0) totalBytes_ = totalBytes;
        if (downloadedBytes > downloadedBytes_) downloadedBytes_ = downloadedBytes;
        if (completed) {
            completed_ = true;
            if (totalBytes_ > 0 && downloadedBytes_ < totalBytes_) {
                downloadedBytes_ = totalBytes_;
            }
        }
    }
    cv_.notify_all();
}

void ProgressiveReader::abort() {
    {
        std::lock_guard<std::mutex> lock(mutex_);
        aborted_ = true;
    }
    cv_.notify_all();
}

void ProgressiveReader::close() {
    {
        std::lock_guard<std::mutex> lock(mutex_);
        aborted_ = true;
        if (fd_ >= 0) {
            ::close(fd_);
            fd_ = -1;
        }
    }
    cv_.notify_all();
}

size_t ProgressiveReader::read(void* dst, size_t bytesToRead) {
    if (!dst || bytesToRead == 0) return 0;

    std::unique_lock<std::mutex> lock(mutex_);
    size_t totalRead = 0;
    auto* out = static_cast<uint8_t*>(dst);

    while (totalRead < bytesToRead) {
        if (aborted_) break;

        if (!ensureFdOpenLocked()) {
            if (completed_) break;
            cv_.wait_for(lock, std::chrono::milliseconds(100));
            continue;
        }

        struct stat st {};
        uint64_t diskSize = 0;
        if (::fstat(fd_, &st) == 0 && st.st_size > 0) {
            diskSize = static_cast<uint64_t>(st.st_size);
        }
        uint64_t availEnd = completed_
            ? std::max(downloadedBytes_, diskSize)
            : ((downloadedBytes_ > 0 && diskSize > 0)
                ? std::min(downloadedBytes_, diskSize)
                : downloadedBytes_);

        if (pos_ >= availEnd) {
            if (completed_) break;
            cv_.wait_for(lock, std::chrono::milliseconds(80));
            continue;
        }

        uint64_t canRead = std::min<uint64_t>(bytesToRead - totalRead, availEnd - pos_);
        if (::lseek64(fd_, static_cast<off64_t>(pos_), SEEK_SET) < 0) {
            break;
        }
        ssize_t n = ::read(fd_, out + totalRead, static_cast<size_t>(canRead));
        if (n > 0) {
            pos_ += static_cast<uint64_t>(n);
            totalRead += static_cast<size_t>(n);
        } else if (n == 0) {
            if (completed_) break;
            cv_.wait_for(lock, std::chrono::milliseconds(50));
        } else {
            break;
        }
    }

    return totalRead;
}

bool ProgressiveReader::seek(int64_t offset, int origin) {
    std::unique_lock<std::mutex> lock(mutex_);
    int64_t target = 0;
    if (origin == SEEK_SET) {
        target = offset;
    } else if (origin == SEEK_CUR) {
        target = static_cast<int64_t>(pos_) + offset;
    } else if (origin == SEEK_END) {
        uint64_t endSize = totalBytes_;
        if (endSize == 0 && ensureFdOpenLocked()) {
            struct stat st {};
            if (::fstat(fd_, &st) == 0 && st.st_size > 0) {
                endSize = static_cast<uint64_t>(st.st_size);
            }
        }
        if (endSize == 0 && !completed_) return false;
        target = static_cast<int64_t>(endSize) + offset;
    } else {
        return false;
    }

    if (target < 0) return false;
    uint64_t uTarget = static_cast<uint64_t>(target);

    // Wait briefly if seeking slightly ahead while progressive download is catching up
    if (!completed_ && totalBytes_ > 0 && uTarget > totalBytes_) {
        return false;
    }
    pos_ = uTarget;
    return true;
}

uint64_t ProgressiveReader::tell() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return pos_;
}

uint64_t ProgressiveReader::totalSize() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return totalBytes_;
}

uint64_t ProgressiveReader::downloadedSize() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return downloadedBytes_;
}

bool ProgressiveReader::isCompleted() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return completed_;
}

bool ProgressiveReader::isAborted() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return aborted_;
}
