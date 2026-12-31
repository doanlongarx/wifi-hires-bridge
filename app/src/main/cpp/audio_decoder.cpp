#include "audio_decoder.h"

#include "third_party/dr_flac.h"
#include "third_party/dr_mp3.h"
#include "third_party/dr_wav.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstring>
#include <vector>

namespace {

size_t readerOnRead(void* pUserData, void* pBufferOut, size_t bytesToRead) {
    auto* reader = static_cast<ProgressiveReader*>(pUserData);
    return reader ? reader->read(pBufferOut, bytesToRead) : 0;
}

uint32_t mapFlacOrigin(drflac_seek_origin origin) {
    switch (origin) {
        case DRFLAC_SEEK_SET: return SEEK_SET;
        case DRFLAC_SEEK_CUR: return SEEK_CUR;
        case DRFLAC_SEEK_END: return SEEK_END;
    }
    return SEEK_SET;
}

drflac_bool32 flacOnSeek(void* pUserData, int offset, drflac_seek_origin origin) {
    auto* reader = static_cast<ProgressiveReader*>(pUserData);
    if (!reader) return DRFLAC_FALSE;
    return reader->seek(static_cast<int64_t>(offset), static_cast<int>(mapFlacOrigin(origin))) ? DRFLAC_TRUE : DRFLAC_FALSE;
}

drflac_bool32 flacOnTell(void* pUserData, drflac_int64* pCursor) {
    auto* reader = static_cast<ProgressiveReader*>(pUserData);
    if (!reader || !pCursor) return DRFLAC_FALSE;
    *pCursor = static_cast<drflac_int64>(reader->tell());
    return DRFLAC_TRUE;
}

drwav_bool32 wavOnSeek(void* pUserData, int offset, drwav_seek_origin origin) {
    auto* reader = static_cast<ProgressiveReader*>(pUserData);
    if (!reader) return DRWAV_FALSE;
    int whence = SEEK_SET;
    if (origin == DRWAV_SEEK_CUR) whence = SEEK_CUR;
    else if (origin == DRWAV_SEEK_END) whence = SEEK_END;
    return reader->seek(static_cast<int64_t>(offset), whence) ? DRWAV_TRUE : DRWAV_FALSE;
}

drwav_bool32 wavOnTell(void* pUserData, drwav_int64* pCursor) {
    auto* reader = static_cast<ProgressiveReader*>(pUserData);
    if (!reader || !pCursor) return DRWAV_FALSE;
    *pCursor = static_cast<drwav_int64>(reader->tell());
    return DRWAV_TRUE;
}

drmp3_bool32 mp3OnSeek(void* pUserData, int offset, drmp3_seek_origin origin) {
    auto* reader = static_cast<ProgressiveReader*>(pUserData);
    if (!reader) return DRMP3_FALSE;
    int whence = SEEK_SET;
    if (origin == DRMP3_SEEK_CUR) whence = SEEK_CUR;
    else if (origin == DRMP3_SEEK_END) whence = SEEK_END;
    return reader->seek(static_cast<int64_t>(offset), whence) ? DRMP3_TRUE : DRMP3_FALSE;
}

drmp3_bool32 mp3OnTell(void* pUserData, drmp3_int64* pCursor) {
    auto* reader = static_cast<ProgressiveReader*>(pUserData);
    if (!reader || !pCursor) return DRMP3_FALSE;
    *pCursor = static_cast<drmp3_int64>(reader->tell());
    return DRMP3_TRUE;
}

uint32_t readLE32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

uint64_t readLE64(const uint8_t* p) {
    uint64_t v = 0;
    for (int i = 0; i < 8; ++i) {
        v |= static_cast<uint64_t>(p[i]) << (i * 8);
    }
    return v;
}

uint32_t readBE32(const uint8_t* p) {
    return (static_cast<uint32_t>(p[0]) << 24) |
           (static_cast<uint32_t>(p[1]) << 16) |
           (static_cast<uint32_t>(p[2]) << 8) |
           static_cast<uint32_t>(p[3]);
}

uint64_t readBE64(const uint8_t* p) {
    uint64_t v = 0;
    for (int i = 0; i < 8; ++i) {
        v = (v << 8) | static_cast<uint64_t>(p[i]);
    }
    return v;
}

inline uint8_t reverseBits8(uint8_t b) {
    b = static_cast<uint8_t>((b & 0xF0u) >> 4 | (b & 0x0Fu) << 4);
    b = static_cast<uint8_t>((b & 0xCCu) >> 2 | (b & 0x33u) << 2);
    b = static_cast<uint8_t>((b & 0xAAu) >> 1 | (b & 0x55u) << 1);
    return b;
}

// ============================================================
// FLAC Decoder (dr_flac)
// ============================================================
class FlacDecoder final : public AudioDecoder {
public:
    ~FlacDecoder() override { close(); }

