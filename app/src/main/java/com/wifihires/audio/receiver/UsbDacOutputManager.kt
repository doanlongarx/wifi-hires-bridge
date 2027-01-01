package com.wifihires.audio.receiver

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import com.wifihires.audio.BridgeStateRepository
import com.wifihires.audio.audio.NativeAudioEngine
import com.wifihires.audio.audio.NativeUsbCapabilities
import com.wifihires.audio.model.OutputBackend
import com.wifihires.audio.protocol.WifiAudioProtocol
import java.nio.ByteBuffer
import java.nio.ByteOrder

class UsbDacOutputManager(private val context: Context) {
    companion object {
        private const val TAG = "UsbDacOutputManager"
        const val ACTION_USB_PERMISSION = "com.wifihires.audio.USB_DAC_PERMISSION"
    }

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val lock = Any()
    // Fixed lock order: lock -> streamIoLock (prevents stopStreamOutput/configureStream racing writeAudioPacket)
    private val streamIoLock = Any()

    private var activeUsbDevice: UsbDevice? = null
    private var usbConnection: UsbDeviceConnection? = null
    private var claimedInterfaces: List<UsbInterface> = emptyList()
    private var uacCaps: NativeUsbCapabilities? = null
    // Cached device & parsed caps so UI stays accurate while kernel snd-usb-audio serves other apps
    private var cachedUsbDevice: UsbDevice? = null
    private var cachedUacCaps: NativeUsbCapabilities? = null

    private var alsaCardIndex: Int = -1
    private var audioTrack: AudioTrack? = null
    private var fallbackFloatBuf = FloatArray(0)
    private var fallbackShortBuf = ShortArray(0)

    @Volatile var currentBackend: OutputBackend = OutputBackend.IDLE
        private set
    @Volatile var dacName: String = "Chưa cắm USB DAC"
        private set
    @Volatile var activeSampleRateHz: Int = 0
        private set
    @Volatile var activeBitDepth: Int = 0
        private set
    @Volatile var isBitPerfect: Boolean = false
        private set
    @Volatile var isDoPActive: Boolean = false
        private set
    @Volatile var urbLatencyMs: Int = 0
        private set

    val capabilities: NativeUsbCapabilities?
        get() = uacCaps ?: cachedUacCaps

    val isUsbDacPresent: Boolean
        get() = activeUsbDevice != null || findFirstUsbAudioDevice() != null

