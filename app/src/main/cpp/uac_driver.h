#pragma once

#include <atomic>
#include <cstdint>
#include <string>
#include <vector>

struct UacAltSetting {
    uint8_t interfaceNumber = 0;
    uint8_t altSetting = 0;
    uint8_t subslotSize = 4;      // bytes per sample slot (2, 3, 4)
    uint8_t bitResolution = 24;   // 16, 24, 32
    uint8_t channels = 2;
    uint8_t endpointAddr = 0;
    uint16_t maxPacketSize = 0;
    uint8_t interval = 1;
    uint8_t syncType = 0;         // 0x04=async, 0x08=adaptive, 0x0C=sync
    bool isPcm = true;
    bool hasSamplingFreqControl = true;
    std::vector<uint32_t> discreteRatesHz;
};

struct UacDeviceCapabilities {
    bool valid = false;
    int uacVersion = 2;           // 1 or 2
    uint16_t bcdUSB = 0;
    uint16_t bcdADC = 0;
    uint8_t audioControlInterface = 0;
    uint8_t clockSourceId = 0;
    uint8_t featureUnitId = 0;
    bool hasHardwareVolume = false;
    uint32_t maxBitDepth = 16;
    std::vector<uint32_t> supportedRatesHz;
    std::vector<UacAltSetting> altSettings;
};

class UacDriver {
public:
    UacDriver() = default;
    ~UacDriver();

    bool init(
        int usbFd,
        const uint8_t* rawDescriptors,
        size_t descLen,
        const std::vector<int>& claimedInterfaces = {}
    );
    bool close();
    bool releaseAndReattachKernelDrivers();
    static bool reattachKernelDrivers(int usbFd, const std::vector<int>& interfaceNumbers);

    const UacDeviceCapabilities& capabilities() const { return caps_; }

    bool configureFormat(uint32_t sampleRateHz, uint32_t preferredBitDepth, uint32_t channels, bool lowLatency = false);
    bool setHardwareVolumeDb(float db);
    bool writeFrames(const int32_t* interleaved32, uint32_t numFrames, uint32_t sourceChannels);
    void stopStreaming();

    uint32_t activeSampleRateHz() const { return activeRateHz_; }
    uint32_t activeBitDepth() const { return activeBitDepth_; }
    uint32_t activeChannels() const { return activeChannels_; }
    uint8_t activeSubslotSize() const { return activeSubslotSize_; }
    uint32_t urbRingLatencyMs() const {
        return (activeUrbCount_ * packetsPerUrb_ * packetIntervalUs_) / 1000U;
    }

private:
    bool parseDescriptors(const uint8_t* data, size_t len);
    void probeSupportedRates();
    uint32_t computePacketIntervalUs(const UacAltSetting& alt, uint32_t rateHz) const;
    bool sendUac2ClockSetCur(uint32_t rateHz);
    bool sendUac1EndpointSetCur(uint8_t epAddr, uint32_t rateHz);
    bool setInterfaceAlt(uint8_t iface, uint8_t alt);
    bool allocateUrbRing();
    void freeUrbRing();
    bool submitUrb(size_t index, uint32_t totalBytes, const std::vector<uint32_t>& packetSizes);
    int reapCompletedUrb(int timeoutMs);
    void discardAllUrbs();

    int usbFd_ = -1;
    UacDeviceCapabilities caps_{};
    std::vector<int> claimedInterfaces_;
    std::vector<int> streamingInterfaces_;

    UacAltSetting activeAlt_{};
    uint32_t activeRateHz_ = 48000;
    uint32_t activeBitDepth_ = 24;
    uint32_t activeChannels_ = 2;
    uint8_t activeSubslotSize_ = 4;

    uint32_t packetIntervalUs_ = 125;
    uint32_t packetsPerUrb_ = 8;
    uint32_t activeUrbCount_ = NUM_URBS;
    uint64_t bresenhamAccum_ = 0;
    uint32_t consecutiveUrbErrors_ = 0;

    static constexpr size_t NUM_URBS = 8;
    static constexpr uint32_t MAX_PACKETS_PER_URB = 32;

    struct UrbSlot {
        std::vector<uint8_t> urbStructStorage;
        std::vector<uint8_t> dataBuffer;
        bool inFlight = false;
    };
    std::vector<UrbSlot> urbRing_;
    size_t nextUrbIndex_ = 0;

    // Persistent frame-aligned wire FIFO across writeFrames calls to avoid truncated ISO packets
    std::vector<uint8_t> pendingWireBytes_;
    size_t pendingOffset_ = 0;
};