    bool open(ProgressiveReader* reader, bool /*allowDoP*/) override {
        close();
        reader_ = reader;
        reader_->seek(0, SEEK_SET);
        flac_ = drflac_open(readerOnRead, flacOnSeek, flacOnTell, reader_, nullptr);
        if (!flac_) return false;

        info_.sampleRateHz = flac_->sampleRate;
        info_.bitDepth = flac_->bitsPerSample;
        info_.channels = flac_->channels;
        info_.totalFrames = flac_->totalPCMFrameCount;
        info_.durationMs = (info_.sampleRateHz > 0 && info_.totalFrames > 0)
            ? (info_.totalFrames * 1000ULL) / info_.sampleRateHz
            : 0ULL;
        uint64_t totalSz = reader_->totalSize();
        info_.bitrateKbps = (info_.durationMs > 0 && totalSz > 0)
            ? static_cast<uint32_t>((totalSz * 8ULL) / info_.durationMs)
            : 0;
        info_.isDsd = false;
        info_.isDoP = false;
        info_.codecName = "FLAC";
        info_.decoderName = "Native dr_flac -> 32-bit PCM";
        return true;
    }

    uint32_t readFrames(int32_t* outInterleaved32, uint32_t maxFrames) override {
        if (!flac_ || !outInterleaved32 || maxFrames == 0) return 0;
        return static_cast<uint32_t>(drflac_read_pcm_frames_s32(flac_, maxFrames, outInterleaved32));
    }

    bool seekToFrame(uint64_t frameIndex) override {
        if (!flac_) return false;
        return drflac_seek_to_pcm_frame(flac_, frameIndex) == DRFLAC_TRUE;
    }

    const DecodedAudioInfo& info() const override { return info_; }

    void close() override {
        if (flac_) {
            drflac_close(flac_);
            flac_ = nullptr;
        }
    }

private:
    ProgressiveReader* reader_ = nullptr;
    drflac* flac_ = nullptr;
    DecodedAudioInfo info_{};
};

// ============================================================
// WAV Decoder (dr_wav)
// ============================================================
class WavDecoder final : public AudioDecoder {
public:
    ~WavDecoder() override { close(); }

    bool open(ProgressiveReader* reader, bool /*allowDoP*/) override {
        close();
        reader_ = reader;
        reader_->seek(0, SEEK_SET);
        if (drwav_init(&wav_, readerOnRead, wavOnSeek, wavOnTell, reader_, nullptr) != DRWAV_TRUE) {
            return false;
        }
        initialized_ = true;

        info_.sampleRateHz = wav_.sampleRate;
        info_.bitDepth = wav_.bitsPerSample;
        info_.channels = wav_.channels;
        info_.totalFrames = wav_.totalPCMFrameCount;
        info_.durationMs = (info_.sampleRateHz > 0 && info_.totalFrames > 0)
            ? (info_.totalFrames * 1000ULL) / info_.sampleRateHz
            : 0ULL;
        info_.bitrateKbps = (info_.sampleRateHz * info_.bitDepth * info_.channels) / 1000U;
        info_.isDsd = false;
        info_.isDoP = false;
        info_.codecName = "WAV";
        info_.decoderName = "Native dr_wav -> 32-bit PCM";
        return true;
    }

    uint32_t readFrames(int32_t* outInterleaved32, uint32_t maxFrames) override {
        if (!initialized_ || !outInterleaved32 || maxFrames == 0) return 0;
        return static_cast<uint32_t>(drwav_read_pcm_frames_s32(&wav_, maxFrames, outInterleaved32));
    }

    bool seekToFrame(uint64_t frameIndex) override {
        if (!initialized_) return false;
        return drwav_seek_to_pcm_frame(&wav_, frameIndex) == DRWAV_TRUE;
    }

    const DecodedAudioInfo& info() const override { return info_; }

    void close() override {
        if (initialized_) {
            drwav_uninit(&wav_);
            initialized_ = false;
        }
    }

private:
    ProgressiveReader* reader_ = nullptr;
    drwav wav_{};
    bool initialized_ = false;
    DecodedAudioInfo info_{};
};

// ============================================================
// MP3 Decoder (dr_mp3)
// ============================================================
class Mp3Decoder final : public AudioDecoder {
public:
    ~Mp3Decoder() override { close(); }

    bool open(ProgressiveReader* reader, bool /*allowDoP*/) override {
        close();
        reader_ = reader;
        reader_->seek(0, SEEK_SET);
        if (drmp3_init(&mp3_, readerOnRead, mp3OnSeek, mp3OnTell, nullptr, reader_, nullptr) != DRMP3_TRUE) {
            return false;
        }
        initialized_ = true;

        info_.sampleRateHz = mp3_.sampleRate;
        info_.bitDepth = 16;
        info_.channels = mp3_.channels;
        info_.totalFrames = drmp3_get_pcm_frame_count(&mp3_);
        info_.durationMs = (info_.sampleRateHz > 0 && info_.totalFrames > 0)
            ? (info_.totalFrames * 1000ULL) / info_.sampleRateHz
            : 0ULL;
        uint64_t totalSz = reader_->totalSize();
        info_.bitrateKbps = (info_.durationMs > 0 && totalSz > 0)
            ? static_cast<uint32_t>((totalSz * 8ULL) / info_.durationMs)
            : 320;
        info_.isDsd = false;
        info_.isDoP = false;
        info_.codecName = "MP3";
        info_.decoderName = "Native dr_mp3 -> 32-bit PCM";
        return true;
    }

