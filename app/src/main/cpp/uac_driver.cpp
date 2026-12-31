#include "uac_driver.h"

#include <android/log.h>
#include <algorithm>
#include <cerrno>
#include <cstring>
#include <linux/usbdevice_fs.h>
#include <poll.h>
#include <sys/ioctl.h>

#ifndef USBDEVFS_URB_ISO_ASAP
#define USBDEVFS_URB_ISO_ASAP 0x02
#endif

#ifndef USBDEVFS_RELEASEINTERFACE
#define USBDEVFS_RELEASEINTERFACE _IOR('U', 16, unsigned int)
#endif

#ifndef USBDEVFS_CONNECT
#define USBDEVFS_CONNECT _IO('U', 23)
#endif

#define LOG_TAG "HiFiUsbEngine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
constexpr uint8_t USB_DESC_DEVICE = 0x01;
constexpr uint8_t USB_DESC_CONFIG = 0x02;
constexpr uint8_t USB_DESC_INTERFACE = 0x04;
constexpr uint8_t USB_DESC_ENDPOINT = 0x05;
constexpr uint8_t USB_DESC_CS_INTERFACE = 0x24;
constexpr uint8_t USB_DESC_CS_ENDPOINT = 0x25;

constexpr uint8_t USB_CLASS_AUDIO = 0x01;
constexpr uint8_t USB_SUBCLASS_AUDIOCONTROL = 0x01;
constexpr uint8_t USB_SUBCLASS_AUDIOSTREAMING = 0x02;

// UAC CS_INTERFACE subtypes
constexpr uint8_t UAC_AC_HEADER = 0x01;
constexpr uint8_t UAC2_FEATURE_UNIT = 0x06;
constexpr uint8_t UAC2_CLOCK_SOURCE = 0x0A;

// UAC2 requests
constexpr uint8_t UAC2_CUR = 0x01;
constexpr uint8_t UAC2_RANGE = 0x02;
constexpr uint8_t UAC2_CS_SAM_FREQ_CONTROL = 0x01;
constexpr uint8_t UAC2_FU_VOLUME_CONTROL = 0x02;

// UAC1 requests
constexpr uint8_t UAC1_SET_CUR = 0x01;
constexpr uint8_t UAC1_SAMPLING_FREQ_CONTROL = 0x01;

constexpr uint32_t kCandidateRates[] = {44100U, 48000U, 88200U, 96000U, 176400U, 192000U, 352800U, 384000U};

inline bool is44kFamily(uint32_t rateHz) {
    return (rateHz % 44100U) == 0 || (rateHz % 11025U) == 0;
}
} // namespace

UacDriver::~UacDriver() {
    close();
}

bool UacDriver::init(
    int usbFd,
    const uint8_t* rawDescriptors,
    size_t descLen,
    const std::vector<int>& claimedInterfaces
) {
    close();
    if (usbFd < 0 || !rawDescriptors || descLen < 9) {
        LOGE("UacDriver::init invalid args (fd=%d, len=%zu)", usbFd, descLen);
        return false;
    }
    usbFd_ = usbFd;

    if (!parseDescriptors(rawDescriptors, descLen)) {
        LOGE("Failed to parse USB Audio descriptors (len=%zu)", descLen);
        return false;
    }

    probeSupportedRates();

    caps_.maxBitDepth = 16;
    streamingInterfaces_.clear();
    claimedInterfaces_.clear();

    for (const auto& alt : caps_.altSettings) {
        if (alt.bitResolution > caps_.maxBitDepth) {
            caps_.maxBitDepth = alt.bitResolution;
        }
    }
    // Only track interfaces for release/reattach when the caller ACTUALLY claimed them!
    // (probeUsbDevice passes empty claimedInterfaces so it never touches kernel snd-usb-audio.)
    if (!claimedInterfaces.empty()) {
        for (const auto& alt : caps_.altSettings) {
            streamingInterfaces_.push_back(static_cast<int>(alt.interfaceNumber));
            claimedInterfaces_.push_back(static_cast<int>(alt.interfaceNumber));
        }
        for (int ifno : claimedInterfaces) {
            if (ifno >= 0) {
                claimedInterfaces_.push_back(ifno);
            }
        }
        if (!caps_.altSettings.empty() || caps_.audioControlInterface > 0) {
            claimedInterfaces_.push_back(static_cast<int>(caps_.audioControlInterface));
        }
    }

    auto sortAndDedupe = [](std::vector<int>& vec) {
        std::sort(vec.begin(), vec.end());
        vec.erase(std::unique(vec.begin(), vec.end()), vec.end());
    };
    sortAndDedupe(streamingInterfaces_);
    sortAndDedupe(claimedInterfaces_);

    caps_.valid = !caps_.altSettings.empty();

    std::string claimedStr;
    for (size_t i = 0; i < claimedInterfaces_.size(); ++i) {
        if (i > 0) claimedStr += ",";
        claimedStr += std::to_string(claimedInterfaces_[i]);
    }
    std::string streamStr;
    for (size_t i = 0; i < streamingInterfaces_.size(); ++i) {
        if (i > 0) streamStr += ",";
        streamStr += std::to_string(streamingInterfaces_[i]);
    }

    LOGI("UAC%d init valid=%d bcdUSB=0x%04x bcdADC=0x%04x acIf=%u clockId=%u fuId=%u maxBits=%u alts=%zu rates=%zu claimed=[%s] streaming=[%s]",
         caps_.uacVersion, caps_.valid ? 1 : 0,
         caps_.bcdUSB, caps_.bcdADC, caps_.audioControlInterface,
         caps_.clockSourceId, caps_.featureUnitId, caps_.maxBitDepth,
         caps_.altSettings.size(), caps_.supportedRatesHz.size(),
         claimedStr.c_str(), streamStr.c_str());

    for (size_t i = 0; i < caps_.altSettings.size(); ++i) {
        const auto& a = caps_.altSettings[i];
        LOGI("  Alt[%zu]: if=%u alt=%u ep=0x%02x ch=%u bits=%u subslot=%u maxPkt=%u intv=%u freqCtrl=%d rates=%zu",
             i, a.interfaceNumber, a.altSetting, a.endpointAddr,
             a.channels, a.bitResolution, a.subslotSize, a.maxPacketSize,
             a.interval, a.hasSamplingFreqControl ? 1 : 0, a.discreteRatesHz.size());
    }
    return caps_.valid;
}

