#include <jni.h>
#include <android/log.h>

#include "alsa_direct.h"
#include "audio_decoder.h"
#include "progressive_reader.h"
#include "uac_driver.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <memory>
#include <mutex>
#include <vector>

#define LOG_TAG "WifiHiResNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

// Must match WifiAudioProtocol.WIRE_* constants
constexpr int WIRE_PCM_S32_MSB = 1;
constexpr int WIRE_PCM_S24_LE = 2;
constexpr int WIRE_PCM_S16_LE = 3;
constexpr int WIRE_PCM_F32_LE = 4;
constexpr int WIRE_DOP_S24_IN_S32 = 5;

std::mutex gUacMutex;
std::unique_ptr<UacDriver> gUacDriver;
std::vector<int32_t> gUacConvertBuf;

std::mutex gAlsaMutex;
std::unique_ptr<AlsaDirectDriver> gAlsaDriver;
std::vector<int32_t> gAlsaConvertBuf;

struct DecoderSession {
    ProgressiveReader reader;
    std::unique_ptr<AudioDecoder> decoder;
    std::vector<int32_t> scratch;
};

uint32_t convertWireToInt32Msb(
    const uint8_t* src,
    size_t byteLen,
    int wireFormat,
    uint32_t channels,
    std::vector<int32_t>& outBuf
) {
    if (!src || byteLen == 0 || channels == 0) return 0;

    if (wireFormat == WIRE_PCM_S32_MSB || wireFormat == WIRE_DOP_S24_IN_S32) {
        size_t totalSamples = byteLen / 4;
        uint32_t frames = static_cast<uint32_t>(totalSamples / channels);
        if (frames == 0) return 0;
        size_t needed = static_cast<size_t>(frames) * channels;
        outBuf.resize(needed);
        std::memcpy(outBuf.data(), src, needed * 4);
        return frames;
    }

    if (wireFormat == WIRE_PCM_S16_LE) {
        size_t totalSamples = byteLen / 2;
        uint32_t frames = static_cast<uint32_t>(totalSamples / channels);
        if (frames == 0) return 0;
        size_t needed = static_cast<size_t>(frames) * channels;
        outBuf.resize(needed);
        for (size_t i = 0; i < needed; ++i) {
            int16_t s = static_cast<int16_t>(
                static_cast<uint16_t>(src[i * 2]) |
                (static_cast<uint16_t>(src[i * 2 + 1]) << 8)
            );
            outBuf[i] = static_cast<int32_t>(s) << 16;
        }
        return frames;
    }

    if (wireFormat == WIRE_PCM_S24_LE) {
        size_t totalSamples = byteLen / 3;
        uint32_t frames = static_cast<uint32_t>(totalSamples / channels);
        if (frames == 0) return 0;
        size_t needed = static_cast<size_t>(frames) * channels;
        outBuf.resize(needed);
        for (size_t i = 0; i < needed; ++i) {
            uint32_t b0 = src[i * 3];
            uint32_t b1 = src[i * 3 + 1];
            uint32_t b2 = src[i * 3 + 2];
            uint32_t v = (b0 << 8) | (b1 << 16) | (b2 << 24);
            outBuf[i] = static_cast<int32_t>(v);
        }
        return frames;
    }

    if (wireFormat == WIRE_PCM_F32_LE) {
        size_t totalSamples = byteLen / 4;
        uint32_t frames = static_cast<uint32_t>(totalSamples / channels);
        if (frames == 0) return 0;
        size_t needed = static_cast<size_t>(frames) * channels;
        outBuf.resize(needed);
        for (size_t i = 0; i < needed; ++i) {
            float f = 0.0f;
            std::memcpy(&f, src + i * 4, 4);
            double clamped = std::max(-1.0, std::min(1.0, static_cast<double>(f)));
            double scaled = clamped * 2147483647.0;
            if (scaled > 2147483647.0) scaled = 2147483647.0;
            if (scaled < -2147483648.0) scaled = -2147483648.0;
            outBuf[i] = static_cast<int32_t>(std::llround(scaled));
        }
        return frames;
    }

    return 0;
}

} // namespace