    uint32_t readFrames(int32_t* outInterleaved32, uint32_t maxFrames) override {
        if (!initialized_ || !outInterleaved32 || maxFrames == 0) return 0;
        size_t samplesNeeded = static_cast<size_t>(maxFrames) * mp3_.channels;
        if (floatBuf_.size() < samplesNeeded) floatBuf_.resize(samplesNeeded);

        drmp3_uint64 framesRead = drmp3_read_pcm_frames_f32(&mp3_, maxFrames, floatBuf_.data());
        size_t totalSamples = static_cast<size_t>(framesRead) * mp3_.channels;
        for (size_t i = 0; i < totalSamples; ++i) {
            float s = std::clamp(floatBuf_[i], -1.0f, 1.0f);
            outInterleaved32[i] = static_cast<int32_t>(s * 2147483647.0f);
        }
        return static_cast<uint32_t>(framesRead);
    }

    bool seekToFrame(uint64_t frameIndex) override {
        if (!initialized_) return false;
        return drmp3_seek_to_pcm_frame(&mp3_, frameIndex) == DRMP3_TRUE;
    }

    const DecodedAudioInfo& info() const override { return info_; }

    void close() override {
        if (initialized_) {
            drmp3_uninit(&mp3_);
            initialized_ = false;
        }
    }

private:
    ProgressiveReader* reader_ = nullptr;
    drmp3 mp3_{};
    bool initialized_ = false;
    std::vector<float> floatBuf_;
    DecodedAudioInfo info_{};
};

// ============================================================
// AIFF / AIFC Decoder (Uncompressed Big-Endian NONE & Little-Endian sowt)
// ============================================================
class AiffDecoder final : public AudioDecoder {
public:
    ~AiffDecoder() override { close(); }

    bool open(ProgressiveReader* reader, bool /*allowDoP*/) override {
        close();
        reader_ = reader;
        reader_->seek(0, SEEK_SET);

        uint8_t formHdr[12]{};
        if (reader_->read(formHdr, 12) != 12) return false;
        if (std::memcmp(formHdr, "FORM", 4) != 0) return false;
        bool isAifc = (std::memcmp(formHdr + 8, "AIFC", 4) == 0);
        if (!isAifc && std::memcmp(formHdr + 8, "AIFF", 4) != 0) return false;

        uint32_t channels = 0;
        uint32_t totalFrames = 0;
        uint32_t sampleSize = 0;
        uint32_t sampleRate = 0;
        bool littleEndian = false;
        bool foundComm = false;
        bool foundSsnd = false;

        while (true) {
            uint8_t ckHdr[8]{};
            if (reader_->read(ckHdr, 8) != 8) break;
            uint32_t ckSize = readBE32(ckHdr + 4);
            uint64_t payloadPos = reader_->tell();

            if (std::memcmp(ckHdr, "COMM", 4) == 0 && ckSize >= 18) {
                uint8_t comm[24]{};
                size_t toRead = std::min<size_t>(ckSize, sizeof(comm));
                if (reader_->read(comm, toRead) < 18) return false;
                channels = static_cast<uint32_t>((comm[0] << 8) | comm[1]);
                totalFrames = readBE32(comm + 2);
                sampleSize = static_cast<uint32_t>((comm[6] << 8) | comm[7]);
                sampleRate = decodeIeee80SampleRate(comm + 8);
                if (isAifc && toRead >= 22) {
                    if (std::memcmp(comm + 18, "sowt", 4) == 0) {
                        littleEndian = true;
                    } else if (std::memcmp(comm + 18, "NONE", 4) != 0) {
                        // Compressed AIFC not handled here; let FFmpeg Media3 handle it
                        return false;
                    }
                }
                foundComm = true;
            } else if (std::memcmp(ckHdr, "SSND", 4) == 0 && ckSize >= 8) {
                uint8_t ssnd[8]{};
                if (reader_->read(ssnd, 8) != 8) return false;
                uint32_t ssndOffset = readBE32(ssnd);
                dataOffset_ = payloadPos + 8ULL + ssndOffset;
                dataBytesTotal_ = (ckSize >= 8ULL + ssndOffset) ? (ckSize - 8ULL - ssndOffset) : 0ULL;
                foundSsnd = true;
            }

            if (foundComm && foundSsnd) break;
            uint64_t nextPos = payloadPos + ckSize + (ckSize & 1ULL);
            if (!reader_->seek(static_cast<int64_t>(nextPos), SEEK_SET)) break;
        }

        if (!foundComm || !foundSsnd || channels == 0 || channels > 8 || sampleRate == 0) return false;
        if (sampleSize != 8 && sampleSize != 16 && sampleSize != 24 && sampleSize != 32) return false;

        channels_ = channels;
        sampleSizeBits_ = sampleSize;
        bytesPerSample_ = sampleSize / 8U;
        frameBytes_ = bytesPerSample_ * channels_;
        littleEndian_ = littleEndian;
        totalFrames_ = (totalFrames > 0) ? totalFrames : static_cast<uint32_t>(dataBytesTotal_ / frameBytes_);
        framesRemaining_ = totalFrames_;
        reader_->seek(static_cast<int64_t>(dataOffset_), SEEK_SET);

        info_.sampleRateHz = sampleRate;
        info_.bitDepth = sampleSize;
        info_.channels = channels;
        info_.totalFrames = totalFrames_;
        info_.durationMs = (sampleRate > 0 && totalFrames_ > 0)
            ? (static_cast<uint64_t>(totalFrames_) * 1000ULL) / sampleRate
            : 0ULL;
        info_.bitrateKbps = (sampleRate * sampleSize * channels) / 1000U;
        info_.isDsd = false;
        info_.isDoP = false;
        info_.codecName = "AIFF";
        info_.decoderName = littleEndian_ ? "Native AIFF (sowt) -> 32-bit PCM" : "Native AIFF -> 32-bit PCM";
        initialized_ = true;
        return true;
    }