bool UacDriver::releaseAndReattachKernelDrivers() {
    if (usbFd_ < 0) {
        claimedInterfaces_.clear();
        streamingInterfaces_.clear();
        return false;
    }

    stopStreaming();

    // Reset all AudioStreaming interfaces to alt 0 (zero-bandwidth idle) before release
    for (int ifno : streamingInterfaces_) {
        if (ifno < 0) continue;
        bool altReset = setInterfaceAlt(static_cast<uint8_t>(ifno), 0);
        LOGI("USBDEVFS_SETINTERFACE(if=%d, alt=0) -> %s", ifno, altReset ? "OK" : "ERR");
    }

    if (claimedInterfaces_.empty()) {
        LOGW("releaseAndReattachKernelDrivers: no tracked USB interfaces to release");
        return false;
    }

    // Pass 1: Release ALL claimed interfaces first so AudioControl probe can bind sibling streaming interfaces cleanly
    for (int ifno : claimedInterfaces_) {
        if (ifno < 0) continue;
        unsigned int uif = static_cast<unsigned int>(ifno);
        int rel = ::ioctl(usbFd_, USBDEVFS_RELEASEINTERFACE, &uif);
        if (rel >= 0) {
            LOGI("USBDEVFS_RELEASEINTERFACE(if=%d) -> OK", ifno);
        } else {
            LOGW("USBDEVFS_RELEASEINTERFACE(if=%d) -> ret=%d errno=%d (%s)",
                 ifno, rel, errno, std::strerror(errno));
        }
    }

    // Pass 2: Explicitly re-attach Linux kernel snd-usb-audio driver on every claimed interface
    bool anyConnected = false;
    for (int ifno : claimedInterfaces_) {
        if (ifno < 0) continue;
        struct usbdevfs_ioctl cmd {};
        cmd.ifno = ifno;
        cmd.ioctl_code = USBDEVFS_CONNECT;
        cmd.data = nullptr;
        int ret = ::ioctl(usbFd_, USBDEVFS_IOCTL, &cmd);
        if (ret >= 0) {
            LOGI("USBDEVFS_CONNECT(if=%d) -> OK (ret=%d)", ifno, ret);
            anyConnected = true;
        } else {
            LOGW("USBDEVFS_CONNECT(if=%d) -> ret=%d errno=%d (%s)",
                 ifno, ret, errno, std::strerror(errno));
        }
    }

    claimedInterfaces_.clear();
    streamingInterfaces_.clear();
    return anyConnected;
}

bool UacDriver::close() {
    bool reattached = true;
    if (usbFd_ >= 0) {
        reattached = releaseAndReattachKernelDrivers();
    } else {
        stopStreaming();
        claimedInterfaces_.clear();
        streamingInterfaces_.clear();
    }
    freeUrbRing();
    pendingWireBytes_.clear();
    pendingOffset_ = 0;
    usbFd_ = -1;
    caps_ = UacDeviceCapabilities{};
    activeAlt_ = UacAltSetting{};
    return reattached;
}

bool UacDriver::reattachKernelDrivers(int usbFd, const std::vector<int>& interfaceNumbers) {
    if (usbFd < 0 || interfaceNumbers.empty()) return false;
    std::vector<int> sorted;
    sorted.reserve(interfaceNumbers.size());
    for (int ifno : interfaceNumbers) {
        if (ifno >= 0) sorted.push_back(ifno);
    }
    std::sort(sorted.begin(), sorted.end());
    sorted.erase(std::unique(sorted.begin(), sorted.end()), sorted.end());

    for (int ifno : sorted) {
        unsigned int uif = static_cast<unsigned int>(ifno);
        int rel = ::ioctl(usbFd, USBDEVFS_RELEASEINTERFACE, &uif);
        LOGI("Static USBDEVFS_RELEASEINTERFACE(if=%d) -> ret=%d errno=%d (%s)",
             ifno, rel, (rel < 0 ? errno : 0), (rel < 0 ? std::strerror(errno) : "OK"));
    }

    bool anyReattached = false;
    for (int ifno : sorted) {
        struct usbdevfs_ioctl cmd {};
        cmd.ifno = ifno;
        cmd.ioctl_code = USBDEVFS_CONNECT;
        cmd.data = nullptr;
        int ret = ::ioctl(usbFd, USBDEVFS_IOCTL, &cmd);
        if (ret >= 0) {
            LOGI("Static USBDEVFS_CONNECT(if=%d) -> OK (ret=%d)", ifno, ret);
            anyReattached = true;
        } else {
            LOGW("Static USBDEVFS_CONNECT(if=%d) -> ret=%d errno=%d (%s)",
                 ifno, ret, errno, std::strerror(errno));
        }
    }
    return anyReattached;
}