extern "C" {

// ============================================================
// USB Audio UAC1/UAC2 Direct Engine
// ============================================================

JNIEXPORT jobject JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_uacInit(
    JNIEnv* env,
    jobject /*thiz*/,
    jint usbFd,
    jbyteArray rawDescriptors,
    jintArray claimedInterfaces
) {
    std::lock_guard<std::mutex> lock(gUacMutex);
    if (!gUacDriver) {
        gUacDriver = std::make_unique<UacDriver>();
    }

    jsize descLen = rawDescriptors ? env->GetArrayLength(rawDescriptors) : 0;
    std::vector<uint8_t> descBytes(static_cast<size_t>(std::max(0, descLen)));
    if (descLen > 0) {
        env->GetByteArrayRegion(rawDescriptors, 0, descLen, reinterpret_cast<jbyte*>(descBytes.data()));
    }

    std::vector<int> claimed;
    if (claimedInterfaces) {
        jsize n = env->GetArrayLength(claimedInterfaces);
        if (n > 0) {
            claimed.resize(static_cast<size_t>(n));
            std::vector<jint> tmp(static_cast<size_t>(n));
            env->GetIntArrayRegion(claimedInterfaces, 0, n, tmp.data());
            for (jsize i = 0; i < n; ++i) claimed[static_cast<size_t>(i)] = static_cast<int>(tmp[static_cast<size_t>(i)]);
        }
    }

    bool ok = gUacDriver->init(usbFd, descBytes.data(), descBytes.size(), claimed);
    const auto& caps = gUacDriver->capabilities();

    jclass cls = env->FindClass("com/wifihires/audio/audio/NativeUsbCapabilities");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "(ZIIZ[I)V");

    jintArray ratesArr = env->NewIntArray(static_cast<jsize>(caps.supportedRatesHz.size()));
    if (!caps.supportedRatesHz.empty()) {
        std::vector<jint> jRates(caps.supportedRatesHz.begin(), caps.supportedRatesHz.end());
        env->SetIntArrayRegion(ratesArr, 0, static_cast<jsize>(jRates.size()), jRates.data());
    }

    return env->NewObject(
        cls,
        ctor,
        static_cast<jboolean>(ok && caps.valid),
        static_cast<jint>(caps.uacVersion),
        static_cast<jint>(caps.maxBitDepth),
        static_cast<jboolean>(caps.hasHardwareVolume),
        ratesArr
    );
}

JNIEXPORT jboolean JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_uacConfigure(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint sampleRateHz,
    jint preferredBitDepth,
    jint channels,
    jboolean lowLatency
) {
    std::lock_guard<std::mutex> lock(gUacMutex);
    if (!gUacDriver) return JNI_FALSE;
    return gUacDriver->configureFormat(
        static_cast<uint32_t>(sampleRateHz),
        static_cast<uint32_t>(preferredBitDepth),
        static_cast<uint32_t>(channels),
        lowLatency == JNI_TRUE
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_uacUrbLatencyMs(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gUacMutex);
    return gUacDriver ? static_cast<jint>(gUacDriver->urbRingLatencyMs()) : 0;
}

JNIEXPORT jboolean JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_uacWriteBytes(
    JNIEnv* env,
    jobject /*thiz*/,
    jbyteArray data,
    jint offset,
    jint byteLen,
    jint wireFormat,
    jint channels
) {
    if (!data || byteLen <= 0 || channels <= 0) return JNI_FALSE;
    std::lock_guard<std::mutex> lock(gUacMutex);
    if (!gUacDriver) return JNI_FALSE;

    jbyte* ptr = env->GetByteArrayElements(data, nullptr);
    if (!ptr) return JNI_FALSE;

    const auto* src = reinterpret_cast<const uint8_t*>(ptr + offset);
    uint32_t frames = convertWireToInt32Msb(
        src,
        static_cast<size_t>(byteLen),
        wireFormat,
        static_cast<uint32_t>(channels),
        gUacConvertBuf
    );
    env->ReleaseByteArrayElements(data, ptr, JNI_ABORT);

    if (frames == 0) return JNI_TRUE;
    return gUacDriver->writeFrames(gUacConvertBuf.data(), frames, static_cast<uint32_t>(channels))
        ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_uacSetHardwareVolumeDb(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jfloat db
) {
    std::lock_guard<std::mutex> lock(gUacMutex);
    if (!gUacDriver) return JNI_FALSE;
    return gUacDriver->setHardwareVolumeDb(db) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_uacActiveSampleRate(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gUacMutex);
    return gUacDriver ? static_cast<jint>(gUacDriver->activeSampleRateHz()) : 0;
}

JNIEXPORT jint JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_uacActiveBitDepth(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gUacMutex);
    return gUacDriver ? static_cast<jint>(gUacDriver->activeBitDepth()) : 0;
}

JNIEXPORT void JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_uacStopStreaming(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gUacMutex);
    if (gUacDriver) gUacDriver->stopStreaming();
}