    uint32_t readFrames(int32_t* outInterleaved32, uint32_t maxFrames) override {
        if (!initialized_ || !outInterleaved32 || maxFrames == 0 || framesRemaining_ == 0) return 0;
        uint32_t wantFrames = static_cast<uint32_t>(std::min<uint64_t>(maxFrames, framesRemaining_));
        size_t needBytes = static_cast<size_t>(wantFrames) * frameBytes_;
        if (rawBuf_.size() < needBytes) rawBuf_.resize(needBytes);
        size_t gotBytes = reader_->read(rawBuf_.data(), needBytes);
        uint32_t gotFrames = static_cast<uint32_t>(gotBytes / frameBytes_);
        if (gotFrames == 0) return 0;
        framesRemaining_ -= gotFrames;

        size_t totalSamples = static_cast<size_t>(gotFrames) * channels_;
        const uint8_t* p = rawBuf_.data();
        for (size_t i = 0; i < totalSamples; ++i) {
            int32_t s32 = 0;
            if (bytesPerSample_ == 1) {
                int8_t s8 = static_cast<int8_t>(p[0]);
                s32 = static_cast<int32_t>(s8) << 24;
            } else if (bytesPerSample_ == 2) {
                int16_t s16 = littleEndian_
                    ? static_cast<int16_t>(p[0] | (p[1] << 8))
                    : static_cast<int16_t>((p[0] << 8) | p[1]);
                s32 = static_cast<int32_t>(s16) << 16;
            } else if (bytesPerSample_ == 3) {
                int32_t v24 = littleEndian_
                    ? (static_cast<int32_t>(static_cast<int8_t>(p[2])) << 16) | (p[1] << 8) | p[0]
                    : (static_cast<int32_t>(static_cast<int8_t>(p[0])) << 16) | (p[1] << 8) | p[2];
                s32 = v24 << 8;
            } else {
                s32 = littleEndian_
                    ? static_cast<int32_t>(readLE32(p))
                    : static_cast<int32_t>(readBE32(p));
            }
            outInterleaved32[i] = s32;
            p += bytesPerSample_;
        }
        return gotFrames;
    }

    bool seekToFrame(uint64_t frameIndex) override {
        if (!initialized_) return false;
        uint64_t clamped = std::min<uint64_t>(frameIndex, totalFrames_);
        uint64_t byteOffset = dataOffset_ + clamped * frameBytes_;
        if (!reader_->seek(static_cast<int64_t>(byteOffset), SEEK_SET)) return false;
        framesRemaining_ = totalFrames_ - clamped;
        return true;
    }

    const DecodedAudioInfo& info() const override { return info_; }

    void close() override {
        initialized_ = false;
        rawBuf_.clear();
    }

private:
    static uint32_t decodeIeee80SampleRate(const uint8_t* b) {
        int exp = ((b[0] & 0x7F) << 8) | b[1];
        uint64_t mant = readBE64(b + 2);
        if (exp == 0 && mant == 0) return 0;
        int shift = exp - 16383 - 63;
        double val = static_cast<double>(mant) * std::ldexp(1.0, shift);
        if (b[0] & 0x80) val = -val;
        if (val <= 0.0 || val > 1536000.0) return 0;
        return static_cast<uint32_t>(val + 0.5);
    }

    ProgressiveReader* reader_ = nullptr;
    bool initialized_ = false;
    bool littleEndian_ = false;
    uint32_t channels_ = 2;
    uint32_t sampleSizeBits_ = 16;
    uint32_t bytesPerSample_ = 2;
    uint32_t frameBytes_ = 4;
    uint64_t dataOffset_ = 0;
    uint64_t dataBytesTotal_ = 0;
    uint64_t totalFrames_ = 0;
    uint64_t framesRemaining_ = 0;
    std::vector<uint8_t> rawBuf_;
    DecodedAudioInfo info_{};
};

// ============================================================
// DSF / DFF DSD Decoder (Bit-Perfect DoP or 128-Tap Blackman-Harris FIR PCM)
// Supports DSD64 (2.8224 MHz), DSD128 (5.6448 MHz), DSD256 (11.2896 MHz), DSD512 (22.5792 MHz)
// ============================================================
class DsdDecoder final : public AudioDecoder {
public:
    ~DsdDecoder() override { close(); }

    bool open(ProgressiveReader* reader, bool allowDoP) override {
        close();
        reader_ = reader;
        reader_->seek(0, SEEK_SET);

        uint8_t header[16]{};
        if (reader_->read(header, 12) != 12) return false;

        if (std::memcmp(header, "DSD ", 4) == 0) {
            return parseDsf(allowDoP);
        }
        if (std::memcmp(header, "FRM8", 4) == 0 && std::memcmp(header + 8, "DSD ", 4) == 0) {
            return parseDff(allowDoP);
        }
        return false;
    }

