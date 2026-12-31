package com.wifihires.audio.audio

data class NativeUsbCapabilities(
    val valid: Boolean,
    val uacVersion: Int,
    val maxBitDepth: Int,
    val hasHardwareVolume: Boolean,
    val supportedRatesHz: IntArray
) {
    val supportsDoP: Boolean
        get() = valid && maxBitDepth >= 24 && supportedRatesHz.any { it >= 176400 }

    val maxSampleRateHz: Int
        get() = supportedRatesHz.maxOrNull() ?: 48000
}

data class NativeDecoderInfo(
    val sampleRateHz: Int,
    val bitDepth: Int,
    val channels: Int,
    val totalFrames: Long,
    val durationMs: Long,
    val bitrateKbps: Int,
    val isDsd: Boolean,
    val isDoP: Boolean,
    val dsdRateHz: Int,
    val codecName: String,
    val decoderName: String
)

object NativeAudioEngine {
    init {
        System.loadLibrary("wifihires_native")
    }

    // USB UAC1/UAC2 Direct DAC
    external fun uacInit(
        usbFd: Int,
        rawDescriptors: ByteArray,
        claimedInterfaces: IntArray
    ): NativeUsbCapabilities

    external fun uacConfigure(
        sampleRateHz: Int,
        preferredBitDepth: Int,
        channels: Int,
        lowLatency: Boolean
    ): Boolean

    external fun uacUrbLatencyMs(): Int

    external fun uacWriteBytes(
        data: ByteArray,
        offset: Int,
        byteLen: Int,
        wireFormat: Int,
        channels: Int
    ): Boolean

    external fun uacSetHardwareVolumeDb(db: Float): Boolean
    external fun uacActiveSampleRate(): Int
    external fun uacActiveBitDepth(): Int
    external fun uacStopStreaming()
    external fun uacClose()

    // Direct ALSA Hardware (Root backup)
    external fun alsaDetectUsbCard(): Int
    external fun alsaOpen(
        cardIndex: Int,
        deviceIndex: Int,
        sampleRateHz: Int,
        bitDepth: Int,
        channels: Int
    ): Boolean

    external fun alsaWriteBytes(
        data: ByteArray,
        offset: Int,
        byteLen: Int,
        wireFormat: Int,
        channels: Int
    ): Boolean

    external fun alsaActiveSampleRate(): Int
    external fun alsaActiveBitDepth(): Int
    external fun alsaClose()

    // Bit-Perfect Native Decoders (FLAC / WAV / AIFF / DSD DSF-DFF / MP3)
    external fun decoderOpenPath(path: String, allowDoP: Boolean): Long
    external fun decoderOpenFd(fd: Int, totalBytes: Long, allowDoP: Boolean): Long
    external fun decoderGetInfo(handle: Long): NativeDecoderInfo?
    external fun decoderReadBytesS32(handle: Long, outBytes: ByteArray, maxFrames: Int): Int
    external fun decoderSeekFrame(handle: Long, frameIndex: Long): Boolean
    external fun decoderClose(handle: Long)
}
