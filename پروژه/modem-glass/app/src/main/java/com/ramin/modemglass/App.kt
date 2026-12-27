package com.ramin.modemglass

import android.app.Application
import com.ramin.modemglass.data.DeviceStore
import com.ramin.modemglass.data.Gateway
import com.ramin.modemglass.data.DeviceWatch
import com.ramin.modemglass.data.WatchService
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.Repo
import com.ramin.modemglass.ui.Fonts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Prefs.init(this)
        Fonts.init(this)
        Repo.init(this)
        DeviceStore.load(this)
        DeviceWatch.ensureChannels(this)
        DeviceWatch.schedule(this)
        // find the real gateway once at start-up so every screen already knows the
        // modem's address (no hardcoded 192.168.1.1 anywhere)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val info = Gateway.detect(this@App)
                com.ramin.modemglass.data.RouterApi.configure(info.url)
            } catch (_: Throwable) {
            }
        }
        // best effort: the user just opened the app, so a foreground start is allowed
        try {
            if (Prefs.watchAlways && !Prefs.watchOnlyForeground) WatchService.start(this)
        } catch (_: Throwable) {
        }
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
