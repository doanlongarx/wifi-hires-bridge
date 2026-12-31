#include "alsa_direct.h"

#include <android/log.h>
#include <algorithm>
#include <cerrno>
#include <cstring>
#include <fcntl.h>
#include <fstream>
#include <linux/types.h>
#include <sound/asound.h>
#include <sstream>
#include <sys/ioctl.h>
#include <unistd.h>

#define LOG_TAG "HiFiUsbEngine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

void setMaskBit(struct snd_pcm_hw_params* params, int param, unsigned int val) {
    int idx = param - SNDRV_PCM_HW_PARAM_FIRST_MASK;
    if (idx < 0 || idx > (SNDRV_PCM_HW_PARAM_LAST_MASK - SNDRV_PCM_HW_PARAM_FIRST_MASK)) return;
    struct snd_mask* m = &params->masks[idx];
    std::memset(m->bits, 0, sizeof(m->bits));
    if (val < SNDRV_MASK_MAX) {
        m->bits[val >> 5] |= (1U << (val & 31));
    }
}

void setMaskAll(struct snd_pcm_hw_params* params, int param) {
    int idx = param - SNDRV_PCM_HW_PARAM_FIRST_MASK;
    if (idx < 0 || idx > (SNDRV_PCM_HW_PARAM_LAST_MASK - SNDRV_PCM_HW_PARAM_FIRST_MASK)) return;
    std::memset(params->masks[idx].bits, 0xFF, sizeof(params->masks[idx].bits));
}

void setIntervalAny(struct snd_pcm_hw_params* params, int param) {
    int idx = param - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL;
    if (idx < 0 || idx > (SNDRV_PCM_HW_PARAM_LAST_INTERVAL - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL)) return;
    struct snd_interval* i = &params->intervals[idx];
    i->min = 0;
    i->max = ~0U;
    i->openmin = 0;
    i->openmax = 0;
    i->integer = 0;
    i->empty = 0;
}

void setIntervalRange(struct snd_pcm_hw_params* params, int param, unsigned int minVal, unsigned int maxVal) {
    int idx = param - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL;
    if (idx < 0 || idx > (SNDRV_PCM_HW_PARAM_LAST_INTERVAL - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL)) return;
    struct snd_interval* i = &params->intervals[idx];
    i->min = minVal;
    i->max = maxVal;
    i->openmin = 0;
    i->openmax = 0;
    i->integer = 1;
    i->empty = 0;
}

unsigned int getIntervalVal(const struct snd_pcm_hw_params* params, int param) {
    int idx = param - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL;
    if (idx < 0 || idx > (SNDRV_PCM_HW_PARAM_LAST_INTERVAL - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL)) return 0;
    return params->intervals[idx].min;
}

void initHwParamsAny(struct snd_pcm_hw_params* p) {
    std::memset(p, 0, sizeof(*p));
    for (int i = SNDRV_PCM_HW_PARAM_FIRST_MASK; i <= SNDRV_PCM_HW_PARAM_LAST_MASK; ++i) {
        setMaskAll(p, i);
    }
    for (int i = SNDRV_PCM_HW_PARAM_FIRST_INTERVAL; i <= SNDRV_PCM_HW_PARAM_LAST_INTERVAL; ++i) {
        setIntervalAny(p, i);
    }
    p->rmask = ~0U;
    p->cmask = 0;
    p->info = ~0U;
}

} // namespace

AlsaDirectDriver::~AlsaDirectDriver() {
    close();
}

std::vector<AlsaCardInfo> AlsaDirectDriver::detectCards() {
    std::vector<AlsaCardInfo> cards;
    std::ifstream in("/proc/asound/cards");
    if (!in.is_open()) return cards;

    std::string line;
    while (std::getline(in, line)) {
        // Card header lines start with card index: " 1 [DAC            ]: USB-Audio - Fosi Audio ZH3"
        if (line.empty() || line[0] == '\t' || (line.size() > 4 && line.substr(0, 4) == "    ")) continue;
        std::istringstream iss(line);
        int idx = -1;
        if (!(iss >> idx) || idx < 0) continue;

        AlsaCardInfo info;
        info.cardIndex = idx;
        auto lBracket = line.find('[');
        auto rBracket = line.find(']');
        if (lBracket != std::string::npos && rBracket != std::string::npos && rBracket > lBracket) {
            info.cardId = line.substr(lBracket + 1, rBracket - lBracket - 1);
            // trim
            while (!info.cardId.empty() && info.cardId.back() == ' ') info.cardId.pop_back();
        }
        auto dash = line.find(" - ");
        if (dash != std::string::npos) {
            info.cardName = line.substr(dash + 3);
        } else {
            info.cardName = info.cardId;
        }
        info.isUsb = (line.find("USB-Audio") != std::string::npos) ||
                     (line.find("USB") != std::string::npos);
        cards.push_back(info);
    }
    return cards;
}

