package com.wifihires.audio.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import com.wifihires.audio.model.AudioFormatInfo
import com.wifihires.audio.protocol.WifiAudioProtocol
import java.io.Closeable
import java.io.File

/**
 * Unified Bit-Perfect audio decoder:
 * 1. Native C++ (zero Android resampling): FLAC, WAV, AIFF, DSD64/128/256 (DSF/DFF with DoP or PCM), MP3.
 * 2. Android MediaExtractor + MediaCodec raw PCM output (bypassing AudioFlinger): ALAC, AAC, OGG, OPUS, MKA, WMA.
 */
class BitPerfectFileDecoder private constructor(
    val formatInfo: AudioFormatInfo,
    val durationMs: Long,
    private val nativeHandle: Long,
    private val extractor: MediaExtractor?,
    private val codec: MediaCodec?,
    private val pfd: ParcelFileDescriptor?
) : Closeable {

    private var codecInputDone = false
    private var codecOutputDone = false
    private val bufferInfo = MediaCodec.BufferInfo()
    private var leftoverBytes: ByteArray? = null
    private var leftoverOffset = 0
    private var leftoverLength = 0

    val wireFormat: Int get() = formatInfo.wireFormat

    /**
     * Reads up to [outBuf.size] bytes of raw bit-perfect PCM/DoP frames.
     * Returns byte count (> 0), or -1 on EOF.
     */
    fun readChunk(outBuf: ByteArray, maxFrames: Int = 2048): Int {
        if (nativeHandle != 0L) {
            val read = NativeAudioEngine.decoderReadBytesS32(nativeHandle, outBuf, maxFrames)
            return if (read <= 0) -1 else read
        }

        val c = codec ?: return -1
        val ex = extractor ?: return -1

        // Drain leftover from previous MediaCodec output buffer first
        if (leftoverLength > 0 && leftoverBytes != null) {
            val copyLen = minOf(leftoverLength, outBuf.size)
            System.arraycopy(leftoverBytes!!, leftoverOffset, outBuf, 0, copyLen)
            leftoverOffset += copyLen
            leftoverLength -= copyLen
            if (leftoverLength == 0) leftoverBytes = null
            return copyLen
        }

        if (codecOutputDone) return -1

        val deadline = System.nanoTime() + 150_000_000L // 150ms max spin per call
        while (System.nanoTime() < deadline) {
            if (!codecInputDone) {
                val inIdx = c.dequeueInputBuffer(5_000L)
                if (inIdx >= 0) {
                    val inBuf = c.getInputBuffer(inIdx)
                    if (inBuf != null) {
                        inBuf.clear()
                        val sampleSize = ex.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            c.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            codecInputDone = true
                        } else {
                            val pts = ex.sampleTime.coerceAtLeast(0L)
                            c.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            ex.advance()
                        }
                    }
                }
            }

            val outIdx = c.dequeueOutputBuffer(bufferInfo, 10_000L)
            if (outIdx >= 0) {
                val outByteBuf = c.getOutputBuffer(outIdx)
                val size = bufferInfo.size
                val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0

                if (outByteBuf != null && size > 0) {
                    outByteBuf.position(bufferInfo.offset)
                    outByteBuf.limit(bufferInfo.offset + size)
                    if (size <= outBuf.size) {
                        outByteBuf.get(outBuf, 0, size)
                        c.releaseOutputBuffer(outIdx, false)
                        if (isEos) codecOutputDone = true
                        return size
                    } else {
                        val all = ByteArray(size)
                        outByteBuf.get(all, 0, size)
                        c.releaseOutputBuffer(outIdx, false)
                        val copyLen = outBuf.size
                        System.arraycopy(all, 0, outBuf, 0, copyLen)
                        leftoverBytes = all
                        leftoverOffset = copyLen
                        leftoverLength = size - copyLen
                        if (isEos) codecOutputDone = true
                        return copyLen
                    }
                } else {
                    c.releaseOutputBuffer(outIdx, false)
                    if (isEos) {
                        codecOutputDone = true
                        return -1
                    }
                }
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                Log.d("BitPerfectDecoder", "MediaCodec output format: ${c.outputFormat}")
            } else if (codecInputDone && outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                // Keep waiting until EOS arrives
            }
        }
        return 0
    }

    fun seekToMs(positionMs: Long): Boolean {
        val clampedMs = positionMs.coerceAtLeast(0L)
        if (nativeHandle != 0L) {
            val frame = (clampedMs * formatInfo.sampleRateHz.toLong()) / 1000L
            return NativeAudioEngine.decoderSeekFrame(nativeHandle, frame)
        }
        val ex = extractor ?: return false
        val c = codec ?: return false
        return try {
            ex.seekTo(clampedMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            c.flush()
            codecInputDone = false
            codecOutputDone = false
            leftoverBytes = null
            leftoverOffset = 0
            leftoverLength = 0
            true
        } catch (e: Exception) {
            Log.w("BitPerfectDecoder", "Seek failed: ${e.message}")
            false
        }
    }

    override fun close() {
        if (nativeHandle != 0L) {
            try { NativeAudioEngine.decoderClose(nativeHandle) } catch (_: Exception) {}
        }
        try { codec?.stop() } catch (_: Exception) {}
        try { codec?.release() } catch (_: Exception) {}
        try { extractor?.release() } catch (_: Exception) {}
        try { pfd?.close() } catch (_: Exception) {}
    }

    companion object {
        private const val TAG = "BitPerfectDecoder"

        fun open(
            context: Context,
            path: String?,
            uriString: String?,
            title: String,
            artist: String,
            allowDoP: Boolean
        ): BitPerfectFileDecoder? {
            // 1. Try Native C++ Bit-Perfect Decoder first (FLAC / WAV / AIFF / DSF / DFF / MP3)
            val nativeAttempt = tryOpenNative(context, path, uriString, title, artist, allowDoP)
            if (nativeAttempt != null) return nativeAttempt

            // 2. Fallback to Android MediaExtractor + MediaCodec raw PCM (ALAC / AAC / OGG / OPUS / WMA)
            return tryOpenMediaCodec(context, path, uriString, title, artist)
        }

        private fun tryOpenNative(
            context: Context,
            path: String?,
            uriString: String?,
            title: String,
            artist: String,
            allowDoP: Boolean
        ): BitPerfectFileDecoder? {
            var handle = 0L
            if (!path.isNullOrBlank() && File(path).canRead()) {
                handle = NativeAudioEngine.decoderOpenPath(path, allowDoP)
            }
            if (handle == 0L && !uriString.isNullOrBlank()) {
                try {
                    val uri = Uri.parse(uriString)
                    val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    if (pfd != null) {
                        val size = pfd.statSize.coerceAtLeast(0L)
                        val detachedFd = pfd.detachFd() // native ProgressiveReader owns & closes fd
                        handle = NativeAudioEngine.decoderOpenFd(detachedFd, size, allowDoP)
                        if (handle == 0L) {
                            // decoderOpenFd already closed fd via ProgressiveReader destructor
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Native URI open failed: ${e.message}")
                }
            }
            if (handle == 0L) return null

            val info = NativeAudioEngine.decoderGetInfo(handle)
            if (info == null) {
                NativeAudioEngine.decoderClose(handle)
                return null
            }

            val wire = if (info.isDoP) {
                WifiAudioProtocol.WIRE_DOP_S24_IN_S32
            } else {
                WifiAudioProtocol.WIRE_PCM_S32_MSB
            }

            val fmt = AudioFormatInfo(
                codecName = info.codecName,
                sampleRateHz = info.sampleRateHz,
                bitDepth = info.bitDepth,
                channels = info.channels.coerceIn(1, 2),
                bitrateKbps = info.bitrateKbps,
                isDsd = info.isDsd,
                isDoP = info.isDoP,
                dsdRateHz = info.dsdRateHz,
                wireFormat = wire,
                title = title,
                artist = artist,
                captureMode = "DIRECT_FILE"
            )
            Log.i(TAG, "Opened Native Bit-Perfect: ${fmt.codecName} ${fmt.formatRateLabel()} (${info.decoderName})")
            return BitPerfectFileDecoder(
                formatInfo = fmt,
                durationMs = info.durationMs,
                nativeHandle = handle,
                extractor = null,
                codec = null,
                pfd = null
            )
        }

        private fun tryOpenMediaCodec(
            context: Context,
            path: String?,
            uriString: String?,
            title: String,
            artist: String
        ): BitPerfectFileDecoder? {
            val extractor = MediaExtractor()
            var pfd: ParcelFileDescriptor? = null
            try {
                if (!path.isNullOrBlank() && File(path).canRead()) {
                    extractor.setDataSource(path)
                } else if (!uriString.isNullOrBlank()) {
                    pfd = context.contentResolver.openFileDescriptor(Uri.parse(uriString), "r")
                        ?: return null
                    extractor.setDataSource(pfd.fileDescriptor)
                } else {
                    return null
                }

                var audioTrackIndex = -1
                var mediaFormat: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("audio/")) {
                        audioTrackIndex = i
                        mediaFormat = f
                        break
                    }
                }
                if (audioTrackIndex < 0 || mediaFormat == null) {
                    extractor.release()
                    pfd?.close()
                    return null
                }

                extractor.selectTrack(audioTrackIndex)
                val mime = mediaFormat.getString(MediaFormat.KEY_MIME) ?: "audio/mp4a-latm"
                val sampleRate = if (mediaFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    mediaFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else 44100
                val channels = if (mediaFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    mediaFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                } else 2
                val durationUs = if (mediaFormat.containsKey(MediaFormat.KEY_DURATION)) {
                    mediaFormat.getLong(MediaFormat.KEY_DURATION)
                } else 0L
                val bitrateBps = if (mediaFormat.containsKey(MediaFormat.KEY_BIT_RATE)) {
                    mediaFormat.getInteger(MediaFormat.KEY_BIT_RATE)
                } else 0

                val codec = MediaCodec.createDecoderByType(mime)
                // Request highest precision PCM when supported on API 28+
                codec.configure(mediaFormat, null, null, 0)
                codec.start()

                val outFmt = codec.outputFormat
                val pcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
                ) {
                    outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else {
                    AudioFormat.ENCODING_PCM_16BIT
                }

                val (wireFmt, bitDepth) = when (pcmEncoding) {
                    AudioFormat.ENCODING_PCM_FLOAT -> WifiAudioProtocol.WIRE_PCM_F32_LE to 32
                    AudioFormat.ENCODING_PCM_24BIT_PACKED -> WifiAudioProtocol.WIRE_PCM_S24_LE to 24
                    AudioFormat.ENCODING_PCM_32BIT -> WifiAudioProtocol.WIRE_PCM_S32_MSB to 32
                    else -> WifiAudioProtocol.WIRE_PCM_S16_LE to 16
                }

                val codecDisplay = when {
                    mime.contains("alac", ignoreCase = true) -> "ALAC"
                    mime.contains("flac", ignoreCase = true) -> "FLAC"
                    mime.contains("vorbis", ignoreCase = true) -> "OGG"
                    mime.contains("opus", ignoreCase = true) -> "OPUS"
                    mime.contains("mpeg", ignoreCase = true) -> "MP3"
                    mime.contains("mp4a", ignoreCase = true) || mime.contains("aac", ignoreCase = true) -> "AAC"
                    mime.contains("raw", ignoreCase = true) -> "WAV"
                    else -> mime.removePrefix("audio/").uppercase()
                }

                val effectiveBitDepth = if (codecDisplay == "ALAC" && bitDepth < 24 && bitrateBps > 1_500_000) {
                    24
                } else {
                    bitDepth
                }

                val fmtInfo = AudioFormatInfo(
                    codecName = codecDisplay,
                    sampleRateHz = sampleRate,
                    bitDepth = effectiveBitDepth,
                    channels = channels,
                    bitrateKbps = bitrateBps / 1000,
                    isDsd = false,
                    isDoP = false,
                    dsdRateHz = 0,
                    wireFormat = wireFmt,
                    title = title,
                    artist = artist,
                    captureMode = "DIRECT_FILE"
                )
                Log.i(TAG, "Opened MediaCodec Direct PCM: $codecDisplay ${fmtInfo.formatRateLabel()} wire=$wireFmt")
                return BitPerfectFileDecoder(
                    formatInfo = fmtInfo,
                    durationMs = durationUs / 1000L,
                    nativeHandle = 0L,
                    extractor = extractor,
                    codec = codec,
                    pfd = pfd
                )
            } catch (e: Exception) {
                Log.e(TAG, "MediaCodec open failed: ${e.message}")
                try { extractor.release() } catch (_: Exception) {}
                try { pfd?.close() } catch (_: Exception) {}
                return null
            }
        }
    }
}