bool UacDriver::parseDescriptors(const uint8_t* data, size_t len) {
    caps_ = UacDeviceCapabilities{};

    size_t pos = 0;
    int configCount = 0;
    int currentSubClass = -1;
    int currentProtocol = 0;

    UacAltSetting pendingAlt{};
    bool hasPendingAlt = false;

    auto commitPendingAlt = [&]() {
        if (hasPendingAlt &&
            pendingAlt.isPcm &&
            pendingAlt.endpointAddr != 0 &&
            pendingAlt.maxPacketSize > 0 &&
            pendingAlt.subslotSize >= 2 &&
            pendingAlt.subslotSize <= 4) {
            caps_.altSettings.push_back(pendingAlt);
        }
        hasPendingAlt = false;
    };

    while (pos + 2 <= len) {
        uint8_t bLength = data[pos];
        uint8_t bType = data[pos + 1];
        if (bLength < 2 || pos + bLength > len) break;

        const uint8_t* d = data + pos;

        if (bType == USB_DESC_DEVICE && bLength >= 18) {
            caps_.bcdUSB = static_cast<uint16_t>(d[2]) | (static_cast<uint16_t>(d[3]) << 8);
        } else if (bType == USB_DESC_CONFIG && bLength >= 9) {
            commitPendingAlt();
            configCount++;
            // Stop at a second configuration if the active config already exposed valid AudioStreaming alts
            if (configCount > 1 && !caps_.altSettings.empty()) {
                break;
            }
        } else if (bType == USB_DESC_INTERFACE && bLength >= 9) {
            commitPendingAlt();
            uint8_t bIfNum = d[2];
            uint8_t bAlt = d[3];
            uint8_t bClass = d[5];
            uint8_t bSubClass = d[6];
            uint8_t bProto = d[7];

            currentSubClass = (bClass == USB_CLASS_AUDIO) ? bSubClass : -1;
            currentProtocol = bProto;

            if (bClass == USB_CLASS_AUDIO && bSubClass == USB_SUBCLASS_AUDIOCONTROL) {
                caps_.audioControlInterface = bIfNum;
                caps_.uacVersion = (bProto == 0x20) ? 2 : 1;
            } else if (bClass == USB_CLASS_AUDIO && bSubClass == USB_SUBCLASS_AUDIOSTREAMING && bAlt > 0) {
                pendingAlt = UacAltSetting{};
                pendingAlt.interfaceNumber = bIfNum;
                pendingAlt.altSetting = bAlt;
                pendingAlt.channels = 2;
                pendingAlt.subslotSize = 2;
                pendingAlt.bitResolution = 16;
                pendingAlt.isPcm = true;
                pendingAlt.hasSamplingFreqControl = true;
                hasPendingAlt = true;
            }
        } else if (bType == USB_DESC_CS_INTERFACE && currentSubClass == USB_SUBCLASS_AUDIOCONTROL && bLength >= 4) {
            uint8_t subtype = d[2];
            if (subtype == UAC_AC_HEADER && bLength >= 5) {
                caps_.bcdADC = static_cast<uint16_t>(d[3]) | (static_cast<uint16_t>(d[4]) << 8);
                caps_.uacVersion = (caps_.bcdADC >= 0x0200) ? 2 : 1;
            }
            bool isUac2 = (caps_.uacVersion == 2 || currentProtocol == 0x20);
            if (isUac2) {
                if (subtype == UAC2_CLOCK_SOURCE && caps_.clockSourceId == 0) {
                    caps_.clockSourceId = d[3];
                } else if (subtype == UAC2_FEATURE_UNIT && bLength >= 10) {
                    caps_.featureUnitId = d[3];
                    uint32_t masterCtrl = static_cast<uint32_t>(d[5]) |
                                          (static_cast<uint32_t>(d[6]) << 8);
                    if ((masterCtrl & 0x0C) != 0) {
                        caps_.hasHardwareVolume = true;
                    }
                }
            } else {
                // UAC1 Feature Unit (subtype 0x06)
                if (subtype == 0x06 && bLength >= 7) {
                    caps_.featureUnitId = d[3];
                    uint8_t ctrlSize = d[5];
                    if (ctrlSize >= 1 && bLength >= static_cast<size_t>(7 + ctrlSize)) {
                        if ((d[6] & 0x02) != 0) caps_.hasHardwareVolume = true;
                    }
                }
            }
        } else if (bType == USB_DESC_CS_INTERFACE && currentSubClass == USB_SUBCLASS_AUDIOSTREAMING && hasPendingAlt && bLength >= 4) {
            uint8_t subtype = d[2];
            bool isUac2 = (caps_.uacVersion == 2 || currentProtocol == 0x20);
            if (subtype == 0x01) {
                // AS_GENERAL
                if (isUac2 && bLength >= 16) {
                    uint32_t bmFormats = static_cast<uint32_t>(d[6]) |
                                         (static_cast<uint32_t>(d[7]) << 8) |
                                         (static_cast<uint32_t>(d[8]) << 16) |
                                         (static_cast<uint32_t>(d[9]) << 24);
                    // Format Type I PCM bit0 (0x01); accept if 0x01 or unspecified
                    pendingAlt.isPcm = (bmFormats == 0) || ((bmFormats & 0x01U) != 0);
                    pendingAlt.channels = std::max<uint8_t>(1, d[10]);
                } else if (!isUac2 && bLength >= 7) {
                    uint16_t wFormatTag = static_cast<uint16_t>(d[5]) | (static_cast<uint16_t>(d[6]) << 8);
                    pendingAlt.isPcm = (wFormatTag == 0x0001); // PCM
                }
            } else if (subtype == 0x02) {
                // FORMAT_TYPE
                if (d[3] != 0x01) {
                    pendingAlt.isPcm = false;
                } else if (isUac2 && bLength >= 6) {
                    pendingAlt.subslotSize = d[4];
                    pendingAlt.bitResolution = d[5];
                } else if (!isUac2 && bLength >= 8) {
                    // UAC1 Format Type I: bNrChannels[4], bSubframeSize[5], bBitResolution[6], bSamFreqType[7]
                    pendingAlt.channels = std::max<uint8_t>(1, d[4]);
                    pendingAlt.subslotSize = d[5];
                    pendingAlt.bitResolution = d[6];
                    uint8_t samType = d[7];
                    if (samType == 0 && bLength >= 14) {
                        uint32_t minF = static_cast<uint32_t>(d[8]) | (static_cast<uint32_t>(d[9]) << 8) | (static_cast<uint32_t>(d[10]) << 16);
                        uint32_t maxF = static_cast<uint32_t>(d[11]) | (static_cast<uint32_t>(d[12]) << 8) | (static_cast<uint32_t>(d[13]) << 16);
                        for (uint32_t r : kCandidateRates) {
                            if (r >= minF && r <= maxF) pendingAlt.discreteRatesHz.push_back(r);
                        }
                    } else if (samType > 0) {
                        for (uint8_t i = 0; i < samType && static_cast<size_t>(8 + i * 3 + 3) <= bLength; ++i) {
                            size_t off = 8 + static_cast<size_t>(i) * 3;
                            uint32_t r = static_cast<uint32_t>(d[off]) |
                                         (static_cast<uint32_t>(d[off + 1]) << 8) |
                                         (static_cast<uint32_t>(d[off + 2]) << 16);
                            pendingAlt.discreteRatesHz.push_back(r);
                        }
                    }
                }
            }
        } else if (bType == USB_DESC_ENDPOINT && currentSubClass == USB_SUBCLASS_AUDIOSTREAMING && hasPendingAlt && bLength >= 7) {
            uint8_t epAddr = d[2];
            uint8_t bmAttr = d[3];
            uint16_t rawMaxPkt = static_cast<uint16_t>(d[4]) | (static_cast<uint16_t>(d[5]) << 8);
            uint8_t interval = std::max<uint8_t>(1, d[6]);
            // Isochronous OUT endpoint
            if ((epAddr & 0x80) == 0 && (bmAttr & 0x03) == 0x01) {
                pendingAlt.endpointAddr = epAddr;
                uint16_t baseSize = rawMaxPkt & 0x07FF;
                uint16_t mult = ((rawMaxPkt >> 11) & 0x03) + 1;
                pendingAlt.maxPacketSize = static_cast<uint16_t>(baseSize * mult);
                pendingAlt.interval = interval;
                pendingAlt.syncType = bmAttr & 0x0C;
            }
        } else if (bType == USB_DESC_CS_ENDPOINT && currentSubClass == USB_SUBCLASS_AUDIOSTREAMING && hasPendingAlt && bLength >= 4) {
            if (caps_.uacVersion == 1 && d[2] == 0x01) {
                pendingAlt.hasSamplingFreqControl = (d[3] & 0x01) != 0;
            }
        }

        pos += bLength;
    }

    commitPendingAlt();
    return !caps_.altSettings.empty();
}