bool AlsaDirectDriver::open(int cardIndex, int deviceIndex, uint32_t sampleRateHz, uint32_t preferredBitDepth, uint32_t channels) {
    close();
    char devPath[64];
    std::snprintf(devPath, sizeof(devPath), "/dev/snd/pcmC%dD%dp", cardIndex, deviceIndex);

    pcmFd_ = ::open(devPath, O_RDWR | O_NONBLOCK);
    if (pcmFd_ < 0) {
        LOGE("Cannot open %s (errno=%d: %s). Root permission may be needed.", devPath, errno, std::strerror(errno));
        return false;
    }

    // Clear O_NONBLOCK for synchronous kernel pacing on WRITEI
    int flags = ::fcntl(pcmFd_, F_GETFL, 0);
    if (flags >= 0) {
        ::fcntl(pcmFd_, F_SETFL, flags & ~O_NONBLOCK);
    }

    // Try exact source sample rate first across preferred bit depths, then fallback rates
    const uint32_t bitCandidates[] = {
        preferredBitDepth >= 24 ? 32U : preferredBitDepth,
        24U,
        16U
    };

    std::vector<uint32_t> rateCandidates = {sampleRateHz};
    const uint32_t stdRates[] = {192000U, 176400U, 96000U, 88200U, 48000U, 44100U};
    std::vector<uint32_t> fallbacks;
    for (uint32_t r : stdRates) {
        if (r != sampleRateHz) fallbacks.push_back(r);
    }
    std::sort(fallbacks.begin(), fallbacks.end(), [&](uint32_t a, uint32_t b) {
        bool aSameFamily = ((a % 44100U) == 0) == ((sampleRateHz % 44100U) == 0);
        bool bSameFamily = ((b % 44100U) == 0) == ((sampleRateHz % 44100U) == 0);
        if (aSameFamily != bSameFamily) return aSameFamily;
        bool aUnder = a < sampleRateHz;
        bool bUnder = b < sampleRateHz;
        if (aUnder != bUnder) return aUnder;
        uint32_t da = (a > sampleRateHz) ? (a - sampleRateHz) : (sampleRateHz - a);
        uint32_t db = (b > sampleRateHz) ? (b - sampleRateHz) : (sampleRateHz - b);
        return da < db;
    });
    rateCandidates.insert(rateCandidates.end(), fallbacks.begin(), fallbacks.end());

    bool configured = false;
    for (uint32_t rate : rateCandidates) {
        for (uint32_t bits : bitCandidates) {
            if (configureHwParams(rate, bits, channels)) {
                configured = true;
                break;
            }
        }
        if (configured) break;
    }

    if (!configured) {
        LOGE("Failed ALSA HW_PARAMS on %s for rate=%u", devPath, sampleRateHz);
        close();
        return false;
    }

    if (!configureSwParams()) {
        LOGW("ALSA SW_PARAMS warning on %s", devPath);
    }

    if (::ioctl(pcmFd_, SNDRV_PCM_IOCTL_PREPARE) < 0) {
        LOGE("SNDRV_PCM_IOCTL_PREPARE failed: errno=%d", errno);
        close();
        return false;
    }

    LOGI("Opened ALSA %s: %u Hz, %u-bit, %u ch", devPath, activeRateHz_, activeBitDepth_, activeChannels_);
    return true;
}

