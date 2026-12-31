package com.wifihires.audio

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import com.wifihires.audio.model.StreamProfile
import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * Shared Daybase-styled custom Notification builder for both Sender & Receiver services.
 * Includes:
 * - Collapsed view: Title + live volume % + interactive `− [orange bar] +` strip
 * - Expanded view: Title + status + `Tắt/Bật` + `− [orange bar] +` + 3 streaming mode pills (hideable)
 */
object NotificationUiHelper {
    const val EXTRA_VOLUME_PCT = "volume_pct"
    const val VOLUME_STEP_PCT = 5

    fun volumePercentToDb(percent: Int): Float {
        val p = percent.coerceIn(0, 100)
        if (p == 0) return -60f
        if (p == 100) return 0f
        return (20.0 * log10(p / 100.0)).toFloat().coerceIn(-48f, 0f)
    }

    fun dbToVolumePercent(db: Float): Int {
        if (db <= -48f) return 0
        if (db >= -0.05f) return 100
        return (Math.pow(10.0, (db / 20.0)) * 100.0).roundToInt().coerceIn(0, 100)
    }

    fun build(
        context: Context,
        channelId: String,
        titlePrefix: String,
        subtitleText: String,
        activeProfile: StreamProfile,
        showModes: Boolean,
        volumePercent: Int,
        muted: Boolean,
        serviceClass: Class<*>,
        actionSetProfile: String,
        extraProfile: String,
        actionVolDown: String,
        actionVolUp: String,
        actionMuteToggle: String,
        reqCodeBase: Int
    ): Notification {
        val displayVol = if (muted) 0 else volumePercent.coerceIn(0, 100)
        val db = volumePercentToDb(displayVol)
        val volShort = if (muted || displayVol == 0) "TẮT" else "$displayVol%"
        val volLong = if (muted || displayVol == 0) "TẮT TIẾNG" else "$displayVol% · ${db.roundToInt()}dB"

        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun servicePi(action: String, reqCode: Int, profileName: String? = null): PendingIntent {
            val intent = Intent(context, serviceClass).setAction(action)
            if (profileName != null) intent.putExtra(extraProfile, profileName)
            return PendingIntent.getService(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val volDownPi = servicePi(actionVolDown, reqCodeBase + 20)
        val volUpPi = servicePi(actionVolUp, reqCodeBase + 21)
        val mutePi = servicePi(actionMuteToggle, reqCodeBase + 22)

        // Collapsed RemoteViews (56dp clean card with interactive − [bar] + right in shade!)
        val collapsed = RemoteViews(context.packageName, R.layout.notif_hires_collapsed).apply {
            setTextViewText(R.id.notif_title, "$titlePrefix · ${activeProfile.label}")
            setTextViewText(R.id.notif_vol_label, volShort)
            setProgressBar(R.id.notif_vol_bar, 100, displayVol, false)
            setOnClickPendingIntent(R.id.notif_btn_vol_down, volDownPi)
            setOnClickPendingIntent(R.id.notif_btn_vol_up, volUpPi)
        }

        // Expanded RemoteViews (full title + status + Mute/-/[bar]/+ + 3 mode pills!)
        val expanded = RemoteViews(context.packageName, R.layout.notif_hires_expanded).apply {
            setTextViewText(R.id.notif_title, "$titlePrefix · ${activeProfile.label} (${activeProfile.shortSpec})")
            setTextViewText(R.id.notif_subtitle, subtitleText)
            setTextViewText(R.id.notif_vol_label, volLong)
            setProgressBar(R.id.notif_vol_bar, 100, displayVol, false)
            setTextViewText(R.id.notif_btn_mute, if (muted) "Bật" else "Tắt")
            setInt(
                R.id.notif_btn_mute,
                "setBackgroundResource",
                if (muted) R.drawable.notif_pill_active else R.drawable.notif_pill_idle
            )
            setTextColor(
                R.id.notif_btn_mute,
                if (muted) Color.parseColor("#140B04") else Color.parseColor("#F5F5F7")
            )
            setOnClickPendingIntent(R.id.notif_btn_mute, mutePi)
            setOnClickPendingIntent(R.id.notif_btn_vol_down, volDownPi)
            setOnClickPendingIntent(R.id.notif_btn_vol_up, volUpPi)

            if (showModes) {
                setViewVisibility(R.id.notif_modes_row, View.VISIBLE)
                val mapping = listOf(
                    Triple(R.id.notif_mode_movie, StreamProfile.MOVIE, 0),
                    Triple(R.id.notif_mode_mv, StreamProfile.MUSIC_VIDEO, 1),
                    Triple(R.id.notif_mode_audiophile, StreamProfile.AUDIOPHILE_MASTER, 2)
                )
                for ((viewId, profile, idx) in mapping) {
                    val selected = profile == activeProfile
                    setTextViewText(
                        viewId,
                        if (selected) "● ${profile.notifLabel}" else profile.notifLabel
                    )
                    setInt(
                        viewId,
                        "setBackgroundResource",
                        if (selected) R.drawable.notif_pill_active else R.drawable.notif_pill_idle
                    )
                    setTextColor(
                        viewId,
                        if (selected) Color.parseColor("#140B04") else Color.parseColor("#F5F5F7")
                    )
                    setOnClickPendingIntent(
                        viewId,
                        servicePi(actionSetProfile, reqCodeBase + idx, profile.name)
                    )
                }
            } else {
                setViewVisibility(R.id.notif_modes_row, View.GONE)
            }
        }

        // Explicitly force solid dark Daybase card background via RemoteViews
        collapsed.setInt(R.id.notif_root, "setBackgroundResource", R.drawable.notif_card_bg)
        expanded.setInt(R.id.notif_root_big, "setBackgroundResource", R.drawable.notif_card_bg)

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("$titlePrefix · ${activeProfile.label} (${activeProfile.shortSpec})")
            .setContentText("$subtitleText · Âm lượng $volShort")
            .setContentIntent(contentIntent)
            .setCustomContentView(collapsed)
            .setCustomBigContentView(expanded)
            .setColor(Color.parseColor("#FF7A2F"))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)

        if (!showModes) {
            builder.setPriority(NotificationCompat.PRIORITY_LOW)
        }
        return builder.build()
    }
}
