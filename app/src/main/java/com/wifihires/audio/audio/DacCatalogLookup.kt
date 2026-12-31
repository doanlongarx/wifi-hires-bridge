package com.wifihires.audio.audio

import com.wifihires.audio.model.AudioFormatInfo
import com.wifihires.audio.model.ReceiverTelemetry
import com.wifihires.audio.model.StreamProfile
import com.wifihires.audio.protocol.WifiAudioProtocol
import java.util.Locale

data class DacCatalogEntry(
    val brand: String,
    val modelName: String,
    val chipName: String,
    val sinadDb: Int?
)

/**
 * Lightweight offline audiophile DAC catalog imported directly from the Hires-DAC (HiFiHubTV) project.
 * Identifies 830+ DAC models across 170+ brands alongside live hardware UAC1/UAC2 descriptor probing
 * (which automatically supports any USB DAC even outside this list).
 */
object DacCatalogLookup {
    private val EXTRA_ENTRIES = listOf(
        DacCatalogEntry("FX-Audio", "DAC-X6", "Cirrus Logic CS4398 / SA9023", 98),
        DacCatalogEntry("HIFIMAN", "EF400 / EF600", "Hymalaya Discrete R-2R", null),
        DacCatalogEntry("iBasso", "DC04 Pro", "2x Cirrus Logic CS43131", null),
        DacCatalogEntry("iBasso", "DC07 Pro", "4x Cirrus Logic CS43131", null),
        DacCatalogEntry("Hidizs", "S9 Pro Plus", "ESS ES9038Q2M", null),
        DacCatalogEntry("dCS", "Bartok / Lina", "dCS Ring DAC Discrete", null),
        DacCatalogEntry("Ferrum", "WANDLA", "ESS ES9038PRO", null),
        DacCatalogEntry("LAiV", "Harmony DAC", "Discrete R-2R Ladder", null)
    )

    val catalog: List<DacCatalogEntry> by lazy { buildCatalog() }
    val totalModelCount: Int by lazy { catalog.size }
    val totalBrandCount: Int by lazy {
        catalog.map { it.brand.trim().lowercase(Locale.US) }.filter { it.isNotBlank() }.toSet().size
    }