void UacDriver::probeSupportedRates() {
    caps_.supportedRatesHz.clear();

    if (caps_.uacVersion == 2 && caps_.clockSourceId != 0 && usbFd_ >= 0) {
        // Query UAC2 RANGE on Clock Source (2-byte wNumSubRanges + N * 12-byte triplets)
        uint8_t buf[258]{};
        struct usbdevfs_ctrltransfer ctrl {};
        ctrl.bRequestType = 0xA1; // Device-to-host, Class, Interface
        ctrl.bRequest = UAC2_RANGE;
        ctrl.wValue = static_cast<uint16_t>(UAC2_CS_SAM_FREQ_CONTROL << 8);
        ctrl.wIndex = static_cast<uint16_t>((caps_.clockSourceId << 8) | caps_.audioControlInterface);
        ctrl.wLength = sizeof(buf);
        ctrl.timeout = 500;
        ctrl.data = buf;

        int ret = ::ioctl(usbFd_, USBDEVFS_CONTROL, &ctrl);
        if (ret >= 14) {
            uint16_t numSubRanges = static_cast<uint16_t>(buf[0]) | (static_cast<uint16_t>(buf[1]) << 8);
            for (uint16_t i = 0; i < numSubRanges && static_cast<int>(2 + i * 12 + 12) <= ret; ++i) {
                const uint8_t* t = buf + 2 + i * 12;
                uint32_t minR = static_cast<uint32_t>(t[0]) | (static_cast<uint32_t>(t[1]) << 8) |
                                (static_cast<uint32_t>(t[2]) << 16) | (static_cast<uint32_t>(t[3]) << 24);
                uint32_t maxR = static_cast<uint32_t>(t[4]) | (static_cast<uint32_t>(t[5]) << 8) |
                                (static_cast<uint32_t>(t[6]) << 16) | (static_cast<uint32_t>(t[7]) << 24);
                for (uint32_t r : kCandidateRates) {
                    if (r >= minR && r <= maxR) {
                        if (std::find(caps_.supportedRatesHz.begin(), caps_.supportedRatesHz.end(), r) ==
                            caps_.supportedRatesHz.end()) {
                            caps_.supportedRatesHz.push_back(r);
                        }
                    }
                }
            }
        } else {
            LOGW("UAC2 RANGE query returned ret=%d errno=%d", ret, errno);
        }
    }

    if (caps_.supportedRatesHz.empty()) {
        for (const auto& alt : caps_.altSettings) {
            for (uint32_t r : alt.discreteRatesHz) {
                if (std::find(caps_.supportedRatesHz.begin(), caps_.supportedRatesHz.end(), r) ==
                    caps_.supportedRatesHz.end()) {
                    caps_.supportedRatesHz.push_back(r);
                }
            }
        }
    }

    if (caps_.supportedRatesHz.empty()) {
        // Conservative fallback only when descriptors gave zero rates
        if (caps_.uacVersion == 2) {
            caps_.supportedRatesHz = {44100, 48000, 88200, 96000, 176400, 192000};
        } else {
            caps_.supportedRatesHz = {44100, 48000};
        }
    }
    std::sort(caps_.supportedRatesHz.begin(), caps_.supportedRatesHz.end());
}

