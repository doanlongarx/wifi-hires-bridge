package com.wifihires.audio.receiver

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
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
import com.wifihires.audio.model.AudioFormatInfo
import com.wifihires.audio.model.OutputBackend
import com.wifihires.audio.model.StreamProfile
import com.wifihires.audio.protocol.AirPlay2LiveEngine
import com.wifihires.audio.protocol.LanDiscoveryBroadcaster
import com.wifihires.audio.protocol.LiveReorderBuffer
import com.wifihires.audio.protocol.WifiAudioProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class HiResReceiverService : Service() {
    companion object {
        private const val TAG = "HiResReceiverService"
        private const val CHANNEL_ID = "wifi_hires_receiver"
        private const val CHANNEL_ID_MINIMAL = "wifi_hires_receiver_min"
        private const val NOTIF_ID = 1001
        const val ACTION_START = "com.wifihires.audio.RECEIVER_START"
        const val ACTION_STOP = "com.wifihires.audio.RECEIVER_STOP"
        const val ACTION_RESCAN_DAC = "com.wifihires.audio.RECEIVER_RESCAN_DAC"
        const val ACTION_SET_PROFILE = "com.wifihires.audio.RECEIVER_SET_PROFILE"
        const val ACTION_REFRESH_NOTIFICATION = "com.wifihires.audio.RECEIVER_REFRESH_NOTIF"
        const val ACTION_VOLUME_DOWN = "com.wifihires.audio.RECEIVER_VOL_DOWN"
        const val ACTION_VOLUME_UP = "com.wifihires.audio.RECEIVER_VOL_UP"
        const val ACTION_VOLUME_MUTE_TOGGLE = "com.wifihires.audio.RECEIVER_VOL_MUTE"
        const val ACTION_SET_VOLUME_PCT = "com.wifihires.audio.RECEIVER_SET_VOL_PCT"
        const val EXTRA_VOL_PCT = "vol_pct"
        const val EXTRA_VOL_MUTED = "vol_muted"
        const val EXTRA_PROFILE = "profile"

        fun start(context: Context) {
            val intent = Intent(context, HiResReceiverService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, HiResReceiverService::class.java).setAction(ACTION_STOP))
        }

        fun rescanDac(context: Context) {
            context.startService(Intent(context, HiResReceiverService::class.java).setAction(ACTION_RESCAN_DAC))
        }

        fun setProfile(context: Context, profile: StreamProfile) {
            val intent = Intent(context, HiResReceiverService::class.java).apply {
                action = ACTION_SET_PROFILE
                putExtra(EXTRA_PROFILE, profile.name)
            }
            try { context.startService(intent) } catch (_: Exception) {}
        }

        fun refreshNotification(context: Context) {
            val intent = Intent(context, HiResReceiverService::class.java).setAction(ACTION_REFRESH_NOTIFICATION)
            try { context.startService(intent) } catch (_: Exception) {}
        }

        fun setVolumePercent(context: Context, percent: Int, muted: Boolean) {
            val intent = Intent(context, HiResReceiverService::class.java).apply {
                action = ACTION_SET_VOLUME_PCT
                putExtra(EXTRA_VOL_PCT, percent.coerceIn(0, 100))
                putExtra(EXTRA_VOL_MUTED, muted)
            }
            try { context.startService(intent) } catch (_: Exception) {}
        }
    }

    private data class QueuedAudioChunk(
        val data: ByteArray,
        val length: Int,
        val wireFormat: Int,
        val channels: Int,
        val sampleRateHz: Int
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var dacManager: UsbDacOutputManager
    private var broadcaster: LanDiscoveryBroadcaster? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var acceptThread: Thread? = null
    private var udpThread: Thread? = null
    @Volatile private var activeClientSocket: Socket? = null
    @Volatile private var activeOutput: DataOutputStream? = null
    private val activeOutLock = Any()

    private val audioQueue = ArrayBlockingQueue<QueuedAudioChunk>(256)
    private val queuedBytes = AtomicLong(0L)
    private val underrunCount = AtomicLong(0L)
    private val trimmedChunkCount = AtomicLong(0L)
    private val udpRxCount = AtomicLong(0L)
    private val udpLostCount = AtomicLong(0L)
    private val nackSentCount = AtomicLong(0L)
    @Volatile private var livePeakSmooth: Float = 0f
    private val paused = AtomicBoolean(false)
    private val playbackActive = AtomicBoolean(false)
    private val isLiveMode = AtomicBoolean(false)
    private val useTcpLiveMode = AtomicBoolean(false)
    private val targetBufferMs = AtomicInteger(StreamProfile.DEFAULT.targetLatencyMs)
    private val liveReorderBuffer = LiveReorderBuffer(
        targetLatencyMsProvider = { targetBufferMs.get() },
        emaDeadbandMsProvider = { BridgeStateRepository.settings.value.streamProfile.emaDeadbandMs }
    )
    private var playbackThread: Thread? = null

    @Volatile private var currentFormat: AudioFormatInfo? = null
    @Volatile private var transportFormat: AudioFormatInfo? = null
    @Volatile private var lastRemoteNowPlaying: com.wifihires.audio.model.NowPlayingMeta? = null
    @Volatile private var yieldedUsbToOtherApp = false
    private var audioFocusRequest: android.media.AudioFocusRequest? = null
    private lateinit var audioManager: android.media.AudioManager

    private val audioFocusListener = android.media.AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (focusChange == android.media.AudioManager.AUDIOFOCUS_LOSS) {
            if (playbackActive.get() || dacManager.currentBackend != OutputBackend.IDLE) {
                yieldUsbForOtherApp("audioserver_focus_loss", "Ứng dụng khác đang phát âm thanh")
            }
        }
    }

    private val usbYieldReceiver by lazy {
        UsbAudioArbitration.Receiver(packageName) { owner, reason ->
            if (playbackActive.get() || dacManager.currentBackend != OutputBackend.IDLE) {
                yieldUsbForOtherApp(owner, reason)
            }
        }
    }

    private fun yieldUsbForOtherApp(owner: String, reason: String) {
        yieldedUsbToOtherApp = true
        paused.set(true)
        playbackActive.set(false)
        clearAudioQueue()
        liveReorderBuffer.reset()
        dacManager.stopStreamOutput()
        UsbAudioArbitration.abandonAudioFocus(audioManager, audioFocusRequest, audioFocusListener)
        audioFocusRequest = null
        BridgeStateRepository.appendLog("Tự nhường USB DAC cho $owner ($reason)")
        Log.i("WifiHiResLatency", "RX_USB_YIELD owner=$owner reason=$reason")
        updateNotification("Đã nhường USB DAC cho ứng dụng khác")
    }

    override fun onCreate() {
        super.onCreate()
        BridgeStateRepository.init(this)
        createNotificationChannel()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        dacManager = UsbDacOutputManager(this)
        dacManager.startMonitoring()
        UsbAudioArbitration.registerYieldReceiver(this, usbYieldReceiver)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopReceiver()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESCAN_DAC -> {
                dacManager.scanAndAttachUsbDac(requestPermissionIfNeeded = true)
                return START_STICKY
            }
            ACTION_SET_PROFILE -> {
                val profile = StreamProfile.fromName(intent.getStringExtra(EXTRA_PROFILE))
                applyProfileChange(profile, fromRemote = false)
                return START_STICKY
            }
            ACTION_VOLUME_DOWN -> {
                val cur = BridgeStateRepository.settings.value
                val base = if (cur.streamMuted) 0 else cur.streamVolumePercent
                val next = (base - NotificationUiHelper.VOLUME_STEP_PCT).coerceAtLeast(0)
                applyVolumeChange(percent = next, muted = next == 0, fromRemote = false)
                return START_STICKY
            }
            ACTION_VOLUME_UP -> {
                val cur = BridgeStateRepository.settings.value
                val base = if (cur.streamMuted) 0 else cur.streamVolumePercent
                val next = (base + NotificationUiHelper.VOLUME_STEP_PCT).coerceAtMost(100)
                applyVolumeChange(percent = next, muted = false, fromRemote = false)
                return START_STICKY
            }
            ACTION_VOLUME_MUTE_TOGGLE -> {
                val cur = BridgeStateRepository.settings.value
                applyVolumeChange(percent = cur.streamVolumePercent, muted = !cur.streamMuted, fromRemote = false)
                return START_STICKY
            }
            ACTION_SET_VOLUME_PCT -> {
                val pct = intent.getIntExtra(EXTRA_VOL_PCT, 100).coerceIn(0, 100)
                val muted = intent.getBooleanExtra(EXTRA_VOL_MUTED, false)
                applyVolumeChange(percent = pct, muted = muted, fromRemote = false)
                return START_STICKY
            }
            ACTION_REFRESH_NOTIFICATION -> {
                refreshActiveNotification()
                return START_STICKY
            }
            else -> {
                startForeground(NOTIF_ID, buildNotification("Sẵn sàng nhận nhạc Hi-Res -> USB DAC"))
                startReceiver()
                return START_STICKY
            }
        }
    }

    private fun applyVolumeChange(percent: Int, muted: Boolean, fromRemote: Boolean) {
        val clamped = percent.coerceIn(0, 100)
        val effectivePct = if (muted) 0 else clamped
        val db = NotificationUiHelper.volumePercentToDb(effectivePct)
        BridgeStateRepository.setStreamVolume(this, clamped, muted)
        // On USB_UAC_DIRECT, applySoftwareVolumeIfNeeded handles smooth gain (bypassed at 100% bit-perfect!)
        // avoiding double-attenuation on DACs that also expose UAC Feature Unit gain.
        if (dacManager.currentBackend != OutputBackend.USB_UAC_DIRECT) {
            dacManager.setHardwareVolumeDb(db)
            try {
                val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
                val maxVol = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
                val targetIdx = ((effectivePct / 100f) * maxVol).toInt().coerceIn(0, maxVol)
                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, targetIdx, 0)
            } catch (_: Exception) {}
        }
        Log.i("WifiHiResLatency", "RX_VOL_SET pct=$clamped muted=$muted db=${"%.1f".format(db)} fromRemote=$fromRemote")
        refreshActiveNotification()
        if (!fromRemote) {
            sendVolumeControlToSender(db)
        }
    }

    private fun sendVolumeControlToSender(db: Float) {
        val out = activeOutput ?: return
        val payload = WifiAudioProtocol.encodeVolumeControl(db)
        Thread({
            try {
                synchronized(activeOutLock) {
                    WifiAudioProtocol.writePacket(
                        out = out,
                        type = WifiAudioProtocol.TYPE_CONTROL,
                        seq = 0,
                        timestampUs = System.nanoTime() / 1000L,
                        payload = payload
                    )
                    out.flush()
                }
            } catch (_: Exception) {}
        }, "HiResRxVolSend").start()
    }

    private fun applyProfileChange(profile: StreamProfile, fromRemote: Boolean) {
        BridgeStateRepository.setStreamProfile(this, profile)
        // Only update targetBufferMs immediately when idle or when transport matches;
        // otherwise wait for Sender's new TYPE_STREAM_HEADER to switch transport + targetMs + USB ring atomically!
        val sameTransport = !isLiveMode.get() || (profile.useTcpForLive == useTcpLiveMode.get())
        if (!playbackActive.get() || sameTransport) {
            targetBufferMs.set(profile.targetLatencyMs)
        }
        BridgeStateRepository.appendLog(
            (if (fromRemote) "Đồng bộ từ máy phát → " else "Đổi chế độ → ") +
                "${profile.label} (${profile.shortSpec})"
        )
        Log.i("WifiHiResLatency", "RX_PROFILE_SET profile=${profile.name} fromRemote=$fromRemote sameTransport=$sameTransport")
        refreshActiveNotification()

        // Push back to Sender when changed on Receiver UI or Receiver Notification (2-way sync!)
        if (!fromRemote) {
            sendProfileControlToSender(profile)
        }
    }

    private fun sendProfileControlToSender(profile: StreamProfile) {
        val out = activeOutput ?: return
        val payload = WifiAudioProtocol.encodeProfileControl(profile)
        Thread({
            try {
                synchronized(activeOutLock) {
                    WifiAudioProtocol.writePacket(
                        out = out,
                        type = WifiAudioProtocol.TYPE_CONTROL,
                        seq = 0,
                        timestampUs = System.nanoTime() / 1000L,
                        payload = payload
                    )
                    out.flush()
                }
            } catch (_: Exception) {}
        }, "HiResRxCtrlSend").start()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try { unregisterReceiver(usbYieldReceiver) } catch (_: Exception) {}
        UsbAudioArbitration.abandonAudioFocus(audioManager, audioFocusRequest, audioFocusListener)
        audioFocusRequest = null
        stopReceiver()
        dacManager.stopMonitoring()
        scope.cancel()
        super.onDestroy()
    }

    private fun startReceiver() {
        if (!running.compareAndSet(false, true)) return

        acquireLocks()
        BridgeStateRepository.setReceiverRunning(true)
        BridgeStateRepository.appendLog("Receiver đã bật trên cổng TCP ${WifiAudioProtocol.PORT_STREAM}")

        broadcaster = LanDiscoveryBroadcaster(scope) {
            val caps = dacManager.capabilities
            LanDiscoveryBroadcaster.BeaconInfo(
                deviceName = BridgeStateRepository.deviceDisplayName(),
                port = WifiAudioProtocol.PORT_STREAM,
                dacName = dacManager.dacName,
                maxBitDepth = caps?.maxBitDepth ?: 24,
                maxSampleRateHz = caps?.maxSampleRateHz ?: 192000,
                supportsDoP = caps?.supportsDoP == true
            )
        }.also { it.start() }

        startPlaybackThread()
        startUdpFastPathThread()

        acceptThread = Thread({
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(WifiAudioProtocol.PORT_STREAM))
                }
                serverSocket = ss
                while (running.get()) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    // Immediately displace any stale half-open previous client so reconnect succeeds in < 5ms!
                    val prev = activeClientSocket
                    activeClientSocket = client
                    if (prev != null && prev !== client) {
                        try { prev.close() } catch (_: Exception) {}
                    }
                    Thread({
                        handleClientSession(client)
                    }, "HiResReceiverSession").start()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Server loop error: ${e.message}")
                BridgeStateRepository.appendLog("Lỗi mở cổng Receiver: ${e.message}")
            }
        }, "HiResReceiverAccept").apply { start() }
    }

    private fun stopReceiver() {
        if (!running.compareAndSet(true, false)) return
        BridgeStateRepository.setReceiverRunning(false)
        broadcaster?.stop()
        broadcaster = null

        try { activeClientSocket?.close() } catch (_: Exception) {}
        activeClientSocket = null
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        try { udpSocket?.close() } catch (_: Exception) {}
        udpSocket = null
        try { udpThread?.interrupt() } catch (_: Exception) {}
        udpThread = null

        clearAudioQueue()
        playbackActive.set(false)
        try { playbackThread?.interrupt() } catch (_: Exception) {}
        playbackThread = null

        dacManager.stopStreamOutput()
        releaseLocks()

        BridgeStateRepository.updateReceiverTelemetry {
            it.copy(
                senderConnected = false,
                senderIp = "",
                senderName = "",
                activeFormat = null,
                bufferMs = 0,
                peakLevel = 0f
            )
        }
    }

    private fun handleClientSession(socket: Socket) {
        val senderIp = socket.inetAddress?.hostAddress ?: "LAN"
        BridgeStateRepository.appendLog("Kết nối từ máy phát: $senderIp")

        try {
            socket.tcpNoDelay = true
            socket.keepAlive = true
            socket.receiveBufferSize = 65536
            socket.sendBufferSize = 65536
            try { socket.trafficClass = 0xB8 } catch (_: Exception) {}
            socket.soTimeout = 8_000

            val input = DataInputStream(BufferedInputStream(socket.getInputStream(), 65536))
            val outLock = activeOutLock
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 16384))
            activeOutput = output

            BridgeStateRepository.updateReceiverTelemetry {
                it.copy(senderConnected = true, senderIp = senderIp)
            }
            sendStatusPacket(output, outLock)

            var lastStatusSentMs = System.currentTimeMillis()
            var lastDiagLogMs = System.currentTimeMillis()
            var peakSmooth = 0f

            while (running.get() && !socket.isClosed) {
                val packet = WifiAudioProtocol.readPacket(input)
                when (packet.type) {
                    WifiAudioProtocol.TYPE_STREAM_HEADER -> {
                        val header = WifiAudioProtocol.StreamHeaderPayload.fromJsonBytes(packet.payload, packet.length)
                        val rawHeaderFmt = header.format
                        transportFormat = rawHeaderFmt
                        val isDirectBypass = rawHeaderFmt.captureMode == "DIRECT_HIRES_BYPASS"
                        val mergedFmt = if (rawHeaderFmt.captureMode == "SYSTEM_LIVE" && lastRemoteNowPlaying != null) {
                            com.wifihires.audio.sender.ActiveMediaMetadataWatcher.mergeFormatWithNowPlaying(rawHeaderFmt, lastRemoteNowPlaying)
                        } else if (isDirectBypass && lastRemoteNowPlaying != null) {
                            // Never let NowPlayingMeta overwrite true native bypass sampleRateHz/bitDepth!
                            rawHeaderFmt.copy(
                                title = rawHeaderFmt.title.ifBlank { lastRemoteNowPlaying?.title.orEmpty() },
                                artist = rawHeaderFmt.artist.ifBlank { lastRemoteNowPlaying?.artist.orEmpty() },
                                sourceAppLabel = rawHeaderFmt.sourceAppLabel.ifBlank { lastRemoteNowPlaying?.sourceAppLabel.orEmpty() }
                            )
                        } else {
                            rawHeaderFmt
                        }
                        currentFormat = mergedFmt
                        val incomingProfile = header.profile
                        // Sync Receiver profile & notification to match incoming stream header!
                        if (BridgeStateRepository.settings.value.streamProfile != incomingProfile) {
                            BridgeStateRepository.setStreamProfile(this, incomingProfile)
                            refreshActiveNotification()
                        }
                        val live = rawHeaderFmt.captureMode == "SYSTEM_LIVE" || isDirectBypass
                        val tcpLive = live && (isDirectBypass || incomingProfile.useTcpForLive || rawHeaderFmt.wireFormat == WifiAudioProtocol.WIRE_PCM_F32_LE)
                        isLiveMode.set(live)
                        useTcpLiveMode.set(tcpLive)
                        targetBufferMs.set(
                            if (isDirectBypass) header.targetBufferMs.coerceIn(140, 320)
                            else if (tcpLive) header.targetBufferMs.coerceIn(80, 300)
                            else if (live) header.targetBufferMs.coerceIn(12, 120)
                            else header.targetBufferMs.coerceIn(40, 300)
                        )
                        paused.set(false)
                        // Stop playback loop cleanly before reconfiguring USB DAC so URBs never collide (prevents errno=16!)
                        playbackActive.set(false)
                        clearAudioQueue()
                        liveReorderBuffer.reset()
                        liveReorderBuffer.setWireFormat(rawHeaderFmt.wireFormat)
                        rxFirDecimator.reset()
                        underrunCount.set(0L)
                        trimmedChunkCount.set(0L)
                        udpRxCount.set(0L)
                        udpLostCount.set(0L)
                        nackSentCount.set(0L)
                        livePeakSmooth = 0f

                        val preferUsb = BridgeStateRepository.settings.value.preferDirectUsbDac
                        yieldedUsbToOtherApp = false
                        // Notify own apps (Hires-DAC / Sound-DAC / future apps) & standard AudioFocus apps
                        // so whichever app starts playing LAST automatically owns the USB DAC with 0 conflict!
                        if (preferUsb) {
                            UsbAudioArbitration.broadcastClaim(this, "wifi_hires_stream_start")
                        }
                        audioFocusRequest = UsbAudioArbitration.requestAudioFocus(audioManager, audioFocusListener)
                        // Give peer apps (Hires-DAC / Sound-DAC / USB DAC Bridge) clean time to close USB fd before claim
                        try { Thread.sleep(if (preferUsb) 180L else 25L) } catch (_: Exception) {}
                        dacManager.configureStream(
                            sampleRateHz = rawHeaderFmt.sampleRateHz,
                            bitDepth = rawHeaderFmt.bitDepth,
                            channels = rawHeaderFmt.channels,
                            isDoP = rawHeaderFmt.isDoP,
                            preferDirectUsb = preferUsb,
                            lowLatency = live && incomingProfile.lowLatencyUsb
                        )
                        playbackActive.set(true)
                        Log.i(
                            "WifiHiResLatency",
                            "RX_START profile=${incomingProfile.name} mode=${rawHeaderFmt.captureMode} tcpLive=$tcpLive rate=${rawHeaderFmt.sampleRateHz}Hz wire=${rawHeaderFmt.wireFormat} bits=${rawHeaderFmt.bitDepth} targetBufMs=${targetBufferMs.get()} urbRingMs=${dacManager.urbLatencyMs}"
                        )

                        BridgeStateRepository.updateReceiverTelemetry {
                            it.copy(
                                senderConnected = true,
                                senderIp = senderIp,
                                senderName = header.senderName,
                                activeFormat = mergedFmt,
                                underruns = 0L
                            )
                        }
                        val rxTitle = mergedFmt.title.takeIf { it.isNotBlank() && it != "Âm thanh toàn hệ thống (Live)" }
                        updateNotification(
                            (if (rxTitle != null) "$rxTitle · " else "") +
                                "${mergedFmt.tier.badge} · ${mergedFmt.codecName} ${mergedFmt.formatRateLabel()} -> ${dacManager.dacName}"
                        )
                        sendStatusPacket(output, outLock)
                    }

                    WifiAudioProtocol.TYPE_AUDIO_DATA -> {
                        val fmt = transportFormat ?: currentFormat ?: continue
                        val copy = ByteArray(packet.length)
                        System.arraycopy(packet.payload, 0, copy, 0, packet.length)

                        // Compute lightweight peak meter
                        val peak = WifiAudioProtocol.computePeakLevel(copy, 0, copy.size, fmt.wireFormat)
                        peakSmooth = maxOf(peak, peakSmooth * 0.85f)

                        val chunk = QueuedAudioChunk(
                            data = copy,
                            length = copy.size,
                            wireFormat = fmt.wireFormat,
                            channels = fmt.channels,
                            sampleRateHz = fmt.sampleRateHz
                        )

                        if (isLiveMode.get() && !useTcpLiveMode.get()) {
                            enqueueLiveChunk(chunk)
                        } else if (useTcpLiveMode.get()) {
                            // Audiophile Master live TCP: keep lossless PCM intact, only trim oldest if
                            // crystal clock drift or Wi-Fi bursts ever exceed targetMs + 80ms so TCP never stalls!
                            val targetMs = targetBufferMs.get().coerceIn(80, 300)
                            val hardCapMs = targetMs + 80
                            if (estimateBufferMs() >= hardCapMs) {
                                val trimGoalMs = targetMs + 20
                                while (estimateBufferMs() > trimGoalMs) {
                                    val dropped = audioQueue.poll() ?: break
                                    queuedBytes.addAndGet(-dropped.length.toLong()).coerceAtLeast(0L)
                                    trimmedChunkCount.incrementAndGet()
                                }
                            }
                            if (audioQueue.offer(chunk)) {
                                queuedBytes.addAndGet(copy.size.toLong())
                            } else {
                                val dropped = audioQueue.poll()
                                if (dropped != null) {
                                    queuedBytes.addAndGet(-dropped.length.toLong()).coerceAtLeast(0L)
                                    trimmedChunkCount.incrementAndGet()
                                }
                                if (audioQueue.offer(chunk)) {
                                    queuedBytes.addAndGet(copy.size.toLong())
                                }
                            }
                        } else {
                            // Direct Bit-Perfect File TCP: zero trimming, full TCP flow control!
                            if (audioQueue.offer(chunk, 300L, TimeUnit.MILLISECONDS)) {
                                queuedBytes.addAndGet(copy.size.toLong())
                            }
                        }
                    }

                    WifiAudioProtocol.TYPE_CONTROL -> {
                        handleControlJson(String(packet.payload, 0, packet.length, Charsets.UTF_8))
                        sendStatusPacket(output, outLock)
                    }

                    WifiAudioProtocol.TYPE_PING -> {
                        synchronized(outLock) {
                            WifiAudioProtocol.writePacket(
                                out = output,
                                type = WifiAudioProtocol.TYPE_PONG,
                                seq = packet.seq,
                                timestampUs = packet.timestampUs,
                                payload = ByteArray(0)
                            )
                            output.flush()
                        }
                    }
                }

                val now = System.currentTimeMillis()
                if (now - lastStatusSentMs >= 450L) {
                    lastStatusSentMs = now
                    val liveUdp = isLiveMode.get() && !useTcpLiveMode.get()
                    val bufMs = if (liveUdp) liveReorderBuffer.currentBufferMs() else estimateBufferMs()
                    val drops = if (liveUdp) liveReorderBuffer.plcCount else underrunCount.get()
                    val peakToReport = if (liveUdp && liveReorderBuffer.rxAudioCount > 0L) livePeakSmooth else peakSmooth
                    BridgeStateRepository.updateReceiverTelemetry {
                        it.copy(
                            bufferMs = bufMs,
                            underruns = drops,
                            peakLevel = peakToReport
                        )
                    }
                    sendStatusPacket(output, outLock)
                }
                if (now - lastDiagLogMs >= 2000L && playbackActive.get()) {
                    lastDiagLogMs = now
                    val liveUdp = isLiveMode.get() && !useTcpLiveMode.get()
                    val bufMs = if (liveUdp) liveReorderBuffer.currentBufferMs() else estimateBufferMs()
                    val urbMs = dacManager.urbLatencyMs
                    val targetMs = targetBufferMs.get()
                    val peakToReport = if (liveUdp && liveReorderBuffer.rxAudioCount > 0L) livePeakSmooth else peakSmooth
                    if (liveUdp) {
                        Log.i(
                            "WifiHiResLatency",
                            "RX_STAT mode=AP2_UDP bufMs=$bufMs targetMs=$targetMs urbMs=$urbMs rxTotalMs=${bufMs + urbMs} rxAudio=${liveReorderBuffer.rxAudioCount} rxFec=${liveReorderBuffer.rxFecCount} fecRec=${liveReorderBuffer.fecRecoveredCount} nackSent=${nackSentCount.get()} nackRec=${liveReorderBuffer.nackRecoveredCount} asrc=${liveReorderBuffer.asrcAdjustCount} starve=${liveReorderBuffer.starveCount} plc=${liveReorderBuffer.plcCount} resync=${liveReorderBuffer.hardResyncCount} dacRate=${dacManager.activeSampleRateHz} peak=${"%.2f".format(peakToReport)}"
                        )
                    } else {
                        val tcpModeLabel = if (useTcpLiveMode.get()) "TCP_LIVE" else "FILE_TCP"
                        Log.i(
                            "WifiHiResLatency",
                            "RX_STAT mode=$tcpModeLabel bufMs=$bufMs targetMs=$targetMs urbMs=$urbMs rxTotalMs=${bufMs + urbMs} qItems=${audioQueue.size} trim=${trimmedChunkCount.get()} underruns=${underrunCount.get()} dacRate=${dacManager.activeSampleRateHz} peak=${"%.2f".format(peakToReport)}"
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.i(TAG, "Client session ended ($senderIp): ${e.message}")
            BridgeStateRepository.appendLog("Ngắt phiên từ $senderIp")
        } finally {
            try { socket.close() } catch (_: Exception) {}
            // Only tear down playback/DAC if NO newer replacement session has already taken over!
            if (activeClientSocket === socket) {
                activeClientSocket = null
                activeOutput = null
                clearAudioQueue()
                playbackActive.set(false)
                useTcpLiveMode.set(false)
                val wasHoldingUsb = dacManager.currentBackend != OutputBackend.IDLE
                dacManager.stopStreamOutput()
                UsbAudioArbitration.abandonAudioFocus(audioManager, audioFocusRequest, audioFocusListener)
                audioFocusRequest = null
                if (wasHoldingUsb && !yieldedUsbToOtherApp) {
                    UsbAudioArbitration.broadcastRelease(this, "wifi_hires_session_ended")
                }
                currentFormat = null
                transportFormat = null
                BridgeStateRepository.updateReceiverTelemetry {
                    it.copy(
                        senderConnected = false,
                        senderIp = "",
                        activeFormat = null,
                        bufferMs = 0,
                        peakLevel = 0f
                    )
                }
                updateNotification("Sẵn sàng nhận nhạc Hi-Res -> ${dacManager.dacName}")
            }
        }
    }

    private fun handleControlJson(jsonStr: String) {
        try {
            val obj = JSONObject(jsonStr)
            when (obj.optString("cmd")) {
                WifiAudioProtocol.CMD_PAUSE -> {
                    paused.set(true)
                    try { Thread.sleep(15) } catch (_: Exception) {}
                    val wasHoldingUsb = dacManager.currentBackend != OutputBackend.IDLE
                    dacManager.stopStreamOutput()
                    UsbAudioArbitration.abandonAudioFocus(audioManager, audioFocusRequest, audioFocusListener)
                    audioFocusRequest = null
                    if (wasHoldingUsb) {
                        UsbAudioArbitration.broadcastRelease(this, "wifi_hires_paused")
                    }
                }
                WifiAudioProtocol.CMD_RESUME -> {
                    paused.set(false)
                }
                WifiAudioProtocol.CMD_FLUSH -> {
                    clearAudioQueue()
                }
                WifiAudioProtocol.CMD_STOP -> {
                    playbackActive.set(false)
                    clearAudioQueue()
                    try { Thread.sleep(15) } catch (_: Exception) {}
                    val wasHoldingUsb = dacManager.currentBackend != OutputBackend.IDLE
                    dacManager.stopStreamOutput()
                    UsbAudioArbitration.abandonAudioFocus(audioManager, audioFocusRequest, audioFocusListener)
                    audioFocusRequest = null
                    if (wasHoldingUsb) {
                        UsbAudioArbitration.broadcastRelease(this, "wifi_hires_stopped")
                    }
                }
                WifiAudioProtocol.CMD_VOLUME_DB -> {
                    val db = obj.optDouble("db", 0.0).toFloat()
                    val pct = NotificationUiHelper.dbToVolumePercent(db)
                    applyVolumeChange(percent = pct, muted = pct == 0, fromRemote = true)
                }
                WifiAudioProtocol.CMD_SET_PROFILE -> {
                    val p = StreamProfile.fromName(obj.optString("profile", ""))
                    applyProfileChange(p, fromRemote = true)
                }
                WifiAudioProtocol.CMD_NOW_PLAYING -> {
                    val meta = WifiAudioProtocol.decodeNowPlayingControl(obj)
                    lastRemoteNowPlaying = meta
                    BridgeStateRepository.setNowPlaying(meta)
                    val base = transportFormat ?: currentFormat
                    if (base != null && base.captureMode == "SYSTEM_LIVE") {
                        val merged = com.wifihires.audio.sender.ActiveMediaMetadataWatcher.mergeFormatWithNowPlaying(base, meta)
                        currentFormat = merged
                        BridgeStateRepository.updateReceiverTelemetry { it.copy(activeFormat = merged) }
                        val rxTitle = merged.title.takeIf { it.isNotBlank() && it != "Âm thanh toàn hệ thống (Live)" }
                        updateNotification(
                            (if (rxTitle != null) "$rxTitle · " else "") +
                                "${merged.tier.badge} · ${merged.codecName} ${merged.formatRateLabel()} -> ${dacManager.dacName}"
                        )
                    } else if (meta != null && base?.captureMode != "DIRECT_FILE") {
                        val qual = if (meta.rawSpecs.isNotBlank()) " · ${meta.rawSpecs}" else ""
                        updateNotification("${meta.title}$qual")
                    }
                }
            }
        } catch (_: Exception) {}
    }

    private fun sendStatusPacket(output: DataOutputStream, outLock: Any) {
        try {
            val liveUdp = isLiveMode.get() && !useTcpLiveMode.get()
            val bufMs = if (liveUdp) liveReorderBuffer.currentBufferMs() else estimateBufferMs()
            val drops = if (liveUdp) liveReorderBuffer.plcCount else underrunCount.get()
            val telemetry = BridgeStateRepository.receiverTelemetry.value.copy(
                bufferMs = bufMs,
                underruns = drops
            )
            val payload = WifiAudioProtocol.encodeReceiverStatus(telemetry)
            synchronized(outLock) {
                WifiAudioProtocol.writePacket(
                    out = output,
                    type = WifiAudioProtocol.TYPE_RECEIVER_STATUS,
                    seq = 0,
                    timestampUs = System.nanoTime() / 1000L,
                    payload = payload
                )
                output.flush()
            }
        } catch (_: Exception) {}
    }

    private fun enqueueLiveChunk(chunk: QueuedAudioChunk) {
        val targetMs = targetBufferMs.get().coerceIn(4, 120)
        val hardCapMs = maxOf(targetMs + 16, 24)
        if (estimateBufferMs() >= hardCapMs) {
            // Trim stale oldest packets back down to targetMs + 4ms (smooth, no starvation)
            val trimGoalMs = targetMs + 4
            while (estimateBufferMs() > trimGoalMs) {
                val dropped = audioQueue.poll() ?: break
                queuedBytes.addAndGet(-dropped.length.toLong()).coerceAtLeast(0L)
                trimmedChunkCount.incrementAndGet()
            }
        }
        if (audioQueue.offer(chunk)) {
            queuedBytes.addAndGet(chunk.length.toLong())
        } else {
            val dropped = audioQueue.poll()
            if (dropped != null) {
                queuedBytes.addAndGet(-dropped.length.toLong()).coerceAtLeast(0L)
                trimmedChunkCount.incrementAndGet()
            }
            if (audioQueue.offer(chunk)) {
                queuedBytes.addAndGet(chunk.length.toLong())
            }
        }
    }

    private fun startUdpFastPathThread() {
        udpThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            try {
                val ds = DatagramSocket(null).apply {
                    reuseAddress = true
                    receiveBufferSize = 65536
                    sendBufferSize = 16384
                    try { trafficClass = 0xB8 } catch (_: Exception) {}
                    soTimeout = 500
                    bind(InetSocketAddress(WifiAudioProtocol.PORT_UDP_LIVE))
                }
                udpSocket = ds
                val rawBuf = ByteArray(4096)
                val packet = DatagramPacket(rawBuf, rawBuf.size)
                val missingScratch = IntArray(8)

                while (running.get() && !ds.isClosed) {
                    try {
                        packet.length = rawBuf.size
                        ds.receive(packet)
                    } catch (_: java.net.SocketTimeoutException) {
                        continue
                    }
                    if (!playbackActive.get() || paused.get() || !isLiveMode.get() || useTcpLiveMode.get()) continue
                    val fmt = transportFormat ?: currentFormat ?: continue
                    val totalLen = packet.length
                    if (totalLen <= AirPlay2LiveEngine.HEADER_BYTES) continue

                    val hdr = ByteBuffer.wrap(rawBuf, 0, AirPlay2LiveEngine.HEADER_BYTES)
                    val magic = hdr.int
                    if (magic != WifiAudioProtocol.UDP_MAGIC) continue
                    val pktType = hdr.get()
                    hdr.get() // flags/count
                    val payloadLen = (hdr.short.toInt() and 0xFFFF).coerceAtMost(totalLen - AirPlay2LiveEngine.HEADER_BYTES)
                    val seq = hdr.int
                    // hdr.long timestampUs

                    if (payloadLen <= 0) continue

                    when (pktType) {
                        AirPlay2LiveEngine.UDP_TYPE_AUDIO -> {
                            liveReorderBuffer.onAudioPacket(seq, rawBuf, AirPlay2LiveEngine.HEADER_BYTES, payloadLen)
                            val peak = WifiAudioProtocol.computePeakLevel(
                                rawBuf,
                                AirPlay2LiveEngine.HEADER_BYTES,
                                payloadLen,
                                fmt.wireFormat
                            )
                            livePeakSmooth = maxOf(peak, livePeakSmooth * 0.85f)

                            // AirPlay-2 Selective NACK: immediately ask OBE X7D Pro to resend missing packets!
                            val missCount = liveReorderBuffer.collectNackRequests(missingScratch, System.currentTimeMillis())
                            if (missCount > 0 && packet.address != null && packet.port > 0) {
                                val nackBytes = AirPlay2LiveEngine.buildNackPacket(missingScratch, missCount)
                                val nackPkt = DatagramPacket(nackBytes, nackBytes.size, packet.address, packet.port)
                                try {
                                    ds.send(nackPkt)
                                    nackSentCount.addAndGet(missCount.toLong())
                                } catch (_: Exception) {}
                            }
                        }
                        AirPlay2LiveEngine.UDP_TYPE_FEC -> {
                            liveReorderBuffer.onFecPacket(seq, rawBuf, AirPlay2LiveEngine.HEADER_BYTES, payloadLen)
                        }
                    }
                }
            } catch (e: Exception) {
                if (running.get()) {
                    Log.w(TAG, "UDP fast-path stopped: ${e.message}")
                }
            } finally {
                try { udpSocket?.close() } catch (_: Exception) {}
                udpSocket = null
            }
        }, "HiResUdpFastPath").apply { start() }
    }

    private fun startPlaybackThread() {
        playbackThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            var prebuffering = true
            var consecutiveWriteErrors = 0
            val liveOutScratch = ByteArray(4096)

            while (running.get()) {
                if (!playbackActive.get() || paused.get()) {
                    prebuffering = true
                    try { Thread.sleep(5) } catch (_: InterruptedException) { break }
                    continue
                }

                // AirPlay-2 Live UDP Path (Sequence-ordered + XOR FEC + NACK + Smooth ASRC + Cosine PLC)
                if (isLiveMode.get() && !useTcpLiveMode.get()) {
                    val fmt = transportFormat ?: currentFormat
                    if (fmt == null) {
                        try { Thread.sleep(3) } catch (_: InterruptedException) { break }
                        continue
                    }
                    val pop = liveReorderBuffer.popNextForPlayback(liveOutScratch)
                    if (pop == null) {
                        try { Thread.sleep(2) } catch (_: InterruptedException) { break }
                        continue
                    }
                    if (pop.bytesWritten > 0) {
                        applySoftwareVolumeIfNeeded(liveOutScratch, 0, pop.bytesWritten, fmt.wireFormat)
                        val ok = dacManager.writeAudioPacket(
                            data = liveOutScratch,
                            offset = 0,
                            byteLen = pop.bytesWritten,
                            wireFormat = fmt.wireFormat,
                            channels = fmt.channels
                        )
                        if (ok) {
                            consecutiveWriteErrors = 0
                        } else {
                            consecutiveWriteErrors++
                            if (consecutiveWriteErrors >= 5) {
                                consecutiveWriteErrors = 0
                                val profile = BridgeStateRepository.settings.value.streamProfile
                                Log.w("WifiHiResLatency", "RX_USB_RECOVER backend=${dacManager.currentBackend} rate=${fmt.sampleRateHz}")
                                BridgeStateRepository.appendLog("Lỗi ghi USB DAC -> tự khóa lại (hoặc chuyển AudioTrack)")
                                dacManager.configureStream(
                                    sampleRateHz = fmt.sampleRateHz,
                                    bitDepth = fmt.bitDepth,
                                    channels = fmt.channels,
                                    isDoP = fmt.isDoP,
                                    preferDirectUsb = dacManager.currentBackend != OutputBackend.USB_UAC_DIRECT && BridgeStateRepository.settings.value.preferDirectUsbDac,
                                    lowLatency = profile.lowLatencyUsb
                                )
                            } else {
                                try { Thread.sleep(4) } catch (_: InterruptedException) { break }
                            }
                        }
                    }
                    continue
                }

                // Direct Bit-Perfect File TCP Path OR Audiophile Master Live TCP Path
                if (prebuffering) {
                    val target = targetBufferMs.get().coerceIn(40, 300)
                    if (useTcpLiveMode.get()) {
                        // Audiophile Master: build full cushioned buffer (~150-180ms) before starting playback
                        // so Wi-Fi jitter cannot interrupt lossless Float32 playback!
                        val startThresholdMs = maxOf((target * 5) / 6, 120)
                        if (estimateBufferMs() < startThresholdMs) {
                            try { Thread.sleep(3) } catch (_: InterruptedException) { break }
                            continue
                        }
                    } else {
                        val startThresholdMs = (target * 2) / 3
                        if (estimateBufferMs() < startThresholdMs && audioQueue.size < 12) {
                            try { Thread.sleep(3) } catch (_: InterruptedException) { break }
                            continue
                        }
                    }
                    prebuffering = false
                }

                val chunk = try {
                    audioQueue.poll(80L, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    break
                }

                if (chunk == null) {
                    if (playbackActive.get() && !paused.get()) {
                        underrunCount.incrementAndGet()
                        prebuffering = true
                    }
                    continue
                }

                queuedBytes.addAndGet(-chunk.length.toLong()).coerceAtLeast(0L)
                applySoftwareVolumeIfNeeded(chunk.data, 0, chunk.length, chunk.wireFormat)
                val outBytes = decimateIfSrcMultipleOfHw(
                    data = chunk.data,
                    byteLen = chunk.length,
                    srcRateHz = chunk.sampleRateHz,
                    hwRateHz = dacManager.activeSampleRateHz,
                    wireFormat = chunk.wireFormat,
                    channels = chunk.channels
                )
                val ok = dacManager.writeAudioPacket(
                    data = outBytes.first,
                    offset = 0,
                    byteLen = outBytes.second,
                    wireFormat = chunk.wireFormat,
                    channels = chunk.channels
                )
                if (ok) {
                    consecutiveWriteErrors = 0
                } else {
                    consecutiveWriteErrors++
                    if (consecutiveWriteErrors >= 5) {
                        consecutiveWriteErrors = 0
                        val fmtForRecover = transportFormat ?: currentFormat
                        val profile = BridgeStateRepository.settings.value.streamProfile
                        val tryDirectUsb = dacManager.currentBackend != OutputBackend.USB_UAC_DIRECT &&
                            BridgeStateRepository.settings.value.preferDirectUsbDac
                        Log.w("WifiHiResLatency", "RX_USB_RECOVER mode=TCP backend=${dacManager.currentBackend} rate=${chunk.sampleRateHz} tryDirectUsb=$tryDirectUsb")
                        BridgeStateRepository.appendLog("Lỗi ghi USB DAC -> tự phục hồi (${if (tryDirectUsb) "khóa lại UAC" else "chuyển AudioTrack"})")
                        dacManager.configureStream(
                            sampleRateHz = fmtForRecover?.sampleRateHz ?: chunk.sampleRateHz,
                            bitDepth = fmtForRecover?.bitDepth ?: 24,
                            channels = chunk.channels,
                            isDoP = fmtForRecover?.isDoP == true,
                            preferDirectUsb = tryDirectUsb,
                            lowLatency = isLiveMode.get() && profile.lowLatencyUsb
                        )
                    } else {
                        try { Thread.sleep(4) } catch (_: InterruptedException) { break }
                    }
                }
            }
        }, "HiResDacPlayback").apply { start() }
    }

    /**
     * Bit-perfect bypass at 100% (0 dB): touches zero samples unless user lowers volume or mutes.
     * Guarantees volume bar in Notification works on every USB DAC (even UAC1 DACs without HW gain).
     */
    private fun applySoftwareVolumeIfNeeded(data: ByteArray, offset: Int, byteLen: Int, wireFormat: Int) {
        if (wireFormat == WifiAudioProtocol.WIRE_DOP_S24_IN_S32) return // never alter DoP DSD bits!
        val s = BridgeStateRepository.settings.value
        if (!s.streamMuted && s.streamVolumePercent >= 100) return

        val effectivePct = if (s.streamMuted) 0 else s.streamVolumePercent.coerceIn(0, 100)
        if (effectivePct == 0) {
            java.util.Arrays.fill(data, offset, offset + byteLen, 0.toByte())
            return
        }
        val gain = (effectivePct / 100f).let { it * it } // smooth perceptual curve
        when (wireFormat) {
            WifiAudioProtocol.WIRE_PCM_S16_LE -> {
                var i = offset
                val end = offset + byteLen - 1
                while (i < end) {
                    val sample = ((data[i + 1].toInt() shl 8) or (data[i].toInt() and 0xFF)).toShort()
                    val scaled = (sample * gain).toInt().coerceIn(-32768, 32767)
                    data[i] = (scaled and 0xFF).toByte()
                    data[i + 1] = ((scaled shr 8) and 0xFF).toByte()
                    i += 2
                }
            }
            WifiAudioProtocol.WIRE_PCM_S24_LE -> {
                var i = offset
                val end = offset + byteLen - 2
                while (i < end) {
                    val raw = (data[i].toInt() and 0xFF) or
                        ((data[i + 1].toInt() and 0xFF) shl 8) or
                        (data[i + 2].toInt() shl 16)
                    val scaled = (raw * gain).toInt().coerceIn(-8388608, 8388607)
                    data[i] = (scaled and 0xFF).toByte()
                    data[i + 1] = ((scaled shr 8) and 0xFF).toByte()
                    data[i + 2] = ((scaled shr 16) and 0xFF).toByte()
                    i += 3
                }
            }
            WifiAudioProtocol.WIRE_PCM_F32_LE -> {
                val bb = ByteBuffer.wrap(data, offset, byteLen).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                val count = byteLen / 4
                for (k in 0 until count) {
                    val pos = offset + k * 4
                    val v = bb.getFloat(pos) * gain
                    bb.putFloat(pos, v)
                }
            }
        }
    }

    /**
     * Exact integer decimation (e.g. 192 kHz -> 96 kHz = 2:1, 384 kHz -> 96 kHz = 4:1)
     * when a Receiver DAC's hardware max rate is an integer factor below the source file,
     * preserving exact 1.0x pitch and tempo instead of playing half-speed!
     */
    private val rxFirDecimator = com.wifihires.audio.audio.AntiAliasDecimator.StreamingFirDecimator()

    private fun decimateIfSrcMultipleOfHw(
        data: ByteArray,
        byteLen: Int,
        srcRateHz: Int,
        hwRateHz: Int,
        wireFormat: Int,
        channels: Int
    ): Pair<ByteArray, Int> {
        return rxFirDecimator.decimate(
            data = data,
            offset = 0,
            byteLen = byteLen,
            srcRateHz = srcRateHz,
            hwRateHz = hwRateHz,
            wireFormat = wireFormat,
            channels = channels
        )
    }

    private fun estimateBufferMs(): Int {
        val fmt = transportFormat ?: currentFormat ?: return 0
        val bps = WifiAudioProtocol.bytesPerSample(fmt.wireFormat) * fmt.channels * fmt.sampleRateHz.toLong()
        if (bps <= 0L) return 0
        return ((queuedBytes.get().coerceAtLeast(0L) * 1000L) / bps).toInt()
    }

    private fun clearAudioQueue() {
        audioQueue.clear()
        queuedBytes.set(0L)
        liveReorderBuffer.reset()
    }

    private fun acquireLocks() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WifiHiResAudio::ReceiverWake").apply {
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
            wifiLock = wm.createWifiLock(mode, "WifiHiResAudio::ReceiverWifi").apply {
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
                "Wi-Fi Hi-Res Receiver (USB DAC)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)

            val chMin = NotificationChannel(
                CHANNEL_ID_MINIMAL,
                "Wi-Fi Hi-Res Receiver (Ẩn nút)",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(chMin)
        }
    }

    @Volatile private var lastNotifText: String = "Sẵn sàng nhận nhạc Hi-Res -> USB DAC"

    private fun buildNotification(text: String): Notification {
        lastNotifText = text
        val settings = BridgeStateRepository.settings.value
        val showModes = settings.showProfileNotification
        val activeProfile = settings.streamProfile
        val channelId = if (showModes) CHANNEL_ID else CHANNEL_ID_MINIMAL

        return NotificationUiHelper.build(
            context = this,
            channelId = channelId,
            titlePrefix = "USB DAC Hub",
            subtitleText = text,
            activeProfile = activeProfile,
            showModes = showModes,
            volumePercent = settings.streamVolumePercent,
            muted = settings.streamMuted,
            serviceClass = HiResReceiverService::class.java,
            actionSetProfile = ACTION_SET_PROFILE,
            extraProfile = EXTRA_PROFILE,
            actionVolDown = ACTION_VOLUME_DOWN,
            actionVolUp = ACTION_VOLUME_UP,
            actionMuteToggle = ACTION_VOLUME_MUTE_TOGGLE,
            reqCodeBase = 300
        )
    }

    private fun updateNotification(text: String) {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, buildNotification(text))
        } catch (_: Exception) {}
    }

    private fun refreshActiveNotification() {
        updateNotification(lastNotifText)
    }
}
