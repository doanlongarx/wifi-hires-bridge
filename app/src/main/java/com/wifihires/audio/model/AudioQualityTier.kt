package com.wifihires.audio.model

import androidx.compose.ui.graphics.Color

/**
 * 5-tier audio quality classification matching the exact specification:
 * 1. SD / LQ      : MP3 / AAC / Ogg < 256 kbps           | 128 - 192 kbps      | Muted Gray
 * 2. HQ           : MP3 320 kbps or AAC 256 kbps         | 256 - 320 kbps      | White / Light Blue
 * 3. LOSSLESS     : FLAC / ALAC / WAV 16-bit 44.1-48 kHz | ~700 - 1,411 kbps   | Teal / Cyan
 * 4. HI-RES       : FLAC / ALAC / WAV 24-bit 48-96 kHz   | ~1,500 - 4,600 kbps | Gold
 * 5. MASTER / DSD : PCM 24-bit 176.4-384 kHz or DSD64+   | > 4,600 kbps        | Deep Amber / Purple
 */
enum class AudioQualityTier(
    val level: Int,
    val badge: String,
    val technicalSpec: String,
    val bitrateRange: String,
    val primaryColor: Color,
    val secondaryColor: Color,
    val textColor: Color
) {
    SD_LQ(
        level = 1,
        badge = "SD / LQ",
        technicalSpec = "MP3 / AAC / Ogg < 256 kbps",
        bitrateRange = "128 – 192 kbps",
        primaryColor = Color(0xFF9AA0A6),
        secondaryColor = Color(0xFF5F6368),
        textColor = Color(0xFF0E1116)
    ),
    HQ(
        level = 2,
        badge = "HQ",
        technicalSpec = "MP3 320 kbps / AAC 256 kbps",
        bitrateRange = "256 – 320 kbps",
        primaryColor = Color(0xFF90CAF9),
        secondaryColor = Color(0xFFE3F2FD),
        textColor = Color(0xFF0B1420)
    ),
    LOSSLESS(
        level = 3,
        badge = "LOSSLESS",
        technicalSpec = "FLAC / ALAC / WAV 16-bit / 44.1–48 kHz",
        bitrateRange = "~700 – 1,411 kbps",
        primaryColor = Color(0xFF00E5FF),
        secondaryColor = Color(0xFF26C6DA),
        textColor = Color(0xFF041A20)
    ),
    HI_RES(
        level = 4,
        badge = "HI-RES",
        technicalSpec = "FLAC / ALAC / WAV 24-bit & 48–96 kHz",
        bitrateRange = "~1,500 – 4,600 kbps",
        primaryColor = Color(0xFFFFD54F),
        secondaryColor = Color(0xFFE5B84B),
        textColor = Color(0xFF1F1600)
    ),
    MASTER_DSD(
        level = 5,
        badge = "MASTER / DSD",
        technicalSpec = "PCM 24-bit / 176.4–384 kHz hoặc DSD64+",
        bitrateRange = "> 4,600 kbps",
        primaryColor = Color(0xFFFF6D00),
        secondaryColor = Color(0xFFB388FF),
        textColor = Color(0xFFFFFFFF)
    );

    companion object {
        private val LOSSY_CODECS = setOf(
            "MP3", "AAC", "OGG", "VORBIS", "OPUS", "WMA", "AMR", "M4A_AAC", "SBC"
        )
        private val LOSSLESS_CODECS = setOf(
            "FLAC", "ALAC", "WAV", "AIFF", "PCM", "APE", "WV", "SYSTEM_PCM", "LPCM"
        )

        fun fromLevel(level: Int): AudioQualityTier {
            return entries.firstOrNull { it.level == level } ?: LOSSLESS
        }

        fun classify(
            codecName: String,
            sampleRateHz: Int,
            bitDepth: Int,
            bitrateKbps: Int,
            isDsd: Boolean = false
        ): AudioQualityTier {
            val codec = codecName.trim().uppercase()

            // Tier 5: DSD64+ or PCM/Lossless >= 176.4 kHz (especially 24-bit/32-bit)
            if (isDsd || codec.startsWith("DSD") || codec == "DSF" || codec == "DFF") {
                return MASTER_DSD
            }
            if (sampleRateHz >= 176400 && (bitDepth >= 24 || isLosslessCodec(codec))) {
                return MASTER_DSD
            }
            if (isLosslessCodec(codec) && bitrateKbps > 4600 && sampleRateHz >= 176400) {
                return MASTER_DSD
            }

            // Lossy formats (MP3, AAC, OGG, OPUS...) -> Tier 1 or Tier 2
            if (isLossyCodec(codec)) {
                return when {
                    codec == "AAC" && bitrateKbps >= 256 -> HQ
                    codec == "OPUS" && bitrateKbps >= 256 -> HQ
                    bitrateKbps >= 256 -> HQ
                    else -> SD_LQ
                }
            }

            // Lossless / PCM formats -> Tier 3, 4, or 5
            if (isLosslessCodec(codec)) {
                return when {
                    sampleRateHz >= 176400 -> MASTER_DSD
                    (bitDepth >= 24 && sampleRateHz >= 44100) || sampleRateHz > 48000 -> HI_RES
                    else -> LOSSLESS
                }
            }

            // Fallback based on bitrate & spec
            return when {
                sampleRateHz >= 176400 -> MASTER_DSD
                bitDepth >= 24 && sampleRateHz >= 48000 -> HI_RES
                bitrateKbps >= 600 -> LOSSLESS
                bitrateKbps >= 256 -> HQ
                else -> SD_LQ
            }
        }

        private fun isLossyCodec(codec: String): Boolean {
            return LOSSY_CODECS.any { codec.contains(it) }
        }

        private fun isLosslessCodec(codec: String): Boolean {
            return LOSSLESS_CODECS.any { codec.contains(it) }
        }
    }
}

