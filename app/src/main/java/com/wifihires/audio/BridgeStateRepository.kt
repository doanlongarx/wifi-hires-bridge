package com.wifihires.audio

import android.content.Context
import android.os.Build
import com.wifihires.audio.model.AppRole
import com.wifihires.audio.model.AudioTrackItem
import com.wifihires.audio.model.DiscoveredReceiver
import com.wifihires.audio.model.ReceiverTelemetry
import com.wifihires.audio.model.SenderMode
import com.wifihires.audio.model.SenderTelemetry
import com.wifihires.audio.model.StreamProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

data class AppSettings(
    val role: AppRole = AppRole.SENDER,
    val preferredReceiverIp: String = "",
    val streamProfile: StreamProfile = StreamProfile.DEFAULT,
    val targetLatencyMs: Int = StreamProfile.DEFAULT.targetLatencyMs,
    val showProfileNotification: Boolean = true,
    val systemCaptureRateHz: Int = 48000,
    val useRootSystemCapture: Boolean = false,
    val muteLocalSpeakerWhenStreaming: Boolean = true,
    val preferDirectUsbDac: Boolean = true,
    val autoStartReceiverOnBoot: Boolean = false,
    val preferDoPForDsd: Boolean = true,
    val streamVolumePercent: Int = 100,
    val streamMuted: Boolean = false,
    val autoStreamByDefault: Boolean = true
)

object BridgeStateRepository {
    private const val PREFS_NAME = "wifi_hires_prefs"

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _discoveredReceivers = MutableStateFlow<List<DiscoveredReceiver>>(emptyList())
    val discoveredReceivers: StateFlow<List<DiscoveredReceiver>> = _discoveredReceivers.asStateFlow()

    private val _receiverRunning = MutableStateFlow(false)
    val receiverRunning: StateFlow<Boolean> = _receiverRunning.asStateFlow()

    private val _receiverTelemetry = MutableStateFlow(ReceiverTelemetry())
    val receiverTelemetry: StateFlow<ReceiverTelemetry> = _receiverTelemetry.asStateFlow()

    private val _senderTelemetry = MutableStateFlow(SenderTelemetry())
    val senderTelemetry: StateFlow<SenderTelemetry> = _senderTelemetry.asStateFlow()

    private val _libraryTracks = MutableStateFlow<List<AudioTrackItem>>(emptyList())
    val libraryTracks: StateFlow<List<AudioTrackItem>> = _libraryTracks.asStateFlow()

    private val _currentTrackIndex = MutableStateFlow(-1)
    val currentTrackIndex: StateFlow<Int> = _currentTrackIndex.asStateFlow()

    private val _isScanningLibrary = MutableStateFlow(false)
    val isScanningLibrary: StateFlow<Boolean> = _isScanningLibrary.asStateFlow()

    private val _isRootAvailable = MutableStateFlow(false)
    val isRootAvailable: StateFlow<Boolean> = _isRootAvailable.asStateFlow()

    private val _diagnosticLog = MutableStateFlow<List<String>>(emptyList())
    val diagnosticLog: StateFlow<List<String>> = _diagnosticLog.asStateFlow()

    private val _nowPlaying = MutableStateFlow<com.wifihires.audio.model.NowPlayingMeta?>(null)
    val nowPlaying: StateFlow<com.wifihires.audio.model.NowPlayingMeta?> = _nowPlaying.asStateFlow()

    private val _notificationAccessGranted = MutableStateFlow(false)
    val notificationAccessGranted: StateFlow<Boolean> = _notificationAccessGranted.asStateFlow()

    @Volatile private var initialized = false

    fun init(context: Context, forceReload: Boolean = false) {
        if (initialized && !forceReload) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val defaultRole = detectDefaultRole(context)
        val savedRoleName = prefs.getString("role", null)
        val role = savedRoleName?.let { name ->
            AppRole.entries.firstOrNull { it.name == name }
        } ?: defaultRole

        val savedProfileName = prefs.getString("stream_profile", null)
        val profile = StreamProfile.fromName(savedProfileName)

        _settings.value = AppSettings(
            role = role,
            preferredReceiverIp = prefs.getString("preferred_ip", "") ?: "",
            streamProfile = profile,
            targetLatencyMs = profile.targetLatencyMs,
            showProfileNotification = prefs.getBoolean("show_profile_notif", true),
            systemCaptureRateHz = prefs.getInt("sys_rate", 48000),
            useRootSystemCapture = prefs.getBoolean("use_root_capture", false),
            muteLocalSpeakerWhenStreaming = prefs.getBoolean("mute_local", true),
            preferDirectUsbDac = prefs.getBoolean("prefer_usb_dac", true),
            autoStartReceiverOnBoot = prefs.getBoolean("auto_boot_receiver", role == AppRole.RECEIVER),
            preferDoPForDsd = prefs.getBoolean("prefer_dop", true),
            streamVolumePercent = prefs.getInt("stream_vol_pct", 100).coerceIn(0, 100),
            streamMuted = prefs.getBoolean("stream_muted", false),
            autoStreamByDefault = prefs.getBoolean("auto_stream_default", true)
        )
        _isRootAvailable.value = detectRootBinary()
        initialized = true
    }

