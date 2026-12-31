package com.wifihires.audio

import com.wifihires.audio.audio.DacCatalogLookup
import com.wifihires.audio.model.AudioFormatInfo
import com.wifihires.audio.model.ReceiverTelemetry
import com.wifihires.audio.model.StreamProfile
import com.wifihires.audio.protocol.WifiAudioProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DacCatalogLookupTest {

    @Test
    fun catalogImportsFullHiresDacDatabase() {
        assertTrue("Expected > 800 DAC models, got ${DacCatalogLookup.totalModelCount}", DacCatalogLookup.totalModelCount >= 800)
        assertTrue("Expected > 150 brands, got ${DacCatalogLookup.totalBrandCount}", DacCatalogLookup.totalBrandCount >= 150)
    }

    @Test
    fun identifiesKnownDacsAndFormatsSummary() {
        val x6 = DacCatalogLookup.identify("DAC-X6 (262A:9023)")
        assertNotNull(x6)
        assertEquals("FX-Audio", x6!!.brand)

        val d90 = DacCatalogLookup.identify("Topping D90SE")
        assertNotNull(d90)
        assertEquals(123, d90!!.sinadDb)

        val remote = ReceiverTelemetry(
            dacConnected = true,
            dacName = "DAC-X6 (262A:9023)",
            maxSampleRateHz = 96000,
            maxBitDepth = 24,
            dacChipName = x6.chipName,
            dacSinadDb = x6.sinadDb ?: 0
        )
        val summary = DacCatalogLookup.formatDacMaxSummary(remote)
        assertTrue(summary.contains("96 kHz / 24-bit"))
        assertTrue(summary.contains("Hires-DAC"))
    }

    @Test
    fun receiverStatusProtocolRoundTripsDacMaxSpecs() {
        val orig = ReceiverTelemetry(
            dacConnected = true,
            dacName = "DAC-X6",
            maxSampleRateHz = 96000,
            maxBitDepth = 24,
            dacChipName = "CS4398",
            dacSinadDb = 98,
            supportsDoP = true,
            supportedRatesHz = listOf(44100, 48000, 96000)
        )
        val bytes = WifiAudioProtocol.encodeReceiverStatus(orig)
        val decoded = WifiAudioProtocol.decodeReceiverStatus(bytes)
        assertEquals(96000, decoded.maxSampleRateHz)
        assertEquals(24, decoded.maxBitDepth)
        assertEquals("CS4398", decoded.dacChipName)
        assertEquals(98, decoded.dacSinadDb)
        assertTrue(decoded.supportsDoP)
    }

    @Test
    fun transportMetricDiffersForAudiophileMaster() {
        val movieFmt = AudioFormatInfo(
            codecName = "FLAC",
            sampleRateHz = 96000,
            bitDepth = 24,
            wireFormat = WifiAudioProtocol.WIRE_PCM_S16_LE,
            captureMode = "SYSTEM_LIVE",
            transportRateHz = 48000,
            transportBitDepth = 16
        )
        val masterFmt = movieFmt.copy(
            wireFormat = WifiAudioProtocol.WIRE_PCM_F32_LE,
            transportRateHz = 48000,
            transportBitDepth = 24
        )
        val (_, mvVal) = DacCatalogLookup.formatTransportMetric(movieFmt, StreamProfile.MOVIE, 1536)
        val (_, amVal) = DacCatalogLookup.formatTransportMetric(masterFmt, StreamProfile.AUDIOPHILE_MASTER, 3072)
        assertEquals("48 kHz/16-bit", mvVal)
        assertEquals("48 kHz/24-bit+", amVal)
    }
}
