package com.wifihires.audio.protocol

import com.wifihires.audio.model.AudioFormatInfo
import com.wifihires.audio.model.DiscoveredReceiver
import com.wifihires.audio.model.OutputBackend
import com.wifihires.audio.model.ReceiverTelemetry
import com.wifihires.audio.model.StreamProfile
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException

object WifiAudioProtocol {
    const val MAGIC: Int = 0x57485241 // "WHRA"
    const val UDP_MAGIC: Int = 0x57485544 // "WHUD"
    const val PORT_DISCOVERY: Int = 49210
    const val PORT_STREAM: Int = 49211
    const val PORT_UDP_LIVE: Int = 49212
    const val PORT_LOCAL_HIRES_BYPASS: Int = 49213
    const val UDP_HEADER_BYTES: Int = 16
    const val MAX_PACKET_BYTES: Int = 2 * 1024 * 1024

    // Packet Types
    const val TYPE_STREAM_HEADER: Int = 1
    const val TYPE_AUDIO_DATA: Int = 2
    const val TYPE_CONTROL: Int = 3
    const val TYPE_RECEIVER_STATUS: Int = 4
    const val TYPE_PING: Int = 5
    const val TYPE_PONG: Int = 6

    // Wire PCM / DoP Formats (must match native_bridge.cpp)
    const val WIRE_PCM_S32_MSB: Int = 1
    const val WIRE_PCM_S24_LE: Int = 2
    const val WIRE_PCM_S16_LE: Int = 3
    const val WIRE_PCM_F32_LE: Int = 4
    const val WIRE_DOP_S24_IN_S32: Int = 5

    // Control Commands
    const val CMD_PAUSE = "PAUSE"
    const val CMD_RESUME = "RESUME"
    const val CMD_STOP = "STOP"
    const val CMD_FLUSH = "FLUSH"
    const val CMD_VOLUME_DB = "VOLUME_DB"
    const val CMD_SET_PROFILE = "SET_PROFILE"
    const val CMD_NOW_PLAYING = "NOW_PLAYING"

    data class Packet(
        val type: Int,
        val seq: Int,
        val timestampUs: Long,
        val payload: ByteArray,
        val length: Int = payload.size
    )

    data class StreamHeaderPayload(
        val format: AudioFormatInfo,
        val senderName: String,
        val targetBufferMs: Int,
        val profile: StreamProfile = StreamProfile.DEFAULT
    ) {
        fun toJsonBytes(): ByteArray {
            val obj = JSONObject().apply {
                put("codec", format.codecName)
                put("sampleRate", format.sampleRateHz)
                put("bitDepth", format.bitDepth)
                put("channels", format.channels)
                put("bitrateKbps", format.bitrateKbps)
                put("isDsd", format.isDsd)
                put("isDoP", format.isDoP)
                put("dsdRateHz", format.dsdRateHz)
                put("wireFormat", format.wireFormat)
                put("title", format.title)
                put("artist", format.artist)
                put("captureMode", format.captureMode)
                put("senderName", senderName)
                put("targetBufferMs", targetBufferMs)
                put("profile", profile.name)
            }
            return obj.toString().toByteArray(Charsets.UTF_8)
        }

        companion object {
            fun fromJsonBytes(bytes: ByteArray, length: Int = bytes.size): StreamHeaderPayload {
                val obj = JSONObject(String(bytes, 0, length, Charsets.UTF_8))
                val fmt = AudioFormatInfo(
                    codecName = obj.optString("codec", "PCM"),
                    sampleRateHz = obj.optInt("sampleRate", 48000).coerceIn(8000, 768000),
                    bitDepth = obj.optInt("bitDepth", 24).coerceIn(8, 32),
                    channels = obj.optInt("channels", 2).coerceIn(1, 2),
                    bitrateKbps = obj.optInt("bitrateKbps", 0),
                    isDsd = obj.optBoolean("isDsd", false),
                    isDoP = obj.optBoolean("isDoP", false),
                    dsdRateHz = obj.optInt("dsdRateHz", 0),
                    wireFormat = obj.optInt("wireFormat", WIRE_PCM_S32_MSB),
                    title = obj.optString("title", ""),
                    artist = obj.optString("artist", ""),
                    captureMode = obj.optString("captureMode", "DIRECT_FILE")
                )
                return StreamHeaderPayload(
                    format = fmt,
                    senderName = obj.optString("senderName", "Máy phát Wi-Fi"),
                    targetBufferMs = obj.optInt("targetBufferMs", 48).coerceIn(4, 500),
                    profile = StreamProfile.fromName(obj.optString("profile", StreamProfile.DEFAULT.name))
                )
            }
        }
    }