JNIEXPORT void JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_uacClose(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gUacMutex);
    if (gUacDriver) {
        gUacDriver->releaseAndReattachKernelDrivers();
        gUacDriver->close();
    }
}

// ============================================================
// Direct ALSA Hardware Engine (Root fallback for HTC 5G Hub)
// ============================================================

JNIEXPORT jint JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_alsaDetectUsbCard(JNIEnv*, jobject) {
    auto cards = AlsaDirectDriver::detectCards();
    for (const auto& c : cards) {
        if (c.isUsb) return c.cardIndex;
    }
    return -1;
}

JNIEXPORT jboolean JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_alsaOpen(
    JNIEnv*,
    jobject,
    jint cardIndex,
    jint deviceIndex,
    jint sampleRateHz,
    jint bitDepth,
    jint channels
) {
    std::lock_guard<std::mutex> lock(gAlsaMutex);
    if (!gAlsaDriver) gAlsaDriver = std::make_unique<AlsaDirectDriver>();
    return gAlsaDriver->open(
        cardIndex,
        deviceIndex,
        static_cast<uint32_t>(sampleRateHz),
        static_cast<uint32_t>(bitDepth),
        static_cast<uint32_t>(channels)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_alsaWriteBytes(
    JNIEnv* env,
    jobject,
    jbyteArray data,
    jint offset,
    jint byteLen,
    jint wireFormat,
    jint channels
) {
    if (!data || byteLen <= 0 || channels <= 0) return JNI_FALSE;
    std::lock_guard<std::mutex> lock(gAlsaMutex);
    if (!gAlsaDriver) return JNI_FALSE;

    jbyte* ptr = env->GetByteArrayElements(data, nullptr);
    if (!ptr) return JNI_FALSE;
    uint32_t frames = convertWireToInt32Msb(
        reinterpret_cast<const uint8_t*>(ptr + offset),
        static_cast<size_t>(byteLen),
        wireFormat,
        static_cast<uint32_t>(channels),
        gAlsaConvertBuf
    );
    env->ReleaseByteArrayElements(data, ptr, JNI_ABORT);
    if (frames == 0) return JNI_TRUE;
    return gAlsaDriver->writeFrames(gAlsaConvertBuf.data(), frames, static_cast<uint32_t>(channels))
        ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_alsaActiveSampleRate(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gAlsaMutex);
    return gAlsaDriver ? static_cast<jint>(gAlsaDriver->activeSampleRateHz()) : 0;
}

JNIEXPORT jint JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_alsaActiveBitDepth(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gAlsaMutex);
    return gAlsaDriver ? static_cast<jint>(gAlsaDriver->activeBitDepth()) : 0;
}

JNIEXPORT void JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_alsaClose(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gAlsaMutex);
    if (gAlsaDriver) gAlsaDriver->close();
}

// ============================================================
// Native Bit-Perfect File Decoders (FLAC/WAV/AIFF/DSD/MP3)
// ============================================================

JNIEXPORT jlong JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_decoderOpenPath(
    JNIEnv* env,
    jobject,
    jstring jPath,
    jboolean allowDoP
) {
    if (!jPath) return 0;
    const char* cPath = env->GetStringUTFChars(jPath, nullptr);
    if (!cPath) return 0;
    std::string path(cPath);
    env->ReleaseStringUTFChars(jPath, cPath);

    auto session = std::make_unique<DecoderSession>();
    if (!session->reader.open(path, 0, 0, true)) {
        LOGW("decoderOpenPath failed to open file: %s", path.c_str());
        return 0;
    }
    session->decoder = createDecoderForStream(&session->reader, allowDoP == JNI_TRUE);
    if (!session->decoder) {
        LOGW("decoderOpenPath unsupported format: %s", path.c_str());
        return 0;
    }
    return reinterpret_cast<jlong>(session.release());
}

