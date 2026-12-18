package com.ramin.arenaweb

import android.app.Application

/**
 * Application — گرم‌کردن اتصال به arena.ai از همان لحظه شروع اپ
 * تا همزمان با انیمیشن Ramin، صفحه سریع‌تر آماده شود.
 */
class ArenaWebApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Preconnect در پس‌زمینه؛ بلاک نمی‌کند.
        PreconnectHelper.preconnect()
    }
}
