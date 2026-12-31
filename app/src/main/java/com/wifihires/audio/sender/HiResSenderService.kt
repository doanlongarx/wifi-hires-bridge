package com.wifihires.audio.sender

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.util.Log
import androidx.core.app.NotificationCompat
import com.wifihires.audio.BridgeStateRepository
import com.wifihires.audio.MainActivity
import com.wifihires.audio.NotificationUiHelper
import com.wifihires.audio.R
import com.wifihires.audio.audio.BitPerfectFileDecoder
import com.wifihires.audio.model.AudioTrackItem
import com.wifihires.audio.model.SenderMode
import com.wifihires.audio.model.StreamProfile
import com.wifihires.audio.protocol.AirPlay2LiveEngine
import com.wifihires.audio.protocol.WifiAudioProtocol
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class HiResSenderService : Service() {
    companion object {
        private const val TAG = "HiResSenderService"
        private const val CHANNEL_ID = "wifi_hires_sender"
        private const val CHANNEL_ID_MINIMAL = "wifi_hires_sender_min"
        private const val NOTIF_ID = 1002

        const val ACTION_CONNECT = "com.wifihires.audio.SENDER_CONNECT"
        const val ACTION_DISCONNECT = "com.wifihires.audio.SENDER_DISCONNECT"
        const val ACTION_START_SYSTEM_CAPTURE = "com.wifihires.audio.SENDER_START_SYSTEM"
        const val ACTION_PLAY_TRACK_INDEX = "com.wifihires.audio.SENDER_PLAY_INDEX"
        const val ACTION_PLAY_URI = "com.wifihires.audio.SENDER_PLAY_URI"
        const val ACTION_TOGGLE_PAUSE = "com.wifihires.audio.SENDER_TOGGLE_PAUSE"
        const val ACTION_SEEK_MS = "com.wifihires.audio.SENDER_SEEK_MS"
        const val ACTION_STOP_STREAM = "com.wifihires.audio.SENDER_STOP_STREAM"
        const val ACTION_SET_VOLUME_DB = "com.wifihires.audio.SENDER_SET_VOLUME"
        const val ACTION_SET_PROFILE = "com.wifihires.audio.SENDER_SET_PROFILE"
        const val ACTION_REFRESH_NOTIFICATION = "com.wifihires.audio.SENDER_REFRESH_NOTIF"
        const val ACTION_VOLUME_DOWN = "com.wifihires.audio.SENDER_VOL_DOWN"
        const val ACTION_VOLUME_UP = "com.wifihires.audio.SENDER_VOL_UP"
        const val ACTION_VOLUME_MUTE_TOGGLE = "com.wifihires.audio.SENDER_VOL_MUTE"
        const val ACTION_SET_VOLUME_PCT = "com.wifihires.audio.SENDER_SET_VOL_PCT"
        const val EXTRA_VOL_PCT = "vol_pct"
        const val EXTRA_VOL_MUTED = "vol_muted"

        const val EXTRA_IP = "ip"
        const val EXTRA_PORT = "port"
        const val EXTRA_NAME = "name"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_TRACK_INDEX = "track_index"
        const val EXTRA_TRACK_URI = "track_uri"
        const val EXTRA_SEEK_MS = "seek_ms"
        const val EXTRA_VOLUME_DB = "volume_db"
        const val EXTRA_PROFILE = "profile"

        fun setProfile(context: Context, profile: StreamProfile) {
            val intent = Intent(context, HiResSenderService::class.java).apply {
                action = ACTION_SET_PROFILE
                putExtra(EXTRA_PROFILE, profile.name)
            }
            try { context.startService(intent) } catch (_: Exception) {}
        }

        fun refreshNotification(context: Context) {
            val intent = Intent(context, HiResSenderService::class.java).setAction(ACTION_REFRESH_NOTIFICATION)
            try { context.startService(intent) } catch (_: Exception) {}
        }

        fun connect(context: Context, ip: String, port: Int = WifiAudioProtocol.PORT_STREAM, name: String = "Máy nhận DAC") {
            val intent = Intent(context, HiResSenderService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_IP, ip)
                putExtra(EXTRA_PORT, port)
                putExtra(EXTRA_NAME, name)
            }
            startCompat(context, intent)
        }

        fun disconnect(context: Context) {
            context.startService(Intent(context, HiResSenderService::class.java).setAction(ACTION_DISCONNECT))
        }

        fun startSystemCapture(context: Context, resultCode: Int, data: Intent?) {
            val intent = Intent(context, HiResSenderService::class.java).apply {
                action = ACTION_START_SYSTEM_CAPTURE
                putExtra(EXTRA_RESULT_CODE, resultCode)
                if (data != null) putExtra(EXTRA_RESULT_DATA, data)
            }
            startCompat(context, intent)
        }

        fun playTrackIndex(context: Context, index: Int) {
            val intent = Intent(context, HiResSenderService::class.java).apply {
                action = ACTION_PLAY_TRACK_INDEX
                putExtra(EXTRA_TRACK_INDEX, index)
            }
            startCompat(context, intent)
        }

        fun togglePause(context: Context) {
            context.startService(Intent(context, HiResSenderService::class.java).setAction(ACTION_TOGGLE_PAUSE))
        }

        fun seekToMs(context: Context, posMs: Long) {
            val intent = Intent(context, HiResSenderService::class.java).apply {
                action = ACTION_SEEK_MS
                putExtra(EXTRA_SEEK_MS, posMs)
            }
            context.startService(intent)
        }

        fun stopStream(context: Context) {
            context.startService(Intent(context, HiResSenderService::class.java).setAction(ACTION_STOP_STREAM))
        }

        fun setDacVolumeDb(context: Context, db: Float) {
            val intent = Intent(context, HiResSenderService::class.java).apply {
                action = ACTION_SET_VOLUME_DB
                putExtra(EXTRA_VOLUME_DB, db)
            }
            context.startService(intent)
        }

        fun setVolumePercent(context: Context, percent: Int, muted: Boolean) {
            val intent = Intent(context, HiResSenderService::class.java).apply {
                action = ACTION_SET_VOLUME_PCT
                putExtra(EXTRA_VOL_PCT, percent.coerceIn(0, 100))
                putExtra(EXTRA_VOL_MUTED, muted)
            }
            try { context.startService(intent) } catch (_: Exception) {}
        }

        private fun startCompat(context: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val socketLock = Any()
    @Volatile private var socket: Socket? = null
    @Volatile private var dataOut: DataOutputStream? = null
    @Volatile private var targetIp: String = ""
    @Volatile private var targetPort: Int = WifiAudioProtocol.PORT_STREAM
    @Volatile private var targetName: String = "Máy nhận DAC"

    private var readerThread: Thread? = null
    private var heartbeatThread: Thread? = null
    private var streamThread: Thread? = null
    private var mediaProjection: MediaProjection? = null
    private var systemCapturer: SystemAudioCapturer? = null

    private val connected = AtomicBoolean(false)
    private val streaming = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private val userWantsConnected = AtomicBoolean(false)
    private val userWantsSystemLive = AtomicBoolean(false)
    private val directBypassActive = AtomicBoolean(false)
    private val reconnecting = AtomicBoolean(false)
    private val pendingSeekMs = AtomicLong(-1L)
    private val seqCounter = AtomicInteger(0)
    private val profileSwitchSeq = AtomicInteger(0)
    @Volatile private var activeStreamProfile: StreamProfile? = null
    @Volatile private var lastSystemLiveHeader: WifiAudioProtocol.StreamHeaderPayload? = null
    @Volatile private var localBypassServer: java.net.ServerSocket? = null
    @Volatile private var localBypassClient: Socket? = null
    private var localBypassAcceptThread: Thread? = null
    @Volatile private var savedProjectionCode: Int = Activity.RESULT_CANCELED
    @Volatile private var savedProjectionData: Intent? = null

    private var savedLocalMusicVolume: Int = -1
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        BridgeStateRepository.init(this)
        createNotificationChannel()
        acquireLocks()
        ActiveMediaMetadataWatcher.start(this) { meta ->
            onExternalNowPlayingChanged(meta)
        }
    }

    private fun onExternalNowPlayingChanged(meta: com.wifihires.audio.model.NowPlayingMeta?) {
        // Only merge into live system stream (DIRECT_FILE & DIRECT_HIRES_BYPASS already carry exact native rate/bit!)
        val curTel = BridgeStateRepository.senderTelemetry.value
        if (curTel.isStreaming && curTel.mode == SenderMode.SYSTEM_LIVE) {
            val bypassFmt = curTel.activeFormat?.takeIf { directBypassActive.get() || it.captureMode == "DIRECT_HIRES_BYPASS" }
            if (bypassFmt != null) {
                val updated = if (meta != null) {
                    bypassFmt.copy(
                        title = meta.title.ifBlank { bypassFmt.title },
                        artist = meta.artist.ifBlank { bypassFmt.artist },
                        sourceAppLabel = meta.sourceAppLabel.ifBlank { bypassFmt.sourceAppLabel }
                    )
                } else bypassFmt
                BridgeStateRepository.updateSenderTelemetry { it.copy(activeFormat = updated) }
                val activeProfile = BridgeStateRepository.settings.value.streamProfile
                val titleLabel = updated.title.ifBlank { activeProfile.label }
                updateNotification("$titleLabel · ${updated.tier.badge} · ${updated.codecName} ${updated.formatRateLabel()} -> ${updated.transportRateHz / 1000.0} kHz")
            } else {
                val base = systemCapturer?.activeFormat ?: curTel.activeFormat
                if (base != null) {
                    val merged = ActiveMediaMetadataWatcher.mergeFormatWithNowPlaying(base, meta)
                    BridgeStateRepository.updateSenderTelemetry { it.copy(activeFormat = merged) }
                    val activeProfile = BridgeStateRepository.settings.value.streamProfile
                    val titleLabel = merged.title.ifBlank { activeProfile.label }
                    updateNotification("$titleLabel · ${merged.tier.badge} · ${merged.codecName} ${merged.formatRateLabel()}")
                }
            }
        }
        if (connected.get()) {
            val bytes = WifiAudioProtocol.encodeNowPlayingControl(meta)
            sendControlJson(String(bytes, Charsets.UTF_8))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                startForegroundSafe("Đang kết nối máy nhận DAC...", forMediaProjection = false)
                val ip = intent.getStringExtra(EXTRA_IP)?.trim().orEmpty()
                val port = intent.getIntExtra(EXTRA_PORT, WifiAudioProtocol.PORT_STREAM)
                val name = intent.getStringExtra(EXTRA_NAME) ?: "Máy nhận DAC"
                if (ip.isNotEmpty()) {
                    userWantsConnected.set(true)
                    connectAsync(ip, port, name)
                }
            }
            ACTION_DISCONNECT -> {
                userWantsConnected.set(false)
                userWantsSystemLive.set(false)
                stopActiveStream()
                disconnectSocket()
                stopSelf()
            }
            ACTION_START_SYSTEM_CAPTURE -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val hasProjectionToken = (resultCode == Activity.RESULT_OK && data != null)
                startForegroundSafe(
                    "Đang truyền âm thanh hệ thống thời gian thực...",
                    forMediaProjection = hasProjectionToken
                )
                savedProjectionCode = resultCode
                savedProjectionData = data
                userWantsSystemLive.set(true)
                startSystemLiveStream(resultCode, data)
            }
            ACTION_PLAY_TRACK_INDEX -> {
                startForegroundSafe("Đang truyền nhạc Bit-Perfect qua Wi-Fi...", forMediaProjection = false)
                userWantsSystemLive.set(false)
                val idx = intent.getIntExtra(EXTRA_TRACK_INDEX, -1)
                val tracks = BridgeStateRepository.libraryTracks.value
                if (idx in tracks.indices) {
                    BridgeStateRepository.setCurrentTrackIndex(idx)
                    startFileStream(tracks[idx])
                }
            }
            ACTION_TOGGLE_PAUSE -> {
                if (streaming.get()) {
                    val nowPaused = !paused.get()
                    paused.set(nowPaused)
                    sendControlCommand(if (nowPaused) WifiAudioProtocol.CMD_PAUSE else WifiAudioProtocol.CMD_RESUME)
                    BridgeStateRepository.updateSenderTelemetry { it.copy(isPaused = nowPaused) }
                }
            }
            ACTION_SEEK_MS -> {
                val pos = intent.getLongExtra(EXTRA_SEEK_MS, -1L)
                if (pos >= 0L) {
                    pendingSeekMs.set(pos)
                }
            }
            ACTION_STOP_STREAM -> {
                userWantsSystemLive.set(false)
                stopActiveStream()
                sendControlCommand(WifiAudioProtocol.CMD_STOP)
            }
            ACTION_SET_VOLUME_DB -> {
                val db = intent.getFloatExtra(EXTRA_VOLUME_DB, 0f)
                val pct = NotificationUiHelper.dbToVolumePercent(db)
                applyVolumeChange(percent = pct, muted = pct == 0, fromRemote = false)
            }
            ACTION_VOLUME_DOWN -> {
                val cur = BridgeStateRepository.settings.value
                val base = if (cur.streamMuted) 0 else cur.streamVolumePercent
                val next = (base - NotificationUiHelper.VOLUME_STEP_PCT).coerceAtLeast(0)
                applyVolumeChange(percent = next, muted = next == 0, fromRemote = false)
            }
            ACTION_VOLUME_UP -> {
                val cur = BridgeStateRepository.settings.value
                val base = if (cur.streamMuted) 0 else cur.streamVolumePercent
                val next = (base + NotificationUiHelper.VOLUME_STEP_PCT).coerceAtMost(100)
                applyVolumeChange(percent = next, muted = false, fromRemote = false)
            }
            ACTION_VOLUME_MUTE_TOGGLE -> {
                val cur = BridgeStateRepository.settings.value
                applyVolumeChange(percent = cur.streamVolumePercent, muted = !cur.streamMuted, fromRemote = false)
            }
            ACTION_SET_VOLUME_PCT -> {
                val pct = intent.getIntExtra(EXTRA_VOL_PCT, 100).coerceIn(0, 100)
                val muted = intent.getBooleanExtra(EXTRA_VOL_MUTED, false)
                applyVolumeChange(percent = pct, muted = muted, fromRemote = false)
            }
            ACTION_SET_PROFILE -> {
                val profile = StreamProfile.fromName(intent.getStringExtra(EXTRA_PROFILE))
                applyProfileChange(profile, fromRemote = false)
            }
            ACTION_REFRESH_NOTIFICATION -> {
                refreshActiveNotification()
            }
        }
        return START_STICKY
    }

    private fun applyVolumeChange(percent: Int, muted: Boolean, fromRemote: Boolean) {
        val clamped = percent.coerceIn(0, 100)
        val effectivePct = if (muted) 0 else clamped
        val db = NotificationUiHelper.volumePercentToDb(effectivePct)
        BridgeStateRepository.setStreamVolume(this, clamped, muted)
        Log.i("WifiHiResLatency", "TX_VOL_SET pct=$clamped muted=$muted db=${"%.1f".format(db)} fromRemote=$fromRemote")
        refreshActiveNotification()

        if (!fromRemote) {
            if (connected.get()) {
                val json = String(WifiAudioProtocol.encodeVolumeControl(db), Charsets.UTF_8)
                sendControlJson(json)
            } else {
                // Offline fallback: adjust local music stream volume directly so buttons always respond
                try {
                    val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val targetIdx = ((effectivePct / 100f) * maxVol).toInt().coerceIn(0, maxVol)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, targetIdx, 0)
                } catch (_: Exception) {}
            }
        }
    }

    private fun applyProfileChange(profile: StreamProfile, fromRemote: Boolean) {
        // Compare against activeStreamProfile (NOT BridgeStateRepository, which MainActivity updates first
        // for instant UI highlight — comparing against the repo caused oldProfile == profile and skipped restart!)
        val runningProfile = activeStreamProfile
        val oldRepoProfile = BridgeStateRepository.settings.value.streamProfile
        BridgeStateRepository.setStreamProfile(this, profile)
        BridgeStateRepository.appendLog(
            (if (fromRemote) "Đồng bộ từ máy nhận → " else "Đổi chế độ → ") +
                "${profile.label} (${profile.shortSpec})"
        )
        Log.i(
            "WifiHiResLatency",
            "TX_PROFILE_SET profile=${profile.name} fromRemote=$fromRemote oldRepo=${oldRepoProfile.name} running=${runningProfile?.name} streaming=${streaming.get()} wantLive=${userWantsSystemLive.get()}"
        )
        refreshActiveNotification()

        if (!fromRemote && connected.get()) {
            sendControlJson(String(WifiAudioProtocol.encodeProfileControl(profile), Charsets.UTF_8))
        }

        // If actively streaming SYSTEM_LIVE and the running pipeline uses a different profile,
        // immediately restart it with the new transport / bit-depth / buffer / USB URB ring!
        if (streaming.get() && runningProfile != profile && userWantsSystemLive.get()) {
            val mySwitch = profileSwitchSeq.incrementAndGet()
            Thread({
                // Small guard: if user tapped another mode immediately, skip intermediate restart
                if (mySwitch != profileSwitchSeq.get()) return@Thread
                startSystemLiveStream(savedProjectionCode, savedProjectionData, reuseExistingProjection = true)
            }, "HiResProfileSwitch").start()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        ActiveMediaMetadataWatcher.stop()
        userWantsConnected.set(false)
        userWantsSystemLive.set(false)
        stopActiveStream()
        disconnectSocket()
        super.onDestroy()
    }

    private fun startForegroundSafe(text: String, forMediaProjection: Boolean) {
        val notif = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (forMediaProjection && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else if (forMediaProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            }
            try {
                startForeground(NOTIF_ID, notif, type)
            } catch (_: Exception) {
                startForeground(NOTIF_ID, notif)
            }
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun connectAsync(ip: String, port: Int, name: String) {
        Thread({
            stopActiveStream()
            disconnectSocket()
            targetIp = ip
            targetPort = port
            targetName = name

            BridgeStateRepository.updateSenderTelemetry {
                it.copy(connected = false, targetIp = ip, targetName = name, errorMessage = null)
            }
            BridgeStateRepository.appendLog("Đang kết nối tới $name ($ip:$port)...")

            try {
                val s = Socket()
                s.connect(InetSocketAddress(ip, port), 3500)
                s.tcpNoDelay = true
                s.keepAlive = true
                s.soTimeout = 5000 // detect silent half-open Wi-Fi drop within 5 seconds!
                s.sendBufferSize = 65536
                s.receiveBufferSize = 65536
                try { s.trafficClass = 0xB8 } catch (_: Exception) {} // DSCP EF -> Wi-Fi WMM AC_VO highest priority
                val out = DataOutputStream(BufferedOutputStream(s.getOutputStream(), 65536))
                val inp = DataInputStream(BufferedInputStream(s.getInputStream(), 16384))

                synchronized(socketLock) {
                    socket = s
                    dataOut = out
                }
                connected.set(true)
                reconnecting.set(false)
                acquireLocks()

                BridgeStateRepository.updateSettings(this) { it.copy(preferredReceiverIp = ip) }
                BridgeStateRepository.updateSenderTelemetry {
                    it.copy(connected = true, targetIp = ip, targetName = name, errorMessage = null)
                }
                BridgeStateRepository.appendLog("Đã kết nối Wi-Fi tới $name ($ip)")
                Log.i("WifiHiResLatency", "TX_CONNECTED target=$ip:$port autoResumeLive=${userWantsSystemLive.get()}")
                updateNotification("Đã kết nối $name ($ip)")
                // Immediately push current Hires-DAC / active media metadata to Receiver on connect!
                BridgeStateRepository.nowPlaying.value?.let { np ->
                    sendControlJson(String(WifiAudioProtocol.encodeNowPlayingControl(np), Charsets.UTF_8))
                }

                startTelemetryReader(s, inp)

                // If Wi-Fi blipped while user was streaming System Live, auto-resume seamlessly!
                if (userWantsSystemLive.get() && !streaming.get()) {
                    startSystemLiveStream(savedProjectionCode, savedProjectionData)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Connect failed: ${e.message}")
                BridgeStateRepository.appendLog("Không kết nối được $ip:$port (${e.message})")
                BridgeStateRepository.updateSenderTelemetry {
                    it.copy(connected = false, errorMessage = "Đang tự động kết nối lại $ip:$port...")
                }
                if (userWantsConnected.get()) {
                    scheduleAutoReconnect()
                }
            }
        }, "HiResSenderConnect").start()
    }

    private fun scheduleAutoReconnect() {
        if (!userWantsConnected.get() || targetIp.isBlank()) return
        if (!reconnecting.compareAndSet(false, true)) return
        Thread({
            try {
                var attempt = 0
                while (userWantsConnected.get() && !connected.get()) {
                    attempt++
                    Log.i("WifiHiResLatency", "TX_AUTO_RECONNECT attempt=$attempt target=$targetIp:$targetPort")
                    BridgeStateRepository.updateSenderTelemetry {
                        it.copy(connected = false, errorMessage = "Wi-Fi gián đoạn — đang tự kết nối lại $targetName (lần $attempt)...")
                    }
                    Thread.sleep(1500L)
                    if (!userWantsConnected.get() || connected.get()) break
                    try {
                        val s = Socket()
                        s.connect(InetSocketAddress(targetIp, targetPort), 3000)
                        s.tcpNoDelay = true
                        s.keepAlive = true
                        s.soTimeout = 5000
                        s.sendBufferSize = 65536
                        s.receiveBufferSize = 65536
                        try { s.trafficClass = 0xB8 } catch (_: Exception) {}
                        val out = DataOutputStream(BufferedOutputStream(s.getOutputStream(), 65536))
                        val inp = DataInputStream(BufferedInputStream(s.getInputStream(), 16384))
                        synchronized(socketLock) {
                            socket = s
                            dataOut = out
                        }
                        connected.set(true)
                        acquireLocks()
                        BridgeStateRepository.updateSenderTelemetry {
                            it.copy(connected = true, targetIp = targetIp, targetName = targetName, errorMessage = null)
                        }
                        BridgeStateRepository.appendLog("Đã tự kết nối lại thành công tới $targetName ($targetIp)")
                        Log.i("WifiHiResLatency", "TX_RECONNECTED attempt=$attempt autoResumeLive=${userWantsSystemLive.get()}")
                        updateNotification("Đã kết nối lại $targetName ($targetIp)")
                        startTelemetryReader(s, inp)
                        if (userWantsSystemLive.get()) {
                            startSystemLiveStream(savedProjectionCode, savedProjectionData)
                        }
                        break
                    } catch (_: Exception) {
                        // keep retrying every 1.5s until Wi-Fi / HTC 5G Hub is back
                    }
                }
            } finally {
                reconnecting.set(false)
            }
        }, "HiResAutoReconnect").apply { start() }
    }

    private fun startTelemetryReader(s: Socket, input: DataInputStream) {
        heartbeatThread = Thread({
            try {
                while (connected.get() && !s.isClosed) {
                    sendPing()
                    Thread.sleep(1000L)
                }
            } catch (_: Exception) {
            }
        }, "HiResSenderHeartbeat").apply { start() }

        readerThread = Thread({
            try {
                while (connected.get() && !s.isClosed) {
                    val packet = WifiAudioProtocol.readPacket(input)
                    when (packet.type) {
                        WifiAudioProtocol.TYPE_RECEIVER_STATUS -> {
                            val status = WifiAudioProtocol.decodeReceiverStatus(packet.payload, packet.length)
                            BridgeStateRepository.updateSenderTelemetry {
                                it.copy(remoteTelemetry = status)
                            }
                        }
                        WifiAudioProtocol.TYPE_PONG -> {
                            val rttUs = (System.nanoTime() / 1000L) - packet.timestampUs
                            val rttMs = (rttUs / 1000L).toInt().coerceIn(0, 999)
                            BridgeStateRepository.updateSenderTelemetry {
                                it.copy(rttMs = rttMs)
                            }
                        }
                        WifiAudioProtocol.TYPE_CONTROL -> {
                            val ctrlJson = String(packet.payload, 0, packet.length, Charsets.UTF_8)
                            val remoteProfile = WifiAudioProtocol.decodeProfileControl(ctrlJson)
                            if (remoteProfile != null) {
                                applyProfileChange(remoteProfile, fromRemote = true)
                            }
                            val remoteDb = WifiAudioProtocol.decodeVolumeControl(ctrlJson)
                            if (remoteDb != null) {
                                val pct = NotificationUiHelper.dbToVolumePercent(remoteDb)
                                applyVolumeChange(percent = pct, muted = pct == 0, fromRemote = true)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                if (connected.get()) {
                    Log.w("WifiHiResLatency", "TX_LINK_LOST reason=${e.javaClass.simpleName}:${e.message} willAutoReconnect=${userWantsConnected.get()}")
                    BridgeStateRepository.appendLog("Mất kết nối tới $targetName (${e.javaClass.simpleName}) -> tự nối lại...")
                    stopActiveStream()
                    disconnectSocket()
                    if (userWantsConnected.get()) {
                        scheduleAutoReconnect()
                    }
                }
            }
        }, "HiResSenderTelemetry").apply { start() }
    }

    private fun startSystemLiveStream(
        resultCode: Int,
        data: Intent?,
        reuseExistingProjection: Boolean = false
    ) {
        if (!connected.get()) {
            val savedIp = BridgeStateRepository.settings.value.preferredReceiverIp.trim()
            if (savedIp.isNotEmpty()) {
                savedProjectionCode = resultCode
                savedProjectionData = data
                userWantsConnected.set(true)
                BridgeStateRepository.updateSenderTelemetry {
                    it.copy(errorMessage = "Đang kết nối $savedIp rồi tự phát...")
                }
                if (!reconnecting.get()) {
                    connectAsync(savedIp, targetPort, targetName)
                }
            } else {
                BridgeStateRepository.updateSenderTelemetry {
                    it.copy(errorMessage = "Chưa chọn máy nhận DAC — hãy bấm vào tên máy nhận trước")
                }
            }
            return
        }

        val existingProjection = if (reuseExistingProjection) mediaProjection else null
        stopActiveStream(releaseProjection = existingProjection == null)

        var projection: MediaProjection? = existingProjection
        if (projection == null && resultCode == Activity.RESULT_OK && data != null) {
            try {
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                projection = mpm.getMediaProjection(resultCode, data)
                mediaProjection = projection
            } catch (e: Exception) {
                Log.e("WifiHiResLatency", "TX_GET_PROJECTION_ERR ${e.javaClass.simpleName}: ${e.message}", e)
                BridgeStateRepository.appendLog("Lỗi quyền ghi âm hệ thống: ${e.message}")
                BridgeStateRepository.updateSenderTelemetry {
                    it.copy(
                        isStreaming = false,
                        errorMessage = "Lỗi MediaProjection: ${e.message}"
                    )
                }
                return
            }
        }

        val settings = BridgeStateRepository.settings.value
        val activeProfile = settings.streamProfile
        val capturer = SystemAudioCapturer()
        val ok = capturer.start(
            mediaProjection = projection,
            requestedSampleRateHz = settings.systemCaptureRateHz,
            preferRootCapture = settings.useRootSystemCapture,
            preferHighBitFloat = activeProfile.preferHighBitCapture,
            prefer24BitPacked = activeProfile.prefer24BitUdp
        )

        if (!ok) {
            BridgeStateRepository.updateSenderTelemetry {
                it.copy(
                    isStreaming = false,
                    errorMessage = "Không thể bắt âm thanh hệ thống (Cần Android 10+ hoặc Root)"
                )
            }
            try { projection?.stop() } catch (_: Exception) {}
            mediaProjection = null
            activeStreamProfile = null
            return
        }

        systemCapturer = capturer
        activeStreamProfile = activeProfile
        streaming.set(true)
        paused.set(false)

        if (settings.muteLocalSpeakerWhenStreaming && !capturer.backendLabel.contains("REMOTE_SUBMIX")) {
            muteLocalSpeaker()
        }

        val liveMeta = BridgeStateRepository.nowPlaying.value
        // Wire StreamHeaderPayload & local pacer MUST use the true captured PCM format (e.g. 48 kHz Float32).
        // Never let NowPlayingMeta (song's 44.1 / 96 / 192 kHz label) overwrite the transport sample rate!
        val transportFmt = capturer.activeFormat.let { raw ->
            if (liveMeta != null) {
                raw.copy(
                    title = liveMeta.title.ifBlank { raw.title },
                    artist = liveMeta.artist.ifBlank { raw.artist },
                    sourceAppLabel = liveMeta.sourceAppLabel.ifBlank { raw.sourceAppLabel }
                )
            } else {
                raw
            }
        }
        val displayFmt = ActiveMediaMetadataWatcher.mergeFormatWithNowPlaying(capturer.activeFormat, liveMeta)
        val header = WifiAudioProtocol.StreamHeaderPayload(
            format = transportFmt,
            senderName = BridgeStateRepository.deviceDisplayName(),
            targetBufferMs = activeProfile.targetLatencyMs,
            profile = activeProfile
        )

        BridgeStateRepository.updateSenderTelemetry {
            it.copy(
                isStreaming = true,
                isPaused = false,
                mode = SenderMode.SYSTEM_LIVE,
                activeFormat = displayFmt,
                captureBackendLabel = "${activeProfile.label} · ${capturer.backendLabel}",
                positionMs = 0L,
                durationMs = 0L,
                errorMessage = null
            )
        }
        val notifLabel = if (displayFmt.title.isNotBlank() && displayFmt.title != "Âm thanh toàn hệ thống (Live)") {
            "${displayFmt.title} · ${displayFmt.tier.badge} · ${displayFmt.codecName} ${displayFmt.formatRateLabel()}"
        } else {
            "${activeProfile.label} (${activeProfile.shortSpec}) → $targetName"
        }
        updateNotification(notifLabel)

        val fmt = transportFmt
        val useTcpBitExact = activeProfile.useTcpForLive || (fmt.wireFormat == WifiAudioProtocol.WIRE_PCM_F32_LE)
        lastSystemLiveHeader = header
        if (activeProfile == StreamProfile.AUDIOPHILE_MASTER) {
            startLocalBypassServer()
        } else {
            stopLocalBypassServer()
        }

        streamThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            sendHeader(header)
            val udpSock = if (!useTcpBitExact) {
                try {
                    DatagramSocket().apply {
                        sendBufferSize = 32768
                        receiveBufferSize = 16384
                        soTimeout = 250
                        try { trafficClass = 0xB8 } catch (_: Exception) {} // DSCP EF -> Wi-Fi WMM AC_VO highest priority
                    }
                } catch (_: Exception) { null }
            } else null
            val udpDestAddr = try { InetAddress.getByName(targetIp) } catch (_: Exception) { null }
            val udpSendLock = Any()

            // AirPlay-2 style 256-packet (~1.0s) ring cache for instant Selective NACK Retransmit!
            val histMask = 255
            val histSeq = IntArray(256) { -1 }
            val histBuf = Array(256) { ByteArray(AirPlay2LiveEngine.HEADER_BYTES + 2048) }
            val histLen = IntArray(256)
            val nackRetransmitCount = AtomicLong(0L)

            // NACK listener thread on the same UDP socket (retransmits missing packets in < 0.5ms!)
            val nackThread = if (udpSock != null && udpDestAddr != null) {
                Thread({
                    Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                    val rxBuf = ByteArray(256)
                    val rxPkt = DatagramPacket(rxBuf, rxBuf.size)
                    while (streaming.get() && connected.get() && !udpSock.isClosed) {
                        try {
                            rxPkt.length = rxBuf.size
                            udpSock.receive(rxPkt)
                            val missing = AirPlay2LiveEngine.parseNackPacket(rxBuf, rxPkt.length) ?: continue
                            for (mSeq in missing) {
                                val slot = mSeq and histMask
                                if (histSeq[slot] == mSeq && histLen[slot] > 0) {
                                    val copyLen = histLen[slot]
                                    val pkt = DatagramPacket(histBuf[slot], copyLen, udpDestAddr, WifiAudioProtocol.PORT_UDP_LIVE)
                                    synchronized(udpSendLock) {
                                        udpSock.send(pkt)
                                    }
                                    nackRetransmitCount.incrementAndGet()
                                }
                            }
                        } catch (_: java.net.SocketTimeoutException) {
                        } catch (_: Exception) {
                            break
                        }
                    }
                }, "HiResNackResponder").apply { start() }
            } else null

            val chunkBuf = ByteArray(2048)
            val fecParityBuf = ByteArray(2048)
            val fecWireBuf = ByteArray(AirPlay2LiveEngine.HEADER_BYTES + 2048)
            val fecPacket = if (udpDestAddr != null) {
                DatagramPacket(fecWireBuf, fecWireBuf.size, udpDestAddr, WifiAudioProtocol.PORT_UDP_LIVE)
            } else null

            val bytesPerFrame = WifiAudioProtocol.bytesPerSample(fmt.wireFormat) * fmt.channels
            var bytesInWindow = 0L
            var windowStartMs = System.currentTimeMillis()
            var lastDiagLogMs = System.currentTimeMillis()
            var readTimeNsAcc = 0L
            var sendTimeNsAcc = 0L
            var chunksInDiag = 0
            var peakSmooth = 0f
            var paceOriginNs = System.nanoTime()
            var framesSinceOrigin = 0L
            var liveSeq = 0
            var fecGroupLen = 0
            var fecGroupCount = 0
            var fecBaseSeq = 0

            Log.i(
                "WifiHiResLatency",
                "TX_START profile=${activeProfile.name} transport=${if (useTcpBitExact) "TCP_BITEXACT" else "AP2_UDP_FEC"} rate=${fmt.sampleRateHz}Hz targetLatencyMs=${activeProfile.targetLatencyMs} backend=${capturer.backendLabel}"
            )

            try {
                while (streaming.get() && connected.get()) {
                    if (paused.get()) {
                        Thread.sleep(10)
                        paceOriginNs = System.nanoTime()
                        framesSinceOrigin = 0L
                        continue
                    }
                    val t0 = System.nanoTime()
                    // 192 frames @ 48kHz = 4.0ms = 768 bytes -> fits inside 1 single Wi-Fi UDP frame!
                    // NEVER Thread.sleep() during live audio: AudioRecord(READ_BLOCKING) is paced by r_submix itself!
                    // Sleeping here caused AudioRecord buffer overruns (avgReadMs=0.05ms) & dropped 21.3ms blocks!
                    val n = capturer.readChunk(chunkBuf, framesRequested = 192)
                    val t1 = System.nanoTime()
                    if (n <= 0) {
                        Thread.sleep(1)
                        continue
                    }
                    // When Hires-DAC is actively streaming raw native Hi-Res (96/192/384 kHz) via
                    // localhost bypass (127.0.0.1:49213), drop AudioPlaybackCapture frames so the
                    // DAC receives 100% pure unresampled Hi-Res without double-audio!
                    if (directBypassActive.get()) {
                        paceOriginNs = System.nanoTime()
                        framesSinceOrigin = 0L
                        continue
                    }

                    // Only guard against extreme standby runaway (> 2x real-time when completely silent)
                    val gotFrames = (n / bytesPerFrame).toLong()
                    framesSinceOrigin += gotFrames
                    val audioNs = (framesSinceOrigin * 1_000_000_000L) / fmt.sampleRateHz.toLong()
                    val wallNs = System.nanoTime() - paceOriginNs
                    if (wallNs - audioNs > 40_000_000L) {
                        paceOriginNs = System.nanoTime()
                        framesSinceOrigin = 0L
                    } else if (audioNs - wallNs > 100_000_000L) {
                        // Extreme >100ms ahead runaway (only possible if AudioRecord driver returns non-blocking zeros)
                        Thread.sleep(2)
                    }

                    val tSendStart = System.nanoTime()
                    if (udpSock != null && udpDestAddr != null && n <= 2048) {
                        val seq = liveSeq++
                        val slot = seq and histMask
                        val slotBuf = histBuf[slot]
                        val tsUs = System.nanoTime() / 1000L
                        AirPlay2LiveEngine.writeAudioHeader(slotBuf, seq, n, tsUs)
                        System.arraycopy(chunkBuf, 0, slotBuf, AirPlay2LiveEngine.HEADER_BYTES, n)
                        val wireLen = AirPlay2LiveEngine.HEADER_BYTES + n
                        histLen[slot] = wireLen
                        histSeq[slot] = seq

                        val audioPkt = DatagramPacket(slotBuf, wireLen, udpDestAddr, WifiAudioProtocol.PORT_UDP_LIVE)
                        synchronized(udpSendLock) {
                            udpSock.send(audioPkt)
                        }

                        // Accumulate XOR FEC (4+1): recovers any 1 lost Wi-Fi packet per 16ms group in 0 ms!
                        if (seq % AirPlay2LiveEngine.FEC_GROUP_SIZE == 0) {
                            fecBaseSeq = seq
                            fecGroupLen = n
                            fecGroupCount = 1
                            System.arraycopy(chunkBuf, 0, fecParityBuf, 0, n)
                        } else if (n == fecGroupLen && fecGroupCount > 0) {
                            AirPlay2LiveEngine.xorInto(fecParityBuf, 0, chunkBuf, 0, n)
                            fecGroupCount++
                            if (fecGroupCount == AirPlay2LiveEngine.FEC_GROUP_SIZE && fecPacket != null) {
                                AirPlay2LiveEngine.writeFecHeader(fecWireBuf, fecBaseSeq, n, tsUs)
                                System.arraycopy(fecParityBuf, 0, fecWireBuf, AirPlay2LiveEngine.HEADER_BYTES, n)
                                fecPacket.length = AirPlay2LiveEngine.HEADER_BYTES + n
                                synchronized(udpSendLock) {
                                    udpSock.send(fecPacket)
                                }
                                fecGroupCount = 0
                            }
                        } else {
                            fecGroupCount = 0
                        }
                    } else {
                        sendAudioData(chunkBuf, 0, n)
                    }
                    val t2 = System.nanoTime()

                    readTimeNsAcc += (t1 - t0)
                    sendTimeNsAcc += (t2 - tSendStart)
                    chunksInDiag++
                    bytesInWindow += n

                    val peak = WifiAudioProtocol.computePeakLevel(chunkBuf, 0, n, fmt.wireFormat)
                    peakSmooth = maxOf(peak, peakSmooth * 0.85f)

                    val now = System.currentTimeMillis()
                    if (now - windowStartMs >= 500L) {
                        val elapsed = (now - windowStartMs).coerceAtLeast(1L)
                        val kbps = ((bytesInWindow * 8L) / elapsed).toInt()
                        bytesInWindow = 0L
                        windowStartMs = now
                        BridgeStateRepository.updateSenderTelemetry {
                            it.copy(throughputKbps = kbps, peakLevel = peakSmooth)
                        }
                    }
                    if (now - lastDiagLogMs >= 2000L && chunksInDiag > 0) {
                        lastDiagLogMs = now
                        val avgReadMs = (readTimeNsAcc / chunksInDiag) / 1_000_000.0
                        val avgSendMs = (sendTimeNsAcc / chunksInDiag) / 1_000_000.0
                        val st = BridgeStateRepository.senderTelemetry.value
                        val rmt = st.remoteTelemetry
                        Log.i(
                            "WifiHiResLatency",
                            "TX_STAT mode=${if (useTcpBitExact) "TCP_BITEXACT" else "AP2_UDP"} chunks=$chunksInDiag avgReadMs=${"%.2f".format(avgReadMs)} avgSendMs=${"%.2f".format(avgSendMs)} rttMs=${st.rttMs} kbps=${st.throughputKbps} nackTx=${nackRetransmitCount.get()} peak=${"%.2f".format(peakSmooth)} remoteBufMs=${rmt?.bufferMs ?: -1} remoteDrop=${rmt?.underruns ?: -1}"
                        )
                        readTimeNsAcc = 0L
                        sendTimeNsAcc = 0L
                        chunksInDiag = 0
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "System stream ended: ${e.message}")
            } finally {
                try { udpSock?.close() } catch (_: Exception) {}
                try { nackThread?.interrupt() } catch (_: Exception) {}
                capturer.stop()
                if (Thread.currentThread() === streamThread) {
                    stopLocalBypassServer()
                    activeStreamProfile = null
                    lastSystemLiveHeader = null
                    // Safety: always ensure REMOTE_SUBMIX route is released so OBE speaker works immediately!
                    SystemAudioCapturer.setRemoteSubmixConnected(false)
                    restoreLocalSpeaker()
                    BridgeStateRepository.updateSenderTelemetry {
                        it.copy(isStreaming = false, isPaused = false, peakLevel = 0f, throughputKbps = 0)
                    }
                }
            }
        }, "HiResSystemStream").apply { start() }
    }

    private fun startFileStream(track: AudioTrackItem) {
        if (!connected.get()) {
            BridgeStateRepository.updateSenderTelemetry {
                it.copy(errorMessage = "Chưa kết nối máy nhận DAC! Chọn thiết bị nhận trước.")
            }
            return
        }

        stopActiveStream()
        streaming.set(true)
        paused.set(false)
        pendingSeekMs.set(-1L)

        streamThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val settings = BridgeStateRepository.settings.value
            val remote = BridgeStateRepository.senderTelemetry.value.remoteTelemetry
            val trackDsdRate = track.formatInfo.dsdRateHz
            val neededDopRateHz = if (trackDsdRate > 0) trackDsdRate / 16 else 176400
            val remoteCanLockExactDoP = remote != null &&
                remote.dacConnected &&
                remote.supportsDoP &&
                remote.supportedRatesHz.contains(neededDopRateHz)
            val allowDoP = settings.preferDoPForDsd && track.formatInfo.isDsd && remoteCanLockExactDoP

            val decoder = BitPerfectFileDecoder.open(
                context = this,
                path = track.path,
                uriString = track.uriString,
                title = track.title,
                artist = track.artist,
                allowDoP = allowDoP
            )

            if (decoder == null) {
                BridgeStateRepository.appendLog("Không giải mã được tệp: ${track.title}")
                BridgeStateRepository.updateSenderTelemetry {
                    it.copy(isStreaming = false, errorMessage = "Không mở được tệp nhạc: ${track.title}")
                }
                streaming.set(false)
                return@Thread
            }

            try {
                val fmt = decoder.formatInfo
                val durMs = if (decoder.durationMs > 0) decoder.durationMs else track.durationMs
                val activeProfile = settings.streamProfile
                val header = WifiAudioProtocol.StreamHeaderPayload(
                    format = fmt,
                    senderName = BridgeStateRepository.deviceDisplayName(),
                    targetBufferMs = maxOf(activeProfile.targetLatencyMs, 150),
                    profile = activeProfile
                )
                sendHeader(header)

                BridgeStateRepository.updateSenderTelemetry {
                    it.copy(
                        isStreaming = true,
                        isPaused = false,
                        mode = SenderMode.DIRECT_FILE,
                        activeFormat = fmt,
                        captureBackendLabel = "Bit-Perfect Direct (${fmt.codecName})",
                        positionMs = 0L,
                        durationMs = durMs,
                        errorMessage = null
                    )
                }
                updateNotification("${fmt.tier.badge} · ${track.title} -> $targetName")
                BridgeStateRepository.appendLog(
                    "Phát Bit-Perfect [${fmt.tier.badge}]: ${track.title} (${fmt.codecName} ${fmt.formatRateLabel()})"
                )

                val bytesPerFrame = WifiAudioProtocol.bytesPerSample(fmt.wireFormat) * fmt.channels
                val framesPerChunk = when {
                    fmt.sampleRateHz >= 176400 -> 4096
                    fmt.sampleRateHz >= 88200 -> 2048
                    else -> 1024
                }
                val chunkBuf = ByteArray(framesPerChunk * bytesPerFrame)

                var framesSent = 0L
                var streamOriginNs = System.nanoTime()
                var framesSinceOrigin = 0L
                var bytesInWindow = 0L
                var windowStartMs = System.currentTimeMillis()
                var peakSmooth = 0f

                while (streaming.get() && connected.get()) {
                    val seekTarget = pendingSeekMs.getAndSet(-1L)
                    if (seekTarget >= 0L) {
                        if (decoder.seekToMs(seekTarget)) {
                            sendControlCommand(WifiAudioProtocol.CMD_FLUSH)
                            framesSent = (seekTarget * fmt.sampleRateHz.toLong()) / 1000L
                            streamOriginNs = System.nanoTime()
                            framesSinceOrigin = 0L
                        }
                    }

                    if (paused.get()) {
                        Thread.sleep(20)
                        streamOriginNs = System.nanoTime()
                        framesSinceOrigin = 0L
                        continue
                    }

                    val n = decoder.readChunk(chunkBuf, framesPerChunk)
                    if (n < 0) {
                        // End of track -> auto advance to next track if available!
                        val tracks = BridgeStateRepository.libraryTracks.value
                        val nextIdx = BridgeStateRepository.currentTrackIndex.value + 1
                        if (nextIdx in tracks.indices && streaming.get() && connected.get()) {
                            playTrackIndex(this, nextIdx)
                        }
                        break
                    }
                    if (n == 0) {
                        Thread.sleep(5)
                        continue
                    }

                    sendAudioData(chunkBuf, 0, n)

                    val gotFrames = (n / bytesPerFrame).toLong()
                    framesSent += gotFrames
                    framesSinceOrigin += gotFrames
                    bytesInWindow += n

                    val peak = WifiAudioProtocol.computePeakLevel(chunkBuf, 0, n, fmt.wireFormat)
                    peakSmooth = maxOf(peak, peakSmooth * 0.85f)

                    // Real-time audio clock pacing (stay ~240ms ahead of playback to keep Receiver buffer full with 0 drops)
                    val audioElapsedNs = (framesSinceOrigin * 1_000_000_000L) / fmt.sampleRateHz.toLong()
                    val wallElapsedNs = System.nanoTime() - streamOriginNs
                    val leadNs = audioElapsedNs - wallElapsedNs - 240_000_000L
                    if (leadNs > 4_000_000L) {
                        val sleepMs = (leadNs / 1_000_000L).coerceAtMost(40L)
                        Thread.sleep(sleepMs)
                    }

                    val now = System.currentTimeMillis()
                    if (now - windowStartMs >= 400L) {
                        val elapsed = (now - windowStartMs).coerceAtLeast(1L)
                        val kbps = ((bytesInWindow * 8L) / elapsed).toInt()
                        val posMs = (framesSent * 1000L) / fmt.sampleRateHz.toLong()
                        bytesInWindow = 0L
                        windowStartMs = now
                        BridgeStateRepository.updateSenderTelemetry {
                            it.copy(
                                positionMs = posMs,
                                throughputKbps = kbps,
                                peakLevel = peakSmooth
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "File stream stopped: ${e.message}")
            } finally {
                decoder.close()
                if (Thread.currentThread() === streamThread) {
                    streaming.set(false)
                    BridgeStateRepository.updateSenderTelemetry {
                        it.copy(isStreaming = false, isPaused = false, peakLevel = 0f, throughputKbps = 0)
                    }
                }
            }
        }, "HiResFileStream").apply { start() }
    }

    private fun stopActiveStream(releaseProjection: Boolean = true) {
        stopLocalBypassServer()
        streaming.set(false)
        paused.set(false)
        activeStreamProfile = null
        lastSystemLiveHeader = null
        try { systemCapturer?.stop() } catch (_: Exception) {}
        systemCapturer = null
        if (releaseProjection) {
            try { mediaProjection?.stop() } catch (_: Exception) {}
            mediaProjection = null
        }
        try { streamThread?.interrupt() } catch (_: Exception) {}
        try { streamThread?.join(500) } catch (_: Exception) {}
        streamThread = null
        if (releaseProjection) {
            // Safety: always ensure REMOTE_SUBMIX route is released so OBE speaker works immediately!
            SystemAudioCapturer.setRemoteSubmixConnected(false)
            restoreLocalSpeaker()
            BridgeStateRepository.updateSenderTelemetry {
                it.copy(isStreaming = false, isPaused = false, peakLevel = 0f, throughputKbps = 0)
            }
        }
    }

    /**
     * Localhost-only (127.0.0.1:49213) Bit-Perfect bypass bridge for Audiophile Master mode.
     * Lets Hires-DAC (or any compatible player) stream true unresampled 44.1/96/192/384 kHz PCM
     * straight to the Wi-Fi Receiver USB DAC, completely bypassing Android's 48 kHz AudioFlinger mixer!
     */
    private fun startLocalBypassServer() {
        if (localBypassServer != null) return
        try {
            val ss = java.net.ServerSocket().apply {
                reuseAddress = true
                // Explicitly bind IPv4 127.0.0.1 (InetAddress.getLoopbackAddress() can return IPv6 ::1 on HarmonyOS!)
                bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), WifiAudioProtocol.PORT_LOCAL_HIRES_BYPASS))
            }
            localBypassServer = ss
            Log.i("WifiHiResLatency", "TX_BYPASS_LISTEN port=127.0.0.1:${WifiAudioProtocol.PORT_LOCAL_HIRES_BYPASS}")
            localBypassAcceptThread = Thread({
                try {
                    while (!ss.isClosed && connected.get() && activeStreamProfile == StreamProfile.AUDIOPHILE_MASTER) {
                        val client = try { ss.accept() } catch (_: Exception) { break }
                        val prev = localBypassClient
                        localBypassClient = client
                        if (prev != null && prev !== client) {
                            try { prev.close() } catch (_: Exception) {}
                        }
                        Thread({ handleLocalBypassClient(client) }, "HiResBypassClient").start()
                    }
                } finally {
                    try { ss.close() } catch (_: Exception) {}
                }
            }, "HiResBypassAccept").apply { isDaemon = true; start() }
        } catch (e: Exception) {
            Log.w("WifiHiResLatency", "TX_BYPASS_BIND_ERR ${e.message}")
        }
    }

    private fun stopLocalBypassServer() {
        directBypassActive.set(false)
        try { localBypassClient?.close() } catch (_: Exception) {}
        localBypassClient = null
        try { localBypassServer?.close() } catch (_: Exception) {}
        localBypassServer = null
        try { localBypassAcceptThread?.interrupt() } catch (_: Exception) {}
        localBypassAcceptThread = null
    }

    private fun handleLocalBypassClient(client: Socket) {
        var didSendBypassHeader = false
        try {
            client.tcpNoDelay = true
            client.soTimeout = 4000
            val inp = DataInputStream(BufferedInputStream(client.getInputStream(), 65536))
            var srcRateHz = 0
            var targetWireRateHz = 0
            var wireFormat = WifiAudioProtocol.WIRE_PCM_F32_LE
            var channels = 2
            var bitDepth = 24
            var bytesInWindow = 0L
            var windowStartMs = System.currentTimeMillis()
            var lastDiagMs = System.currentTimeMillis()
            var peakSmooth = 0f
            var chunkCount = 0
            val firDecimator = com.wifihires.audio.audio.AntiAliasDecimator.StreamingFirDecimator()

            while (!client.isClosed && connected.get() && activeStreamProfile == StreamProfile.AUDIOPHILE_MASTER) {
                val pkt = WifiAudioProtocol.readPacket(inp)
                when (pkt.type) {
                    WifiAudioProtocol.TYPE_STREAM_HEADER -> {
                        val incoming = WifiAudioProtocol.StreamHeaderPayload.fromJsonBytes(pkt.payload, pkt.length)
                        val srcFmt = incoming.format
                        srcRateHz = srcFmt.sampleRateHz
                        wireFormat = srcFmt.wireFormat
                        channels = srcFmt.channels.coerceIn(1, 2)
                        bitDepth = srcFmt.bitDepth.coerceIn(16, 32)

                        // Match Receiver DAC best integer-multiple hardware rate cleanly via anti-aliased decimation
                        // (e.g. 192/384 kHz -> 96 kHz, 176.4/352.8 kHz -> 88.2 kHz for DAC-X6, keeping full native rate on UAC2 DACs!)
                        val remote = BridgeStateRepository.senderTelemetry.value.remoteTelemetry
                        val supportedRates = remote?.supportedRatesHz.orEmpty()
                        val dacMaxRate = remote?.maxSampleRateHz?.takeIf { it > 0 }
                            ?: supportedRates.maxOrNull() ?: 0
                        targetWireRateHz = com.wifihires.audio.audio.AntiAliasDecimator.pickBestTargetRate(
                            srcRateHz = srcRateHz,
                            supportedRatesHz = supportedRates,
                            fallbackMaxRateHz = dacMaxRate
                        )
                        val ratio = com.wifihires.audio.audio.AntiAliasDecimator.computeRatio(srcRateHz, targetWireRateHz)

                        val np = BridgeStateRepository.nowPlaying.value
                        val resolvedTitle = srcFmt.title.ifBlank { np?.title.orEmpty() }
                        val resolvedArtist = srcFmt.artist.ifBlank { np?.artist.orEmpty() }
                        val resolvedCodec = srcFmt.codecName.ifBlank { np?.sourceCodec.orEmpty() }.ifBlank { "FLAC" }
                        val wireFmtObj = srcFmt.copy(
                            codecName = resolvedCodec,
                            title = resolvedTitle,
                            artist = resolvedArtist,
                            sampleRateHz = targetWireRateHz,
                            bitDepth = bitDepth,
                            channels = channels,
                            wireFormat = wireFormat,
                            captureMode = "DIRECT_HIRES_BYPASS",
                            transportRateHz = targetWireRateHz,
                            transportBitDepth = bitDepth
                        )
                        val displayFmtObj = srcFmt.copy(
                            codecName = resolvedCodec,
                            title = resolvedTitle,
                            artist = resolvedArtist,
                            sampleRateHz = srcRateHz,
                            bitDepth = bitDepth,
                            channels = channels,
                            wireFormat = wireFormat,
                            captureMode = "DIRECT_HIRES_BYPASS",
                            transportRateHz = targetWireRateHz,
                            transportBitDepth = bitDepth
                        )
                        directBypassActive.set(true)
                        didSendBypassHeader = true
                        firDecimator.reset()
                        sendHeader(
                            WifiAudioProtocol.StreamHeaderPayload(
                                format = wireFmtObj,
                                senderName = BridgeStateRepository.deviceDisplayName(),
                                targetBufferMs = 180,
                                profile = StreamProfile.AUDIOPHILE_MASTER
                            )
                        )
                        BridgeStateRepository.updateSenderTelemetry {
                            it.copy(
                                isStreaming = true,
                                mode = SenderMode.SYSTEM_LIVE,
                                activeFormat = displayFmtObj,
                                captureBackendLabel = "Hires-DAC Bypass (${srcRateHz / 1000.0}→${targetWireRateHz / 1000.0} kHz)"
                            )
                        }
                        BridgeStateRepository.appendLog(
                            "Bypass Hi-Res trực tiếp từ ${srcFmt.sourceAppLabel.ifBlank { "Hires-DAC" }}: ${srcRateHz / 1000.0} kHz -> ${targetWireRateHz / 1000.0} kHz / $bitDepth-bit"
                        )
                        Log.i(
                            "WifiHiResLatency",
                            "TX_BYPASS_START src=${srcRateHz}Hz/${bitDepth}b wire=${targetWireRateHz}Hz dacMax=${dacMaxRate}Hz ratio=$ratio"
                        )
                    }
                    WifiAudioProtocol.TYPE_AUDIO_DATA -> {
                        if (!didSendBypassHeader || !directBypassActive.get()) continue
                        val (outBuf, outLen) = firDecimator.decimate(
                            data = pkt.payload,
                            offset = 0,
                            byteLen = pkt.length,
                            srcRateHz = srcRateHz,
                            hwRateHz = targetWireRateHz,
                            wireFormat = wireFormat,
                            channels = channels
                        )
                        if (outLen > 0) {
                            sendAudioData(outBuf, 0, outLen)
                            bytesInWindow += outLen
                            chunkCount++
                            val peak = WifiAudioProtocol.computePeakLevel(outBuf, 0, outLen, wireFormat)
                            peakSmooth = maxOf(peak, peakSmooth * 0.85f)
                        }
                        val now = System.currentTimeMillis()
                        if (now - windowStartMs >= 500L) {
                            val elapsed = (now - windowStartMs).coerceAtLeast(1L)
                            val kbps = ((bytesInWindow * 8L) / elapsed).toInt()
                            bytesInWindow = 0L
                            windowStartMs = now
                            BridgeStateRepository.updateSenderTelemetry {
                                it.copy(throughputKbps = kbps, peakLevel = peakSmooth)
                            }
                        }
                        if (now - lastDiagMs >= 2000L) {
                            lastDiagMs = now
                            val st = BridgeStateRepository.senderTelemetry.value
                            Log.i(
                                "WifiHiResLatency",
                                "TX_STAT mode=BYPASS_HIRES chunks=$chunkCount srcRate=$srcRateHz wireRate=$targetWireRateHz rttMs=${st.rttMs} kbps=${st.throughputKbps} remoteBufMs=${st.remoteTelemetry?.bufferMs ?: -1} remoteDrop=${st.remoteTelemetry?.underruns ?: -1}"
                            )
                            chunkCount = 0
                        }
                    }
                    WifiAudioProtocol.TYPE_CONTROL -> {
                        val json = String(pkt.payload, 0, pkt.length, Charsets.UTF_8)
                        if (json.contains("STOP")) {
                            break
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.i("WifiHiResLatency", "TX_BYPASS_END reason=${e.javaClass.simpleName}:${e.message}")
        } finally {
            try { client.close() } catch (_: Exception) {}
            if (localBypassClient === client) {
                localBypassClient = null
                directBypassActive.set(false)
                // Seamlessly return to AudioPlaybackCapture so other apps keep streaming!
                val sysHdr = lastSystemLiveHeader
                if (didSendBypassHeader && connected.get() && streaming.get() && sysHdr != null && activeStreamProfile == StreamProfile.AUDIOPHILE_MASTER) {
                    sendHeader(sysHdr)
                    BridgeStateRepository.updateSenderTelemetry {
                        it.copy(
                            activeFormat = sysHdr.format,
                            captureBackendLabel = "${StreamProfile.AUDIOPHILE_MASTER.label} · ${systemCapturer?.backendLabel.orEmpty()}"
                        )
                    }
                    Log.i("WifiHiResLatency", "TX_BYPASS_FALLBACK_TO_SYSTEM_LIVE")
                }
            }
        }
    }

    private fun disconnectSocket() {
        connected.set(false)
        synchronized(socketLock) {
            try { dataOut?.close() } catch (_: Exception) {}
            try { socket?.close() } catch (_: Exception) {}
            dataOut = null
            socket = null
        }
        try { heartbeatThread?.interrupt() } catch (_: Exception) {}
        heartbeatThread = null
        try { readerThread?.interrupt() } catch (_: Exception) {}
        readerThread = null
        releaseLocks()
        BridgeStateRepository.updateSenderTelemetry {
            it.copy(
                connected = false,
                isStreaming = false,
                isPaused = false,
                remoteTelemetry = null,
                peakLevel = 0f,
                throughputKbps = 0
            )
        }
    }

    private fun sendHeader(header: WifiAudioProtocol.StreamHeaderPayload) {
        val bytes = header.toJsonBytes()
        synchronized(socketLock) {
            val out = dataOut ?: return
            try {
                WifiAudioProtocol.writePacket(
                    out = out,
                    type = WifiAudioProtocol.TYPE_STREAM_HEADER,
                    seq = seqCounter.incrementAndGet(),
                    timestampUs = System.nanoTime() / 1000L,
                    payload = bytes
                )
                out.flush()
            } catch (e: Exception) {
                Log.w(TAG, "sendHeader failed: ${e.message}")
            }
        }
    }

    private fun sendAudioData(buf: ByteArray, offset: Int, length: Int) {
        synchronized(socketLock) {
            val out = dataOut ?: return
            WifiAudioProtocol.writePacket(
                out = out,
                type = WifiAudioProtocol.TYPE_AUDIO_DATA,
                seq = seqCounter.incrementAndGet(),
                timestampUs = System.nanoTime() / 1000L,
                payload = buf,
                offset = offset,
                length = length
            )
            out.flush()
        }
    }

    private fun sendControlCommand(cmd: String) {
        val json = JSONObject().put("cmd", cmd).toString()
        sendControlJson(json)
    }

    private fun sendControlJson(json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        Thread({
            synchronized(socketLock) {
                val out = dataOut ?: return@Thread
                try {
                    WifiAudioProtocol.writePacket(
                        out = out,
                        type = WifiAudioProtocol.TYPE_CONTROL,
                        seq = seqCounter.incrementAndGet(),
                        timestampUs = System.nanoTime() / 1000L,
                        payload = bytes
                    )
                    out.flush()
                } catch (_: Exception) {}
            }
        }, "HiResCtrlSend").start()
    }

    private fun sendPing() {
        val ok = synchronized(socketLock) {
            val out = dataOut ?: return
            try {
                WifiAudioProtocol.writePacket(
                    out = out,
                    type = WifiAudioProtocol.TYPE_PING,
                    seq = seqCounter.incrementAndGet(),
                    timestampUs = System.nanoTime() / 1000L,
                    payload = ByteArray(0)
                )
                out.flush()
                true
            } catch (_: Exception) {
                false
            }
        }
        if (!ok && connected.get()) {
            try { socket?.close() } catch (_: Exception) {}
        }
    }

    private fun muteLocalSpeaker() {
        // On Amlogic projectors (AMLAUGESOUND), mute physical AMP via tinymix so digital bus stays full-scale
        try {
            val cards = java.io.File("/proc/asound/cards")
            val isAmlogic = cards.canRead() && cards.readText().contains("AMLAUGESOUND")
            if (isAmlogic && java.io.File("/dev/snd/controlC0").canWrite() && java.io.File("/system/bin/tinymix").exists()) {
                val p = Runtime.getRuntime().exec(arrayOf("/system/bin/tinymix", "1", "1"))
                if (p.waitFor() == 0) {
                    savedLocalMusicVolume = -2
                    return
                }
            }
        } catch (_: Exception) {}
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (savedLocalMusicVolume < 0 && cur > 0) {
                savedLocalMusicVolume = cur
                am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            }
        } catch (_: Exception) {}
    }

    private fun restoreLocalSpeaker() {
        if (savedLocalMusicVolume == -2) {
            try {
                Runtime.getRuntime().exec(arrayOf("/system/bin/tinymix", "1", "0")).waitFor()
            } catch (_: Exception) {}
            savedLocalMusicVolume = -1
            return
        }
        try {
            if (savedLocalMusicVolume >= 0) {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.setStreamVolume(AudioManager.STREAM_MUSIC, savedLocalMusicVolume, 0)
                savedLocalMusicVolume = -1
            }
        } catch (_: Exception) {}
    }

    private fun acquireLocks() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WifiHiResAudio::SenderWake").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {}
        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm.createWifiLock(mode, "WifiHiResAudio::SenderWifi").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {}
    }

    private fun releaseLocks() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) {}
        try { if (wifiLock?.isHeld == true) wifiLock?.release() } catch (_: Exception) {}
        wakeLock = null
        wifiLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Wi-Fi Hi-Res Sender",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)

            val chMin = NotificationChannel(
                CHANNEL_ID_MINIMAL,
                "Wi-Fi Hi-Res Sender (Ẩn nút)",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(chMin)
        }
    }

    @Volatile private var lastNotifText: String = "Sẵn sàng truyền âm thanh Wi-Fi Hi-Res"

    private fun buildNotification(text: String): Notification {
        lastNotifText = text
        val settings = BridgeStateRepository.settings.value
        val showModes = settings.showProfileNotification
        val activeProfile = settings.streamProfile
        val channelId = if (showModes) CHANNEL_ID else CHANNEL_ID_MINIMAL

        return NotificationUiHelper.build(
            context = this,
            channelId = channelId,
            titlePrefix = "Wi-Fi Hi-Res",
            subtitleText = text,
            activeProfile = activeProfile,
            showModes = showModes,
            volumePercent = settings.streamVolumePercent,
            muted = settings.streamMuted,
            serviceClass = HiResSenderService::class.java,
            actionSetProfile = ACTION_SET_PROFILE,
            extraProfile = EXTRA_PROFILE,
            actionVolDown = ACTION_VOLUME_DOWN,
            actionVolUp = ACTION_VOLUME_UP,
            actionMuteToggle = ACTION_VOLUME_MUTE_TOGGLE,
            reqCodeBase = 200
        )
    }

    private fun updateNotification(text: String) {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, buildNotification(text))
        } catch (_: Exception) {}
    }

    private fun refreshActiveNotification() {
        val showModes = BridgeStateRepository.settings.value.showProfileNotification
        val isForegroundActive = connected.get() || streaming.get()
        if (!showModes && !isForegroundActive) {
            try {
                getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
            } catch (_: Exception) {}
            return
        }
        updateNotification(lastNotifText)
    }
}
