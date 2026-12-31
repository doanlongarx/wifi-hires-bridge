package com.wifihires.audio.protocol

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos

/**
 * AirPlay-2 inspired ultra-clean real-time UDP audio reliability & clock-sync primitives:
 * 1. XOR Forward Error Correction (FEC 4+1): recovers any 1 lost packet per 4-packet group in 0 ms (no RTT wait).
 * 2. Selective NACK Retransmit: recovers multi-packet Wi-Fi bursts within 1 RTT (~4 ms).
 * 3. Smooth Fractional Drift Resampler (ASRC): gently adjusts 192 -> 191 or 193 frames via linear interpolation
 *    so clock drift between OBE X7D Pro & USB DAC is absorbed with ZERO waveform discontinuities (0 pops/crackles).
 * 4. Cosine Packet Loss Concealment (PLC): smooth fade-out/in if a total Wi-Fi blackout occurs (never a harsh click).
 */
object AirPlay2LiveEngine {
    const val UDP_TYPE_AUDIO: Byte = 1
    const val UDP_TYPE_FEC: Byte = 2
    const val UDP_TYPE_NACK: Byte = 3

    const val FEC_GROUP_SIZE: Int = 4
    // Header layout (20 bytes):
    // [0..3]  UDP_MAGIC (Int)
    // [4]     type (Byte: 1=AUDIO, 2=FEC, 3=NACK)
    // [5]     flags / count (Byte)
    // [6..7]  payloadLen (Short)
    // [8..11] seq (Int: packet seq for AUDIO, baseSeq for FEC, firstMissingSeq for NACK)
    // [12..19] timestampUs (Long)
    const val HEADER_BYTES: Int = 20

    fun writeAudioHeader(buf: ByteArray, seq: Int, payloadLen: Int, timestampUs: Long) {
        val bb = ByteBuffer.wrap(buf, 0, HEADER_BYTES)
        bb.putInt(WifiAudioProtocol.UDP_MAGIC)
        bb.put(UDP_TYPE_AUDIO)
        bb.put(0)
        bb.putShort(payloadLen.toShort())
        bb.putInt(seq)
        bb.putLong(timestampUs)
    }

    fun writeFecHeader(buf: ByteArray, baseSeq: Int, payloadLen: Int, timestampUs: Long) {
        val bb = ByteBuffer.wrap(buf, 0, HEADER_BYTES)
        bb.putInt(WifiAudioProtocol.UDP_MAGIC)
        bb.put(UDP_TYPE_FEC)
        bb.put(FEC_GROUP_SIZE.toByte())
        bb.putShort(payloadLen.toShort())
        bb.putInt(baseSeq)
        bb.putLong(timestampUs)
    }

    fun buildNackPacket(missingSeqs: IntArray, count: Int): ByteArray {
        val safeCount = count.coerceIn(1, 16)
        val out = ByteArray(HEADER_BYTES + safeCount * 4)
        val bb = ByteBuffer.wrap(out)
        bb.putInt(WifiAudioProtocol.UDP_MAGIC)
        bb.put(UDP_TYPE_NACK)
        bb.put(safeCount.toByte())
        bb.putShort((safeCount * 4).toShort())
        bb.putInt(missingSeqs[0])
        bb.putLong(System.nanoTime() / 1000L)
        for (i in 0 until safeCount) {
            bb.putInt(missingSeqs[i])
        }
        return out
    }

    fun parseNackPacket(buf: ByteArray, totalLen: Int): IntArray? {
        if (totalLen < HEADER_BYTES + 4) return null
        val bb = ByteBuffer.wrap(buf, 0, totalLen)
        if (bb.int != WifiAudioProtocol.UDP_MAGIC) return null
        if (bb.get() != UDP_TYPE_NACK) return null
        val count = (bb.get().toInt() and 0xFF).coerceAtMost((totalLen - HEADER_BYTES) / 4)
        if (count <= 0) return null
        bb.short // payloadLen
        bb.int   // firstSeq
        bb.long  // ts
        val result = IntArray(count)
        for (i in 0 until count) {
            result[i] = bb.int
        }
        return result
    }

    /**
     * Computes XOR parity across [FEC_GROUP_SIZE] equal-sized PCM payloads.
     */
    fun xorInto(dst: ByteArray, dstOffset: Int, src: ByteArray, srcOffset: Int, length: Int) {
        var i = 0
        while (i < length) {
            dst[dstOffset + i] = (dst[dstOffset + i].toInt() xor src[srcOffset + i].toInt()).toByte()
            i++
        }
    }

