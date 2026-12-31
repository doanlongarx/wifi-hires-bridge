package com.wifihires.audio

import com.wifihires.audio.model.AudioFormatInfo
import com.wifihires.audio.model.AudioQualityTier
import com.wifihires.audio.model.OutputBackend
import com.wifihires.audio.model.ReceiverTelemetry
import com.wifihires.audio.model.StreamProfile
import com.wifihires.audio.protocol.AirPlay2LiveEngine
import com.wifihires.audio.protocol.LiveReorderBuffer
import com.wifihires.audio.protocol.WifiAudioProtocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class AudioQualityTierAndProtocolTest {

    @Test
    fun tier1_sdLq_lossyBelow256kbps() {
        assertEquals(AudioQualityTier.SD_LQ, AudioQualityTier.classify("MP3", 44100, 16, 128))
        assertEquals(AudioQualityTier.SD_LQ, AudioQualityTier.classify("AAC", 44100, 16, 192))
        assertEquals(AudioQualityTier.SD_LQ, AudioQualityTier.classify("OGG", 48000, 16, 160))
    }

    @Test
    fun tier2_hq_mp3320AndAac256() {
        assertEquals(AudioQualityTier.HQ, AudioQualityTier.classify("MP3", 44100, 16, 320))
        assertEquals(AudioQualityTier.HQ, AudioQualityTier.classify("AAC", 48000, 16, 256))
    }

    @Test
    fun tier3_lossless_16bit44to48kHz() {
        assertEquals(AudioQualityTier.LOSSLESS, AudioQualityTier.classify("FLAC", 44100, 16, 950))
        assertEquals(AudioQualityTier.LOSSLESS, AudioQualityTier.classify("ALAC", 44100, 16, 1020))
        assertEquals(AudioQualityTier.LOSSLESS, AudioQualityTier.classify("WAV", 48000, 16, 1411))
    }

    @Test
    fun tier4_hiRes_24bit48to96kHz() {
        assertEquals(AudioQualityTier.HI_RES, AudioQualityTier.classify("FLAC", 96000, 24, 3200))
        assertEquals(AudioQualityTier.HI_RES, AudioQualityTier.classify("ALAC", 48000, 24, 2100))
        assertEquals(AudioQualityTier.HI_RES, AudioQualityTier.classify("WAV", 96000, 24, 4608))
    }

    @Test
    fun tier5_masterAndDsd_176to384kHzAndDsd64Plus() {
        assertEquals(AudioQualityTier.MASTER_DSD, AudioQualityTier.classify("PCM", 176400, 24, 8467))
        assertEquals(AudioQualityTier.MASTER_DSD, AudioQualityTier.classify("FLAC", 192000, 24, 6200))
        assertEquals(AudioQualityTier.MASTER_DSD, AudioQualityTier.classify("WAV", 384000, 24, 18432))
        assertEquals(AudioQualityTier.MASTER_DSD, AudioQualityTier.classify("DSD64", 176400, 1, 5644, isDsd = true))
        assertEquals(AudioQualityTier.MASTER_DSD, AudioQualityTier.classify("DSD128", 352800, 1, 11289, isDsd = true))
    }

    @Test
    fun protocolPacketRoundTrip() {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        val payload = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        WifiAudioProtocol.writePacket(dos, WifiAudioProtocol.TYPE_AUDIO_DATA, 42, 123456789L, payload)
        dos.flush()

        val dis = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        val pkt = WifiAudioProtocol.readPacket(dis)
        assertEquals(WifiAudioProtocol.TYPE_AUDIO_DATA, pkt.type)
        assertEquals(42, pkt.seq)
        assertEquals(123456789L, pkt.timestampUs)
        assertEquals(8, pkt.length)
        assertEquals(8.toByte(), pkt.payload[7])
    }

    @Test
    fun streamHeaderAndStatusJsonRoundTrip() {
        val fmt = AudioFormatInfo(
            codecName = "DSD64",
            sampleRateHz = 176400,
            bitDepth = 24,
            channels = 2,
            bitrateKbps = 5644,
            isDsd = true,
            isDoP = true,
            dsdRateHz = 2822400,
            wireFormat = WifiAudioProtocol.WIRE_DOP_S24_IN_S32,
            title = "Hotel California",
            artist = "Eagles"
        )
        val header = WifiAudioProtocol.StreamHeaderPayload(fmt, "OBE X7D Pro", 80)
        val decoded = WifiAudioProtocol.StreamHeaderPayload.fromJsonBytes(header.toJsonBytes())
        assertEquals("DSD64", decoded.format.codecName)
        assertEquals(176400, decoded.format.sampleRateHz)
        assertTrue(decoded.format.isDoP)
        assertEquals(AudioQualityTier.MASTER_DSD, decoded.format.tier)

        val status = ReceiverTelemetry(
            dacConnected = true,
            dacName = "32bit DAC (1019:0107)",
            backend = OutputBackend.USB_UAC_DIRECT,
            lockedSampleRateHz = 176400,
            lockedBitDepth = 24,
            isBitPerfect = true,
            isDoP = true,
            supportsDoP = true,
            supportedRatesHz = listOf(44100, 48000, 96000, 176400, 192000, 384000),
            bufferMs = 62,
            underruns = 0
        )
        val decodedStatus = WifiAudioProtocol.decodeReceiverStatus(WifiAudioProtocol.encodeReceiverStatus(status))
        assertEquals("32bit DAC (1019:0107)", decodedStatus.dacName)
        assertEquals(OutputBackend.USB_UAC_DIRECT, decodedStatus.backend)
        assertEquals(6, decodedStatus.supportedRatesHz.size)
        assertTrue(decodedStatus.isDoP)
    }

    @Test
    fun discoveryBeaconRoundTrip() {
        val bytes = WifiAudioProtocol.encodeDiscoveryBeacon(
            deviceName = "HTC 5G Hub",
            port = 49211,
            dacName = "32bit DAC",
            maxBitDepth = 32,
            maxSampleRateHz = 384000,
            supportsDoP = true
        )
        val rx = WifiAudioProtocol.decodeDiscoveryBeacon(bytes, bytes.size, "192.168.1.165", 1000L)
        assertNotNull(rx)
        assertEquals("HTC 5G Hub", rx!!.name)
        assertEquals("192.168.1.165", rx.ip)
        assertEquals(384000, rx.maxSampleRateHz)
        assertTrue(rx.supportsDoP)
    }

    @Test
    fun airPlay2_xorFecRecoversLostPacketBitIdentically() {
        val buf = LiveReorderBuffer(targetLatencyMsProvider = { 12 })
        val len = 768 // 192 frames * 4 bytes
        val pkts = Array(8) { i ->
            ByteArray(len) { b -> ((i * 37 + b * 13) and 0xFF).toByte() }
        }
        val parity = ByteArray(len)
        for (i in 0 until 4) AirPlay2LiveEngine.xorInto(parity, 0, pkts[i], 0, len)

        // Deliver packets 0, 1, 3 (drop packet #2!) + FEC parity + packets 4..7 to pass prebuffer
        buf.onAudioPacket(0, pkts[0], 0, len)
        buf.onAudioPacket(1, pkts[1], 0, len)
        buf.onAudioPacket(3, pkts[3], 0, len)
        buf.onFecPacket(0, parity, 0, len)
        for (i in 4 until 8) buf.onAudioPacket(i, pkts[i], 0, len)

        assertEquals(1L, buf.fecRecoveredCount)

        // Pop first 4 packets and confirm packet #2 is bit-identical to original!
        val out = ByteArray(2048)
        for (i in 0 until 4) {
            val res = buf.popNextForPlayback(out)
            assertNotNull(res)
            assertEquals(false, res!!.isPlc)
            if (i == 2) {
                assertArrayEquals(pkts[2], out.copyOf(res.bytesWritten))
            }
        }
    }

    @Test
    fun airPlay2_nackAndSmoothAsrcContinuity() {
        val buf = LiveReorderBuffer(targetLatencyMsProvider = { 12 })
        val len = 768
        val p0 = ByteArray(len) { 10 }
        val p3 = ByteArray(len) { 20 }
        buf.onAudioPacket(0, p0, 0, len)
        buf.onAudioPacket(3, p3, 0, len)

        val missing = IntArray(8)
        val count = buf.collectNackRequests(missing, 1000L)
        assertEquals(2, count)
        assertEquals(1, missing[0])
        assertEquals(2, missing[1])

        // NACK packet roundtrip
        val nackBytes = AirPlay2LiveEngine.buildNackPacket(missing, count)
        val parsed = AirPlay2LiveEngine.parseNackPacket(nackBytes, nackBytes.size)
        assertNotNull(parsed)
        assertArrayEquals(intArrayOf(1, 2), parsed)

        // Smooth ASRC resample 192 -> 191 frames & 192 -> 193 frames
        val lastLR = intArrayOf(1000, -1000)
        val out = ByteArray(2048)
        val w191 = AirPlay2LiveEngine.resampleStereoS16Le(p0, len, 191, lastLR, out)
        assertEquals(191 * 4, w191)
        val w193 = AirPlay2LiveEngine.resampleStereoS16Le(p3, len, 193, lastLR, out)
        assertEquals(193 * 4, w193)
    }

    @Test
    fun streamProfileDefaultsAndTwoWaySyncRoundTrip() {
        assertEquals(StreamProfile.MUSIC_VIDEO, StreamProfile.DEFAULT)
        assertEquals(48, StreamProfile.MUSIC_VIDEO.targetLatencyMs)
        assertTrue(StreamProfile.MOVIE.targetLatencyMs < StreamProfile.MUSIC_VIDEO.targetLatencyMs)
        assertTrue(StreamProfile.AUDIOPHILE_MASTER.useTcpForLive)
        assertTrue(!StreamProfile.AUDIOPHILE_MASTER.lowLatencyUsb)
        assertTrue(StreamProfile.AUDIOPHILE_MASTER.preferHighBitCapture)
        assertEquals(StreamProfile.MUSIC_VIDEO, StreamProfile.fromName("UNKNOWN_VALUE"))

        val fmt = AudioFormatInfo(
            codecName = "PCM",
            sampleRateHz = 48000,
            bitDepth = 16,
            channels = 2,
            bitrateKbps = 1536,
            wireFormat = WifiAudioProtocol.WIRE_PCM_S16_LE,
            captureMode = "SYSTEM_LIVE"
        )
        StreamProfile.entries.forEach { profile ->
            val header = WifiAudioProtocol.StreamHeaderPayload(
                format = fmt,
                senderName = "Test Sender",
                targetBufferMs = profile.targetLatencyMs,
                profile = profile
            )
            val decoded = WifiAudioProtocol.StreamHeaderPayload.fromJsonBytes(header.toJsonBytes())
            assertEquals(profile, decoded.profile)
            assertEquals(profile.targetLatencyMs, decoded.targetBufferMs)

            val ctrlBytes = WifiAudioProtocol.encodeProfileControl(profile)
            val parsedProfile = WifiAudioProtocol.decodeProfileControl(String(ctrlBytes, Charsets.UTF_8))
            assertEquals(profile, parsedProfile)
        }

        // Volume notification helper & 2-way CMD_VOLUME_DB round-trip
        assertEquals(0f, NotificationUiHelper.volumePercentToDb(100), 0.01f)
        assertEquals(100, NotificationUiHelper.dbToVolumePercent(0f))
        assertEquals(0, NotificationUiHelper.dbToVolumePercent(-60f))
        val volCtrl = WifiAudioProtocol.encodeVolumeControl(-6f)
        val parsedDb = WifiAudioProtocol.decodeVolumeControl(String(volCtrl, Charsets.UTF_8))
        assertNotNull(parsedDb)
        assertEquals(-6f, parsedDb!!, 0.01f)
    }

    @Test
    fun allFiveQualityTiersAndDsdDoPProtocolRoundTrip() {
        val tiers = listOf(
            AudioFormatInfo("MP3", 44100, 16, 2, 128, wireFormat = WifiAudioProtocol.WIRE_PCM_S16_LE) to AudioQualityTier.SD_LQ,
            AudioFormatInfo("AAC", 48000, 16, 2, 256, wireFormat = WifiAudioProtocol.WIRE_PCM_S16_LE) to AudioQualityTier.HQ,
            AudioFormatInfo("MP3", 44100, 16, 2, 320, wireFormat = WifiAudioProtocol.WIRE_PCM_S16_LE) to AudioQualityTier.HQ,
            AudioFormatInfo("FLAC", 44100, 16, 2, 950, wireFormat = WifiAudioProtocol.WIRE_PCM_S32_MSB) to AudioQualityTier.LOSSLESS,
            AudioFormatInfo("WAV", 48000, 16, 2, 1536, wireFormat = WifiAudioProtocol.WIRE_PCM_S32_MSB) to AudioQualityTier.LOSSLESS,
            AudioFormatInfo("FLAC", 96000, 24, 2, 3200, wireFormat = WifiAudioProtocol.WIRE_PCM_S32_MSB) to AudioQualityTier.HI_RES,
            AudioFormatInfo("WAV", 192000, 24, 2, 9216, wireFormat = WifiAudioProtocol.WIRE_PCM_S32_MSB) to AudioQualityTier.MASTER_DSD,
            AudioFormatInfo("PCM", 384000, 24, 2, 18432, wireFormat = WifiAudioProtocol.WIRE_PCM_S32_MSB) to AudioQualityTier.MASTER_DSD,
            AudioFormatInfo("DSD64", 176400, 24, 2, 5644, isDsd = true, isDoP = true, dsdRateHz = 2822400, wireFormat = WifiAudioProtocol.WIRE_DOP_S24_IN_S32) to AudioQualityTier.MASTER_DSD,
            AudioFormatInfo("DSD128", 352800, 24, 2, 11289, isDsd = true, isDoP = true, dsdRateHz = 5644800, wireFormat = WifiAudioProtocol.WIRE_DOP_S24_IN_S32) to AudioQualityTier.MASTER_DSD,
            AudioFormatInfo("DSD256", 705600, 24, 2, 22579, isDsd = true, isDoP = true, dsdRateHz = 11289600, wireFormat = WifiAudioProtocol.WIRE_DOP_S24_IN_S32) to AudioQualityTier.MASTER_DSD
        )
        tiers.forEach { (fmt, expectedTier) ->
            assertEquals("Wrong tier for ${fmt.codecName} ${fmt.sampleRateHz}", expectedTier, fmt.tier)
            val hdr = WifiAudioProtocol.StreamHeaderPayload(
                format = fmt,
                senderName = "Test Sender",
                targetBufferMs = StreamProfile.AUDIOPHILE_MASTER.targetLatencyMs,
                profile = StreamProfile.AUDIOPHILE_MASTER
            )
            val rt = WifiAudioProtocol.StreamHeaderPayload.fromJsonBytes(hdr.toJsonBytes())
            assertEquals(fmt.codecName, rt.format.codecName)
            assertEquals(fmt.sampleRateHz, rt.format.sampleRateHz)
            assertEquals(fmt.bitDepth, rt.format.bitDepth)
            assertEquals(fmt.wireFormat, rt.format.wireFormat)
            assertEquals(fmt.isDsd, rt.format.isDsd)
            assertEquals(fmt.isDoP, rt.format.isDoP)
            assertEquals(fmt.dsdRateHz, rt.format.dsdRateHz)
        }
    }
}
