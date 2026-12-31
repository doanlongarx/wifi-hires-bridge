package com.wifihires.audio

import com.wifihires.audio.protocol.AirPlay2LiveEngine
import com.wifihires.audio.protocol.LiveReorderBuffer
import com.wifihires.audio.protocol.WifiAudioProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class S24LeUdpProtocolTest {

    private fun packS24Le(dst: ByteArray, offset: Int, value: Int) {
        dst[offset] = (value and 0xFF).toByte()
        dst[offset + 1] = ((value shr 8) and 0xFF).toByte()
        dst[offset + 2] = ((value shr 16) and 0xFF).toByte()
    }

    private fun readS24Le(src: ByteArray, offset: Int): Int {
        return (src[offset].toInt() and 0xFF) or
            ((src[offset + 1].toInt() and 0xFF) shl 8) or
            (src[offset + 2].toInt() shl 16)
    }

    @Test
    fun packetSizeFitsSingleMtuWithZeroFragmentation() {
        val framesPer4MsPacket = 192
        val payloadBytes = framesPer4MsPacket * 2 * 3 // stereo 24-bit packed
        val totalUdpBytes = payloadBytes + AirPlay2LiveEngine.HEADER_BYTES
        assertEquals(1152, payloadBytes)
        assertEquals(1172, totalUdpBytes)
        assertTrue("UDP packet ($totalUdpBytes B) must fit inside 1472 B MTU", totalUdpBytes < 1472)
    }

    @Test
    fun xorFecRecoversLostS24LePacketBitExact() {
        val pktLen = 192 * 6 // 1,152 bytes
        val packets = Array(4) { p ->
            ByteArray(pktLen).also { b ->
                for (f in 0 until 192) {
                    val lv = ((p * 10000 + f * 37) - 500000)
                    val rv = -lv
                    packS24Le(b, f * 6, lv)
                    packS24Le(b, f * 6 + 3, rv)
                }
            }
        }
        val parity = ByteArray(pktLen)
        for (p in packets) AirPlay2LiveEngine.xorInto(parity, 0, p, 0, pktLen)

        val buf = LiveReorderBuffer(targetLatencyMsProvider = { 12 }, emaDeadbandMsProvider = { 999.0 })
        buf.setWireFormat(WifiAudioProtocol.WIRE_PCM_S24_LE)
        // Drop packet seq=2, deliver seq 0,1,3 + FEC parity
        buf.onAudioPacket(0, packets[0], 0, pktLen)
        buf.onAudioPacket(1, packets[1], 0, pktLen)
        buf.onAudioPacket(3, packets[3], 0, pktLen)
        buf.onFecPacket(0, parity, 0, pktLen)
        // Prime extra packet
        for (s in 4..6) buf.onAudioPacket(s, packets[0], 0, pktLen)

        assertEquals(1L, buf.fecRecoveredCount)

        val out = ByteArray(4096)
        buf.popNextForPlayback(out) // seq 0
        buf.popNextForPlayback(out) // seq 1
        val rec = buf.popNextForPlayback(out) // seq 2 (recovered by XOR FEC!)
        assertNotNull(rec)
        assertEquals(pktLen, rec!!.bytesWritten)
        assertEquals(false, rec.isPlc)
        for (i in 0 until pktLen) {
            assertEquals("Recovered byte mismatch at $i", packets[2][i], out[i])
        }
    }

    @Test
    fun resampleAndPlcS24LeAreSmoothAndExact() {
        val inFrames = 192
        val src = ByteArray(inFrames * 6)
        for (f in 0 until inFrames) {
            packS24Le(src, f * 6, 4000000 - f * 1000)
            packS24Le(src, f * 6 + 3, -4000000 + f * 1000)
        }
        val lastLR = intArrayOf(4001000, -4001000)
        val out = ByteArray(256 * 6)

        val lenSame = AirPlay2LiveEngine.resampleStereoS24Le(src, src.size, inFrames, lastLR, out)
        assertEquals(src.size, lenSame)
        assertEquals(readS24Le(src, 0), readS24Le(out, 0))

        val lenUp = AirPlay2LiveEngine.resampleStereoS24Le(src, src.size, inFrames + 1, lastLR, out)
        assertEquals((inFrames + 1) * 6, lenUp)

        val plcLen = AirPlay2LiveEngine.generateSmoothPlcS24Le(192, lastLR, out)
        assertEquals(192 * 6, plcLen)
        val endSample = readS24Le(out, (192 - 1) * 6)
        assertTrue("Cosine PLC should decay smoothly to near 0, got $endSample", abs(endSample) < 500)
        assertEquals(0, lastLR[0])
        assertEquals(0, lastLR[1])
    }
}
