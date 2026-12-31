package com.wifihires.audio

import com.wifihires.audio.audio.AntiAliasDecimator
import com.wifihires.audio.audio.DacCatalogLookup
import com.wifihires.audio.model.AudioFormatInfo
import com.wifihires.audio.model.StreamProfile
import com.wifihires.audio.protocol.WifiAudioProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class AntiAliasDecimatorTest {

    private fun computeRmsFloat32(bytes: ByteArray, byteLen: Int, skipFrames: Int = 64): Double {
        val bb = ByteBuffer.wrap(bytes, 0, byteLen).order(ByteOrder.LITTLE_ENDIAN)
        val totalFrames = byteLen / 8
        val start = skipFrames.coerceAtMost(totalFrames / 2)
        val end = (totalFrames - start).coerceAtLeast(start + 1)
        var sumSq = 0.0
        var count = 0
        for (f in start until end) {
            val l = bb.getFloat(f * 8).toDouble()
            sumSq += l * l
            count++
        }
        return sqrt(sumSq / count.coerceAtLeast(1))
    }

    @Test
    fun firDecimator192To96Preserves18kHzAndRejects78kHzAlias() {
        assertEquals(2, AntiAliasDecimator.computeRatio(192000, 96000))
        assertEquals(4, AntiAliasDecimator.computeRatio(384000, 96000))
        assertEquals(1, AntiAliasDecimator.computeRatio(96000, 96000))
        assertEquals(1, AntiAliasDecimator.computeRatio(44100, 96000))

        val srcRate = 192000
        val hwRate = 96000
        val totalFrames = 2048
        val amp = 0.5

        // 1. Passband test: 18 kHz sine @ 192 kHz -> 96 kHz must stay virtually unchanged (< 0.1 dB loss)
        val in18k = ByteBuffer.allocate(totalFrames * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalFrames) {
            val s = (amp * sin(2.0 * PI * 18000.0 * i / srcRate)).toFloat()
            in18k.putFloat(s).putFloat(s)
        }
        val dec18 = AntiAliasDecimator.StreamingFirDecimator()
        val (out18, len18) = dec18.decimate(in18k.array(), 0, in18k.array().size, srcRate, hwRate, WifiAudioProtocol.WIRE_PCM_F32_LE, 2)
        val rms18 = computeRmsFloat32(out18, len18, skipFrames = 64)
        val expectedRms = amp / sqrt(2.0)
        assertTrue("18 kHz passband RMS ($rms18) should be close to $expectedRms", rms18 > expectedRms * 0.98)

        // 2. Stopband alias test: 78 kHz ultrasonic tone (Space Oddity studio bias!) would fold to 18 kHz
        //    under naive 2-tap averaging (~10 dB). Blackman-Harris 63-tap FIR must suppress it > 85 dB!
        val in78k = ByteBuffer.allocate(totalFrames * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalFrames) {
            val s = (amp * sin(2.0 * PI * 78000.0 * i / srcRate)).toFloat()
            in78k.putFloat(s).putFloat(s)
        }
        val dec78 = AntiAliasDecimator.StreamingFirDecimator()
        val (out78, len78) = dec78.decimate(in78k.array(), 0, in78k.array().size, srcRate, hwRate, WifiAudioProtocol.WIRE_PCM_F32_LE, 2)
        val rms78 = computeRmsFloat32(out78, len78, skipFrames = 64)
        val attenDb = 20.0 * kotlin.math.log10((rms78 / expectedRms).coerceAtLeast(1e-12))
        assertTrue("78 kHz stopband attenuation ($attenDb dB) must be <= -85 dB", attenDb <= -85.0)
    }

    @Test
    fun bypassMetricDisplaysTrueLocked96kHzOnDacX6() {
        val fmt = AudioFormatInfo(
            codecName = "FLAC",
            sampleRateHz = 192000,
            bitDepth = 24,
            wireFormat = WifiAudioProtocol.WIRE_PCM_F32_LE,
            captureMode = "DIRECT_HIRES_BYPASS",
            transportRateHz = 96000,
            transportBitDepth = 24
        )
        val (lbl, valStr) = DacCatalogLookup.formatTransportMetric(
            fmt = fmt,
            profile = StreamProfile.AUDIOPHILE_MASTER,
            throughputKbps = 6144,
            lockedRateHz = 96000,
            lockedBitDepth = 24
        )
        assertEquals("96 kHz/24-bit", valStr)
        assertEquals("Thực tế · Bypass TCP · 6144 kbps", lbl)
    }

    @Test
    fun musicVideoUdpDisplays24BitWhenS24Le() {
        val fmt = AudioFormatInfo(
            codecName = "SYSTEM_PCM",
            sampleRateHz = 48000,
            bitDepth = 24,
            wireFormat = WifiAudioProtocol.WIRE_PCM_S24_LE,
            captureMode = "SYSTEM_LIVE"
        )
        val (lbl, valStr) = DacCatalogLookup.formatTransportMetric(
            fmt = fmt,
            profile = StreamProfile.MUSIC_VIDEO,
            throughputKbps = 2304
        )
        assertEquals("48 kHz/24-bit", valStr)
        assertEquals("Thực tế · UDP 48ms · 2304 kbps", lbl)
    }

    @Test
    fun picksBestIntegerTargetRateFor44kAnd48kFamilies() {
        val dacX6Rates = listOf(44100, 48000, 88200, 96000)
        assertEquals(44100, AntiAliasDecimator.pickBestTargetRate(44100, dacX6Rates, 96000))
        assertEquals(96000, AntiAliasDecimator.pickBestTargetRate(96000, dacX6Rates, 96000))
        assertEquals(96000, AntiAliasDecimator.pickBestTargetRate(192000, dacX6Rates, 96000))
        assertEquals(96000, AntiAliasDecimator.pickBestTargetRate(384000, dacX6Rates, 96000))
        assertEquals(88200, AntiAliasDecimator.pickBestTargetRate(176400, dacX6Rates, 96000))
        assertEquals(88200, AntiAliasDecimator.pickBestTargetRate(352800, dacX6Rates, 96000))

        val uac2Rates = listOf(44100, 48000, 88200, 96000, 176400, 192000)
        assertEquals(192000, AntiAliasDecimator.pickBestTargetRate(192000, uac2Rates, 192000))
        assertEquals(176400, AntiAliasDecimator.pickBestTargetRate(352800, uac2Rates, 192000))
        assertEquals(96000, AntiAliasDecimator.pickBestTargetRate(192000, emptyList(), 96000))
    }
}