uint32_t UacDriver::computePacketIntervalUs(const UacAltSetting& alt, uint32_t rateHz) const {
    uint8_t shift = (alt.interval > 0) ? (alt.interval - 1) : 0;
    if (caps_.uacVersion == 2) {
        return 125U << std::min<uint8_t>(shift, 4);
    }

    // UAC1: interval >= 4 almost universally indicates High-Speed microframe encoding (bInterval=4 => 1ms).
    if (alt.interval >= 4) {
        return 125U << std::min<uint8_t>(shift, 6);
    }

    uint32_t fsUs = 1000U << std::min<uint8_t>(shift, 3);
    uint32_t hsUs = 125U << std::min<uint8_t>(shift, 4);
    uint64_t frameBytes = static_cast<uint64_t>(alt.channels) * alt.subslotSize;
    uint64_t fsMaxNeeded = ((static_cast<uint64_t>(rateHz) * fsUs) / 1000000ULL + 1ULL) * frameBytes;
    uint64_t hsMaxNeeded = ((static_cast<uint64_t>(rateHz) * hsUs) / 1000000ULL + 1ULL) * frameBytes;

    // If 1ms packet size exceeds wMaxPacketSize while High-Speed microframe size fits, device is High-Speed UAC1
    if (fsMaxNeeded > alt.maxPacketSize && hsMaxNeeded <= alt.maxPacketSize) {
        return hsUs;
    }
    return fsUs;
}

bool UacDriver::setInterfaceAlt(uint8_t iface, uint8_t alt) {
    if (usbFd_ < 0) return false;
    struct usbdevfs_setinterface setif {};
    setif.interface = iface;
    setif.altsetting = alt;
    int ret = ::ioctl(usbFd_, USBDEVFS_SETINTERFACE, &setif);
    if (ret < 0) {
        LOGW("USBDEVFS_SETINTERFACE(if=%u, alt=%u) failed: errno=%d (%s)", iface, alt, errno, std::strerror(errno));
        return false;
    }
    return true;
}

bool UacDriver::sendUac2ClockSetCur(uint32_t rateHz) {
    if (usbFd_ < 0 || caps_.clockSourceId == 0) return false;
    uint8_t data[4] = {
        static_cast<uint8_t>(rateHz & 0xFF),
        static_cast<uint8_t>((rateHz >> 8) & 0xFF),
        static_cast<uint8_t>((rateHz >> 16) & 0xFF),
        static_cast<uint8_t>((rateHz >> 24) & 0xFF)
    };
    struct usbdevfs_ctrltransfer ctrl {};
    ctrl.bRequestType = 0x21; // Host-to-device, Class, Interface
    ctrl.bRequest = UAC2_CUR;
    ctrl.wValue = static_cast<uint16_t>(UAC2_CS_SAM_FREQ_CONTROL << 8);
    ctrl.wIndex = static_cast<uint16_t>((caps_.clockSourceId << 8) | caps_.audioControlInterface);
    ctrl.wLength = 4;
    ctrl.timeout = 500;
    ctrl.data = data;

    int ret = ::ioctl(usbFd_, USBDEVFS_CONTROL, &ctrl);
    if (ret < 0) {
        LOGW("UAC2 clock SET_CUR(%u Hz) failed: errno=%d (%s)", rateHz, errno, std::strerror(errno));
        return false;
    }
    LOGI("UAC2 Clock Source switched to %u Hz", rateHz);
    return true;
}

bool UacDriver::sendUac1EndpointSetCur(uint8_t epAddr, uint32_t rateHz) {
    if (usbFd_ < 0) return false;
    uint8_t data[3] = {
        static_cast<uint8_t>(rateHz & 0xFF),
        static_cast<uint8_t>((rateHz >> 8) & 0xFF),
        static_cast<uint8_t>((rateHz >> 16) & 0xFF)
    };
    struct usbdevfs_ctrltransfer ctrl {};
    ctrl.bRequestType = 0x22; // Host-to-device, Class, Endpoint
    ctrl.bRequest = UAC1_SET_CUR;
    ctrl.wValue = static_cast<uint16_t>(UAC1_SAMPLING_FREQ_CONTROL << 8);
    ctrl.wIndex = epAddr;
    ctrl.wLength = 3;
    ctrl.timeout = 500;
    ctrl.data = data;

    int ret = ::ioctl(usbFd_, USBDEVFS_CONTROL, &ctrl);
    if (ret < 0) {
        LOGW("UAC1 endpoint SET_CUR(ep=0x%02x, %u Hz) failed: errno=%d (%s)", epAddr, rateHz, errno, std::strerror(errno));
        return false;
    }
    LOGI("UAC1 Endpoint 0x%02x switched to %u Hz", epAddr, rateHz);
    return true;
}

bool UacDriver::setHardwareVolumeDb(float db) {
    if (usbFd_ < 0 || caps_.featureUnitId == 0 || !caps_.hasHardwareVolume) return false;
    // UAC volume is Q8.8 signed integer in 1/256 dB
    float clamped = std::clamp(db, -64.0f, 0.0f);
    int16_t q88 = static_cast<int16_t>(clamped * 256.0f);
    uint8_t data[2] = {
        static_cast<uint8_t>(q88 & 0xFF),
        static_cast<uint8_t>((q88 >> 8) & 0xFF)
    };
    bool ok = false;
    for (uint8_t ch = 0; ch <= activeChannels_; ++ch) {
        struct usbdevfs_ctrltransfer ctrl {};
        ctrl.bRequestType = 0x21;
        ctrl.bRequest = 0x01; // SET_CUR
        ctrl.wValue = static_cast<uint16_t>((UAC2_FU_VOLUME_CONTROL << 8) | ch);
        ctrl.wIndex = static_cast<uint16_t>((caps_.featureUnitId << 8) | caps_.audioControlInterface);
        ctrl.wLength = 2;
        ctrl.timeout = 300;
        ctrl.data = data;
        if (::ioctl(usbFd_, USBDEVFS_CONTROL, &ctrl) >= 0) {
            ok = true;
        }
    }
    return ok;
}