    uint32_t readFrames(int32_t* outInterleaved32, uint32_t maxFrames) override {
        if (!reader_ || !outInterleaved32 || maxFrames == 0 || dataRemainingBytes_ == 0) return 0;

        uint32_t framesProduced = 0;
        const uint32_t stepBytes = info_.isDoP ? 2U : decimBytes_;

        if (isDsf_) {
            // DSF stores planar blocks of blockSizePerChannel_ bytes per channel
            while (framesProduced < maxFrames && dataRemainingBytes_ > 0) {
                if (blockBytePos_ >= blockSizePerChannel_) {
                    if (!loadNextDsfBlock()) break;
                }
                while (framesProduced < maxFrames && blockBytePos_ < blockSizePerChannel_) {
                    if (chBytesConsumedTotal_ >= totalDsdBytesPerChannel_) {
                        dataRemainingBytes_ = 0;
                        break;
                    }
                    for (uint32_t ch = 0; ch < channels_; ++ch) {
                        uint8_t rawB = dsfBlockBuf_[static_cast<size_t>(ch) * blockSizePerChannel_ + blockBytePos_];
                        uint8_t normLsb = lsbf_ ? rawB : reverseBits8(rawB);
                        pushChannelByte(ch, normLsb);
                    }
                    blockBytePos_++;
                    chBytesConsumedTotal_++;
                    byteAccum_++;

                    if (byteAccum_ >= stepBytes) {
                        byteAccum_ = 0;
                        emitCurrentFrame(outInterleaved32, framesProduced);
                        framesProduced++;
                    }
                }
            }
        } else {
            // DFF stores interleaved bytes (ch0, ch1, ..., chN-1 per DSD byte step)
            uint8_t raw[16]{};
            while (framesProduced < maxFrames && dataRemainingBytes_ >= channels_) {
                if (reader_->read(raw, channels_) != channels_) break;
                dataRemainingBytes_ -= channels_;

                for (uint32_t ch = 0; ch < channels_; ++ch) {
                    // DFF is always MSB-first -> reverseBits8 converts to LSB-first bit order
                    uint8_t normLsb = reverseBits8(raw[ch]);
                    pushChannelByte(ch, normLsb);
                }
                byteAccum_++;
                if (byteAccum_ >= stepBytes) {
                    byteAccum_ = 0;
                    emitCurrentFrame(outInterleaved32, framesProduced);
                    framesProduced++;
                }
            }
        }
        return framesProduced;
    }

    bool seekToFrame(uint64_t frameIndex) override {
        if (!reader_ || channels_ == 0) return false;
        const uint64_t stepBytes = info_.isDoP ? 2ULL : static_cast<uint64_t>(decimBytes_);
        const uint64_t targetBytePerCh = frameIndex * stepBytes;
        resetFirHistory();

        if (isDsf_ && blockSizePerChannel_ > 0) {
            if (targetBytePerCh >= totalDsdBytesPerChannel_) return false;
            uint64_t blockIndex = targetBytePerCh / blockSizePerChannel_;
            uint64_t inBlockOffset = targetBytePerCh % blockSizePerChannel_;
            uint64_t fullBlockSpan = static_cast<uint64_t>(blockSizePerChannel_) * channels_;
            uint64_t seekByte = dataOffset_ + blockIndex * fullBlockSpan;
            if (seekByte >= dataOffset_ + dataBytesTotal_) return false;
            if (!reader_->seek(static_cast<int64_t>(seekByte), SEEK_SET)) return false;
            dataRemainingBytes_ = (dataOffset_ + dataBytesTotal_) - seekByte;
            blockBytePos_ = blockSizePerChannel_;
            if (!loadNextDsfBlock()) return false;
            // Warm up full FIR byte history safely before exact target byte if inside block
            uint32_t warmupStart = (inBlockOffset > activeFirBytes_) ? static_cast<uint32_t>(inBlockOffset - activeFirBytes_) : 0U;
            for (uint32_t b = warmupStart; b < static_cast<uint32_t>(inBlockOffset); ++b) {
                for (uint32_t ch = 0; ch < channels_; ++ch) {
                    uint8_t rawB = dsfBlockBuf_[static_cast<size_t>(ch) * blockSizePerChannel_ + b];
                    pushChannelByte(ch, lsbf_ ? rawB : reverseBits8(rawB));
                }
            }
            blockBytePos_ = static_cast<uint32_t>(inBlockOffset);
            chBytesConsumedTotal_ = targetBytePerCh;
            byteAccum_ = 0;
            dopMarkerPhase_ = (frameIndex & 1ULL) != 0;
            return true;
        }
        if (!isDsf_) {
            uint64_t byteOffset = targetBytePerCh * channels_;
            if (byteOffset >= dataBytesTotal_) return false;
            if (!reader_->seek(static_cast<int64_t>(dataOffset_ + byteOffset), SEEK_SET)) return false;
            dataRemainingBytes_ = dataBytesTotal_ - byteOffset;
            byteAccum_ = 0;
            dopMarkerPhase_ = (frameIndex & 1ULL) != 0;
            return true;
        }
        return false;
    }

    const DecodedAudioInfo& info() const override { return info_; }

    void close() override {
        dsfBlockBuf_.clear();
        dataRemainingBytes_ = 0;
        chBytesConsumedTotal_ = 0;
        byteAccum_ = 0;
        resetFirHistory();
    }

private:
    static constexpr uint32_t kMaxFirBytes = 64U; // Up to 512-tap Blackman-Harris FIR (power of two)

