package com.ramin.modemglass

import android.app.Application
import com.ramin.modemglass.data.DeviceWatch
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
        DeviceWatch.schedule(this)
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