bool UacDriver::configureFormat(uint32_t sampleRateHz, uint32_t preferredBitDepth, uint32_t channels, bool lowLatency) {
    if (!caps_.valid || usbFd_ < 0) return false;
    stopStreaming();

    const UacAltSetting* bestAlt = nullptr;
    uint32_t bestRate = 0;
    int64_t bestScore = INT64_MIN;

    for (const auto& alt : caps_.altSettings) {
        const std::vector<uint32_t>& pool = !alt.discreteRatesHz.empty()
            ? alt.discreteRatesHz
            : caps_.supportedRatesHz;

        uint32_t frameBytes = static_cast<uint32_t>(alt.channels) * alt.subslotSize;
        if (frameBytes == 0) continue;

        for (uint32_t candidateRate : pool) {
            uint32_t intervalUs = computePacketIntervalUs(alt, candidateRate);
            uint64_t nominalFrames = (static_cast<uint64_t>(candidateRate) * intervalUs) / 1000000ULL;
            // Must fit nominal + 1 async feedback frame (or exact integer) within maxPacketSize
            uint64_t maxFramesNeeded = nominalFrames + (((static_cast<uint64_t>(candidateRate) * intervalUs) % 1000000ULL) != 0 ? 1ULL : 0ULL);
            if (maxFramesNeeded * frameBytes > alt.maxPacketSize) {
                continue;
            }

            int64_t score = 0;
            if (candidateRate == sampleRateHz) {
                score += 100000; // Exact sample rate lock is always highest priority
            } else {
                if (is44kFamily(candidateRate) == is44kFamily(sampleRateHz)) {
                    score += 5000;
                }
                if (candidateRate < sampleRateHz) {
                    // Prefer highest rate not exceeding source (e.g. 96kHz for 192kHz track)
                    score += 4000 + static_cast<int64_t>(candidateRate / 100);
                } else {
                    // Slight preference for closest upsampled rate if source is below minimum supported rate
                    uint32_t diff = candidateRate - sampleRateHz;
                    score += 2000 - static_cast<int64_t>(diff / 100);
                }
            }

            if (alt.channels == channels) score += 600;
            else if (alt.channels >= 2) score += 200;

            // Maximize DAC bit depth cleanly while meeting or exceeding track bit depth
            if (alt.bitResolution >= preferredBitDepth) score += 400;
            if (alt.bitResolution == 32 && alt.subslotSize == 4) score += 160;
            else if (alt.bitResolution == 24 && alt.subslotSize == 4) score += 140;
            else if (alt.bitResolution == 24 && alt.subslotSize == 3) score += 120;
            else if (alt.bitResolution == 16 && alt.subslotSize == 2) score += 60;

            if (score > bestScore) {
                bestScore = score;
                bestAlt = &alt;
                bestRate = candidateRate;
            }
        }
    }

    if (!bestAlt || bestRate == 0) {
        LOGE("No compatible USB alt setting found for %u Hz / %u-bit / %u ch",
             sampleRateHz, preferredBitDepth, channels);
        return false;
    }

    activeAlt_ = *bestAlt;
    activeRateHz_ = bestRate;
    activeBitDepth_ = bestAlt->bitResolution;
    activeChannels_ = bestAlt->channels;
    activeSubslotSize_ = bestAlt->subslotSize;

    // Reset interface alt to 0 first, then program sample rate & alternate setting
    setInterfaceAlt(activeAlt_.interfaceNumber, 0);

    bool uac2ClockOk = true;
    if (caps_.uacVersion == 2 && caps_.clockSourceId != 0) {
        uac2ClockOk = sendUac2ClockSetCur(activeRateHz_);
    }

    if (!setInterfaceAlt(activeAlt_.interfaceNumber, activeAlt_.altSetting)) {
        return false;
    }

    if (caps_.uacVersion == 2 && caps_.clockSourceId != 0 && !uac2ClockOk) {
        sendUac2ClockSetCur(activeRateHz_);
    }

    if (caps_.uacVersion == 1 &&
        (activeAlt_.hasSamplingFreqControl || activeAlt_.discreteRatesHz.size() > 1)) {
        if (!sendUac1EndpointSetCur(activeAlt_.endpointAddr, activeRateHz_) &&
            activeAlt_.discreteRatesHz.size() > 1) {
            LOGE("UAC1 device rejected clock switch to %u Hz; aborting USB mode to allow clean fallback",
                 activeRateHz_);
            setInterfaceAlt(activeAlt_.interfaceNumber, 0);
            return false;
        }
    }

    packetIntervalUs_ = computePacketIntervalUs(activeAlt_, activeRateHz_);
    if (lowLatency) {
        activeUrbCount_ = 4U;
        if (packetIntervalUs_ <= 125U) packetsPerUrb_ = 16U;      // 2 ms / URB -> 8 ms total ring
        else if (packetIntervalUs_ <= 250U) packetsPerUrb_ = 8U;  // 2 ms / URB -> 8 ms total ring
        else if (packetIntervalUs_ <= 500U) packetsPerUrb_ = 4U;  // 2 ms / URB -> 8 ms total ring
        else packetsPerUrb_ = 4U;                                 // 4 ms / URB -> 16 ms total ring (rock-solid zero USB underrun)
    } else {
        activeUrbCount_ = static_cast<uint32_t>(NUM_URBS);
        if (packetIntervalUs_ <= 125U) packetsPerUrb_ = 32U;      // 4 ms / URB -> 32 ms total ring
        else if (packetIntervalUs_ <= 250U) packetsPerUrb_ = 16U; // 4 ms / URB -> 32 ms total ring
        else if (packetIntervalUs_ <= 500U) packetsPerUrb_ = 12U; // 6 ms / URB -> 48 ms total ring
        else packetsPerUrb_ = 8U;                                 // 8 ms / URB -> 64 ms total ring
    }

    bresenhamAccum_ = 0;
    nextUrbIndex_ = 0;
    consecutiveUrbErrors_ = 0;
    pendingWireBytes_.clear();
    pendingOffset_ = 0;

    LOGI("Configured USB UAC%d: src=%uHz/%u-bit -> hw=%uHz/%u-bit (subslot=%u, ch=%u, if=%u, alt=%u, ep=0x%02x, maxPkt=%u, pktUs=%u, pktsPerUrb=%u, urbs=%u, ringMs=%u, lowLat=%d)",
         caps_.uacVersion, sampleRateHz, preferredBitDepth,
         activeRateHz_, activeBitDepth_, activeSubslotSize_, activeChannels_,
         activeAlt_.interfaceNumber, activeAlt_.altSetting, activeAlt_.endpointAddr,
         activeAlt_.maxPacketSize, packetIntervalUs_, packetsPerUrb_,
         activeUrbCount_, urbRingLatencyMs(), lowLatency ? 1 : 0);

    return allocateUrbRing();
}