JNIEXPORT jlong JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_decoderOpenFd(
    JNIEnv*,
    jobject,
    jint fd,
    jlong totalBytes,
    jboolean allowDoP
) {
    if (fd < 0) return 0;
    auto session = std::make_unique<DecoderSession>();
    if (!session->reader.openFd(fd, totalBytes > 0 ? static_cast<uint64_t>(totalBytes) : 0ULL)) {
        return 0;
    }
    session->decoder = createDecoderForStream(&session->reader, allowDoP == JNI_TRUE);
    if (!session->decoder) {
        return 0;
    }
    return reinterpret_cast<jlong>(session.release());
}

JNIEXPORT jobject JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_decoderGetInfo(
    JNIEnv* env,
    jobject,
    jlong handle
) {
    auto* session = reinterpret_cast<DecoderSession*>(handle);
    if (!session || !session->decoder) return nullptr;
    const auto& info = session->decoder->info();

    jclass cls = env->FindClass("com/wifihires/audio/audio/NativeDecoderInfo");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "(IIIJJIZZILjava/lang/String;Ljava/lang/String;)V");

    jstring jCodec = env->NewStringUTF(info.codecName.c_str());
    jstring jDecoder = env->NewStringUTF(info.decoderName.c_str());

    return env->NewObject(
        cls,
        ctor,
        static_cast<jint>(info.sampleRateHz),
        static_cast<jint>(info.bitDepth),
        static_cast<jint>(info.channels),
        static_cast<jlong>(info.totalFrames),
        static_cast<jlong>(info.durationMs),
        static_cast<jint>(info.bitrateKbps),
        static_cast<jboolean>(info.isDsd),
        static_cast<jboolean>(info.isDoP),
        static_cast<jint>(info.dsdRateHz),
        jCodec,
        jDecoder
    );
}

JNIEXPORT jint JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_decoderReadBytesS32(
    JNIEnv* env,
    jobject,
    jlong handle,
    jbyteArray outBytes,
    jint maxFrames
) {
    auto* session = reinterpret_cast<DecoderSession*>(handle);
    if (!session || !session->decoder || !outBytes || maxFrames <= 0) return 0;

    uint32_t channels = std::max<uint32_t>(1, session->decoder->info().channels);
    size_t outCap = static_cast<size_t>(env->GetArrayLength(outBytes));
    uint32_t maxByBuf = static_cast<uint32_t>(outCap / (channels * 4));
    uint32_t framesToRead = std::min<uint32_t>(static_cast<uint32_t>(maxFrames), maxByBuf);
    if (framesToRead == 0) return 0;

    session->scratch.resize(static_cast<size_t>(framesToRead) * channels);
    uint32_t gotFrames = session->decoder->readFrames(session->scratch.data(), framesToRead);
    if (gotFrames == 0) return 0;

    jsize byteCount = static_cast<jsize>(gotFrames * channels * 4);
    env->SetByteArrayRegion(
        outBytes,
        0,
        byteCount,
        reinterpret_cast<const jbyte*>(session->scratch.data())
    );
    return byteCount;
}

JNIEXPORT jboolean JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_decoderSeekFrame(
    JNIEnv*,
    jobject,
    jlong handle,
    jlong frameIndex
) {
    auto* session = reinterpret_cast<DecoderSession*>(handle);
    if (!session || !session->decoder || frameIndex < 0) return JNI_FALSE;
    return session->decoder->seekToFrame(static_cast<uint64_t>(frameIndex)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_wifihires_audio_audio_NativeAudioEngine_decoderClose(
    JNIEnv*,
    jobject,
    jlong handle
) {
    auto* session = reinterpret_cast<DecoderSession*>(handle);
    if (!session) return;
    if (session->decoder) session->decoder->close();
    session->reader.close();
    delete session;
}

} // extern "C"
