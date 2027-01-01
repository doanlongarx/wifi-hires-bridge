package com.wifihires.audio.sender

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.wifihires.audio.BridgeStateRepository
import com.wifihires.audio.model.AudioFormatInfo
import com.wifihires.audio.model.NowPlayingMeta
import java.util.Locale

/**
 * Listens to active MediaSessions & Hires-DAC notifications on Android 8+ so WifiHiResAudio
 * displays the exact currently playing song title, artist, and real source audio quality
 * (FLAC / ALAC / WAV / DSD / MP3 / AAC, bit depth, sample rate, bitrate) reported by Hires-DAC
 * or any other music player — and syncs it in real time over Wi-Fi to the DAC Receiver!
 */
class MediaBridgeNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        ActiveMediaMetadataWatcher.onListenerConnected(this)
    }

    override fun onListenerDisconnected() {
        ActiveMediaMetadataWatcher.onListenerDisconnected()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName.orEmpty()
        // Ignore self notifications so WifiHiResAudio never triggers recursive MediaSession polling on P60 Pro
        if (pkg.isEmpty() || pkg.equals(packageName, ignoreCase = true)) return
        if (ActiveMediaMetadataWatcher.isPriorityMusicPackage(pkg)) {
            val extras = sbn.notification?.extras
            val title = extras?.getCharSequence("android.title")?.toString()?.trim().orEmpty()
            val artist = extras?.getCharSequence("android.text")?.toString()?.trim().orEmpty()
            val subText = extras?.getCharSequence("android.subText")?.toString()?.trim().orEmpty()
            if (title.isNotEmpty() || subText.isNotEmpty()) {
                ActiveMediaMetadataWatcher.onNotificationHint(pkg, title, artist, subText)
            }
            ActiveMediaMetadataWatcher.refreshSoon(this)
        } else if (sbn.notification?.extras?.containsKey("android.mediaSession") == true) {
            ActiveMediaMetadataWatcher.refreshSoon(this)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName.orEmpty()
        if (pkg.isEmpty() || pkg.equals(packageName, ignoreCase = true)) return
        if (ActiveMediaMetadataWatcher.isPriorityMusicPackage(pkg) ||
            sbn?.notification?.extras?.containsKey("android.mediaSession") == true
        ) {
            ActiveMediaMetadataWatcher.refreshSoon(this)
        }
    }
}

object ActiveMediaMetadataWatcher {
    private const val TAG = "ActiveMediaWatcher"
    private val PRIORITY_PACKAGES = listOf(
        "com.hifihub.tv",
        "com.sounddac.player"
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var sessionManager: MediaSessionManager? = null
    private val registeredControllers = mutableMapOf<String, Pair<MediaController, MediaController.Callback>>()
    private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private var listenerServiceRef: NotificationListenerService? = null
    @Volatile private var lastNotifHint: NotifHint? = null
    @Volatile private var lastEmittedSig: String = ""
    @Volatile private var onChangeCallback: ((NowPlayingMeta?) -> Unit)? = null
    @Volatile private var cachedHasPerm: Boolean = false
    @Volatile private var lastPermCheckAtMs: Long = 0L
    private var pendingRefreshRunnable: Runnable? = null

    private data class NotifHint(
        val pkg: String,
        val title: String,
        val artist: String,
        val subText: String,
        val tsMs: Long
    )

    fun isPriorityMusicPackage(pkg: String): Boolean {
        return PRIORITY_PACKAGES.any { pkg.equals(it, ignoreCase = true) }
    }

    fun hasNotificationListenerAccess(context: Context): Boolean {
        val cn = ComponentName(context, MediaBridgeNotificationListener::class.java)
        val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        return enabled.split(":").any { entry ->
            ComponentName.unflattenFromString(entry) == cn || entry.contains(cn.flattenToString(), ignoreCase = true)
        }
    }

    fun openNotificationAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { context.startActivity(intent) } catch (_: Exception) {}
    }

    fun start(context: Context, onChanged: (NowPlayingMeta?) -> Unit) {
        val ctx = context.applicationContext
        appContext = ctx
        onChangeCallback = onChanged
        val hasPerm = hasNotificationListenerAccess(ctx)
        BridgeStateRepository.setNotificationAccessGranted(hasPerm)
        mainHandler.post {
            attachSessionListenerIfPossible(ctx)
            pollNow(ctx)
        }
    }

    fun stop() {
        mainHandler.post {
            detachControllers()
            try {
                sessionsListener?.let { sessionManager?.removeOnActiveSessionsChangedListener(it) }
            } catch (_: Exception) {}
            sessionsListener = null
            onChangeCallback = null
        }
    }