enum class AppRole {
    SENDER,   // Any Android sender device -> captures & streams bit-perfect over Wi-Fi
    RECEIVER  // Any Android receiver device -> receives Wi-Fi & outputs Bit-Perfect to USB DAC
}

enum class SenderMode {
    SYSTEM_LIVE,  // Real-time capture of any app on the sender device
    DIRECT_FILE   // Direct bit-perfect playback & streaming of Hi-Res / DSD / Lossless / HQ / SD files
}

/**
 * 3 user-selectable streaming profiles synced bidirectionally between Sender & Receiver.
 * Default on first install: [MUSIC_VIDEO].
 */
enum class StreamProfile(
    val label: String,
    val notifLabel: String,
    val subtitle: String,
    val shortSpec: String,
    val maxFormatSpec: String,
    val targetLatencyMs: Int,
    val useTcpForLive: Boolean,
    val lowLatencyUsb: Boolean,
    val preferHighBitCapture: Boolean,
    val prefer24BitUdp: Boolean,
    val emaDeadbandMs: Double
) {
    MOVIE(
        label = "Movie",
        notifLabel = "Movie",
        subtitle = "Ưu tiên hình tiếng chuẩn tuyệt đối · Giảm nhẹ chất lượng để trễ tối thiểu",
        shortSpec = "Siêu thấp · 20ms",
        maxFormatSpec = "Tối đa Live: 48 kHz / 16-bit · File gốc theo DAC",
        targetLatencyMs = 20,
        useTcpForLive = false,
        lowLatencyUsb = true,
        preferHighBitCapture = false,
        prefer24BitUdp = false,
        emaDeadbandMs = 6.0
    ),
    MUSIC_VIDEO(
        label = "Music Video",
        notifLabel = "Music Video",
        subtitle = "Đồng bộ hình tiếng 48ms · Tối ưu chất lượng nhạc tốt nhất trong khả năng",
        shortSpec = "48ms · 24-bit",
        maxFormatSpec = "Tối đa Live: 48 kHz / 24-bit · UDP 48ms · File gốc theo DAC",
        targetLatencyMs = 48,
        useTcpForLive = false,
        lowLatencyUsb = true,
        preferHighBitCapture = false,
        prefer24BitUdp = true,
        emaDeadbandMs = 14.0
    ),
    AUDIOPHILE_MASTER(
        label = "Audiophile Master",
        notifLabel = "Audiophile",
        subtitle = "Đường truyền TCP Bit-Exact tối đa · 0 resample · Chất lượng cao nhất",
        shortSpec = "Bit-Exact · 180ms",
        maxFormatSpec = "Bypass: 384 kHz/24b Float32 · File: 384 kHz/32b & DSD128 DoP",
        targetLatencyMs = 180,
        useTcpForLive = true,
        lowLatencyUsb = false,
        preferHighBitCapture = true,
        prefer24BitUdp = false,
        emaDeadbandMs = 999.0
    );

    companion object {
        val DEFAULT: StreamProfile = MUSIC_VIDEO

        fun fromName(name: String?): StreamProfile {
            if (name.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DEFAULT
        }
    }
}

enum class OutputBackend(val label: String) {
    USB_UAC_DIRECT("USB DAC Direct (UAC Bit-Perfect)"),
    ALSA_ROOT_DIRECT("ALSA Hardware Direct (Root Bit-Perfect)"),
    ANDROID_AUDIOTRACK("Android Mixer (Cắm USB DAC để Bit-Perfect)"),
    IDLE("Chờ kết nối")
}

data class NowPlayingMeta(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val sourcePackage: String = "",
    val sourceAppLabel: String = "",
    val rawSpecs: String = "",
    val sourceCodec: String = "",
    val sourceSampleRateHz: Int = 0,
    val sourceBitDepth: Int = 0,
    val sourceBitrateKbps: Int = 0,
    val sourceIsDsd: Boolean = false,
    val sourceDsdRateHz: Int = 0,
    val hasRealFormat: Boolean = false,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val updatedAtMs: Long = 0L
)

data class AudioFormatInfo(
    val codecName: String = "PCM",
    val sampleRateHz: Int = 48000,
    val bitDepth: Int = 24,
    val channels: Int = 2,
    val bitrateKbps: Int = 0,
    val isDsd: Boolean = false,
    val isDoP: Boolean = false,
    val dsdRateHz: Int = 0,
    val wireFormat: Int = 1,
    val title: String = "",
    val artist: String = "",
    val captureMode: String = "DIRECT_FILE",
    val sourceAppLabel: String = "",
    val sourceSpecsLabel: String = "",
    val transportRateHz: Int = 0,
    val transportBitDepth: Int = 0
) {
    val tier: AudioQualityTier
        get() = AudioQualityTier.classify(
            codecName = codecName,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
            bitrateKbps = bitrateKbps,
            isDsd = isDsd
        )

    fun formatRateLabel(): String {
        if (isDsd && dsdRateHz > 0) {
            val mult = dsdRateHz / 44100
            val dsdLabel = "DSD$mult"
            val mhz = dsdRateHz / 1_000_000.0
            return if (isDoP) {
                "$dsdLabel (%.2f MHz · DoP ${sampleRateHz / 1000.0} kHz)".format(mhz)
            } else {
                "$dsdLabel (%.2f MHz -> PCM ${sampleRateHz / 1000.0} kHz)".format(mhz)
            }
        }
        val khz = if (sampleRateHz % 1000 == 0) {
            "${sampleRateHz / 1000}"
        } else {
            "%.1f".format(sampleRateHz / 1000.0)
        }
        return "${bitDepth}-bit / $khz kHz"
    }

    fun formatBitrateLabel(): String {
        val effective = if (bitrateKbps > 0) {
            bitrateKbps
        } else if (isDsd && dsdRateHz > 0) {
            (dsdRateHz.toLong() * channels / 1000L).toInt()
        } else {
            ((sampleRateHz.toLong() * bitDepth * channels) / 1000L).toInt()
        }
        return if (effective >= 1000) {
            "%,d kbps".format(effective)
        } else {
            "$effective kbps"
        }
    }
}

data class AudioTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val path: String?,
    val uriString: String?,
    val sizeBytes: Long,
    val durationMs: Long,
    val formatInfo: AudioFormatInfo
)