    /**
     * Smooth fractional ASRC resampler for 16-bit LE stereo PCM:
     * Adjusts [inFrames] to [outFrames] (e.g. 192 -> 191 or 193) using continuous linear interpolation
     * anchored on the previous packet's last sample (prevL, prevR) so there is ZERO step discontinuity!
     * Returns byte length written to [outBuf], and updates [lastLR] with the final stereo sample.
     */
    fun resampleStereoS16Le(
        src: ByteArray,
        srcLen: Int,
        outFrames: Int,
        lastLR: IntArray,
        outBuf: ByteArray
    ): Int {
        val inFrames = srcLen / 4
        if (inFrames <= 0 || outFrames <= 0) return 0

        if (inFrames == outFrames) {
            System.arraycopy(src, 0, outBuf, 0, srcLen)
            val off = (inFrames - 1) * 4
            lastLR[0] = readS16Le(src, off)
            lastLR[1] = readS16Le(src, off + 2)
            return srcLen
        }

        val neededBytes = outFrames * 4
        if (outBuf.size < neededBytes) return 0

        val prevL = lastLR[0]
        val prevR = lastLR[1]
        val step = inFrames.toDouble() / outFrames.toDouble()

        for (i in 0 until outFrames) {
            val pos = (i + 1) * step - 1.0
            val idx0 = kotlin.math.floor(pos).toInt()
            val frac = pos - idx0
            val idx1 = (idx0 + 1).coerceAtMost(inFrames - 1)

            val l0 = if (idx0 < 0) prevL else readS16Le(src, idx0 * 4)
            val r0 = if (idx0 < 0) prevR else readS16Le(src, idx0 * 4 + 2)
            val l1 = if (idx1 < 0) prevL else readS16Le(src, idx1 * 4)
            val r1 = if (idx1 < 0) prevR else readS16Le(src, idx1 * 4 + 2)

            val outL = (l0 + (l1 - l0) * frac).toInt().coerceIn(-32768, 32767)
            val outR = (r0 + (r1 - r0) * frac).toInt().coerceIn(-32768, 32767)
            writeS16Le(outBuf, i * 4, outL)
            writeS16Le(outBuf, i * 4 + 2, outR)
        }

        val endOff = (inFrames - 1) * 4
        lastLR[0] = readS16Le(src, endOff)
        lastLR[1] = readS16Le(src, endOff + 2)
        return neededBytes
    }

    /**
     * Smooth anti-pop Packet Loss Concealment (PLC) for stereo S16LE:
     * Gently decays the last stereo sample to zero using a raised-cosine curve (zero harsh click!).
     */
    fun generateSmoothPlcS16Le(
        frames: Int,
        lastLR: IntArray,
        outBuf: ByteArray
    ): Int {
        val bytes = frames * 4
        if (outBuf.size < bytes || frames <= 0) return 0
        val startL = lastLR[0].toDouble()
        val startR = lastLR[1].toDouble()
        for (i in 0 until frames) {
            val gain = 0.5 * (1.0 + cos(PI * (i + 1).toDouble() / frames.toDouble()))
            val l = (startL * gain).toInt().coerceIn(-32768, 32767)
            val r = (startR * gain).toInt().coerceIn(-32768, 32767)
            writeS16Le(outBuf, i * 4, l)
            writeS16Le(outBuf, i * 4 + 2, r)
        }
        lastLR[0] = 0
        lastLR[1] = 0
        return bytes
    }

    /**
     * Applies a short 2ms cosine fade-in after PLC recovery so re-entry never clicks!
     */
    fun applyFadeInS16Le(buf: ByteArray, length: Int, fadeFrames: Int = 64) {
        val totalFrames = length / 4
        val n = minOf(totalFrames, fadeFrames)
        for (i in 0 until n) {
            val gain = 0.5 * (1.0 - cos(PI * i.toDouble() / n.toDouble()))
            val l = (readS16Le(buf, i * 4) * gain).toInt().coerceIn(-32768, 32767)
            val r = (readS16Le(buf, i * 4 + 2) * gain).toInt().coerceIn(-32768, 32767)
            writeS16Le(buf, i * 4, l)
            writeS16Le(buf, i * 4 + 2, r)
        }
    }

    private fun readS16Le(b: ByteArray, off: Int): Int {
        val lo = b[off].toInt() and 0xFF
        val hi = b[off + 1].toInt()
        return (hi shl 8) or lo
    }