    fun onListenerConnected(service: NotificationListenerService) {
        listenerServiceRef = service
        val ctx = service.applicationContext
        appContext = ctx
        BridgeStateRepository.setNotificationAccessGranted(true)
        mainHandler.post {
            attachSessionListenerIfPossible(ctx)
            pollNow(ctx)
        }
    }

    fun onListenerDisconnected() {
        listenerServiceRef = null
        val ctx = appContext
        if (ctx != null) {
            BridgeStateRepository.setNotificationAccessGranted(hasNotificationListenerAccess(ctx))
        }
    }

    fun onNotificationHint(pkg: String, title: String, artist: String, subText: String) {
        lastNotifHint = NotifHint(pkg, title, artist, subText, System.currentTimeMillis())
    }

    fun refreshSoon(context: Context) {
        val ctx = context.applicationContext
        pendingRefreshRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            pendingRefreshRunnable = null
            pollNow(ctx)
        }
        pendingRefreshRunnable = r
        mainHandler.postDelayed(r, 320L)
    }

    fun pollNow(context: Context? = appContext) {
        val ctx = context ?: return
        val nowMs = System.currentTimeMillis()
        val hasPerm = if (listenerServiceRef != null) {
            true
        } else if (nowMs - lastPermCheckAtMs > 5_000L || !cachedHasPerm) {
            lastPermCheckAtMs = nowMs
            hasNotificationListenerAccess(ctx).also { cachedHasPerm = it }
        } else {
            cachedHasPerm
        }
        BridgeStateRepository.setNotificationAccessGranted(hasPerm)
        if (!hasPerm) return

        val msm = sessionManager ?: (ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager).also {
            sessionManager = it
        } ?: return
        val cn = ComponentName(ctx, MediaBridgeNotificationListener::class.java)
        val controllers = try {
            msm.getActiveSessions(cn)
        } catch (e: Exception) {
            Log.w(TAG, "getActiveSessions failed: ${e.message}")
            return
        }
        syncControllerCallbacks(controllers)
        evaluateControllers(controllers)
    }

    private fun attachSessionListenerIfPossible(ctx: Context) {
        if (!hasNotificationListenerAccess(ctx)) return
        val msm = sessionManager ?: (ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager).also {
            sessionManager = it
        } ?: return
        val cn = ComponentName(ctx, MediaBridgeNotificationListener::class.java)
        try {
            sessionsListener?.let { msm.removeOnActiveSessionsChangedListener(it) }
            val listener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
                syncControllerCallbacks(list.orEmpty())
                evaluateControllers(list.orEmpty())
            }
            sessionsListener = listener
            msm.addOnActiveSessionsChangedListener(listener, cn, mainHandler)
        } catch (e: Exception) {
            Log.w(TAG, "addOnActiveSessionsChangedListener failed: ${e.message}")
        }
    }

    private fun syncControllerCallbacks(controllers: List<MediaController>) {
        val activeKeys = controllers.map { it.packageName }.toSet()
        val toRemove = registeredControllers.keys.filterNot { it in activeKeys }
        toRemove.forEach { key ->
            registeredControllers.remove(key)?.let { (ctrl, cb) ->
                try { ctrl.unregisterCallback(cb) } catch (_: Exception) {}
            }
        }
        controllers.forEach { ctrl ->
            val pkg = ctrl.packageName
            if (pkg in registeredControllers) return@forEach
            val cb = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    pollNow(appContext)
                }

                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    pollNow(appContext)
                }
            }
            try {
                ctrl.registerCallback(cb, mainHandler)
                registeredControllers[pkg] = ctrl to cb
            } catch (_: Exception) {}
        }
    }

    private fun detachControllers() {
        registeredControllers.values.forEach { (ctrl, cb) ->
            try { ctrl.unregisterCallback(cb) } catch (_: Exception) {}
        }
        registeredControllers.clear()
    }

    private fun evaluateControllers(controllers: List<MediaController>) {
        // Ignore our own package so we never mirror ourselves
        val candidates = controllers.filter { it.packageName != appContext?.packageName }

        // Priority 1: Hires-DAC / SoundDAC actively playing
        // Priority 2: Any media app actively playing
        // Priority 3: Hires-DAC paused/buffering with real metadata
        // Priority 4: Any media app with metadata
        val picked = candidates.firstOrNull { isPriorityMusicPackage(it.packageName) && isPlayingState(it.playbackState) }
            ?: candidates.firstOrNull { isPlayingState(it.playbackState) }
            ?: candidates.firstOrNull { isPriorityMusicPackage(it.packageName) && hasRealTitle(it.metadata) }
            ?: candidates.firstOrNull { hasRealTitle(it.metadata) }

        val hint = lastNotifHint?.takeIf { System.currentTimeMillis() - it.tsMs < 15 * 60_000L }

        val nextMeta: NowPlayingMeta? = if (picked != null) {
            val md = picked.metadata
            val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
                .ifBlank { md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.trim().orEmpty() }
                .ifBlank { if (hint != null && hint.pkg == picked.packageName) hint.title else "" }
            val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim().orEmpty()
                .ifBlank { if (hint != null && hint.pkg == picked.packageName) hint.artist else "" }
            val album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty()
            val displaySub = md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.trim().orEmpty()
                .ifBlank { if (hint != null && hint.pkg == picked.packageName) hint.subText else "" }
            val durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
            val playing = isPlayingState(picked.playbackState)
            buildMeta(picked.packageName, title, artist, album, displaySub, durationMs, playing)
        } else if (hint != null && hint.title.isNotBlank()) {
            buildMeta(hint.pkg, hint.title, hint.artist, "", hint.subText, 0L, true)
        } else {
            null
        }

        val sig = nextMeta?.let {
            "${it.sourcePackage}|${it.title}|${it.artist}|${it.rawSpecs}|${it.sourceCodec}|${it.sourceSampleRateHz}|${it.sourceBitDepth}|${it.sourceBitrateKbps}|${it.sourceIsDsd}|${it.isPlaying}"
        } ?: "NONE"

        if (sig != lastEmittedSig) {
            lastEmittedSig = sig
            BridgeStateRepository.setNowPlaying(nextMeta)
            if (nextMeta != null) {
                Log.i(TAG, "NOW_PLAYING [${nextMeta.sourcePackage}] '${nextMeta.title}' - '${nextMeta.artist}' specs='${nextMeta.rawSpecs}' -> ${nextMeta.sourceCodec} ${nextMeta.sourceBitDepth}b/${nextMeta.sourceSampleRateHz}Hz ${nextMeta.sourceBitrateKbps}kbps dsd=${nextMeta.sourceIsDsd}")
            }
            onChangeCallback?.invoke(nextMeta)
        }
    }

    private fun isPlayingState(state: PlaybackState?): Boolean {
        val code = state?.state ?: return false
        return code == PlaybackState.STATE_PLAYING || code == PlaybackState.STATE_BUFFERING
    }

    private fun hasRealTitle(md: MediaMetadata?): Boolean {
        val t = md?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
            .ifBlank { md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.trim().orEmpty() }
        return t.isNotBlank() && !t.equals("Chưa phát nhạc", ignoreCase = true)
    }

    private fun buildMeta(
        pkg: String,
        title: String,
        artist: String,
        album: String,
        rawSpecs: String,
        durationMs: Long,
        isPlaying: Boolean
    ): NowPlayingMeta {
        val parsed = parseSpecsSubtitle(rawSpecs)
        val appLabel = when {
            pkg.equals("com.hifihub.tv", true) -> "Hires-DAC"
            pkg.equals("com.sounddac.player", true) -> "SoundDAC"
            pkg.contains("spotify", true) -> "Spotify"
            pkg.contains("youtube.music", true) -> "YouTube Music"
            pkg.contains("smarttube", true) || pkg.contains("teamsmart", true) -> "SmartTube"
            pkg.contains("apple.android.music", true) -> "Apple Music"
            pkg.contains("tidal", true) -> "TIDAL"
            else -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
        return NowPlayingMeta(
            title = title,
            artist = artist,
            album = album,
            sourcePackage = pkg,
            sourceAppLabel = appLabel,
            rawSpecs = rawSpecs,
            sourceCodec = parsed.codecName,
            sourceSampleRateHz = parsed.sampleRateHz,
            sourceBitDepth = parsed.bitDepth,
            sourceBitrateKbps = parsed.bitrateKbps,
            sourceIsDsd = parsed.isDsd,
            sourceDsdRateHz = parsed.dsdRateHz,
            hasRealFormat = parsed.hasRealFormat,
            durationMs = durationMs,
            isPlaying = isPlaying,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    data class ParsedSpecs(
        val codecName: String = "",
        val sampleRateHz: Int = 0,
        val bitDepth: Int = 0,
        val bitrateKbps: Int = 0,
        val isDsd: Boolean = false,
        val dsdRateHz: Int = 0,
        val hasRealFormat: Boolean = false
    )

    private val CODEC_REGEX = Regex("\\b(DSD512|DSD256|DSD128|DSD64|DSF|DFF|FLAC|ALAC|WAV|AIFF|APE|WV|LPCM|PCM|OPUS|VORBIS|OGG|AAC|MP3|WMA|M4A)\\b", RegexOption.IGNORE_CASE)
    private val BIT_DEPTH_REGEX = Regex("(\\d{1,2})\\s*-?\\s*bit\\b", RegexOption.IGNORE_CASE)
    private val KHZ_REGEX = Regex("(\\d+(?:\\.\\d+)?)\\s*kHz\\b", RegexOption.IGNORE_CASE)
    private val MHZ_REGEX = Regex("(\\d+(?:\\.\\d+)?)\\s*MHz\\b", RegexOption.IGNORE_CASE)
    private val KBPS_REGEX = Regex("(\\d[\\d,]*)\\s*kbps\\b", RegexOption.IGNORE_CASE)

    /**
     * Parses Hires-DAC / HiFiHubTV spec strings such as:
     * - "FLAC · 24-bit / 96 kHz · 2840 kbps · USB DAC"
     * - "WAV · 16-bit / 44.1 kHz"
     * - "DSD64 · 2.8 MHz"
     * - "MP3 · 320 kbps"
     */
    fun parseSpecsSubtitle(raw: String): ParsedSpecs {
        val text = raw.trim()
        if (text.isBlank()) return ParsedSpecs()

        val codec = CODEC_REGEX.find(text)?.groupValues?.get(1)?.uppercase(Locale.US).orEmpty()
        val bitDepth = BIT_DEPTH_REGEX.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val khzVal = KHZ_REGEX.find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val mhzVal = MHZ_REGEX.find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val bitrateKbps = KBPS_REGEX.find(text)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: 0

        val isDsd = codec.startsWith("DSD") || codec == "DSF" || codec == "DFF" || (mhzVal != null && mhzVal >= 2.0)
        val dsdRateHz = when {
            codec == "DSD512" -> 44100 * 512
            codec == "DSD256" -> 44100 * 256
            codec == "DSD128" -> 44100 * 128
            codec == "DSD64" -> 44100 * 64
            isDsd && mhzVal != null -> (mhzVal * 1_000_000.0).toInt()
            else -> 0
        }
        val sampleRateHz = when {
            khzVal != null -> (khzVal * 1000.0).toInt()
            isDsd && dsdRateHz >= 11289600 -> 352800
            isDsd && dsdRateHz >= 5644800 -> 176400
            isDsd -> 88200
            else -> 0
        }
        val finalCodec = when {
            codec.isNotBlank() -> codec
            isDsd -> "DSD64"
            else -> ""
        }
        val hasReal = finalCodec.isNotBlank() || sampleRateHz > 0 || bitDepth > 0 || bitrateKbps > 0 || isDsd
        return ParsedSpecs(
            codecName = finalCodec,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
            bitrateKbps = bitrateKbps,
            isDsd = isDsd,
            dsdRateHz = dsdRateHz,
            hasRealFormat = hasReal
        )
    }

    fun mergeFormatWithNowPlaying(base: AudioFormatInfo, meta: NowPlayingMeta?): AudioFormatInfo {
        if (meta == null) return base
        val mergedTitle = meta.title.ifBlank { base.title }
        val mergedArtist = meta.artist.ifBlank { base.artist }
        if (!meta.hasRealFormat) {
            return base.copy(
                title = mergedTitle,
                artist = mergedArtist,
                sourceAppLabel = meta.sourceAppLabel
            )
        }
        val effectiveRate = if (meta.sourceSampleRateHz > 0) meta.sourceSampleRateHz else base.sampleRateHz
        val effectiveBit = when {
            meta.sourceBitDepth > 0 -> meta.sourceBitDepth
            meta.sourceIsDsd -> 1
            else -> base.bitDepth
        }
        return base.copy(
            codecName = meta.sourceCodec.ifBlank { base.codecName },
            sampleRateHz = effectiveRate,
            bitDepth = effectiveBit,
            bitrateKbps = if (meta.sourceBitrateKbps > 0) meta.sourceBitrateKbps else base.bitrateKbps,
            isDsd = meta.sourceIsDsd,
            dsdRateHz = meta.sourceDsdRateHz,
            title = mergedTitle,
            artist = mergedArtist,
            sourceAppLabel = meta.sourceAppLabel,
            sourceSpecsLabel = meta.rawSpecs,
            transportRateHz = base.transportRateHz.takeIf { it > 0 } ?: base.sampleRateHz,
            transportBitDepth = base.transportBitDepth.takeIf { it > 0 } ?: base.bitDepth
        )
    }
}