bool UacDriver::allocateUrbRing() {
    freeUrbRing();
    uint32_t maxPkt = std::max<uint32_t>(activeAlt_.maxPacketSize, 1024U);
    size_t urbStructBytes = sizeof(struct usbdevfs_urb) +
                            packetsPerUrb_ * sizeof(struct usbdevfs_iso_packet_desc);

    urbRing_.resize(activeUrbCount_);
    for (auto& slot : urbRing_) {
        slot.urbStructStorage.assign(urbStructBytes, 0);
        slot.dataBuffer.assign(static_cast<size_t>(maxPkt) * packetsPerUrb_, 0);
        slot.inFlight = false;
    }
    return true;
}

void UacDriver::freeUrbRing() {
    urbRing_.clear();
}

bool UacDriver::submitUrb(size_t index, uint32_t totalBytes, const std::vector<uint32_t>& packetSizes) {
    if (usbFd_ < 0 || index >= urbRing_.size()) return false;
    auto& slot = urbRing_[index];
    auto* urb = reinterpret_cast<struct usbdevfs_urb*>(slot.urbStructStorage.data());
    std::memset(urb, 0, slot.urbStructStorage.size());

    urb->type = USBDEVFS_URB_TYPE_ISO;
    urb->flags = USBDEVFS_URB_ISO_ASAP;
    urb->endpoint = activeAlt_.endpointAddr;
    urb->buffer = slot.dataBuffer.data();
    urb->buffer_length = static_cast<int>(totalBytes);
    urb->number_of_packets = static_cast<int>(packetSizes.size());
    urb->usercontext = reinterpret_cast<void*>(index);

    for (size_t i = 0; i < packetSizes.size(); ++i) {
        urb->iso_frame_desc[i].length = packetSizes[i];
    }

    int ret = ::ioctl(usbFd_, USBDEVFS_SUBMITURB, urb);
    if (ret < 0) {
        LOGE("USBDEVFS_SUBMITURB failed: errno=%d (%s)", errno, std::strerror(errno));
        return false;
    }
    slot.inFlight = true;
    return true;
}

int UacDriver::reapCompletedUrb(int timeoutMs) {
    if (usbFd_ < 0) return -2;
    struct usbdevfs_urb* completed = nullptr;

    int ret = ::ioctl(usbFd_, USBDEVFS_REAPURBNDELAY, &completed);
    if (ret < 0 && (errno == EAGAIN || errno == EWOULDBLOCK)) {
        struct pollfd pfd {};
        pfd.fd = usbFd_;
        pfd.events = POLLOUT | POLLERR;
        int p = ::poll(&pfd, 1, timeoutMs);
        if (p <= 0) {
            LOGW("USB URB reap timeout/poll error (p=%d, errno=%d)", p, errno);
            return -1;
        }
        ret = ::ioctl(usbFd_, USBDEVFS_REAPURBNDELAY, &completed);
    }

    if (ret < 0 || !completed) {
        LOGE("USBDEVFS_REAPURBNDELAY failed: errno=%d (%s)", errno, std::strerror(errno));
        return -2;
    }

    size_t idx = reinterpret_cast<size_t>(completed->usercontext);
    if (idx >= urbRing_.size()) return -2;
    urbRing_[idx].inFlight = false;

    if (completed->status == -ENODEV || completed->status == -ESHUTDOWN || completed->status == -EPROTO) {
        LOGE("Fatal USB URB status=%d", completed->status);
        return -2;
    }

    int failedPkts = 0;
    for (int i = 0; i < completed->number_of_packets; ++i) {
        if (completed->iso_frame_desc[i].status != 0) {
            failedPkts++;
        }
    }
    if (completed->status != 0 || (completed->number_of_packets > 0 && failedPkts == completed->number_of_packets)) {
        consecutiveUrbErrors_++;
        LOGW("URB iso packet error (urbStatus=%d, failed=%d/%d, streak=%u)",
             completed->status, failedPkts, completed->number_of_packets, consecutiveUrbErrors_);
        if (consecutiveUrbErrors_ >= 4) {
            LOGE("Too many consecutive USB ISO URB errors (%u); triggering fallback", consecutiveUrbErrors_);
            return -2;
        }
    } else {
        consecutiveUrbErrors_ = 0;
    }

    return static_cast<int>(idx);
}