    fun encodeProfileControl(profile: StreamProfile): ByteArray {
        val obj = JSONObject().apply {
            put("cmd", CMD_SET_PROFILE)
            put("profile", profile.name)
        }
        return obj.toString().toByteArray(Charsets.UTF_8)
    }

    fun decodeProfileControl(jsonStr: String): StreamProfile? {
        return try {
            val obj = JSONObject(jsonStr)
            if (obj.optString("cmd") == CMD_SET_PROFILE) {
                StreamProfile.fromName(obj.optString("profile", ""))
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun encodeNowPlayingControl(meta: com.wifihires.audio.model.NowPlayingMeta?): ByteArray {
        val obj = JSONObject().apply {
            put("cmd", CMD_NOW_PLAYING)
            put("hasMeta", meta != null)
            if (meta != null) {
                put("title", meta.title)
                put("artist", meta.artist)
                put("album", meta.album)
                put("sourcePackage", meta.sourcePackage)
                put("sourceAppLabel", meta.sourceAppLabel)
                put("rawSpecs", meta.rawSpecs)
                put("sourceCodec", meta.sourceCodec)
                put("sourceSampleRateHz", meta.sourceSampleRateHz)
                put("sourceBitDepth", meta.sourceBitDepth)
                put("sourceBitrateKbps", meta.sourceBitrateKbps)
                put("sourceIsDsd", meta.sourceIsDsd)
                put("sourceDsdRateHz", meta.sourceDsdRateHz)
                put("hasRealFormat", meta.hasRealFormat)
                put("durationMs", meta.durationMs)
                put("isPlaying", meta.isPlaying)
                put("updatedAtMs", meta.updatedAtMs)
            }
        }
        return obj.toString().toByteArray(Charsets.UTF_8)
    }

    fun decodeNowPlayingControl(obj: JSONObject): com.wifihires.audio.model.NowPlayingMeta? {
        if (!obj.optBoolean("hasMeta", false)) return null
        return com.wifihires.audio.model.NowPlayingMeta(
            title = obj.optString("title", ""),
            artist = obj.optString("artist", ""),
            album = obj.optString("album", ""),
            sourcePackage = obj.optString("sourcePackage", ""),
            sourceAppLabel = obj.optString("sourceAppLabel", ""),
            rawSpecs = obj.optString("rawSpecs", ""),
            sourceCodec = obj.optString("sourceCodec", ""),
            sourceSampleRateHz = obj.optInt("sourceSampleRateHz", 0),
            sourceBitDepth = obj.optInt("sourceBitDepth", 0),
            sourceBitrateKbps = obj.optInt("sourceBitrateKbps", 0),
            sourceIsDsd = obj.optBoolean("sourceIsDsd", false),
            sourceDsdRateHz = obj.optInt("sourceDsdRateHz", 0),
            hasRealFormat = obj.optBoolean("hasRealFormat", false),
            durationMs = obj.optLong("durationMs", 0L),
            isPlaying = obj.optBoolean("isPlaying", false),
            updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
        )
    }

    fun encodeVolumeControl(db: Float): ByteArray {
        val obj = JSONObject().apply {
            put("cmd", CMD_VOLUME_DB)
            put("db", db.toDouble())
        }
        return obj.toString().toByteArray(Charsets.UTF_8)
    }

    fun decodeVolumeControl(jsonStr: String): Float? {
        return try {
            val obj = JSONObject(jsonStr)
            if (obj.optString("cmd") == CMD_VOLUME_DB) {
                obj.optDouble("db", 0.0).toFloat()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun encodeReceiverStatus(t: ReceiverTelemetry): ByteArray {
        val rates = JSONArray()
        t.supportedRatesHz.forEach { rates.put(it) }
        val obj = JSONObject().apply {
            put("dacConnected", t.dacConnected)
            put("dacName", t.dacName)
            put("backend", t.backend.name)
            put("lockedRateHz", t.lockedSampleRateHz)
            put("lockedBitDepth", t.lockedBitDepth)
            put("maxRateHz", t.maxSampleRateHz)
            put("maxBitDepth", t.maxBitDepth)
            put("dacChipName", t.dacChipName)
            put("dacSinadDb", t.dacSinadDb)
            put("isBitPerfect", t.isBitPerfect)
            put("isDoP", t.isDoP)
            put("supportsDoP", t.supportsDoP)
            put("supportedRatesHz", rates)
            put("bufferMs", t.bufferMs)
            put("underruns", t.underruns)
            put("peakLevel", t.peakLevel.toDouble())
        }
        return obj.toString().toByteArray(Charsets.UTF_8)
    }

    fun decodeReceiverStatus(bytes: ByteArray, length: Int = bytes.size): ReceiverTelemetry {
        val obj = JSONObject(String(bytes, 0, length, Charsets.UTF_8))
        val ratesArr = obj.optJSONArray("supportedRatesHz")
        val rates = mutableListOf<Int>()
        if (ratesArr != null) {
            for (i in 0 until ratesArr.length()) {
                rates.add(ratesArr.optInt(i))
            }
        }
        val backendName = obj.optString("backend", OutputBackend.IDLE.name)
        val backend = OutputBackend.entries.firstOrNull { it.name == backendName } ?: OutputBackend.IDLE
        return ReceiverTelemetry(
            dacConnected = obj.optBoolean("dacConnected", false),
            dacName = obj.optString("dacName", "USB DAC"),
            backend = backend,
            lockedSampleRateHz = obj.optInt("lockedRateHz", 0),
            lockedBitDepth = obj.optInt("lockedBitDepth", 0),
            maxSampleRateHz = obj.optInt("maxRateHz", 0),
            maxBitDepth = obj.optInt("maxBitDepth", 0),
            dacChipName = obj.optString("dacChipName", ""),
            dacSinadDb = obj.optInt("dacSinadDb", 0),
            isBitPerfect = obj.optBoolean("isBitPerfect", false),
            isDoP = obj.optBoolean("isDoP", false),
            supportsDoP = obj.optBoolean("supportsDoP", false),
            supportedRatesHz = rates,
            bufferMs = obj.optInt("bufferMs", 0),
            underruns = obj.optLong("underruns", 0L),
            peakLevel = obj.optDouble("peakLevel", 0.0).toFloat()
        )
    }

    fun encodeDiscoveryBeacon(
        deviceName: String,
        port: Int,
        dacName: String,
        maxBitDepth: Int,
        maxSampleRateHz: Int,
        supportsDoP: Boolean
    ): ByteArray {
        val obj = JSONObject().apply {
            put("magic", "WHRA_DISCOVERY_V1")
            put("name", deviceName)
            put("port", port)
            put("dacName", dacName)
            put("maxBitDepth", maxBitDepth)
            put("maxSampleRateHz", maxSampleRateHz)
            put("supportsDoP", supportsDoP)
        }
        return obj.toString().toByteArray(Charsets.UTF_8)
    }

    fun decodeDiscoveryBeacon(bytes: ByteArray, length: Int, senderIp: String, nowMs: Long): DiscoveredReceiver? {
        return try {
            val obj = JSONObject(String(bytes, 0, length, Charsets.UTF_8))
            if (obj.optString("magic") != "WHRA_DISCOVERY_V1") return null
            DiscoveredReceiver(
                name = obj.optString("name", "Máy nhận DAC"),
                ip = senderIp,
                port = obj.optInt("port", PORT_STREAM),
                dacName = obj.optString("dacName", "USB DAC"),
                maxBitDepth = obj.optInt("maxBitDepth", 24),
                maxSampleRateHz = obj.optInt("maxSampleRateHz", 192000),
                supportsDoP = obj.optBoolean("supportsDoP", false),
                lastSeenMs = nowMs
            )
        } catch (_: Exception) {
            null
        }
    }

    @Throws(IOException::class)
    fun writePacket(
        out: DataOutputStream,
        type: Int,
        seq: Int,
        timestampUs: Long,
        payload: ByteArray,
        offset: Int = 0,
        length: Int = payload.size
    ) {
        out.writeInt(MAGIC)
        out.writeInt(type)
        out.writeInt(seq)
        out.writeLong(timestampUs)
        out.writeInt(length)
        if (length > 0) {
            out.write(payload, offset, length)
        }
    }

    @Throws(IOException::class)
    fun readPacket(input: DataInputStream, reusableBuffer: ByteArray? = null): Packet {
        val magic = input.readInt()
        if (magic != MAGIC) {
            throw IOException("Invalid WHRA packet magic: 0x${magic.toString(16)}")
        }
        val type = input.readInt()
        val seq = input.readInt()
        val timestampUs = input.readLong()
        val length = input.readInt()
        if (length < 0 || length > MAX_PACKET_BYTES) {
            throw IOException("Invalid WHRA payload length: $length")
        }
        val buf = if (reusableBuffer != null && reusableBuffer.size >= length) {
            reusableBuffer
        } else {
            ByteArray(length)
        }
        if (length > 0) {
            input.readFully(buf, 0, length)
        }
        return Packet(type, seq, timestampUs, buf, length)
    }

    fun bytesPerSample(wireFormat: Int): Int = when (wireFormat) {
        WIRE_PCM_S16_LE -> 2
        WIRE_PCM_S24_LE -> 3
        WIRE_PCM_S32_MSB, WIRE_PCM_F32_LE, WIRE_DOP_S24_IN_S32 -> 4
        else -> 4
    }

    fun computePeakLevel(data: ByteArray, offset: Int, length: Int, wireFormat: Int): Float {
        if (length <= 0) return 0f
        var maxAbs = 0f
        when (wireFormat) {
            WIRE_PCM_S16_LE -> {
                var i = offset
                val end = offset + length - 1
                while (i < end) {
                    val lo = data[i].toInt() and 0xFF
                    val hi = data[i + 1].toInt()
                    val s = (hi shl 8) or lo
                    val norm = kotlin.math.abs(s) / 32768f
                    if (norm > maxAbs) maxAbs = norm
                    i += 16 // stride for low CPU
                }
            }
            WIRE_PCM_F32_LE -> {
                var i = offset
                val end = offset + length - 3
                while (i < end) {
                    val bits = (data[i].toInt() and 0xFF) or
                        ((data[i + 1].toInt() and 0xFF) shl 8) or
                        ((data[i + 2].toInt() and 0xFF) shl 16) or
                        ((data[i + 3].toInt() and 0xFF) shl 24)
                    val f = kotlin.math.abs(Float.fromBits(bits))
                    if (f.isFinite() && f > maxAbs) maxAbs = f.coerceAtMost(1f)
                    i += 32
                }
            }
            WIRE_PCM_S24_LE -> {
                var i = offset
                val end = offset + length - 2
                while (i < end) {
                    val b0 = data[i].toInt() and 0xFF
                    val b1 = data[i + 1].toInt() and 0xFF
                    val b2 = data[i + 2].toInt()
                    val v = (b2 shl 16) or (b1 shl 8) or b0
                    val norm = kotlin.math.abs(v) / 8388608f
                    if (norm > maxAbs) maxAbs = norm
                    i += 24
                }
            }
            WIRE_DOP_S24_IN_S32 -> {
                // DoP carries 1-bit DSD markers in MSB byte; show steady lively indicator
                return 0.65f
            }
            else -> { // WIRE_PCM_S32_MSB
                var i = offset
                val end = offset + length - 3
                while (i < end) {
                    val v = (data[i].toInt() and 0xFF) or
                        ((data[i + 1].toInt() and 0xFF) shl 8) or
                        ((data[i + 2].toInt() and 0xFF) shl 16) or
                        (data[i + 3].toInt() shl 24)
                    val norm = kotlin.math.abs(v.toLong()) / 2147483648f
                    if (norm > maxAbs) maxAbs = norm
                    i += 32
                }
            }
        }
        return maxAbs.coerceIn(0f, 1f)
    }
}