    void resetFirHistory() {
        for (uint32_t ch = 0; ch < 8U; ++ch) {
            hist_[ch].fill(0x69); // Quiet DSD silence pattern
            lastBytes_[ch][0] = 0x69;
            lastBytes_[ch][1] = 0x69;
        }
        histWrite_ = 0;
    }

    void pushChannelByte(uint32_t ch, uint8_t normLsbByte) {
        if (ch >= 8U) return;
        lastBytes_[ch][0] = lastBytes_[ch][1];
        lastBytes_[ch][1] = normLsbByte;
        hist_[ch][histWrite_] = normLsbByte;
        if (ch == channels_ - 1U) {
            histWrite_ = (histWrite_ + 1U) & (activeFirBytes_ - 1U);
        }
    }

    void emitCurrentFrame(int32_t* outInterleaved32, uint32_t frameOffset) {
        if (info_.isDoP) {
            uint8_t marker = dopMarkerPhase_ ? 0xFA : 0x05;
            for (uint32_t ch = 0; ch < channels_; ++ch) {
                // Convert back to MSB-first byte pair expected by DoP v1.1 wire packing
                uint8_t msb0 = reverseBits8(lastBytes_[ch][0]);
                uint8_t msb1 = reverseBits8(lastBytes_[ch][1]);
                uint32_t word24 = (static_cast<uint32_t>(marker) << 16) |
                                  (static_cast<uint32_t>(msb0) << 8) |
                                  static_cast<uint32_t>(msb1);
                outInterleaved32[frameOffset * channels_ + ch] = static_cast<int32_t>(word24 << 8);
            }
            dopMarkerPhase_ = !dopMarkerPhase_;
        } else {
            // Compute 256/512-tap Blackman-Harris Sinc FIR low-pass decimated 32-bit PCM
            const uint32_t nBytes = activeFirBytes_;
            const uint32_t mask = nBytes - 1U;
            for (uint32_t ch = 0; ch < channels_; ++ch) {
                double acc = 0.0;
                for (uint32_t k = 0; k < nBytes; ++k) {
                    uint32_t slot = (histWrite_ + k) & mask;
                    acc += firLut_[k][hist_[ch][slot]];
                }
                double clamped = std::clamp(acc, -0.999999, 0.999999);
                outInterleaved32[frameOffset * channels_ + ch] =
                    static_cast<int32_t>(clamped * 2147483647.0);
            }
        }
    }

    void buildBlackmanHarrisFirLut(uint32_t dsdRateHz, uint32_t decimBytes) {
        activeFirBytes_ = (dsdRateHz >= 5000000U) ? 64U : 32U;
        const int numTaps = static_cast<int>(activeFirBytes_ * 8U);
        constexpr double kPi = 3.14159265358979323846;
        double taps[kMaxFirBytes * 8U]{};
        const double center = (numTaps - 1) * 0.5;
        const double fcByClock = 26000.0 / static_cast<double>(std::max<uint32_t>(dsdRateHz, 2822400U));
        const double fc = std::min(fcByClock, 0.40 / (static_cast<double>(decimBytes) * 8.0));
        double sum = 0.0;
        for (int n = 0; n < numTaps; ++n) {
            double x = static_cast<double>(n) - center;
            double sinc = (std::abs(x) < 1e-9)
                ? (2.0 * fc)
                : (std::sin(2.0 * kPi * fc * x) / (kPi * x));
            double ratio = static_cast<double>(n) / static_cast<double>(numTaps - 1);
            double bh = 0.35875 -
                        0.48829 * std::cos(2.0 * kPi * ratio) +
                        0.14128 * std::cos(4.0 * kPi * ratio) -
                        0.01168 * std::cos(6.0 * kPi * ratio);
            double w = sinc * bh;
            taps[n] = w;
            sum += w;
        }
        // Normalize unity DC gain + SACD 50%-modulation reference compensation
        double norm = (sum > 1e-12) ? (1.90 / sum) : 1.0;
        for (int n = 0; n < numTaps; ++n) taps[n] *= norm;

        for (uint32_t bytePos = 0; bytePos < activeFirBytes_; ++bytePos) {
            uint32_t baseTap = bytePos * 8U;
            for (int pattern = 0; pattern < 256; ++pattern) {
                double acc = 0.0;
                for (int bit = 0; bit < 8; ++bit) {
                    double s = ((pattern >> bit) & 1) != 0 ? 1.0 : -1.0;
                    acc += s * taps[baseTap + static_cast<uint32_t>(bit)];
                }
                firLut_[bytePos][pattern] = acc;
            }
        }
    }

