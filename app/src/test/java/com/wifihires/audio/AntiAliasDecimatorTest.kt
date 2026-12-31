package com.wifihires.audio

import com.wifihires.audio.audio.AntiAliasDecimator
import com.wifihires.audio.audio.DacCatalogLookup
import com.wifihires.audio.model.AudioFormatInfo
import com.wifihires.audio.model.StreamProfile
import com.wifihires.audio.protocol.WifiAudioProtocol
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AntiAliasDecimatorTest {

    @Test
    fun decimates192kTo96kFloat32WithAveraging() {
        assertEquals(2, AntiAliasDecimator.computeRatio(192000, 96000))
        assertEquals(4, AntiAliasDecimator.computeRatio(384000, 96000))
        assertEquals(1, AntiAliasDecimator.computeRatio(96000, 96000))
        assertEquals(1, AntiAliasDecimator.computeRatio(44100, 96000))

        // 4 stereo frames @ 192 kHz Float32 -> 2 stereo frames @ 96 kHz Float32
        val buf = ByteBuffer.allocate(4 * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putFloat(0.2f).putFloat(-0.2f)
        buf.putFloat(0.6f).putFloat(-0.6f)
        buf.putFloat(0.8f).putFloat(0.0f)
        buf.putFloat(0.4f).putFloat(0.4f)

        val (out, outLen) = AntiAliasDecimator.decimate(
            data = buf.array(),
            offset = 0,
            byteLen = buf.array().size,
            srcRateHz = 192000,
            hwRateHz = 96000,
            wireFormat = WifiAudioProtocol.WIRE_PCM_F32_LE,
            channels = 2
        )
        assertEquals(2 * 2 * 4, outLen)
        val outBb = ByteBuffer.wrap(out, 0, outLen).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0.4f, outBb.getFloat(), 0.0001f)
        assertEquals(-0.4f, outBb.getFloat(), 0.0001f)
        assertEquals(0.6f, outBb.getFloat(), 0.0001f)
        assertEquals(0.2f, outBb.getFloat(), 0.0001f)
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
}
