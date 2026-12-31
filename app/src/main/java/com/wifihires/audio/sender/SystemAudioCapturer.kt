package com.wifihires.audio.sender

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.util.Log
import com.wifihires.audio.BridgeStateRepository
import com.wifihires.audio.model.AudioFormatInfo
import com.wifihires.audio.protocol.WifiAudioProtocol
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Real-time system audio capturer:
 * - Android 10+ (API 29+): MediaProjection + AudioPlaybackCaptureConfiguration (Float32 / Int16 PCM).
 * - Android 9 (OBE X7D Pro priv-app): Official Android `r_submix` (REMOTE_SUBMIX) with
 *   clean route activation & immediate speaker restoration on stop().
 */
class SystemAudioCapturer {
    companion object {
        private const val TAG = "SystemAudioCapturer"
        private const val DEVICE_OUT_REMOTE_SUBMIX = 0x8000
        private const val DEVICE_STATE_UNAVAILABLE = 0
        private const val DEVICE_STATE_AVAILABLE = 1

        fun setRemoteSubmixConnected(connected: Boolean): Boolean {
            val state = if (connected) DEVICE_STATE_AVAILABLE else DEVICE_STATE_UNAVAILABLE
            return try {
                val cls = Class.forName("android.media.AudioSystem")
                // Android 8 / 9 signature: setDeviceConnectionState(int, int, String, String)
                try {
                    val m4 = cls.getMethod(
                        "setDeviceConnectionState",
                        Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType,
                        String::class.java,
                        String::class.java
                    )
                    val ret = (m4.invoke(null, DEVICE_OUT_REMOTE_SUBMIX, state, "0", "WifiHiResAudio") as? Int) ?: -1
                    Log.i(TAG, "AudioSystem.setDeviceConnectionState(4-arg, state=$state) -> $ret")
                    return ret == 0
                } catch (_: NoSuchMethodException) {
                }
                // Android 10+ signature: setDeviceConnectionState(int, int, String, String, int)
                val m5 = cls.getMethod(
                    "setDeviceConnectionState",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    String::class.java,
                    String::class.java,
                    Int::class.javaPrimitiveType
                )
                val ret = (m5.invoke(null, DEVICE_OUT_REMOTE_SUBMIX, state, "0", "WifiHiResAudio", 0) as? Int) ?: -1
                Log.i(TAG, "AudioSystem.setDeviceConnectionState(5-arg, state=$state) -> $ret")
                ret == 0
            } catch (e: Exception) {
                Log.w(TAG, "setRemoteSubmixConnected($connected) failed: ${e.message}")
                false
            }
        }
    }

    private var audioRecord: AudioRecord? = null
    private var remoteSubmixActivated = false
    private var floatScratch = FloatArray(0)

    var activeFormat: AudioFormatInfo = AudioFormatInfo(
        codecName = "SYSTEM_PCM",
        sampleRateHz = 48000,
        bitDepth = 16,
        channels = 2,
        wireFormat = WifiAudioProtocol.WIRE_PCM_S16_LE,
        title = "Âm thanh toàn hệ thống (Live)",
        artist = "Real-time Wi-Fi Bridge",
        captureMode = "SYSTEM_LIVE"
    )
        private set

    var backendLabel: String = ""
        private set

    @SuppressLint("MissingPermission")
    fun start(
        mediaProjection: MediaProjection?,
        requestedSampleRateHz: Int,
        preferRootCapture: Boolean,
        preferHighBitFloat: Boolean = false,
        prefer24BitPacked: Boolean = false
    ): Boolean {
        stop()

        // 1. Android 10+ AudioPlaybackCapture when MediaProjection is provided (and not preferring REMOTE_SUBMIX)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaProjection != null && !preferRootCapture) {
            if (tryStartPlaybackCapture(mediaProjection, requestedSampleRateHz, preferHighBitFloat, prefer24BitPacked)) {
                return true
            }
        }

        // 2. Official Android REMOTE_SUBMIX (r_submix) — ideal for Android 9 OBE X7D Pro!
        if (tryStartRemoteSubmix()) {
            return true
        }

