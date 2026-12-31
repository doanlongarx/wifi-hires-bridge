package com.wifihires.audio

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.wifihires.audio.audio.AudioLibraryScanner
import com.wifihires.audio.core.AppUpdater
import com.wifihires.audio.model.AppRole
import com.wifihires.audio.protocol.LanDiscoveryListener
import com.wifihires.audio.receiver.HiResReceiverService
import com.wifihires.audio.sender.HiResSenderService
import com.wifihires.audio.ui.ConnectionFxController
import com.wifihires.audio.ui.MainUiCallbacks
import com.wifihires.audio.ui.WifiHiResRootScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var discoveryListener: LanDiscoveryListener? = null
    private var didAutoConnectThisSession = false
    private var autoPromptedProjectionThisSession = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        // Re-scan if storage permission was granted
        if (BridgeStateRepository.settings.value.role == AppRole.SENDER) {
            scanLibraryAsync()
        }
    }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            HiResSenderService.startSystemCapture(this, result.resultCode, result.data)
        } else if (BridgeStateRepository.isRootAvailable.value) {
            // Fallback to Root capture if user cancelled projection on rooted projector
            HiResSenderService.startSystemCapture(this, Activity.RESULT_CANCELED, null)
        } else {
            val msg = "Cần bấm CHO PHÉP quyền ghi âm hệ thống để truyền mọi ứng dụng qua Wi-Fi"
            BridgeStateRepository.updateSenderTelemetry {
                it.copy(errorMessage = msg)
            }
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private val openAudioFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            handleExternalAudioUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Prevent device/projector/hub from ever auto-sleeping while WifiHiResAudio is active!
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        BridgeStateRepository.init(this)
        requestRuntimePermissionsIfNeeded()

        val initialRole = BridgeStateRepository.settings.value.role
        if (initialRole == AppRole.RECEIVER) {
            HiResReceiverService.start(this)
        } else {
            startLanDiscovery()
            scanLibraryAsync()
            if (BridgeStateRepository.settings.value.showProfileNotification) {
                HiResSenderService.refreshNotification(this)
            }
            // Always stream by default: auto-connect to last receiver on open
            val s = BridgeStateRepository.settings.value
            if (s.autoStreamByDefault && s.preferredReceiverIp.isNotBlank() && !didAutoConnectThisSession) {
                didAutoConnectThisSession = true
                HiResSenderService.connect(this, s.preferredReceiverIp, 49211, "Máy nhận DAC")
                maybeAutoStartSystemStream()
            }
        }

        handleIncomingIntent(intent)

        // Automatically check GitHub Releases for a newer app version once per session
        AppUpdater.init(this)
        window.decorView.postDelayed({
            if (!isFinishing) {
                AppUpdater.checkForUpdate(this, manual = false, notifyIfNew = true)
            }
        }, 1800L)

        setContent {
            WifiHiResRootScreen(
                callbacks = MainUiCallbacks(
                    onSelectRole = { role ->
                        BridgeStateRepository.setRole(this, role)
                        if (role == AppRole.RECEIVER) {
                            stopLanDiscovery()
                            HiResSenderService.disconnect(this)
                            HiResReceiverService.start(this)
                        } else {
                            HiResReceiverService.stop(this)
                            startLanDiscovery()
                            if (BridgeStateRepository.libraryTracks.value.isEmpty()) {
                                scanLibraryAsync()
                            }
                        }
                    },
                    onConnectReceiver = { ip, port, name ->
                        HiResSenderService.connect(this, ip, port, name)
                    },
                    onDisconnectReceiver = {
                        HiResSenderService.disconnect(this)
                    },
                    onStartSystemCapture = {
                        launchSystemAudioCapture()
                    },
                    onStopStream = {
                        HiResSenderService.stopStream(this)
                    },
                    onTogglePause = {
                        HiResSenderService.togglePause(this)
                    },
                    onSeekMs = { posMs ->
                        HiResSenderService.seekToMs(this, posMs)
                    },
                    onPlayTrackIndex = { idx ->
                        HiResSenderService.playTrackIndex(this, idx)
                    },
                    onPrevTrack = {
                        val tracks = BridgeStateRepository.libraryTracks.value
                        val prev = (BridgeStateRepository.currentTrackIndex.value - 1).coerceAtLeast(0)
                        if (prev in tracks.indices) HiResSenderService.playTrackIndex(this, prev)
                    },
                    onNextTrack = {
                        val tracks = BridgeStateRepository.libraryTracks.value
                        val next = BridgeStateRepository.currentTrackIndex.value + 1
                        if (next in tracks.indices) HiResSenderService.playTrackIndex(this, next)
                    },
                    onScanLibrary = {
                        scanLibraryAsync()
                    },
                    onOpenFilePicker = {
                        openAudioFileLauncher.launch(arrayOf("audio/*", "*/*"))
                    },
                    onSetStreamProfile = { profile ->
                        BridgeStateRepository.setStreamProfile(this, profile)
                        if (BridgeStateRepository.settings.value.role == AppRole.RECEIVER) {
                            HiResReceiverService.setProfile(this, profile)
                        } else {
                            HiResSenderService.setProfile(this, profile)
                        }
                    },
                    onToggleProfileNotification = { enabled ->
                        BridgeStateRepository.updateSettings(this) {
                            it.copy(showProfileNotification = enabled)
                        }
                        if (BridgeStateRepository.settings.value.role == AppRole.RECEIVER) {
                            HiResReceiverService.refreshNotification(this)
                        } else {
                            HiResSenderService.refreshNotification(this)
                        }
                    },
                    onSetSystemRateHz = { hz ->
                        BridgeStateRepository.updateSettings(this) { it.copy(systemCaptureRateHz = hz) }
                    },
                    onToggleMuteLocal = { enabled ->
                        BridgeStateRepository.updateSettings(this) { it.copy(muteLocalSpeakerWhenStreaming = enabled) }
                    },
                    onToggleRootCapture = { enabled ->
                        BridgeStateRepository.updateSettings(this) { it.copy(useRootSystemCapture = enabled) }
                    },
                    onToggleDoP = { enabled ->
                        BridgeStateRepository.updateSettings(this) { it.copy(preferDoPForDsd = enabled) }
                    },
                    onSetDacVolumeDb = { db ->
                        HiResSenderService.setDacVolumeDb(this, db)
                    },
                    onSetVolumePercent = { pct, muted ->
                        BridgeStateRepository.setStreamVolume(this, pct, muted)
                        if (BridgeStateRepository.settings.value.role == AppRole.RECEIVER) {
                            HiResReceiverService.setVolumePercent(this, pct, muted)
                        } else {
                            HiResSenderService.setVolumePercent(this, pct, muted)
                        }
                    },
                    onToggleAutoStreamDefault = { enabled ->
                        BridgeStateRepository.updateSettings(this, commitSync = true) {
                            it.copy(autoStreamByDefault = enabled)
                        }
                    },
                    onToggleReceiverService = { enable ->
                        if (enable) HiResReceiverService.start(this) else HiResReceiverService.stop(this)
                    },
                    onRescanUsbDac = {
                        HiResReceiverService.rescanDac(this)
                    },
                    onTogglePreferDirectUsb = { enabled ->
                        BridgeStateRepository.updateSettings(this) { it.copy(preferDirectUsbDac = enabled) }
                    },
                    onToggleAutoBootReceiver = { enabled ->
                        BridgeStateRepository.updateSettings(this) { it.copy(autoStartReceiverOnBoot = enabled) }
                    }
                )
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        com.wifihires.audio.sender.ActiveMediaMetadataWatcher.pollNow(this)
        AppUpdater.resumePendingInstallIfPermitted(this)
    }

    override fun onDestroy() {
        stopLanDiscovery()
        super.onDestroy()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra("open_update_dialog", false)) {
            AppUpdater.openDialog()
            if (AppUpdater.state.value.available == null) {
                AppUpdater.checkForUpdate(this, manual = true, notifyIfNew = false)
            }
            return
        }
        if (intent.getBooleanExtra("preview_connect_fx", false)) {
            val isSender = BridgeStateRepository.settings.value.role == AppRole.SENDER
            val profile = BridgeStateRepository.settings.value.streamProfile
            ConnectionFxController.triggerPreview(
                peerName = intent.getStringExtra("preview_peer") ?: if (isSender) "HTC 5G Hub" else "OBE X7D Pro",
                subtitle = "Connected · ${profile.label} · ${profile.targetLatencyMs}ms",
                peerIsDac = isSender
            )
            return
        }
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.data?.let { handleExternalAudioUri(it) }
            }
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                uri?.let { handleExternalAudioUri(it) }
            }
            android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                if (BridgeStateRepository.settings.value.role == AppRole.RECEIVER) {
                    HiResReceiverService.start(this)
                    HiResReceiverService.rescanDac(this)
                }
            }
        }
    }

    private fun handleExternalAudioUri(uri: Uri) {
        lifecycleScope.launch {
            val track = AudioLibraryScanner.buildTrackFromUri(this@MainActivity, uri)
            val updated = listOf(track) + BridgeStateRepository.libraryTracks.value.filterNot { it.id == track.id }
            BridgeStateRepository.setLibraryTracks(updated)
            BridgeStateRepository.setCurrentTrackIndex(0)
            if (BridgeStateRepository.senderTelemetry.value.connected) {
                HiResSenderService.playTrackIndex(this@MainActivity, 0)
            } else {
                BridgeStateRepository.appendLog("Đã nạp file: ${track.title} (${track.formatInfo.tier.badge}). Hãy kết nối máy nhận DAC để phát.")
            }
        }
    }

    private fun launchSystemAudioCapture() {
        val settings = BridgeStateRepository.settings.value
        val hasAudioPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!hasAudioPerm) {
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }

        val hasCaptureOutputPerm = ContextCompat.checkSelfPermission(
            this,
            "android.permission.CAPTURE_AUDIO_OUTPUT"
        ) == PackageManager.PERMISSION_GRANTED
        if (hasCaptureOutputPerm && (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || settings.useRootSystemCapture)) {
            HiResSenderService.startSystemCapture(this, Activity.RESULT_CANCELED, null)
            return
        }

        if ((settings.useRootSystemCapture || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) &&
            BridgeStateRepository.isRootAvailable.value
        ) {
            HiResSenderService.startSystemCapture(this, Activity.RESULT_CANCELED, null)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(mpm.createScreenCaptureIntent())
        } else {
            BridgeStateRepository.updateSenderTelemetry {
                it.copy(errorMessage = "Bắt âm thanh hệ thống không root yêu cầu Android 10+. Máy Android 9 cần Root hoặc dùng chế độ Truyền Trực Tiếp Bit-Perfect bên dưới.")
            }
        }
    }

    private fun maybeAutoStartSystemStream() {
        val s = BridgeStateRepository.settings.value
        if (!s.autoStreamByDefault || s.role != AppRole.SENDER) return
        if (BridgeStateRepository.senderTelemetry.value.isStreaming) return
        if (autoPromptedProjectionThisSession) return
        val hasAudioPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!hasAudioPerm) return
        autoPromptedProjectionThisSession = true
        window.decorView.postDelayed({
            if (!isFinishing &&
                BridgeStateRepository.settings.value.role == AppRole.SENDER &&
                BridgeStateRepository.settings.value.autoStreamByDefault &&
                !BridgeStateRepository.senderTelemetry.value.isStreaming
            ) {
                launchSystemAudioCapture()
            }
        }, 600L)
    }

    private fun startLanDiscovery() {
        if (discoveryListener != null) return
        discoveryListener = LanDiscoveryListener(this, lifecycleScope) { list ->
            BridgeStateRepository.setDiscoveredReceivers(list)
            val s = BridgeStateRepository.settings.value
            if (s.autoStreamByDefault && s.role == AppRole.SENDER && !didAutoConnectThisSession && list.isNotEmpty()) {
                val target = list.firstOrNull { it.ip == s.preferredReceiverIp } ?: list.first()
                didAutoConnectThisSession = true
                HiResSenderService.connect(this, target.ip, target.port, target.name)
                maybeAutoStartSystemStream()
            }
        }.also { it.start() }
    }

    private fun stopLanDiscovery() {
        discoveryListener?.stop()
        discoveryListener = null
    }

    private fun scanLibraryAsync() {
        if (BridgeStateRepository.isScanningLibrary.value) return
        lifecycleScope.launch {
            BridgeStateRepository.setScanningLibrary(true)
            try {
                val tracks = AudioLibraryScanner.scanDeviceMusic(this@MainActivity)
                BridgeStateRepository.setLibraryTracks(tracks)
                BridgeStateRepository.appendLog("Đã quét thấy ${tracks.size} tệp nhạc trên thiết bị & USB")
            } finally {
                BridgeStateRepository.setScanningLibrary(false)
            }
        }
    }

    private fun requestRuntimePermissionsIfNeeded() {
        val perms = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.READ_MEDIA_AUDIO)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
        if (perms.isNotEmpty()) {
            permissionLauncher.launch(perms.toTypedArray())
        }
    }
}