bool AlsaDirectDriver::configureHwParams(uint32_t rateHz, uint32_t bitDepth, uint32_t channels) {
    struct snd_pcm_hw_params params {};
    initHwParamsAny(&params);

    setMaskBit(&params, SNDRV_PCM_HW_PARAM_ACCESS, SNDRV_PCM_ACCESS_RW_INTERLEAVED);
    setMaskBit(&params, SNDRV_PCM_HW_PARAM_SUBFORMAT, SNDRV_PCM_SUBFORMAT_STD);

    snd_pcm_format_t alsaFmt = SNDRV_PCM_FORMAT_S32_LE;
    uint8_t bytes = 4;
    if (bitDepth == 24) {
        alsaFmt = SNDRV_PCM_FORMAT_S24_3LE;
        bytes = 3;
    } else if (bitDepth == 16) {
        alsaFmt = SNDRV_PCM_FORMAT_S16_LE;
        bytes = 2;
    }

    setMaskBit(&params, SNDRV_PCM_HW_PARAM_FORMAT, static_cast<unsigned int>(alsaFmt));
    setIntervalRange(&params, SNDRV_PCM_HW_PARAM_CHANNELS, channels, channels);
    setIntervalRange(&params, SNDRV_PCM_HW_PARAM_RATE, rateHz, rateHz);

    uint32_t desiredPeriod = std::max<uint32_t>(512U, rateHz / 50U); // ~20ms periods
    setIntervalRange(&params, SNDRV_PCM_HW_PARAM_PERIOD_SIZE, desiredPeriod, desiredPeriod * 4U);
    setIntervalRange(&params, SNDRV_PCM_HW_PARAM_BUFFER_SIZE, desiredPeriod * 4U, desiredPeriod * 16U);

    if (::ioctl(pcmFd_, SNDRV_PCM_IOCTL_HW_PARAMS, &params) < 0) {
        return false;
    }

    activeRateHz_ = getIntervalVal(&params, SNDRV_PCM_HW_PARAM_RATE);
    activeChannels_ = getIntervalVal(&params, SNDRV_PCM_HW_PARAM_CHANNELS);
    periodFrames_ = std::max<uint32_t>(256U, getIntervalVal(&params, SNDRV_PCM_HW_PARAM_PERIOD_SIZE));
    activeBitDepth_ = bitDepth;
    subslotBytes_ = bytes;
    return true;
}

bool AlsaDirectDriver::configureSwParams() {
    struct snd_pcm_sw_params sw {};
    sw.tstamp_mode = SNDRV_PCM_TSTAMP_NONE;
    sw.period_step = 1;
    sw.avail_min = periodFrames_;
    sw.start_threshold = periodFrames_;
    sw.stop_threshold = periodFrames_ * 8U;
    sw.silence_threshold = 0;
    sw.silence_size = 0;
    sw.boundary = 0;
    return ::ioctl(pcmFd_, SNDRV_PCM_IOCTL_SW_PARAMS, &sw) >= 0;
}

bool AlsaDirectDriver::writeFrames(const int32_t* interleaved32, uint32_t numFrames, uint32_t sourceChannels) {
    if (pcmFd_ < 0 || !interleaved32 || numFrames == 0) return false;

    const uint32_t outCh = activeChannels_;
    const uint8_t subslot = subslotBytes_;
    const uint32_t frameBytes = outCh * subslot;

    stagingBytes_.resize(static_cast<size_t>(numFrames) * frameBytes);
    uint8_t* dst = stagingBytes_.data();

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
                dst[0] = static_cast<uint8_t>((u >> 8) & 0xFF);
                dst[1] = static_cast<uint8_t>((u >> 16) & 0xFF);
                dst[2] = static_cast<uint8_t>((u >> 24) & 0xFF);
                dst += 3;
            } else {
                dst[0] = static_cast<uint8_t>((u >> 16) & 0xFF);
                dst[1] = static_cast<uint8_t>((u >> 24) & 0xFF);
                dst += 2;
            }
        }
    }

    uint32_t framesOffset = 0;
    while (framesOffset < numFrames) {
        struct snd_xferi xfer {};
        xfer.buf = stagingBytes_.data() + static_cast<size_t>(framesOffset) * frameBytes;
        xfer.frames = numFrames - framesOffset;
        xfer.result = 0;

        int ret = ::ioctl(pcmFd_, SNDRV_PCM_IOCTL_WRITEI_FRAMES, &xfer);
        if (ret < 0) {
            if (errno == EPIPE) {
                ::ioctl(pcmFd_, SNDRV_PCM_IOCTL_PREPARE);
                continue;
            }
            if (errno == EAGAIN || errno == EINTR) {
                continue;
            }
            LOGE("SNDRV_PCM_IOCTL_WRITEI_FRAMES failed: errno=%d", errno);
            return false;
        }
        if (xfer.result > 0) {
            framesOffset += static_cast<uint32_t>(xfer.result);
        } else {
            break;
        }
    }
    return true;
}

void AlsaDirectDriver::close() {
    if (pcmFd_ >= 0) {
        ::ioctl(pcmFd_, SNDRV_PCM_IOCTL_DROP);
        ::close(pcmFd_);
        pcmFd_ = -1;
    }
}