    private var registered = false

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    val dev = getParcelableUsbDevice(intent)
                    BridgeStateRepository.appendLog(
                        if (granted) "Đã cấp quyền USB DAC: ${formatDeviceName(dev)}"
                        else "Từ chối quyền USB DAC"
                    )
                    if (granted && dev != null) {
                        probeUsbDevice(dev)
                    }
                    publishDacStatus()
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    val dev = getParcelableUsbDevice(intent)
                    if (dev != null && isUsbAudioDevice(dev)) {
                        BridgeStateRepository.appendLog("Phát hiện cắm USB DAC: ${formatDeviceName(dev)}")
                        scanAndAttachUsbDac(requestPermissionIfNeeded = true)
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val dev = getParcelableUsbDevice(intent)
                    if (dev != null &&
                        (dev.deviceId == activeUsbDevice?.deviceId || dev.deviceId == cachedUsbDevice?.deviceId)
                    ) {
                        BridgeStateRepository.appendLog("USB DAC đã rút ra: ${formatDeviceName(dev)}")
                        closeUsbDirect()
                        cachedUsbDevice = null
                        cachedUacCaps = null
                        dacName = "Chưa cắm USB DAC"
                        publishDacStatus()
                    }
                }
            }
        }
    }

    fun startMonitoring() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(usbReceiver, filter)
        }
        registered = true
        scanAndAttachUsbDac(requestPermissionIfNeeded = true)
    }

    fun stopMonitoring() {
        if (registered) {
            try { context.unregisterReceiver(usbReceiver) } catch (_: Exception) {}
            registered = false
        }
        releaseAll()
    }

    fun scanAndAttachUsbDac(requestPermissionIfNeeded: Boolean): Boolean {
        synchronized(lock) {
            val dev = findFirstUsbAudioDevice()
            if (dev == null) {
                dacName = "Chưa cắm USB DAC"
                cachedUsbDevice = null
                cachedUacCaps = null
                if (usbConnection == null) uacCaps = null
                publishDacStatus()
                return false
            }

            dacName = formatDeviceName(dev)
            if ((activeUsbDevice?.deviceId == dev.deviceId && uacCaps?.valid == true) ||
                (cachedUsbDevice?.deviceId == dev.deviceId && cachedUacCaps?.valid == true)
            ) {
                publishDacStatus()
                return true
            }

            if (usbManager.hasPermission(dev)) {
                val ok = probeUsbDevice(dev)
                publishDacStatus()
                return ok
            } else if (requestPermissionIfNeeded) {
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    0,
                    Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
                    flags
                )
                BridgeStateRepository.appendLog("Yêu cầu quyền USB cho: $dacName")
                usbManager.requestPermission(dev, pi)
                publishDacStatus()
            }
            return false
        }
    }

    /**
     * Reads USB Audio descriptors & capabilities WITHOUT claiming/detaching kernel snd-usb-audio driver.
     * That way YouTube, SmartTube, Netflix, Spotify and all other Mi Box apps continue outputting
     * audio through the USB DAC seamlessly whenever Wi-Fi Hi-Res Bridge is idle.
     */
    private fun probeUsbDevice(dev: UsbDevice): Boolean {
        var conn: UsbDeviceConnection? = null
        return try {
            conn = usbManager.openDevice(dev) ?: run {
                Log.e(TAG, "probeUsbDevice openDevice failed for ${dev.deviceName}")
                return false
            }
            val rawDesc = conn.rawDescriptors ?: ByteArray(0)
            val caps = NativeAudioEngine.uacInit(conn.fileDescriptor, rawDesc, IntArray(0))
            // Immediately close without detaching kernel snd-usb-audio!
            try { NativeAudioEngine.uacClose() } catch (_: Exception) {}
            try { conn.close() } catch (_: Exception) {}
            conn = null

            if (!caps.valid) {
                Log.w(TAG, "UAC probe returned invalid capabilities for ${formatDeviceName(dev)}")
                return false
            }

            cachedUsbDevice = dev
            cachedUacCaps = caps
            dacName = formatDeviceName(dev)
            BridgeStateRepository.appendLog(
                "Phát hiện USB DAC [UAC${caps.uacVersion}]: $dacName | Max ${caps.maxBitDepth}-bit / ${caps.maxSampleRateHz / 1000.0} kHz" +
                    (if (caps.supportsDoP) " | DoP DSD" else "") +
                    " · Tự nhả kernel cho app khác khi rảnh"
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "probeUsbDevice error: ${e.message}", e)
            try { NativeAudioEngine.uacClose() } catch (_: Exception) {}
            try { conn?.close() } catch (_: Exception) {}
            false
        }
    }

    /**
     * Exclusively claims USB Audio interfaces ONLY while actively streaming Bit-Perfect audio.
     */
    private fun openUsbDevice(dev: UsbDevice): Boolean {
        closeUsbDirect()
        return try {
            val conn = usbManager.openDevice(dev) ?: run {
                Log.e(TAG, "openDevice failed for ${dev.deviceName}")
                return false
            }
            val audioIfaces = mutableListOf<UsbInterface>()
            for (i in 0 until dev.interfaceCount) {
                val iface = dev.getInterface(i)
                if (iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO) {
                    if (conn.claimInterface(iface, true)) {
                        audioIfaces.add(iface)
                    }
                }
            }
            val rawDesc = conn.rawDescriptors ?: ByteArray(0)
            val claimedIds = audioIfaces.map { it.id }.distinct().toIntArray()
            val caps = NativeAudioEngine.uacInit(conn.fileDescriptor, rawDesc, claimedIds)

            if (!caps.valid) {
                Log.w(TAG, "UAC init returned invalid capabilities for ${formatDeviceName(dev)}")
                audioIfaces.forEach { try { conn.releaseInterface(it) } catch (_: Exception) {} }
                conn.close()
                return false
            }

            activeUsbDevice = dev
            usbConnection = conn
            claimedInterfaces = audioIfaces
            uacCaps = caps
            cachedUsbDevice = dev
            cachedUacCaps = caps
            dacName = formatDeviceName(dev)
            BridgeStateRepository.appendLog(
                "UAC${caps.uacVersion} Direct đã khóa Bit-Perfect: $dacName | Max ${caps.maxBitDepth}-bit / ${caps.maxSampleRateHz / 1000.0} kHz" +
                    if (caps.supportsDoP) " | DoP DSD" else ""
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "openUsbDevice error: ${e.message}", e)
            closeUsbDirect()
            false
        }
    }

    fun configureStream(
        sampleRateHz: Int,
        bitDepth: Int,
        channels: Int,
        isDoP: Boolean,
        preferDirectUsb: Boolean,
        lowLatency: Boolean = false
    ): OutputBackend {
        synchronized(lock) {
            synchronized(streamIoLock) {
                stopFallbackTrack()
                closeAlsa()

            val safeCh = channels.coerceIn(1, 2)
            val targetBitDepth = if (isDoP) 24 else bitDepth.coerceIn(16, 32)

            // 1. Primary path: Direct USB Audio UAC1/UAC2 (claim exclusively ONLY while streaming!)
            if (preferDirectUsb) {
                if (uacCaps?.valid != true) {
                    val dev = findFirstUsbAudioDevice()
                    if (dev != null && usbManager.hasPermission(dev)) {
                        openUsbDevice(dev)
                    }
                }
                if (uacCaps?.valid == true) {
                    NativeAudioEngine.uacStopStreaming()
                    if (NativeAudioEngine.uacConfigure(sampleRateHz, targetBitDepth, safeCh, lowLatency)) {
                        activeSampleRateHz = NativeAudioEngine.uacActiveSampleRate()
                        activeBitDepth = NativeAudioEngine.uacActiveBitDepth()
                        urbLatencyMs = NativeAudioEngine.uacUrbLatencyMs()
                        isDoPActive = isDoP && activeSampleRateHz == sampleRateHz && activeBitDepth >= 24
                        isBitPerfect = (activeSampleRateHz == sampleRateHz) &&
                            (activeBitDepth >= targetBitDepth || (isDoP && activeBitDepth >= 24))
                        currentBackend = OutputBackend.USB_UAC_DIRECT
                        BridgeStateRepository.appendLog(
                            "DAC LOCK [UAC Direct ${urbLatencyMs}ms]: ${activeBitDepth}-bit / ${activeSampleRateHz / 1000.0} kHz" +
                                if (isDoPActive) " (DoP DSD)" else if (isBitPerfect) " (Bit-Perfect)" else ""
                        )
                        publishDacStatus()
                        return currentBackend
                    }
                }
            }

            // 2. Secondary path: Root ALSA Hardware Direct (HTC 5G Hub has Magisk Root!)
            if (preferDirectUsb && BridgeStateRepository.isRootAvailable.value) {
                val card = NativeAudioEngine.alsaDetectUsbCard()
                if (card >= 0) {
                    try {
                        Runtime.getRuntime().exec(arrayOf("su", "-c", "chmod 666 /dev/snd/pcmC${card}D0p /dev/snd/controlC${card}")).waitFor()
                    } catch (_: Exception) {}
                    if (NativeAudioEngine.alsaOpen(card, 0, sampleRateHz, targetBitDepth, safeCh)) {
                        alsaCardIndex = card
                        activeSampleRateHz = NativeAudioEngine.alsaActiveSampleRate()
                        activeBitDepth = NativeAudioEngine.alsaActiveBitDepth()
                        isDoPActive = isDoP && activeSampleRateHz == sampleRateHz && activeBitDepth >= 24
                        isBitPerfect = (activeSampleRateHz == sampleRateHz)
                        currentBackend = OutputBackend.ALSA_ROOT_DIRECT
                        BridgeStateRepository.appendLog(
                            "DAC LOCK [ALSA Root card=$card]: ${activeBitDepth}-bit / ${activeSampleRateHz / 1000.0} kHz"
                        )
                        publishDacStatus()
                        return currentBackend
                    }
                }
            }

            // 3. Fallback path: Android AudioTrack (works even without USB DAC attached)
            openFallbackAudioTrack(sampleRateHz, targetBitDepth, safeCh)
            publishDacStatus()
            return currentBackend
            }
        }
    }

    fun writeAudioPacket(data: ByteArray, offset: Int, byteLen: Int, wireFormat: Int, channels: Int): Boolean {
        if (byteLen <= 0) return true
        synchronized(streamIoLock) {
            return when (currentBackend) {
                OutputBackend.USB_UAC_DIRECT -> {
                    NativeAudioEngine.uacWriteBytes(data, offset, byteLen, wireFormat, channels)
                }
                OutputBackend.ALSA_ROOT_DIRECT -> {
                    NativeAudioEngine.alsaWriteBytes(data, offset, byteLen, wireFormat, channels)
                }
                OutputBackend.ANDROID_AUDIOTRACK -> {
                    writeToAudioTrack(data, offset, byteLen, wireFormat)
                }
                OutputBackend.IDLE -> false
            }
        }
    }

    fun setHardwareVolumeDb(db: Float) {
        synchronized(lock) {
            if (currentBackend == OutputBackend.USB_UAC_DIRECT) {
                NativeAudioEngine.uacSetHardwareVolumeDb(db)
            } else if (currentBackend == OutputBackend.ANDROID_AUDIOTRACK) {
                val linear = Math.pow(10.0, (db.coerceIn(-60f, 0f) / 20.0)).toFloat().coerceIn(0f, 1f)
                try { audioTrack?.setVolume(linear) } catch (_: Exception) {}
            }
        }
    }

    fun stopStreamOutput() {
        synchronized(lock) {
            synchronized(streamIoLock) {
                if (currentBackend == OutputBackend.USB_UAC_DIRECT) {
                    NativeAudioEngine.uacStopStreaming()
                }
                // Release & re-attach Linux kernel snd-usb-audio driver immediately when idle
                // so YouTube/SmartTube/Netflix/Spotify on Mi Box ALWAYS play out through USB!
                if (usbConnection != null) {
                    closeUsbDirect()
                    UsbAudioArbitration.broadcastRelease(context, "stream_stopped")
                    BridgeStateRepository.appendLog("Đã nhả USB DAC về hệ thống Android -> mọi app khác xuất qua USB bình thường")
                }
                stopFallbackTrack()
                closeAlsa()
                currentBackend = OutputBackend.IDLE
                activeSampleRateHz = 0
                activeBitDepth = 0
                isBitPerfect = false
                isDoPActive = false
                publishDacStatus()
            }
        }
    }

    fun releaseAll() {
        synchronized(lock) {
            synchronized(streamIoLock) {
                stopFallbackTrack()
                closeAlsa()
                closeUsbDirect()
                currentBackend = OutputBackend.IDLE
                activeSampleRateHz = 0
                activeBitDepth = 0
                isBitPerfect = false
                isDoPActive = false
                publishDacStatus()
            }
        }
    }

    private fun openFallbackAudioTrack(sampleRateHz: Int, bitDepth: Int, channels: Int) {
        val safeRate = sampleRateHz.coerceIn(8000, 192000)
        val chMask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val useFloat = bitDepth > 16
        val encoding = if (useFloat) AudioFormat.ENCODING_PCM_FLOAT else AudioFormat.ENCODING_PCM_16BIT

        val minBuf = AudioTrack.getMinBufferSize(safeRate, chMask, encoding).coerceAtLeast(8192)
        val bufSize = minBuf * 2

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(safeRate)
            .setChannelMask(chMask)
            .setEncoding(encoding)
            .build()

        val builder = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }

        val track = builder.build()
        track.play()
        audioTrack = track
        currentBackend = OutputBackend.ANDROID_AUDIOTRACK
        activeSampleRateHz = track.sampleRate
        activeBitDepth = if (useFloat) 24 else 16
        isBitPerfect = false
        isDoPActive = false
        BridgeStateRepository.appendLog("Fallback AudioTrack: ${activeSampleRateHz / 1000.0} kHz (${if (useFloat) "Float32" else "16-bit"})")
    }

    private fun writeToAudioTrack(data: ByteArray, offset: Int, byteLen: Int, wireFormat: Int): Boolean {
        val track = audioTrack ?: return false
        if (wireFormat == WifiAudioProtocol.WIRE_DOP_S24_IN_S32) {
            // DoP cannot be sent to Android AudioTrack mixer (would sound like white noise)
            return true
        }
        return try {
            if (track.audioFormat == AudioFormat.ENCODING_PCM_FLOAT) {
                val samples = convertToFloatArray(data, offset, byteLen, wireFormat)
                if (samples > 0) {
                    track.write(fallbackFloatBuf, 0, samples, AudioTrack.WRITE_BLOCKING)
                }
            } else {
                val samples = convertToShortArray(data, offset, byteLen, wireFormat)
                if (samples > 0) {
                    track.write(fallbackShortBuf, 0, samples, AudioTrack.WRITE_BLOCKING)
                }
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "AudioTrack write error: ${e.message}")
            false
        }
    }

    private fun convertToFloatArray(data: ByteArray, offset: Int, byteLen: Int, wireFormat: Int): Int {
        val bb = ByteBuffer.wrap(data, offset, byteLen).order(ByteOrder.LITTLE_ENDIAN)
        return when (wireFormat) {
            WifiAudioProtocol.WIRE_PCM_F32_LE -> {
                val count = byteLen / 4
                if (fallbackFloatBuf.size < count) fallbackFloatBuf = FloatArray(count)
                for (i in 0 until count) fallbackFloatBuf[i] = bb.float
                count
            }
            WifiAudioProtocol.WIRE_PCM_S32_MSB -> {
                val count = byteLen / 4
                if (fallbackFloatBuf.size < count) fallbackFloatBuf = FloatArray(count)
                for (i in 0 until count) fallbackFloatBuf[i] = bb.int / 2147483648f
                count
            }
            WifiAudioProtocol.WIRE_PCM_S24_LE -> {
                val count = byteLen / 3
                if (fallbackFloatBuf.size < count) fallbackFloatBuf = FloatArray(count)
                var p = offset
                for (i in 0 until count) {
                    val v = (data[p].toInt() and 0xFF) or
                        ((data[p + 1].toInt() and 0xFF) shl 8) or
                        (data[p + 2].toInt() shl 16)
                    fallbackFloatBuf[i] = v / 8388608f
                    p += 3
                }
                count
            }
            WifiAudioProtocol.WIRE_PCM_S16_LE -> {
                val count = byteLen / 2
                if (fallbackFloatBuf.size < count) fallbackFloatBuf = FloatArray(count)
                for (i in 0 until count) fallbackFloatBuf[i] = bb.short / 32768f
                count
            }
            else -> 0
        }
    }

    private fun convertToShortArray(data: ByteArray, offset: Int, byteLen: Int, wireFormat: Int): Int {
        val bb = ByteBuffer.wrap(data, offset, byteLen).order(ByteOrder.LITTLE_ENDIAN)
        return when (wireFormat) {
            WifiAudioProtocol.WIRE_PCM_S16_LE -> {
                val count = byteLen / 2
                if (fallbackShortBuf.size < count) fallbackShortBuf = ShortArray(count)
                for (i in 0 until count) fallbackShortBuf[i] = bb.short
                count
            }
            WifiAudioProtocol.WIRE_PCM_S32_MSB -> {
                val count = byteLen / 4
                if (fallbackShortBuf.size < count) fallbackShortBuf = ShortArray(count)
                for (i in 0 until count) fallbackShortBuf[i] = (bb.int shr 16).toShort()
                count
            }
            WifiAudioProtocol.WIRE_PCM_S24_LE -> {
                val count = byteLen / 3
                if (fallbackShortBuf.size < count) fallbackShortBuf = ShortArray(count)
                var p = offset
                for (i in 0 until count) {
                    val hi = ((data[p + 2].toInt() shl 8) or (data[p + 1].toInt() and 0xFF)).toShort()
                    fallbackShortBuf[i] = hi
                    p += 3
                }
                count
            }
            WifiAudioProtocol.WIRE_PCM_F32_LE -> {
                val count = byteLen / 4
                if (fallbackShortBuf.size < count) fallbackShortBuf = ShortArray(count)
                for (i in 0 until count) {
                    val f = bb.float.coerceIn(-1f, 1f)
                    fallbackShortBuf[i] = (f * 32767f).toInt().toShort()
                }
                count
            }
            else -> 0
        }
    }

    private fun stopFallbackTrack() {
        try { audioTrack?.pause() } catch (_: Exception) {}
        try { audioTrack?.flush() } catch (_: Exception) {}
        try { audioTrack?.release() } catch (_: Exception) {}
        audioTrack = null
    }

    private fun closeAlsa() {
        if (alsaCardIndex >= 0) {
            try { NativeAudioEngine.alsaClose() } catch (_: Exception) {}
            alsaCardIndex = -1
        }
    }

    private fun closeUsbDirect() {
        try { NativeAudioEngine.uacClose() } catch (_: Exception) {}
        val conn = usbConnection
        if (conn != null) {
            claimedInterfaces.forEach { iface ->
                try { conn.releaseInterface(iface) } catch (_: Exception) {}
            }
            try { conn.close() } catch (_: Exception) {}
        }
        claimedInterfaces = emptyList()
        usbConnection = null
        activeUsbDevice = null
        uacCaps = null
    }

    private fun findFirstUsbAudioDevice(): UsbDevice? {
        return usbManager.deviceList.values.firstOrNull { isUsbAudioDevice(it) }
    }

    private fun isUsbAudioDevice(dev: UsbDevice): Boolean {
        if (dev.deviceClass == UsbConstants.USB_CLASS_HUB) return false
        if (dev.deviceClass == UsbConstants.USB_CLASS_AUDIO) return true
        for (i in 0 until dev.interfaceCount) {
            if (dev.getInterface(i).interfaceClass == UsbConstants.USB_CLASS_AUDIO) {
                return true
            }
        }
        return false
    }

    private fun formatDeviceName(dev: UsbDevice?): String {
        if (dev == null) return "USB DAC"
        val prod = dev.productName?.trim().orEmpty()
        val mfg = dev.manufacturerName?.trim().orEmpty()
        val vidPid = "%04X:%04X".format(dev.vendorId, dev.productId)
        return when {
            prod.isNotEmpty() && mfg.isNotEmpty() && !prod.contains(mfg, ignoreCase = true) -> "$mfg $prod ($vidPid)"
            prod.isNotEmpty() -> "$prod ($vidPid)"
            mfg.isNotEmpty() -> "$mfg USB DAC ($vidPid)"
            else -> "USB Audio DAC ($vidPid)"
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUsbDevice(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    private fun publishDacStatus() {
        val caps = uacCaps ?: cachedUacCaps
        val matched = if (isUsbDacPresent || (caps?.valid == true)) {
            com.wifihires.audio.audio.DacCatalogLookup.identify(dacName)
        } else null
        val maxRate = caps?.maxSampleRateHz ?: caps?.supportedRatesHz?.maxOrNull() ?: 0
        val maxBits = caps?.maxBitDepth ?: 0
        BridgeStateRepository.updateReceiverTelemetry { old ->
            old.copy(
                dacConnected = isUsbDacPresent || (caps?.valid == true),
                dacName = dacName,
                backend = currentBackend,
                lockedSampleRateHz = activeSampleRateHz,
                lockedBitDepth = activeBitDepth,
                maxSampleRateHz = maxRate,
                maxBitDepth = maxBits,
                dacChipName = matched?.chipName.orEmpty(),
                dacSinadDb = matched?.sinadDb ?: 0,
                isBitPerfect = isBitPerfect,
                isDoP = isDoPActive,
                supportsDoP = caps?.supportsDoP == true,
                supportedRatesHz = caps?.supportedRatesHz?.toList() ?: emptyList()
            )
        }
    }
}
