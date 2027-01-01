package com.wifihires.audio.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log

/**
 * Universal zero-prompt, zero-lag, Last-Owner-Wins USB Audio arbitration across all apps:
 * - Own ecosystem (`Wi-Fi Hi-Res Bridge`, `Hires-DAC`, `Sound-DAC`, `usb-dac-bridge`, future apps):
 *   via `com.hires.audio.ACTION_USB_AUDIO_CLAIM` / `ACTION_USB_AUDIO_RELEASE` + legacy
 *   `com.mibox.usbdacbridge.ACTION_YIELD_USB`.
 * - Third-party apps (`YouTube`, `SmartTube`, `Spotify`, `Netflix`, etc.):
 *   via standard Android `AudioFocus` (`AUDIOFOCUS_GAIN` / `AUDIOFOCUS_LOSS`).
 *
 * Whichever app the user most recently opened/used to play audio AUTOMATICALLY wins the USB DAC,
 * and every other app immediately releases USB & rebinds Linux kernel `snd-usb-audio` with zero
 * prompts, zero EBUSY conflicts, and zero audioserver stalls.
 */
object UsbAudioArbitration {
    private const val TAG = "UsbAudioArbitration"

    const val ACTION_USB_AUDIO_CLAIM = "com.hires.audio.ACTION_USB_AUDIO_CLAIM"
    const val ACTION_USB_AUDIO_RELEASE = "com.hires.audio.ACTION_USB_AUDIO_RELEASE"
    const val ACTION_LEGACY_YIELD_USB = "com.mibox.usbdacbridge.ACTION_YIELD_USB"
    const val ACTION_LEGACY_RESUME_USB = "com.mibox.usbdacbridge.ACTION_RESUME_USB"

    const val EXTRA_OWNER_PACKAGE = "owner_package"
    const val EXTRA_TIMESTAMP_MS = "timestamp_ms"
    const val EXTRA_REASON = "reason"

    fun broadcastClaim(context: Context, reason: String) {
        val ts = System.currentTimeMillis()
        try {
            val intent = Intent(ACTION_USB_AUDIO_CLAIM).apply {
                putExtra(EXTRA_OWNER_PACKAGE, context.packageName)
                putExtra("owner_mode", "DIRECT_USB")
                putExtra(EXTRA_TIMESTAMP_MS, ts)
                putExtra(EXTRA_REASON, reason)
            }
            context.sendBroadcast(intent)
            // Explicit broadcast to static USB DAC Bridge receiver (required on Android 8+ for manifest receivers)
            try {
                context.sendBroadcast(
                    Intent(ACTION_LEGACY_YIELD_USB).apply {
                        setPackage("com.mibox.usbdacbridge")
                        addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                    }
                )
            } catch (_: Exception) {}
            Log.i(TAG, "Broadcasted USB CLAIM owner=${context.packageName} reason=$reason")
        } catch (e: Exception) {
            Log.w(TAG, "broadcastClaim failed: ${e.message}")
        }
    }

    fun broadcastRelease(context: Context, reason: String) {
        val ts = System.currentTimeMillis()
        try {
            val intent = Intent(ACTION_USB_AUDIO_RELEASE).apply {
                putExtra(EXTRA_OWNER_PACKAGE, context.packageName)
                putExtra(EXTRA_TIMESTAMP_MS, ts)
                putExtra(EXTRA_REASON, reason)
            }
            context.sendBroadcast(intent)
            try {
                context.sendBroadcast(
                    Intent(ACTION_LEGACY_RESUME_USB).apply {
                        setPackage("com.mibox.usbdacbridge")
                        addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                    }
                )
            } catch (_: Exception) {}
            Log.i(TAG, "Broadcasted USB RELEASE owner=${context.packageName} reason=$reason")
        } catch (e: Exception) {
            Log.w(TAG, "broadcastRelease failed: ${e.message}")
        }
    }

    class Receiver(
        private val myPackage: String,
        private val onYieldRequested: (ownerPackage: String, reason: String) -> Unit
    ) : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                ACTION_USB_AUDIO_CLAIM -> {
                    val owner = intent.getStringExtra(EXTRA_OWNER_PACKAGE).orEmpty()
                    if (owner.isBlank() || owner == myPackage) return
                    val reason = intent.getStringExtra(EXTRA_REASON).orEmpty().ifBlank { "other_app_claimed_usb" }
                    Log.i(TAG, "Yielding USB DAC to $owner ($reason)")
                    onYieldRequested(owner, reason)
                }
                ACTION_LEGACY_YIELD_USB -> {
                    Log.i(TAG, "Yielding USB DAC (legacy ACTION_YIELD_USB)")
                    onYieldRequested("legacy_usb_app", "ACTION_YIELD_USB")
                }
            }
        }
    }

    fun registerYieldReceiver(context: Context, receiver: BroadcastReceiver) {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_AUDIO_CLAIM)
            addAction(ACTION_LEGACY_YIELD_USB)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
    }

    fun requestAudioFocus(
        audioManager: AudioManager,
        listener: AudioManager.OnAudioFocusChangeListener
    ): AudioFocusRequest? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener(listener)
                    .build()
                audioManager.requestAudioFocus(req)
                req
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    listener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "requestAudioFocus failed: ${e.message}")
            null
        }
    }

    fun abandonAudioFocus(
        audioManager: AudioManager,
        request: AudioFocusRequest?,
        listener: AudioManager.OnAudioFocusChangeListener
    ) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && request != null) {
                audioManager.abandonAudioFocusRequest(request)
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(listener)
            }
        } catch (_: Exception) {}
    }
}