    bool parseDsf(bool allowDoP) {
        isDsf_ = true;
        uint8_t dsdAndFmt[80]{};
        reader_->seek(0, SEEK_SET);
        if (reader_->read(dsdAndFmt, 28 + 52) != 80) return false;
        if (std::memcmp(dsdAndFmt + 28, "fmt ", 4) != 0) return false;

        uint64_t fmtSize = readLE64(dsdAndFmt + 32);
        // Sony DSF fmt chunk layout: +48 channelType, +52 channelNum, +56 samplingFreq, +60 bitsPerSample (1=LSB, 8=MSB), +64 sampleCount, +72 blockSizePerChannel
        channels_ = readLE32(dsdAndFmt + 52);
        uint32_t dsdRate = readLE32(dsdAndFmt + 56);
        uint32_t bitsPerSample = readLE32(dsdAndFmt + 60);
        uint64_t sampleCount = readLE64(dsdAndFmt + 64);
        blockSizePerChannel_ = readLE32(dsdAndFmt + 72);
        lsbf_ = (bitsPerSample == 1);

        if (channels_ == 0 || channels_ > 8 || dsdRate == 0 || blockSizePerChannel_ == 0) return false;

        uint64_t dataHeaderOffset = 28 + fmtSize;
        if (!reader_->seek(static_cast<int64_t>(dataHeaderOffset), SEEK_SET)) return false;
        uint8_t dataHdr[12]{};
        if (reader_->read(dataHdr, 12) != 12) return false;
        if (std::memcmp(dataHdr, "data", 4) != 0) return false;

        uint64_t dataChunkSize = readLE64(dataHdr + 4);
        dataOffset_ = dataHeaderOffset + 12;
        dataBytesTotal_ = (dataChunkSize > 12) ? (dataChunkSize - 12) : 0;
        uint64_t sampleBytesPerCh = (sampleCount > 0) ? ((sampleCount + 7ULL) / 8ULL) : (dataBytesTotal_ / channels_);
        totalDsdBytesPerChannel_ = std::min<uint64_t>(sampleBytesPerCh, dataBytesTotal_ / channels_);
        dataRemainingBytes_ = dataBytesTotal_;
        blockBytePos_ = blockSizePerChannel_;
        chBytesConsumedTotal_ = 0;

        configureOutputRate(dsdRate, sampleCount, allowDoP);
        return true;
    }

    bool parseDff(bool allowDoP) {
        isDsf_ = false;
        lsbf_ = false;
        reader_->seek(12, SEEK_SET);

        uint32_t dsdRate = 2822400;
        uint16_t chans = 2;
        uint64_t dataSize = 0;
        bool isCompressedDst = false;

        for (int iter = 0; iter < 32; ++iter) {
            uint8_t ck[12]{};
            if (reader_->read(ck, 12) != 12) break;
            uint64_t ckSize = readBE64(ck + 4);
            uint64_t payloadPos = reader_->tell();

            if (std::memcmp(ck, "PROP", 4) == 0) {
                uint8_t propType[4]{};
                if (reader_->read(propType, 4) != 4) return false;
                uint64_t propEnd = payloadPos + ckSize;
                while (reader_->tell() + 12 <= propEnd) {
                    uint8_t sub[12]{};
                    if (reader_->read(sub, 12) != 12) break;
                    uint64_t subSz = readBE64(sub + 4);
                    uint64_t subPos = reader_->tell();
                    if (std::memcmp(sub, "FS  ", 4) == 0 && subSz >= 4) {
                        uint8_t b[4]{};
                        if (reader_->read(b, 4) == 4) dsdRate = readBE32(b);
                    } else if (std::memcmp(sub, "CHNL", 4) == 0 && subSz >= 2) {
                        uint8_t b[2]{};
                        if (reader_->read(b, 2) == 2) chans = static_cast<uint16_t>((b[0] << 8) | b[1]);
                    } else if (std::memcmp(sub, "CMPR", 4) == 0 && subSz >= 4) {
                        uint8_t b[4]{};
                        if (reader_->read(b, 4) == 4) {
                            if (std::memcmp(b, "DST ", 4) == 0) {
                                isCompressedDst = true;
                            }
                        }
                    }
                    reader_->seek(static_cast<int64_t>(subPos + subSz + (subSz & 1ULL)), SEEK_SET);
                }
                reader_->seek(static_cast<int64_t>(payloadPos + ckSize + (ckSize & 1ULL)), SEEK_SET);
            } else if (std::memcmp(ck, "DSD ", 4) == 0) {
                dataOffset_ = payloadPos;
                dataSize = ckSize;
                break;
            } else if (std::memcmp(ck, "DST ", 4) == 0) {
                isCompressedDst = true;
                reader_->seek(static_cast<int64_t>(payloadPos + ckSize + (ckSize & 1ULL)), SEEK_SET);
            } else {
                reader_->seek(static_cast<int64_t>(payloadPos + ckSize + (ckSize & 1ULL)), SEEK_SET);
            }
        }

        if (isCompressedDst || dataOffset_ == 0 || dataSize == 0 || chans == 0 || chans > 8) return false;
        channels_ = chans;
        dataBytesTotal_ = dataSize;
        totalDsdBytesPerChannel_ = dataSize / chans;
        dataRemainingBytes_ = dataSize;
        chBytesConsumedTotal_ = 0;
        uint64_t sampleCount = (dataSize * 8ULL) / channels_;
        configureOutputRate(dsdRate, sampleCount, allowDoP);
        return true;
    }

