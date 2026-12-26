package com.ramin.modemglass

import android.app.Application
import com.ramin.modemglass.data.DeviceStore
import com.ramin.modemglass.data.DeviceWatch
import com.ramin.modemglass.data.WatchService
import com.ramin.modemglass.data.Prefs
import com.ramin.modemglass.data.Repo
import com.ramin.modemglass.ui.Fonts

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
        // best effort: the user just opened the app, so a foreground start is allowed
        try {
            if (Prefs.watchAlways) WatchService.start(this)
        } catch (_: Throwable) {
        }
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
