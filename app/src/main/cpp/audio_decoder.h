#pragma once

#include "progressive_reader.h"
#include <cstdint>
#include <memory>
#include <string>

struct DecodedAudioInfo {
    uint32_t sampleRateHz = 44100;
    uint32_t bitDepth = 16;
    uint32_t channels = 2;
    uint64_t totalFrames = 0;
    uint64_t durationMs = 0;
    uint32_t bitrateKbps = 0;
    bool isDsd = false;
    bool isDoP = false;
    uint32_t dsdRateHz = 0;
    std::string codecName;
    std::string decoderName;
};

class AudioDecoder {
public:
    virtual ~AudioDecoder() = default;
    virtual bool open(ProgressiveReader* reader, bool allowDoP) = 0;
    // Outputs 32-bit MSB-aligned signed PCM (or DoP 24-bit in upper 24 bits of int32)
    virtual uint32_t readFrames(int32_t* outInterleaved32, uint32_t maxFrames) = 0;
    virtual bool seekToFrame(uint64_t frameIndex) = 0;
    virtual const DecodedAudioInfo& info() const = 0;
    virtual void close() = 0;
};

std::unique_ptr<AudioDecoder> createDecoderForStream(ProgressiveReader* reader, bool allowDoP);