    fun updateSettings(context: Context, commitSync: Boolean = false, transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("role", updated.role.name)
            .putString("preferred_ip", updated.preferredReceiverIp)
            .putString("stream_profile", updated.streamProfile.name)
            .putInt("latency_ms_v6", updated.targetLatencyMs)
            .putBoolean("show_profile_notif", updated.showProfileNotification)
            .putInt("sys_rate", updated.systemCaptureRateHz)
            .putBoolean("use_root_capture", updated.useRootSystemCapture)
            .putBoolean("mute_local", updated.muteLocalSpeakerWhenStreaming)
            .putBoolean("prefer_usb_dac", updated.preferDirectUsbDac)
            .putBoolean("auto_boot_receiver", updated.autoStartReceiverOnBoot)
            .putBoolean("prefer_dop", updated.preferDoPForDsd)
            .putInt("stream_vol_pct", updated.streamVolumePercent.coerceIn(0, 100))
            .putBoolean("stream_muted", updated.streamMuted)
            .putBoolean("auto_stream_default", updated.autoStreamByDefault)
        if (commitSync) editor.commit() else editor.apply()
    }

    /**
     * Synchronously commits the user's chosen role (SENDER / RECEIVER) to disk so it ALWAYS
     * survives instant app closure, process kill, or device reboot.
     */
    fun setRole(context: Context, role: AppRole) {
        updateSettings(context, commitSync = true) {
            it.copy(role = role)
        }
    }

    fun setStreamProfile(context: Context, profile: StreamProfile) {
        updateSettings(context, commitSync = true) {
            it.copy(
                streamProfile = profile,
                targetLatencyMs = profile.targetLatencyMs
            )
        }
    }

    fun setStreamVolume(context: Context, percent: Int, muted: Boolean) {
        val clamped = percent.coerceIn(0, 100)
        updateSettings(context) {
            it.copy(streamVolumePercent = clamped, streamMuted = muted)
        }
    }

    fun setDiscoveredReceivers(list: List<DiscoveredReceiver>) {
        _discoveredReceivers.value = list
    }

    fun setReceiverRunning(running: Boolean) {
        _receiverRunning.value = running
    }

    fun updateReceiverTelemetry(transform: (ReceiverTelemetry) -> ReceiverTelemetry) {
        _receiverTelemetry.update(transform)
    }

    fun updateSenderTelemetry(transform: (SenderTelemetry) -> SenderTelemetry) {
        _senderTelemetry.update(transform)
    }

    fun setLibraryTracks(tracks: List<AudioTrackItem>) {
        _libraryTracks.value = tracks
    }

    fun setCurrentTrackIndex(index: Int) {
        _currentTrackIndex.value = index
    }

    fun setScanningLibrary(scanning: Boolean) {
        _isScanningLibrary.value = scanning
    }

    fun setNowPlaying(meta: com.wifihires.audio.model.NowPlayingMeta?) {
        _nowPlaying.value = meta
    }

    fun setNotificationAccessGranted(granted: Boolean) {
        _notificationAccessGranted.value = granted
    }

    fun appendLog(msg: String) {
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        _diagnosticLog.update { old ->
            (old + "[$time] $msg").takeLast(40)
        }
    }

    fun deviceDisplayName(): String {
        val model = Build.MODEL?.trim().orEmpty().ifEmpty { "Android" }
        val brand = Build.BRAND?.trim().orEmpty()
        return when {
            model.contains("HTC", ignoreCase = true) || brand.contains("htc", ignoreCase = true) -> "HTC 5G Hub"
            model.contains("X7D", ignoreCase = true) || model.contains("OBE", ignoreCase = true) -> "OBE X7D Pro"
            brand.isNotEmpty() && !model.startsWith(brand, ignoreCase = true) -> "${brand.replaceFirstChar { it.uppercase() }} $model"
            else -> model
        }
    }

    private fun detectDefaultRole(context: Context): AppRole {
        // 1. If a USB Audio DAC is currently attached, auto-default to RECEIVER on ANY Android device!
        try {
            val usb = context.getSystemService(Context.USB_SERVICE) as? android.hardware.usb.UsbManager
            val hasAudioDac = usb?.deviceList?.values?.any { dev ->
                if (dev.deviceClass == android.hardware.usb.UsbConstants.USB_CLASS_HUB) return@any false
                if (dev.deviceClass == android.hardware.usb.UsbConstants.USB_CLASS_AUDIO) return@any true
                (0 until dev.interfaceCount).any {
                    dev.getInterface(it).interfaceClass == android.hardware.usb.UsbConstants.USB_CLASS_AUDIO
                }
            } == true
            if (hasAudioDac) return AppRole.RECEIVER
        } catch (_: Exception) {}

        // 2. Fallback heuristic for dedicated audio hubs
        val model = (Build.MODEL + " " + Build.PRODUCT + " " + Build.DEVICE).lowercase()
        return if (model.contains("htc") || model.contains("rtxspcs") || model.contains("5g_hub")) {
            AppRole.RECEIVER
        } else {
            AppRole.SENDER
        }
    }

    private fun detectRootBinary(): Boolean {
        val paths = listOf(
            "/sbin/su", "/system/bin/su", "/system/xbin/su",
            "/data/local/su", "/su/bin/su", "/magisk/.core/bin/su"
        )
        return paths.any { File(it).exists() }
    }
}