void UacDriver::discardAllUrbs() {
    if (usbFd_ < 0) return;
    for (auto& slot : urbRing_) {
        if (slot.inFlight) {
            auto* urb = reinterpret_cast<struct usbdevfs_urb*>(slot.urbStructStorage.data());
            ::ioctl(usbFd_, USBDEVFS_DISCARDURB, urb);
            slot.inFlight = false;
        }
    }
    struct usbdevfs_urb* dummy = nullptr;
    while (::ioctl(usbFd_, USBDEVFS_REAPURBNDELAY, &dummy) == 0 && dummy != nullptr) {}
}

void UacDriver::stopStreaming() {
    discardAllUrbs();
    pendingWireBytes_.clear();
    pendingOffset_ = 0;
    if (usbFd_ >= 0 && caps_.valid && activeAlt_.endpointAddr != 0 && !claimedInterfaces_.empty()) {
        setInterfaceAlt(activeAlt_.interfaceNumber, 0);
    }
}

bool UacDriver::writeFrames(const int32_t* interleaved32, uint32_t numFrames, uint32_t sourceChannels) {
    if (!interleaved32 || numFrames == 0 || usbFd_ < 0 || urbRing_.empty()) return false;

    const uint32_t outCh = activeChannels_;
    const uint8_t subslot = activeSubslotSize_;
    const uint32_t frameBytes = outCh * subslot;
    const uint32_t maxAlignedPkt = (activeAlt_.maxPacketSize / frameBytes) * frameBytes;
    if (frameBytes == 0 || maxAlignedPkt < frameBytes) return false;

    // Compact consumed prefix before appending new packed wire frames
    if (pendingOffset_ > 0) {
        if (pendingOffset_ >= pendingWireBytes_.size()) {
            pendingWireBytes_.clear();
            pendingOffset_ = 0;
        } else if (pendingOffset_ >= 16384) {
            pendingWireBytes_.erase(pendingWireBytes_.begin(), pendingWireBytes_.begin() + pendingOffset_);
            pendingOffset_ = 0;
        }
    }

    const size_t oldSize = pendingWireBytes_.size();
    pendingWireBytes_.resize(oldSize + static_cast<size_t>(numFrames) * frameBytes);
    uint8_t* dst = pendingWireBytes_.data() + oldSize;

    for (uint32_t f = 0; f < numFrames; ++f) {
        for (uint32_t ch = 0; ch < outCh; ++ch) {
            uint32_t srcCh = (ch < sourceChannels) ? ch : 0;
            uint32_t u = static_cast<uint32_t>(interleaved32[f * sourceChannels + srcCh]);

            if (subslot == 4) {
                dst[0] = static_cast<uint8_t>(u & 0xFF);
                dst[1] = static_cast<uint8_t>((u >> 8) & 0xFF);
                dst[2] = static_cast<uint8_t>((u >> 16) & 0xFF);
                dst[3] = static_cast<uint8_t>((u >> 24) & 0xFF);
                dst += 4;
            } else if (subslot == 3) {
                // Upper 24 bits little-endian (S24_3LE)
                dst[0] = static_cast<uint8_t>((u >> 8) & 0xFF);
                dst[1] = static_cast<uint8_t>((u >> 16) & 0xFF);
                dst[2] = static_cast<uint8_t>((u >> 24) & 0xFF);
                dst += 3;
            } else {
                // Upper 16 bits little-endian (S16_LE)
                dst[0] = static_cast<uint8_t>((u >> 16) & 0xFF);
                dst[1] = static_cast<uint8_t>((u >> 24) & 0xFF);
                dst += 2;
            }
        }
    }

    while (true) {
        // Plan one full URB of strictly frame-aligned ISO packets
        uint64_t nextAccum = bresenhamAccum_;
        std::vector<uint32_t> pktSizes;
        pktSizes.reserve(packetsPerUrb_);
        uint32_t urbBytes = 0;

        for (uint32_t p = 0; p < packetsPerUrb_; ++p) {
            nextAccum += static_cast<uint64_t>(activeRateHz_) * packetIntervalUs_;
            uint32_t pktFrames = static_cast<uint32_t>(nextAccum / 1000000ULL);
            nextAccum %= 1000000ULL;

            uint32_t pktBytes = std::max<uint32_t>(pktFrames, 1U) * frameBytes;
            if (pktBytes > maxAlignedPkt) {
                pktBytes = maxAlignedPkt;
            }
            pktSizes.push_back(pktBytes);
            urbBytes += pktBytes;
        }

        // Wait until a complete URB worth of full-size packets is buffered (prevents short/runt packets)
        size_t avail = pendingWireBytes_.size() - pendingOffset_;
        if (avail < urbBytes) {
            break;
        }

        // Acquire a free URB slot or reap one
        int slotIdx = -1;
        const size_t ringCount = urbRing_.size();
        for (size_t attempt = 0; attempt < ringCount; ++attempt) {
            size_t candidate = (nextUrbIndex_ + attempt) % ringCount;
            if (!urbRing_[candidate].inFlight) {
                slotIdx = static_cast<int>(candidate);
                nextUrbIndex_ = (candidate + 1) % ringCount;
                break;
            }
        }
        if (slotIdx < 0) {
            slotIdx = reapCompletedUrb(250);
            if (slotIdx < 0) return false;
        }

        auto& slot = urbRing_[slotIdx];
        std::memcpy(slot.dataBuffer.data(), pendingWireBytes_.data() + pendingOffset_, urbBytes);

        if (!submitUrb(static_cast<size_t>(slotIdx), urbBytes, pktSizes)) {
            if (errno == ENOENT || errno == ENODEV || errno == ESHUTDOWN || errno == EPROTO) {
                pendingWireBytes_.clear();
                pendingOffset_ = 0;
            }
            return false;
        }
        pendingOffset_ += urbBytes;
        bresenhamAccum_ = nextAccum;
    }

    return true;
}