        // 3. Fallback to MediaProjection if available
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaProjection != null) {
            if (tryStartPlaybackCapture(mediaProjection, requestedSampleRateHz, preferHighBitFloat, prefer24BitPacked)) {
                return true
            }
        }

        return false
    }

    @SuppressLint("MissingPermission")
    private fun tryStartRemoteSubmix(): Boolean {
        // r_submix_audio_policy_configuration.xml on OBE X7D Pro defines 48000 Hz, STEREO, PCM_16_BIT
        val rate = 48000
        try {
            // Route media output to Remote Submix BEFORE opening AudioRecord so AudioFlinger activates the pipe
            val routed = setRemoteSubmixConnected(true)
            remoteSubmixActivated = routed

            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                releaseSubmixRouteIfNeeded()
                return false
            }

            // Larger AudioRecord ring prevents capture overruns during TV CPU/GC spikes
            // without adding latency (our blocking reader drains every 4ms immediately).
            val rec = AudioRecord(
                MediaRecorder.AudioSource.REMOTE_SUBMIX,
                rate,
                AudioFormat.CHANNEL_IN_STEREO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf * 4, 32768)
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                releaseSubmixRouteIfNeeded()
                Log.w(TAG, "REMOTE_SUBMIX AudioRecord failed to initialize")
                return false
            }

            rec.startRecording()
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                rec.release()
                releaseSubmixRouteIfNeeded()
                Log.w(TAG, "REMOTE_SUBMIX AudioRecord failed to enter RECORDSTATE_RECORDING")
                return false
            }

            audioRecord = rec
            activeFormat = AudioFormatInfo(
                codecName = "SYSTEM_PCM",
                sampleRateHz = rate,
                bitDepth = 16,
                channels = 2,
                bitrateKbps = ((rate.toLong() * 16L * 2L) / 1000L).toInt(),
                wireFormat = WifiAudioProtocol.WIRE_PCM_S16_LE,
                title = "Âm thanh toàn hệ thống (Live)",
                artist = "SmartTube / Phim / Nhạc trên ${BridgeStateRepository.deviceDisplayName()}",
                captureMode = "SYSTEM_LIVE"
            )
            backendLabel = "REMOTE_SUBMIX Pure Digital PCM (16-bit / 48 kHz)"
            BridgeStateRepository.appendLog("Bắt âm thanh hệ thống: $backendLabel (routed=$routed)")
            return true
        } catch (e: Exception) {
            Log.w(TAG, "REMOTE_SUBMIX unavailable: ${e.message}")
            releaseSubmixRouteIfNeeded()
            return false
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryStartPlaybackCapture(
        projection: MediaProjection,
        requestedRate: Int,
        preferHighBitFloat: Boolean,
        prefer24BitPacked: Boolean
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false

        val candidateRates = if (preferHighBitFloat) {
            listOf(requestedRate, 96000, 48000, 44100).distinct()
        } else {
            listOf(48000, requestedRate, 44100).distinct()
        }
        // - Audiophile Master: Float32 (24-bit+ dynamic range over TCP Bit-Exact).
        // - Music Video: Float32 capture packed to WIRE_PCM_S24_LE (24-bit / 48 kHz = 1,172 B UDP < 1,472 B MTU!).
        // - Movie: PCM 16-bit @ 48 kHz for ultra-low 20ms AirPlay2 UDP XOR-FEC + NACK.
        val candidateEncodings = when {
            preferHighBitFloat -> listOf(
                AudioFormat.ENCODING_PCM_FLOAT to (WifiAudioProtocol.WIRE_PCM_F32_LE to 24),
                AudioFormat.ENCODING_PCM_16BIT to (WifiAudioProtocol.WIRE_PCM_S16_LE to 16)
            )
            prefer24BitPacked -> listOf(
                AudioFormat.ENCODING_PCM_FLOAT to (WifiAudioProtocol.WIRE_PCM_S24_LE to 24),
                AudioFormat.ENCODING_PCM_16BIT to (WifiAudioProtocol.WIRE_PCM_S16_LE to 16)
            )
            else -> listOf(
                AudioFormat.ENCODING_PCM_16BIT to (WifiAudioProtocol.WIRE_PCM_S16_LE to 16),
                AudioFormat.ENCODING_PCM_FLOAT to (WifiAudioProtocol.WIRE_PCM_F32_LE to 24)
            )
        }

        val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()

        for (rate in candidateRates) {
            for ((encoding, wireAndBits) in candidateEncodings) {
                try {
                    val minBuf = AudioRecord.getMinBufferSize(
                        rate,
                        AudioFormat.CHANNEL_IN_STEREO,
                        encoding
                    )
                    if (minBuf <= 0) continue

                    val format = AudioFormat.Builder()
                        .setEncoding(encoding)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                        .build()

                    val rec = AudioRecord.Builder()
                        .setAudioFormat(format)
                        .setBufferSizeInBytes(maxOf(minBuf * 4, 32768))
                        .setAudioPlaybackCaptureConfig(captureConfig)
                        .build()

                    if (rec.state == AudioRecord.STATE_INITIALIZED) {
                        rec.startRecording()
                        audioRecord = rec
                        val (wireFmt, bitDepth) = wireAndBits
                        activeFormat = AudioFormatInfo(
                            codecName = "SYSTEM_PCM",
                            sampleRateHz = rate,
                            bitDepth = bitDepth,
                            channels = 2,
                            bitrateKbps = ((rate.toLong() * bitDepth * 2L) / 1000L).toInt(),
                            wireFormat = wireFmt,
                            title = "Âm thanh toàn hệ thống (Live)",
                            artist = "Mọi ứng dụng trên ${BridgeStateRepository.deviceDisplayName()}",
                            captureMode = "SYSTEM_LIVE"
                        )
                        backendLabel = when (wireFmt) {
                            WifiAudioProtocol.WIRE_PCM_F32_LE -> "AudioPlaybackCapture Float32 (${rate / 1000.0} kHz)"
                            WifiAudioProtocol.WIRE_PCM_S24_LE -> "AudioPlaybackCapture PCM 24-bit (${rate / 1000.0} kHz)"
                            else -> "AudioPlaybackCapture PCM 16-bit (${rate / 1000.0} kHz)"
                        }
                        BridgeStateRepository.appendLog("Bắt âm thanh hệ thống: $backendLabel")
                        return true
                    } else {
                        rec.release()
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "AudioPlaybackCapture failed rate=$rate enc=$encoding: ${e.message}")
                }
            }
        }
        return false
    }

    /**
     * Reads one real-time chunk of uncompressed PCM bytes into [outBuf].
     * Returns byte count (> 0) or -1 if stopped/failed.
     */
    fun readChunk(outBuf: ByteArray, framesRequested: Int = 512): Int {
        val rec = audioRecord ?: return -1
        return when (activeFormat.wireFormat) {
            WifiAudioProtocol.WIRE_PCM_F32_LE -> {
                val neededFloats = minOf(framesRequested * 2, outBuf.size / 4)
                if (floatScratch.size < neededFloats) floatScratch = FloatArray(neededFloats)
                val readFloats = rec.read(floatScratch, 0, neededFloats, AudioRecord.READ_BLOCKING)
                if (readFloats <= 0) return -1
                val bb = ByteBuffer.wrap(outBuf, 0, readFloats * 4).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until readFloats) {
                    bb.putFloat(floatScratch[i])
                }
                readFloats * 4
            }
            WifiAudioProtocol.WIRE_PCM_S24_LE -> {
                val neededFloats = minOf(framesRequested * 2, outBuf.size / 3)
                if (floatScratch.size < neededFloats) floatScratch = FloatArray(neededFloats)
                val readFloats = rec.read(floatScratch, 0, neededFloats, AudioRecord.READ_BLOCKING)
                if (readFloats <= 0) return -1
                var o = 0
                for (i in 0 until readFloats) {
                    val s = floatScratch[i].coerceIn(-1.0f, 1.0f)
                    val v = Math.round(s * 8388607.0).toInt().coerceIn(-8388608, 8388607)
                    outBuf[o++] = (v and 0xFF).toByte()
                    outBuf[o++] = ((v shr 8) and 0xFF).toByte()
                    outBuf[o++] = ((v shr 16) and 0xFF).toByte()
                }
                o
            }
            else -> {
                val bytesToRead = minOf(framesRequested * 4, outBuf.size)
                val read = rec.read(outBuf, 0, bytesToRead, AudioRecord.READ_BLOCKING)
                if (read <= 0) -1 else read
            }
        }
    }

    fun stop() {
        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null
        releaseSubmixRouteIfNeeded()
    }

    private fun releaseSubmixRouteIfNeeded() {
        if (remoteSubmixActivated) {
            remoteSubmixActivated = false
            setRemoteSubmixConnected(false)
            BridgeStateRepository.appendLog("Đã trả âm thanh về loa tích hợp của thiết bị")
        }
    }
}
