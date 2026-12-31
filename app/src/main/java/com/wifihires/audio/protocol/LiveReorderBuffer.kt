package com.wifihires.audio.protocol

/**
 * Thread-safe sequence-ordered jitter buffer with AirPlay-2 style:
 * - Instant XOR FEC (4+1) single-packet recovery (0 ms wait)
 * - Selective NACK detection for multi-packet Wi-Fi bursts
 * - Smooth Fractional ASRC rate adjustment (191 / 192 / 193 frames -> ZERO hard cuts / ZERO pops!)
 * - Cosine PLC fade-out / fade-in if total Wi-Fi blackout occurs
 */
class LiveReorderBuffer(
    private val targetLatencyMsProvider: () -> Int,
    private val emaDeadbandMsProvider: () -> Double = { 10.0 }
) {
    companion object {
        private const val RING_SIZE = 256
        private const val RING_MASK = RING_SIZE - 1
        private const val FEC_RING_SIZE = 64
        private const val FEC_RING_MASK = FEC_RING_SIZE - 1
        private const val PACKET_MS = 4
        private const val DEFAULT_FRAMES = 192
    }

    private class AudioSlot {
        var seq: Int = -1
        var data: ByteArray = ByteArray(0)
        var length: Int = 0
        var present: Boolean = false
        var lastNackMs: Long = 0L
    }

    private class FecSlot {
        var baseSeq: Int = -1
        var parity: ByteArray = ByteArray(0)
        var length: Int = 0
        var present: Boolean = false
    }

    data class PopResult(
        val bytesWritten: Int,
        val isPlc: Boolean,
        val bufferMs: Int
    )

    private val lock = Any()
    private val slots = Array(RING_SIZE) { AudioSlot() }
    private val fecSlots = Array(FEC_RING_SIZE) { FecSlot() }

    private var initialized = false
    private var prebuffering = true
    private var playSeq = 0
    private var highestSeq = -1
    private var expectedPayloadLen = DEFAULT_FRAMES * 4
    @Volatile private var wireFormat: Int = WifiAudioProtocol.WIRE_PCM_S16_LE

    fun setWireFormat(fmt: Int) {
        synchronized(lock) {
            wireFormat = fmt
            val bpf = if (fmt == WifiAudioProtocol.WIRE_PCM_S24_LE) 6 else 4
            expectedPayloadLen = DEFAULT_FRAMES * bpf
        }
    }

    // Smooth ASRC + PLC state
    private val lastLR = IntArray(2)
    private var needsFadeIn = false
    private var emaBufMs: Double = 48.0
    private var asrcDivider: Int = 0
    private var consecutiveStarves: Int = 0

    // Telemetry counters
    @Volatile var rxAudioCount: Long = 0L; private set
    @Volatile var rxFecCount: Long = 0L; private set
    @Volatile var fecRecoveredCount: Long = 0L; private set
    @Volatile var nackRecoveredCount: Long = 0L; private set
    @Volatile var plcCount: Long = 0L; private set
    @Volatile var starveCount: Long = 0L; private set
    @Volatile var asrcAdjustCount: Long = 0L; private set
    @Volatile var hardResyncCount: Long = 0L; private set

    fun reset() {
        synchronized(lock) {
            for (s in slots) {
                s.present = false
                s.seq = -1
                s.lastNackMs = 0L
            }
            for (f in fecSlots) {
                f.present = false
                f.baseSeq = -1
            }
            initialized = false
            prebuffering = true
            playSeq = 0
            highestSeq = -1
            lastLR[0] = 0
            lastLR[1] = 0
            needsFadeIn = false
            emaBufMs = targetLatencyMsProvider().toDouble()
            asrcDivider = 0
            consecutiveStarves = 0
            rxAudioCount = 0L
            rxFecCount = 0L
            fecRecoveredCount = 0L
            nackRecoveredCount = 0L
            plcCount = 0L
            starveCount = 0L
            asrcAdjustCount = 0L
            hardResyncCount = 0L
        }
    }

    fun onAudioPacket(seq: Int, src: ByteArray, offset: Int, length: Int) {
        if (length <= 0) return
        synchronized(lock) {
            if (!initialized) {
                initialized = true
                playSeq = seq
                highestSeq = seq
                expectedPayloadLen = length
            } else {
                // Ignore ancient already-played packets
                if (seq < playSeq) return
                // If sender restarted or jumped massively (> 200 packets), resync cleanly
                if (seq - highestSeq > 200 || highestSeq - seq > 200) {
                    resetInternal(seq, length)
                }
            }

            val slot = slots[seq and RING_MASK]
            val wasRetransmit = (seq < highestSeq) && !(slot.present && slot.seq == seq)
            if (slot.data.size < length) slot.data = ByteArray(length)
            System.arraycopy(src, offset, slot.data, 0, length)
            slot.seq = seq
            slot.length = length
            slot.present = true

            rxAudioCount++
            if (wasRetransmit) nackRecoveredCount++
            if (seq > highestSeq) highestSeq = seq

            // Check if this packet completes an XOR FEC recovery for its 4-packet group
            val baseSeq = seq - (seq % AirPlay2LiveEngine.FEC_GROUP_SIZE)
            tryRecoverFecGroupLocked(baseSeq)
        }
    }

    fun onFecPacket(baseSeq: Int, src: ByteArray, offset: Int, length: Int) {
        if (length <= 0 || baseSeq < 0) return
        synchronized(lock) {
            if (!initialized || baseSeq + AirPlay2LiveEngine.FEC_GROUP_SIZE <= playSeq) return
            val groupIdx = (baseSeq / AirPlay2LiveEngine.FEC_GROUP_SIZE) and FEC_RING_MASK
            val fSlot = fecSlots[groupIdx]
            if (fSlot.parity.size < length) fSlot.parity = ByteArray(length)
            System.arraycopy(src, offset, fSlot.parity, 0, length)
            fSlot.baseSeq = baseSeq
            fSlot.length = length
            fSlot.present = true
            rxFecCount++

            tryRecoverFecGroupLocked(baseSeq)
        }
    }

    /**
     * Collects missing sequence numbers between [playSeq] and [highestSeq - 1]
     * that should be requested via AirPlay-2 style selective NACK.
     */
    fun collectNackRequests(outMissing: IntArray, nowMs: Long): Int {
        synchronized(lock) {
            if (!initialized || highestSeq <= playSeq) return 0
            var count = 0
            val scanEnd = minOf(highestSeq - 1, playSeq + 24)
            for (s in playSeq..scanEnd) {
                if (count >= outMissing.size) break
                val slot = slots[s and RING_MASK]
                if (!slot.present || slot.seq != s) {
                    // Don't re-NACK the same seq more than once every 10 ms
                    if (nowMs - slot.lastNackMs >= 10L) {
                        slot.lastNackMs = nowMs
                        outMissing[count++] = s
                    }
                }
            }
            return count
        }
    }

    fun currentBufferMs(): Int {
        synchronized(lock) {
            if (!initialized || highestSeq < playSeq) return 0
            return (highestSeq - playSeq + 1) * PACKET_MS
        }
    }

    /**
     * Pops the next continuous PCM block (ready for USB DAC output) with Smooth ASRC drift control
     * and anti-pop Cosine PLC. Returns null only while still prebuffering.
     */
    fun popNextForPlayback(outBuf: ByteArray): PopResult? {
        synchronized(lock) {
            if (!initialized) return null

            val targetMs = targetLatencyMsProvider().coerceIn(12, 250)
            val targetPkts = (targetMs / PACKET_MS).coerceAtLeast(3)
            val bufferedPkts = (highestSeq - playSeq + 1).coerceAtLeast(0)
            val deadbandMs = emaDeadbandMsProvider()

            if (prebuffering) {
                // Prime just enough packets so the queue starts right at targetMs (minimizes unnecessary ASRC!)
                val primeExtra = if (targetMs <= 24) 1 else 2
                if (bufferedPkts < targetPkts + primeExtra) return null
                prebuffering = false
                emaBufMs = targetMs.toDouble()
            }

            // Extreme drift guard (> 100 ms above target after a huge Wi-Fi stall): resync smoothly with fade
            val maxRunawayPkts = targetPkts + if (targetMs <= 24) 10 else 25
            if (bufferedPkts > maxRunawayPkts) {
                playSeq = highestSeq - targetPkts + 1
                emaBufMs = targetMs.toDouble()
                needsFadeIn = true
                hardResyncCount++
            }

            val seq = playSeq
            val slot = slots[seq and RING_MASK]
            val bufMsNow = ((highestSeq - playSeq + 1).coerceAtLeast(0)) * PACKET_MS
            // Slow EMA completely ignores normal Wi-Fi packet grouping! (Faster tracking in Movie mode)
            val alpha = if (deadbandMs <= 5.0) 0.02 else 0.005
            emaBufMs = emaBufMs * (1.0 - alpha) + bufMsNow * alpha

            if (slot.present && slot.seq == seq) {
                val is24 = (wireFormat == WifiAudioProtocol.WIRE_PCM_S24_LE)
                val bpf = if (is24) 6 else 4
                val inFrames = slot.length / bpf
                // Audiophile Micro-ASRC:
                // - Inside deadband -> 100% untouched bit-exact PCM (0 resampling!)
                // - In Audiophile Master mode (deadband >= 500) -> 0 ASRC ever
                asrcDivider++
                val driftMs = emaBufMs - targetMs.toDouble()
                val outFrames = when {
                    deadbandMs >= 500.0 -> inFrames
                    driftMs >= deadbandMs * 2.4 && (asrcDivider % 2 == 0) -> (inFrames - 1).coerceAtLeast(160)
                    driftMs >= deadbandMs && (asrcDivider % 8 == 0) -> (inFrames - 1).coerceAtLeast(160)
                    driftMs <= -deadbandMs && (asrcDivider % 8 == 0) && bufMsNow > 0 -> inFrames + 1
                    else -> inFrames
                }
                if (outFrames != inFrames) asrcAdjustCount++

                val written = if (is24) {
                    AirPlay2LiveEngine.resampleStereoS24Le(
                        src = slot.data,
                        srcLen = slot.length,
                        outFrames = outFrames,
                        lastLR = lastLR,
                        outBuf = outBuf
                    )
                } else {
                    AirPlay2LiveEngine.resampleStereoS16Le(
                        src = slot.data,
                        srcLen = slot.length,
                        outFrames = outFrames,
                        lastLR = lastLR,
                        outBuf = outBuf
                    )
                }
                if (needsFadeIn && written > 0) {
                    if (is24) AirPlay2LiveEngine.applyFadeInS24Le(outBuf, written, fadeFrames = 64)
                    else AirPlay2LiveEngine.applyFadeInS16Le(outBuf, written, fadeFrames = 64)
                    needsFadeIn = false
                }
                slot.present = false
                consecutiveStarves = 0
                playSeq++
                return PopResult(bytesWritten = written, isPlc = false, bufferMs = bufMsNow)
            }

            // Packet is missing at playback deadline!
            val is24 = (wireFormat == WifiAudioProtocol.WIRE_PCM_S24_LE)
            val bpf = if (is24) 6 else 4
            if (highestSeq >= playSeq) {
                // Advance past the missing seq using smooth Cosine PLC fade (NO harsh pop/click!)
                val frames = (expectedPayloadLen / bpf).coerceIn(64, 512)
                val written = if (is24) AirPlay2LiveEngine.generateSmoothPlcS24Le(frames, lastLR, outBuf)
                else AirPlay2LiveEngine.generateSmoothPlcS16Le(frames, lastLR, outBuf)
                needsFadeIn = true
                consecutiveStarves = 0
                plcCount++
                playSeq++
                return PopResult(bytesWritten = written, isPlc = true, bufferMs = bufMsNow)
            }

            // Queue momentarily drained! Never get trapped oscillating at bufMs=0 for seconds:
            // After 2 consecutive empty polls (~4ms), smoothly fade-out via Cosine PLC & re-prebuffer cleanly!
            starveCount++
            consecutiveStarves++
            if (consecutiveStarves >= 2) {
                consecutiveStarves = 0
                prebuffering = true
                needsFadeIn = true
                val frames = (expectedPayloadLen / bpf).coerceIn(64, 512)
                val written = if (is24) AirPlay2LiveEngine.generateSmoothPlcS24Le(frames, lastLR, outBuf)
                else AirPlay2LiveEngine.generateSmoothPlcS16Le(frames, lastLR, outBuf)
                return PopResult(bytesWritten = written, isPlc = true, bufferMs = 0)
            }
            return null
        }
    }

    private fun tryRecoverFecGroupLocked(baseSeq: Int) {
        val groupIdx = (baseSeq / AirPlay2LiveEngine.FEC_GROUP_SIZE) and FEC_RING_MASK
        val fSlot = fecSlots[groupIdx]
        if (!fSlot.present || fSlot.baseSeq != baseSeq) return

        var missingSeq = -1
        var missingCount = 0
        for (k in 0 until AirPlay2LiveEngine.FEC_GROUP_SIZE) {
            val s = baseSeq + k
            val slot = slots[s and RING_MASK]
            if (!slot.present || slot.seq != s) {
                missingSeq = s
                missingCount++
            }
        }
        if (missingCount != 1 || missingSeq < playSeq) return

        val len = fSlot.length
        val targetSlot = slots[missingSeq and RING_MASK]
        if (targetSlot.data.size < len) targetSlot.data = ByteArray(len)
        System.arraycopy(fSlot.parity, 0, targetSlot.data, 0, len)

        for (k in 0 until AirPlay2LiveEngine.FEC_GROUP_SIZE) {
            val s = baseSeq + k
            if (s == missingSeq) continue
            val presentSlot = slots[s and RING_MASK]
            if (presentSlot.length != len) return
            AirPlay2LiveEngine.xorInto(targetSlot.data, 0, presentSlot.data, 0, len)
        }

        targetSlot.seq = missingSeq
        targetSlot.length = len
        targetSlot.present = true
        fecRecoveredCount++
        if (missingSeq > highestSeq) highestSeq = missingSeq
    }

    private fun resetInternal(newSeq: Int, length: Int) {
        for (s in slots) {
            s.present = false
            s.seq = -1
            s.lastNackMs = 0L
        }
        for (f in fecSlots) {
            f.present = false
            f.baseSeq = -1
        }
        playSeq = newSeq
        highestSeq = newSeq
        expectedPayloadLen = length
        prebuffering = true
        needsFadeIn = true
        hardResyncCount++
    }
}
