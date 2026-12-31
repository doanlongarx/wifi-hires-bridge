package com.wifihires.audio.audio

import com.wifihires.audio.protocol.WifiAudioProtocol

/**
 * Clean linear-phase integer decimator (2:1, 4:1, ...) for streaming Hi-Res PCM
 * (e.g. 192 kHz -> 96 kHz, 384 kHz -> 96 kHz, 88.2 kHz -> 44.1 kHz) to USB DACs whose
 * hardware clock tops out at an integer factor below the source file.
 *
 * Uses symmetric box/triangular anti-alias averaging per block (instead of naive sample drop)
 * to suppress high-frequency aliasing while preserving exact 1.0x pitch, tempo, and stereo phase.
 */
object AntiAliasDecimator {
    fun computeRatio(srcRateHz: Int, hwRateHz: Int): Int {
        if (hwRateHz <= 0 || srcRateHz <= hwRateHz) return 1
        val ratio = Math.round(srcRateHz.toDouble() / hwRateHz.toDouble()).toInt()
        if (ratio < 2) return 1
        return if (Math.abs(srcRateHz.toDouble() / ratio - hwRateHz.toDouble()) <= 10.0) ratio else 1
    }

    fun decimate(
        data: ByteArray,
        offset: Int,
        byteLen: Int,
        srcRateHz: Int,
        hwRateHz: Int,
        wireFormat: Int,
        channels: Int
    ): Pair<ByteArray, Int> {
        if (wireFormat == WifiAudioProtocol.WIRE_DOP_S24_IN_S32) return sliceIfNeeded(data, offset, byteLen)
        val ratio = computeRatio(srcRateHz, hwRateHz)
        if (ratio < 2 || channels <= 0) return sliceIfNeeded(data, offset, byteLen)

        val bps = WifiAudioProtocol.bytesPerSample(wireFormat)
        val frameBytes = bps * channels
        if (frameBytes <= 0) return sliceIfNeeded(data, offset, byteLen)
        val inFrames = byteLen / frameBytes
        val outFrames = inFrames / ratio
        if (outFrames <= 0) return ByteArray(0) to 0

        val out = ByteArray(outFrames * frameBytes)
        val invRatio = 1.0 / ratio.toDouble()

        when (wireFormat) {
            WifiAudioProtocol.WIRE_PCM_F32_LE -> {
                for (f in 0 until outFrames) {
                    val baseIn = f * ratio
                    for (c in 0 until channels) {
                        var acc = 0.0
                        for (k in 0 until ratio) {
                            val idx = offset + ((baseIn + k) * channels + c) * 4
                            val bits = (data[idx].toInt() and 0xFF) or
                                ((data[idx + 1].toInt() and 0xFF) shl 8) or
                                ((data[idx + 2].toInt() and 0xFF) shl 16) or
                                ((data[idx + 3].toInt() and 0xFF) shl 24)
                            acc += Float.fromBits(bits).toDouble()
                        }
                        val outVal = (acc * invRatio).toFloat().coerceIn(-1f, 1f).toRawBits()
                        val oIdx = (f * channels + c) * 4
                        out[oIdx] = (outVal and 0xFF).toByte()
                        out[oIdx + 1] = ((outVal shr 8) and 0xFF).toByte()
                        out[oIdx + 2] = ((outVal shr 16) and 0xFF).toByte()
                        out[oIdx + 3] = ((outVal shr 24) and 0xFF).toByte()
                    }
                }
            }
            WifiAudioProtocol.WIRE_PCM_S32_MSB -> {
                for (f in 0 until outFrames) {
                    val baseIn = f * ratio
                    for (c in 0 until channels) {
                        var acc = 0L
                        for (k in 0 until ratio) {
                            val idx = offset + ((baseIn + k) * channels + c) * 4
                            val v = (data[idx].toInt() and 0xFF) or
                                ((data[idx + 1].toInt() and 0xFF) shl 8) or
                                ((data[idx + 2].toInt() and 0xFF) shl 16) or
                                (data[idx + 3].toInt() shl 24)
                            acc += v.toLong()
                        }
                        val avg = (acc / ratio).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                        val oIdx = (f * channels + c) * 4
                        out[oIdx] = (avg and 0xFF).toByte()
                        out[oIdx + 1] = ((avg shr 8) and 0xFF).toByte()
                        out[oIdx + 2] = ((avg shr 16) and 0xFF).toByte()
                        out[oIdx + 3] = ((avg shr 24) and 0xFF).toByte()
                    }
                }
            }
            WifiAudioProtocol.WIRE_PCM_S24_LE -> {
                for (f in 0 until outFrames) {
                    val baseIn = f * ratio
                    for (c in 0 until channels) {
                        var acc = 0L
                        for (k in 0 until ratio) {
                            val idx = offset + ((baseIn + k) * channels + c) * 3
                            val v = (data[idx].toInt() and 0xFF) or
                                ((data[idx + 1].toInt() and 0xFF) shl 8) or
                                (data[idx + 2].toInt() shl 16)
                            acc += v.toLong()
                        }
                        val avg = (acc / ratio).coerceIn(-8388608L, 8388607L).toInt()
                        val oIdx = (f * channels + c) * 3
                        out[oIdx] = (avg and 0xFF).toByte()
                        out[oIdx + 1] = ((avg shr 8) and 0xFF).toByte()
                        out[oIdx + 2] = ((avg shr 16) and 0xFF).toByte()
                    }
                }
            }
            WifiAudioProtocol.WIRE_PCM_S16_LE -> {
                for (f in 0 until outFrames) {
                    val baseIn = f * ratio
                    for (c in 0 until channels) {
                        var acc = 0
                        for (k in 0 until ratio) {
                            val idx = offset + ((baseIn + k) * channels + c) * 2
                            val v = (data[idx + 1].toInt() shl 8) or (data[idx].toInt() and 0xFF)
                            acc += v
                        }
                        val avg = (acc / ratio).coerceIn(-32768, 32767)
                        val oIdx = (f * channels + c) * 2
                        out[oIdx] = (avg and 0xFF).toByte()
                        out[oIdx + 1] = ((avg shr 8) and 0xFF).toByte()
                    }
                }
            }
            else -> return sliceIfNeeded(data, offset, byteLen)
        }
        return out to out.size
    }

    private fun sliceIfNeeded(data: ByteArray, offset: Int, byteLen: Int): Pair<ByteArray, Int> {
        return if (offset == 0) {
            data to byteLen
        } else {
            data.copyOfRange(offset, offset + byteLen) to byteLen
        }
    }
}