    private fun normalize(text: String): String =
        text.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun buildCatalog(): List<DacCatalogEntry> {
        val map = LinkedHashMap<String, DacCatalogEntry>(900)
        for (chunk in DacCatalogData.CSV_CHUNKS) {
            for (rawLine in chunk.lineSequence()) {
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("brand,", ignoreCase = true)) continue
                val parts = line.split(',')
                if (parts.size < 3) continue
                val brand = parts[0].trim()
                val model = parts[1].trim()
                val sinad = if (parts.size >= 4) parts.last().trim().toIntOrNull() else null
                val chip = if (parts.size >= 4 && sinad != null) {
                    parts.subList(2, parts.size - 1).joinToString(",").trim().trimEnd(',', ';').trim()
                } else {
                    parts.subList(2, parts.size).joinToString(",").trim().trimEnd(',', ';').trim()
                }
                if (brand.isEmpty() && model.isEmpty()) continue
                val key = "${normalize(brand)}|${normalize(model)}"
                val existing = map[key]
                if (existing == null || (existing.sinadDb == null && sinad != null)) {
                    map[key] = DacCatalogEntry(brand, model, chip, sinad)
                }
            }
        }
        for (extra in EXTRA_ENTRIES) {
            val key = "${normalize(extra.brand)}|${normalize(extra.modelName)}"
            if (!map.containsKey(key)) {
                map[key] = extra
            }
        }
        return map.values.toList()
    }

    fun identify(dacName: String): DacCatalogEntry? {
        val norm = normalize(dacName)
        if (norm.length < 2) return null
        var best: DacCatalogEntry? = null
        var bestScore = 0
        for (entry in catalog) {
            val nb = normalize(entry.brand)
            val nm = normalize(entry.modelName)
            val full = "$nb $nm".trim()
            val score = when {
                full.length >= 4 && norm.contains(full) -> 100 + full.length
                nm.length >= 4 && nb.isNotEmpty() && norm.contains(nb) && norm.contains(nm) -> 85 + nm.length
                nm.length >= 5 && Regex("\\b${Regex.escape(nm)}\\b").containsMatchIn(norm) -> 60 + nm.length
                else -> 0
            }
            if (score > bestScore) {
                bestScore = score
                best = entry
            }
        }
        return best
    }

    fun formatKhz(rateHz: Int): String {
        if (rateHz <= 0) return "—"
        return if (rateHz % 1000 == 0) "${rateHz / 1000} kHz"
        else "%.1f kHz".format(Locale.US, rateHz / 1000.0)
    }

    fun formatRateBit(rateHz: Int, bitDepth: Int, isFloat32: Boolean = false): String {
        if (rateHz <= 0) return "—"
        val khz = formatKhz(rateHz)
        val bits = when {
            isFloat32 -> "24-bit+"
            bitDepth > 0 -> "$bitDepth-bit"
            else -> ""
        }
        return if (bits.isNotEmpty()) "$khz / $bits" else khz
    }

    fun formatDacMaxSummary(remote: ReceiverTelemetry?): String {
        val countLabel = "Hỗ trợ $totalModelCount mẫu DAC / $totalBrandCount hãng (Hires-DAC)"
        if (remote == null || !remote.dacConnected) {
            return "DAC tối đa: Chưa cắm USB DAC · $countLabel"
        }
        val maxRate = if (remote.maxSampleRateHz > 0) remote.maxSampleRateHz else (remote.supportedRatesHz.maxOrNull() ?: 0)
        val maxBits = if (remote.maxBitDepth > 0) remote.maxBitDepth else remote.lockedBitDepth.takeIf { it > 0 } ?: 24
        val cleanName = remote.dacName.replace(Regex("\\s+"), " ").trim()
        val cleanChip = remote.dacChipName.trim().trimEnd(',', ';').trim()
        val capStr = if (maxRate > 0) formatRateBit(maxRate, maxBits) else "$maxBits-bit"
        val dopStr = if (remote.supportsDoP) " · DoP DSD" else ""
        val chipStr = if (cleanChip.isNotBlank()) " · $cleanChip" else ""
        val sinadStr = if (remote.dacSinadDb > 0) " (${remote.dacSinadDb} dB)" else ""
        return "DAC tối đa: $capStr$dopStr · $cleanName$chipStr$sinadStr\nCơ sở dữ liệu: $totalModelCount mẫu DAC / $totalBrandCount hãng (Hires-DAC)"
    }

    /**
     * Formats the ACTUAL live wire-transport kHz/bit based on the active StreamProfile & AudioFormatInfo.
     * Clearly differentiates Movie (16-bit UDP 20ms), Music Video (16-bit UDP 48ms),
     * and Audiophile Master (Float32 24-bit+ TCP 180ms or native Hi-Res/DSD file).
     */
    fun formatTransportMetric(
        fmt: AudioFormatInfo?,
        profile: StreamProfile,
        throughputKbps: Int = 0,
        lockedRateHz: Int = 0,
        lockedBitDepth: Int = 0
    ): Pair<String, String> {
        if (fmt == null) {
            val expectedBits = if (profile.preferHighBitCapture) "24-bit+" else "16-bit"
            val proto = if (profile.useTcpForLive) "TCP" else "UDP"
            return "Thực tế · ${profile.label}" to "48 kHz/$expectedBits ($proto)"
        }
        val isSysLive = fmt.captureMode == "SYSTEM_LIVE"
        val isBypass = fmt.captureMode == "DIRECT_HIRES_BYPASS"
        val wireRate = when {
            lockedRateHz > 0 && !isSysLive -> lockedRateHz
            fmt.transportRateHz > 0 -> fmt.transportRateHz
            else -> fmt.sampleRateHz
        }
        val wireBit = when {
            lockedBitDepth > 0 && !isSysLive -> lockedBitDepth
            fmt.transportBitDepth > 0 -> fmt.transportBitDepth
            else -> fmt.bitDepth
        }
        val isFloatWire = isSysLive && (fmt.wireFormat == WifiAudioProtocol.WIRE_PCM_F32_LE || profile.useTcpForLive)
        val kbpsPart = if (throughputKbps > 0) " · $throughputKbps kbps" else ""
        return when {
            isBypass -> {
                "Thực tế · Bypass TCP$kbpsPart" to "${formatKhz(wireRate)}/$wireBit-bit"
            }
            !isSysLive -> {
                val label = if (fmt.isDsd && fmt.dsdRateHz > 0 && lockedRateHz <= 0) {
                    "DSD${fmt.dsdRateHz / 44100}"
                } else {
                    "${formatKhz(wireRate)}/$wireBit-bit"
                }
                "Thực tế · Bit-Perfect File$kbpsPart" to label
            }
            isFloatWire -> {
                "Thực tế · TCP Float32$kbpsPart" to "${formatKhz(wireRate)}/24-bit+"
            }
            else -> {
                val proto = "UDP ${profile.targetLatencyMs}ms"
                val actualBit = if (fmt.wireFormat == WifiAudioProtocol.WIRE_PCM_S24_LE) 24 else wireBit.coerceAtMost(16)
                "Thực tế · $proto$kbpsPart" to "${formatKhz(wireRate)}/$actualBit-bit"
            }
        }
    }
}
