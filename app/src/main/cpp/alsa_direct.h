#pragma once

#include <cstdint>
#include <string>
#include <vector>

struct AlsaCardInfo {
    int cardIndex = -1;
    std::string cardId;
    std::string cardName;
    bool isUsb = false;
};

class AlsaDirectDriver {
public:
    AlsaDirectDriver() = default;
    ~AlsaDirectDriver();

    static std::vector<AlsaCardInfo> detectCards();

    bool open(int cardIndex, int deviceIndex, uint32_t sampleRateHz, uint32_t preferredBitDepth, uint32_t channels);
    bool writeFrames(const int32_t* interleaved32, uint32_t numFrames, uint32_t sourceChannels);
    void close();

    uint32_t activeSampleRateHz() const { return activeRateHz_; }
    uint32_t activeBitDepth() const { return activeBitDepth_; }
    uint32_t activeChannels() const { return activeChannels_; }

private:
    bool configureHwParams(uint32_t rateHz, uint32_t bitDepth, uint32_t channels);
    bool configureSwParams();

    int pcmFd_ = -1;
    uint32_t activeRateHz_ = 48000;
    uint32_t activeBitDepth_ = 24;
    uint32_t activeChannels_ = 2;
    uint8_t subslotBytes_ = 4;
    uint32_t periodFrames_ = 1024;
    std::vector<uint8_t> stagingBytes_;
};