data class DiscoveredReceiver(
    val name: String,
    val ip: String,
    val port: Int,
    val dacName: String,
    val maxBitDepth: Int,
    val maxSampleRateHz: Int,
    val supportsDoP: Boolean,
    val lastSeenMs: Long
)

data class ReceiverTelemetry(
    val dacConnected: Boolean = false,
    val dacName: String = "Chưa cắm USB DAC",
    val backend: OutputBackend = OutputBackend.IDLE,
    val lockedSampleRateHz: Int = 0,
    val lockedBitDepth: Int = 0,
    val maxSampleRateHz: Int = 0,
    val maxBitDepth: Int = 0,
    val dacChipName: String = "",
    val dacSinadDb: Int = 0,
    val isBitPerfect: Boolean = false,
    val isDoP: Boolean = false,
    val supportsDoP: Boolean = false,
    val supportedRatesHz: List<Int> = emptyList(),
    val bufferMs: Int = 0,
    val underruns: Long = 0,
    val rttMs: Int = 0,
    val senderConnected: Boolean = false,
    val senderIp: String = "",
    val senderName: String = "",
    val activeFormat: AudioFormatInfo? = null,
    val peakLevel: Float = 0f
)

data class SenderTelemetry(
    val connected: Boolean = false,
    val targetIp: String = "",
    val targetName: String = "",
    val isStreaming: Boolean = false,
    val isPaused: Boolean = false,
    val mode: SenderMode = SenderMode.DIRECT_FILE,
    val activeFormat: AudioFormatInfo? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val rttMs: Int = 0,
    val throughputKbps: Int = 0,
    val peakLevel: Float = 0f,
    val captureBackendLabel: String = "",
    val remoteTelemetry: ReceiverTelemetry? = null,
    val errorMessage: String? = null
)
