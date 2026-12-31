package com.wifihires.audio.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wifihires.audio.BridgeStateRepository
import com.wifihires.audio.model.AppRole

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            BridgeStateRepository.init(context)
            val s = BridgeStateRepository.settings.value
            if (s.role == AppRole.RECEIVER && s.autoStartReceiverOnBoot) {
                HiResReceiverService.start(context)
            }
        }
    }
}