    void configureOutputRate(uint32_t dsdRate, uint64_t dsdSampleCount, bool allowDoP) {
        resetFirHistory();
        byteAccum_ = 0;

        info_.dsdRateHz = dsdRate;
        info_.channels = channels_;
        info_.durationMs = (dsdRate > 0 && dsdSampleCount > 0)
            ? (dsdSampleCount * 1000ULL) / dsdRate
            : 0ULL;
        info_.bitrateKbps = (dsdRate * channels_) / 1000U;
        info_.isDsd = true;
        info_.isDoP = allowDoP;
        info_.codecName = (dsdRate >= 22000000U) ? "DSD512"
                        : ((dsdRate >= 11000000U) ? "DSD256"
                        : ((dsdRate >= 5000000U) ? "DSD128" : "DSD64"));

        if (allowDoP) {
            uint32_t frameRate = dsdRate / 16U;
            if (frameRate == 0) frameRate = 176400;
            info_.sampleRateHz = frameRate;
            info_.bitDepth = 24;
            info_.totalFrames = dsdSampleCount / 16ULL;
            info_.decoderName = "Native DSD -> DoP 24-bit Packing";
        } else {
            uint32_t pcmRate = (dsdRate >= 5000000U) ? 176400U : 88200U;
            uint32_t ratio = std::max<uint32_t>(4U, (dsdRate / pcmRate) / 8U);
            decimBytes_ = std::clamp<uint32_t>(ratio, 4U, 16U);
            buildBlackmanHarrisFirLut(dsdRate, decimBytes_);
            info_.sampleRateHz = pcmRate;
            info_.bitDepth = 32;
            info_.totalFrames = dsdSampleCount / (static_cast<uint64_t>(decimBytes_) * 8ULL);
            info_.decoderName = "Native DSD -> 512-Tap 26kHz Blackman-Harris FIR 32-bit PCM";
        }
    }

    bool loadNextDsfBlock() {
        uint64_t fullBlockBytes = static_cast<uint64_t>(blockSizePerChannel_) * channels_;
        if (dataRemainingBytes_ == 0 || chBytesConsumedTotal_ >= totalDsdBytesPerChannel_) return false;
        size_t toRead = static_cast<size_t>(std::min<uint64_t>(fullBlockBytes, dataRemainingBytes_));
        if (dsfBlockBuf_.size() < fullBlockBytes) dsfBlockBuf_.resize(fullBlockBytes, 0x69);
        size_t n = reader_->read(dsfBlockBuf_.data(), toRead);
        if (n < channels_) return false;
        if (n < fullBlockBytes) {
            std::fill(dsfBlockBuf_.begin() + n, dsfBlockBuf_.end(), 0x69);
        }
        dataRemainingBytes_ -= n;
        blockBytePos_ = 0;
        return true;
    }

    ProgressiveReader* reader_ = nullptr;
    DecodedAudioInfo info_{};
    bool isDsf_ = true;
    bool lsbf_ = true;
    bool dopMarkerPhase_ = false;
    uint32_t channels_ = 2;
    uint32_t blockSizePerChannel_ = 4096;
    uint32_t decimBytes_ = 4;
    uint32_t byteAccum_ = 0;
    uint64_t dataOffset_ = 0;
    uint64_t dataBytesTotal_ = 0;
    uint64_t totalDsdBytesPerChannel_ = 0;
    uint64_t chBytesConsumedTotal_ = 0;
    uint64_t dataRemainingBytes_ = 0;
    uint32_t blockBytePos_ = 0;
    std::vector<uint8_t> dsfBlockBuf_;
    std::array<std::array<uint8_t, kMaxFirBytes>, 8> hist_{};
    std::array<std::array<uint8_t, 2>, 8> lastBytes_{};
    uint32_t activeFirBytes_ = 32U;
    uint32_t histWrite_ = 0;
    std::array<std::array<double, 256>, kMaxFirBytes> firLut_{};
};

} // namespace

std::unique_ptr<AudioDecoder> createDecoderForStream(ProgressiveReader* reader, bool allowDoP) {
    if (!reader) return nullptr;

    uint8_t magic[16]{};
    reader->seek(0, SEEK_SET);
    size_t n = reader->read(magic, 12);
    reader->seek(0, SEEK_SET);
    if (n < 4) return nullptr;

    // 1. DSF / DFF
    if (std::memcmp(magic, "DSD ", 4) == 0 ||
        (n >= 12 && std::memcmp(magic, "FRM8", 4) == 0 && std::memcmp(magic + 8, "DSD ", 4) == 0)) {
        auto dsd = std::make_unique<DsdDecoder>();
        if (dsd->open(reader, allowDoP)) return dsd;
    }

    // 2. WAV
    if (n >= 12 && std::memcmp(magic, "RIFF", 4) == 0 && std::memcmp(magic + 8, "WAVE", 4) == 0) {
        auto wav = std::make_unique<WavDecoder>();
        if (wav->open(reader, allowDoP)) return wav;
    }

    // 2b. AIFF / AIFC
    if (n >= 12 && std::memcmp(magic, "FORM", 4) == 0 &&
        (std::memcmp(magic + 8, "AIFF", 4) == 0 || std::memcmp(magic + 8, "AIFC", 4) == 0)) {
        auto aiff = std::make_unique<AiffDecoder>();
        if (aiff->open(reader, allowDoP)) return aiff;
    }

    // 3. Try FLAC first (handles optional ID3v2 + fLaC)
    auto flac = std::make_unique<FlacDecoder>();
    if (flac->open(reader, allowDoP)) return flac;

    // 4. Fallback to MP3
    auto mp3 = std::make_unique<Mp3Decoder>();
    if (mp3->open(reader, allowDoP)) return mp3;

    return nullptr;
}
