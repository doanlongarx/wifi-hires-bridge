package com.wifihires.audio.audio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.wifihires.audio.model.AudioFormatInfo
import com.wifihires.audio.model.AudioTrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object AudioLibraryScanner {
    private val AUDIO_EXTS = setOf(
        "dsf", "dff", "flac", "wav", "aif", "aiff", "alac", "m4a", "mp3", "aac", "ogg", "opus", "wma"
    )

    suspend fun scanDeviceMusic(context: Context): List<AudioTrackItem> = withContext(Dispatchers.IO) {
        val seenPaths = linkedSetOf<String>()
        val tracks = mutableListOf<AudioTrackItem>()

        // 1. Query MediaStore (fast, covers Music/Downloads/etc.)
        try {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DURATION
            )
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.SIZE} > 8192",
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

                var count = 0
                while (cursor.moveToNext() && count < 300) {
                    val id = cursor.getLong(idCol)
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString())
                    val key = path ?: uri.toString()
                    if (!seenPaths.add(key)) continue

                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: path?.substringAfterLast('/')?.substringBeforeLast('.')
                        ?: "Track $id"
                    val artist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        ?: "Unknown Artist"
                    val size = cursor.getLong(sizeCol)
                    val duration = cursor.getLong(durCol)

                    val info = probeAudioFormat(context, path, uri.toString(), title, artist, size, duration)
                    tracks.add(
                        AudioTrackItem(
                            id = "ms_$id",
                            title = title,
                            artist = artist,
                            path = path,
                            uriString = uri.toString(),
                            sizeBytes = size,
                            durationMs = duration,
                            formatInfo = info
                        )
                    )
                    count++
                }
            }
        } catch (_: Exception) {
        }

        // 2. Direct walk common Hi-Res / DSD folders (Android MediaStore often misses .dsf / .dff / USB drives!)
        val rootDirs = mutableListOf<File>()
        try {
            val ext = Environment.getExternalStorageDirectory()
            if (ext != null && ext.exists()) {
                listOf("Music", "Download", "HiRes", "DSD", "Audio", "FLAC").forEach { sub ->
                    val dir = File(ext, sub)
                    if (dir.exists() && dir.isDirectory) rootDirs.add(dir)
                }
            }
            // Scan mounted USB storage drives on Android TV / OBE X7D Pro (/storage/*)
            val storageRoot = File("/storage")
            storageRoot.listFiles()?.forEach { vol ->
                if (vol.isDirectory && vol.name != "self" && vol.name != "emulated" && vol.canRead()) {
                    rootDirs.add(vol)
                }
            }
        } catch (_: Exception) {
        }

        for (dir in rootDirs) {
            walkAudioFiles(dir, 0) { file ->
                if (tracks.size >= 400) return@walkAudioFiles
                if (!seenPaths.add(file.absolutePath)) return@walkAudioFiles
                val title = file.nameWithoutExtension
                val info = probeAudioFormat(context, file.absolutePath, null, title, "Local / USB", file.length(), 0L)
                tracks.add(
                    AudioTrackItem(
                        id = "file_${file.absolutePath.hashCode()}",
                        title = title,
                        artist = file.parentFile?.name ?: "Local Storage",
                        path = file.absolutePath,
                        uriString = null,
                        sizeBytes = file.length(),
                        durationMs = 0L,
                        formatInfo = info
                    )
                )
            }
        }

        // Sort highest quality tier first so DSD / Hi-Res / Lossless shine at the top
        tracks.sortedWith(compareByDescending<AudioTrackItem> { it.formatInfo.tier.level }.thenBy { it.title })
    }

    fun buildTrackFromUri(context: Context, uri: Uri): AudioTrackItem {
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Audio File"
        var sizeBytes = 0L
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0) c.getString(nIdx)?.let { displayName = it }
                    if (sIdx >= 0) sizeBytes = c.getLong(sIdx)
                }
            }
        } catch (_: Exception) {}

        val title = displayName.substringBeforeLast('.')
        val directPath = if (uri.scheme.equals("file", ignoreCase = true)) uri.path else null
        val info = probeAudioFormat(context, directPath, uri.toString(), title, "File mở trực tiếp", sizeBytes, 0L)
        return AudioTrackItem(
            id = "uri_${uri.toString().hashCode()}",
            title = title,
            artist = "File mở trực tiếp",
            path = directPath,
            uriString = uri.toString(),
            sizeBytes = sizeBytes,
            durationMs = 0L,
            formatInfo = info
        )
    }

    private fun walkAudioFiles(dir: File, depth: Int, onFile: (File) -> Unit) {
        if (depth > 4) return
        val files = try { dir.listFiles() } catch (_: Exception) { null } ?: return
        for (f in files) {
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) {
                walkAudioFiles(f, depth + 1, onFile)
            } else if (f.isFile && f.length() > 8192) {
                val ext = f.extension.lowercase()
                if (ext in AUDIO_EXTS) {
                    onFile(f)
                }
            }
        }
    }

    fun probeAudioFormat(
        context: Context,
        path: String?,
        uriString: String?,
        title: String,
        artist: String,
        sizeBytes: Long,
        durationMs: Long
    ): AudioFormatInfo {
        val ext = (path ?: uriString ?: title).substringAfterLast('.', "").lowercase()

        // 1. Try fast native header probe for FLAC / WAV / AIFF / DSF / DFF / MP3
        if (ext in setOf("flac", "wav", "aif", "aiff", "dsf", "dff", "mp3")) {
            val handle = if (!path.isNullOrBlank() && File(path).canRead()) {
                NativeAudioEngine.decoderOpenPath(path, true)
            } else if (!uriString.isNullOrBlank()) {
                try {
                    val pfd = context.contentResolver.openFileDescriptor(Uri.parse(uriString), "r")
                    if (pfd != null) {
                        val sz = pfd.statSize.coerceAtLeast(sizeBytes)
                        NativeAudioEngine.decoderOpenFd(pfd.detachFd(), sz, true)
                    } else 0L
                } catch (_: Exception) { 0L }
            } else 0L

            if (handle != 0L) {
                val info = NativeAudioEngine.decoderGetInfo(handle)
                NativeAudioEngine.decoderClose(handle)
                if (info != null) {
                    return AudioFormatInfo(
                        codecName = info.codecName,
                        sampleRateHz = info.sampleRateHz,
                        bitDepth = info.bitDepth,
                        channels = info.channels.coerceIn(1, 2),
                        bitrateKbps = info.bitrateKbps,
                        isDsd = info.isDsd,
                        isDoP = info.isDoP,
                        dsdRateHz = info.dsdRateHz,
                        title = title,
                        artist = artist
                    )
                }
            }
        }

        // 2. Try MediaExtractor for M4A (ALAC / AAC), OGG, OPUS, WMA
        val ex = MediaExtractor()
        try {
            if (!path.isNullOrBlank() && File(path).canRead()) {
                ex.setDataSource(path)
            } else if (!uriString.isNullOrBlank()) {
                ex.setDataSource(context, Uri.parse(uriString), null)
            }
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    val sr = if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) f.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
                    val ch = if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
                    val durMs = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1000L else durationMs
                    var brKbps = if (f.containsKey(MediaFormat.KEY_BIT_RATE)) f.getInteger(MediaFormat.KEY_BIT_RATE) / 1000 else 0
                    if (brKbps <= 0 && durMs > 0 && sizeBytes > 0) {
                        brKbps = ((sizeBytes * 8L) / durMs).toInt()
                    }
                    val codec = when {
                        mime.contains("alac", true) -> "ALAC"
                        mime.contains("flac", true) -> "FLAC"
                        mime.contains("vorbis", true) -> "OGG"
                        mime.contains("opus", true) -> "OPUS"
                        mime.contains("mpeg", true) -> "MP3"
                        mime.contains("mp4a", true) || mime.contains("aac", true) -> "AAC"
                        else -> ext.uppercase().ifBlank { "PCM" }
                    }
                    val bitDepth = when {
                        codec == "ALAC" && (sr > 48000 || brKbps > 1500) -> 24
                        codec == "FLAC" && (sr > 48000 || brKbps > 1500) -> 24
                        else -> 16
                    }
                    return AudioFormatInfo(
                        codecName = codec,
                        sampleRateHz = sr,
                        bitDepth = bitDepth,
                        channels = ch.coerceIn(1, 2),
                        bitrateKbps = brKbps,
                        title = title,
                        artist = artist
                    )
                }
            }
        } catch (_: Exception) {
        } finally {
            try { ex.release() } catch (_: Exception) {}
        }

        // 3. Fallback heuristic from extension
        val fallbackCodec = when (ext) {
            "dsf", "dff" -> "DSD64"
            "flac" -> "FLAC"
            "wav" -> "WAV"
            "alac" -> "ALAC"
            "mp3" -> "MP3"
            "aac", "m4a" -> "AAC"
            "ogg" -> "OGG"
            else -> "PCM"
        }
        val estBr = if (durationMs > 0 && sizeBytes > 0) ((sizeBytes * 8L) / durationMs).toInt() else 320
        return AudioFormatInfo(
            codecName = fallbackCodec,
            sampleRateHz = if (fallbackCodec.startsWith("DSD")) 176400 else 44100,
            bitDepth = if (fallbackCodec.startsWith("DSD")) 24 else 16,
            channels = 2,
            bitrateKbps = estBr,
            isDsd = fallbackCodec.startsWith("DSD"),
            title = title,
            artist = artist
        )
    }
}
