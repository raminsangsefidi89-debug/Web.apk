package com.ramin.modemglass.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Puts the always-on watcher back after a reboot when the user asked for it. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context ?: return
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        try {
            Prefs.init(ctx)
            if (Prefs.watchAlways) {
                DeviceWatch.ensureChannels(ctx)
                WatchService.start(ctx)
                DeviceWatch.schedule(ctx)
            }
        } catch (_: Throwable) {
        }
    }
}