    private fun writeS16Le(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v shr 8) and 0xFF).toByte()
    }

    /**
     * Smooth fractional ASRC resampler for 24-bit packed LE stereo PCM (6 bytes/frame).
     * Used by Music Video UDP 48ms mode so each 4ms packet is 1,152 bytes (+20B header = 1,172B < 1,472B MTU).
     */
    fun resampleStereoS24Le(
        src: ByteArray,
        srcLen: Int,
        outFrames: Int,
        lastLR: IntArray,
        outBuf: ByteArray
    ): Int {
        val inFrames = srcLen / 6
        if (inFrames <= 0 || outFrames <= 0) return 0

        if (inFrames == outFrames) {
            System.arraycopy(src, 0, outBuf, 0, srcLen)
            val off = (inFrames - 1) * 6
            lastLR[0] = readS24Le(src, off)
            lastLR[1] = readS24Le(src, off + 3)
            return srcLen
        }

        val neededBytes = outFrames * 6
        if (outBuf.size < neededBytes) return 0

        val prevL = lastLR[0]
        val prevR = lastLR[1]
        val step = inFrames.toDouble() / outFrames.toDouble()

        for (i in 0 until outFrames) {
            val pos = (i + 1) * step - 1.0
            val idx0 = kotlin.math.floor(pos).toInt()
            val frac = pos - idx0
            val idx1 = (idx0 + 1).coerceAtMost(inFrames - 1)

            val l0 = if (idx0 < 0) prevL else readS24Le(src, idx0 * 6)
            val r0 = if (idx0 < 0) prevR else readS24Le(src, idx0 * 6 + 3)
            val l1 = if (idx1 < 0) prevL else readS24Le(src, idx1 * 6)
            val r1 = if (idx1 < 0) prevR else readS24Le(src, idx1 * 6 + 3)

            val outL = (l0 + (l1 - l0) * frac).toInt().coerceIn(-8388608, 8388607)
            val outR = (r0 + (r1 - r0) * frac).toInt().coerceIn(-8388608, 8388607)
            writeS24Le(outBuf, i * 6, outL)
            writeS24Le(outBuf, i * 6 + 3, outR)
        }

        val endOff = (inFrames - 1) * 6
        lastLR[0] = readS24Le(src, endOff)
        lastLR[1] = readS24Le(src, endOff + 3)
        return neededBytes
    }

    /**
     * Smooth anti-pop Cosine PLC for 24-bit packed LE stereo PCM.
     */
    fun generateSmoothPlcS24Le(
        frames: Int,
        lastLR: IntArray,
        outBuf: ByteArray
    ): Int {
        val bytes = frames * 6
        if (outBuf.size < bytes || frames <= 0) return 0
        val startL = lastLR[0].toDouble()
        val startR = lastLR[1].toDouble()
        for (i in 0 until frames) {
            val gain = 0.5 * (1.0 + cos(PI * (i + 1).toDouble() / frames.toDouble()))
            val l = (startL * gain).toInt().coerceIn(-8388608, 8388607)
            val r = (startR * gain).toInt().coerceIn(-8388608, 8388607)
            writeS24Le(outBuf, i * 6, l)
            writeS24Le(outBuf, i * 6 + 3, r)
        }
        lastLR[0] = 0
        lastLR[1] = 0
        return bytes
    }

    /**
     * Applies a short cosine fade-in after PLC recovery on 24-bit packed LE stereo PCM.
     */
    fun applyFadeInS24Le(buf: ByteArray, length: Int, fadeFrames: Int = 64) {
        val totalFrames = length / 6
        val n = minOf(totalFrames, fadeFrames)
        for (i in 0 until n) {
            val gain = 0.5 * (1.0 - cos(PI * i.toDouble() / n.toDouble()))
            val l = (readS24Le(buf, i * 6) * gain).toInt().coerceIn(-8388608, 8388607)
            val r = (readS24Le(buf, i * 6 + 3) * gain).toInt().coerceIn(-8388608, 8388607)
            writeS24Le(buf, i * 6, l)
            writeS24Le(buf, i * 6 + 3, r)
        }
    }

    private fun readS24Le(b: ByteArray, off: Int): Int {
        return (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            (b[off + 2].toInt() shl 16)
    }

    private fun writeS24Le(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v shr 8) and 0xFF).toByte()
        b[off + 2] = ((v shr 16) and 0xFF).toByte()
    }
}
