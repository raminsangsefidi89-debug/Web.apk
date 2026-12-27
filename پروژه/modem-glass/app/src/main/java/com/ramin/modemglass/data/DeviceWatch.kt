package com.ramin.modemglass.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ramin.modemglass.MainActivity
import com.ramin.modemglass.R
import java.util.concurrent.TimeUnit

/**
 * Notifications for the network watcher plus a periodic worker that covers the times
 * the foreground service cannot run. Two channels: a silent ongoing one for the
 * "always watching" status, and an alerting one for joins/leaves.
 */
object DeviceWatch {

    const val CHANNEL_WATCH = "dl2640_watch"
    const val CHANNEL_ALERTS = "dl2640_alerts"

    fun ensureChannels(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val watch = NotificationChannel(
                    CHANNEL_WATCH, "Always watching", NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Silent status of the background network watcher"
                    setShowBadge(false)
                }
                val alerts = NotificationChannel(
                    CHANNEL_ALERTS, "Network alerts", NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "A device joined or left your network"
                }
                nm.createNotificationChannel(watch)
                nm.createNotificationChannel(alerts)
            }
        } catch (_: Throwable) {
        }
    }

    fun updateOngoing(context: Context, notification: Notification) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(WatchService.NOTIF_ID, notification)
        } catch (_: Throwable) {
        }
    }

    /** [id] keeps repeated alerts of the same kind from stacking up. */
    fun alert(context: Context, title: String, text: String, id: Int = 0) {
        try {
            ensureChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val n = NotificationCompat.Builder(context, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(openDevices(context, 3))
                .build()
            val safeId = if (id > 0) id else (System.currentTimeMillis() % 100000).toInt() + 10
            nm.notify(safeId, n)
        } catch (_: Throwable) {
        }
    }

    /** Kept for the Settings "test notification" button. */
    fun notify(context: Context, title: String, text: String) = alert(context, title, text)

    private fun openDevices(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra("screen", "devices")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context, requestCode, intent,
            if (android.os.Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
    }

    fun schedule(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<DeviceWatchWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "dl2640_device_watch",
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        } catch (_: Throwable) {
        }
    }

    fun runNow(context: Context) {
        try {
            if (!Prefs.notifications) return
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<DeviceWatchWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueue(request)
        } catch (_: Throwable) {
        }
    }

    fun cancel(context: Context) {
        try {
            WorkManager.getInstance(context).cancelUniqueWork("dl2640_device_watch")
        } catch (_: Throwable) {
        }
    }

    /** Starts or stops the always-on watcher according to the saved preference. */
    fun applyPreference(context: Context) {
        ensureChannels(context)
        // «فقط وقتی صفحهٔ دستگاه‌ها باز است»: هیچ سرویس و هیچ کار زمان‌بندی‌شده‌ای
        // در پس‌زمینه نمی‌ماند؛ خودِ صفحه هر ۲۰ ثانیه اسکن می‌کند.
        if (Prefs.watchOnlyForeground) {
            WatchService.stop(context)
            cancel(context)
            return
        }
        if (Prefs.watchAlways) {
            WatchService.start(context)
            schedule(context)
        } else {
            WatchService.stop(context)
            cancel(context)
        }
    }
}

class DeviceWatchWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        try {
            if (!Prefs.notifications) return Result.success()
            // the foreground service already keeps the list fresh; do not double alert
            if (WatchService.running) return Result.success()
            val net = NetScan.currentNet(ctx) ?: return Result.success()
            val found = ArrayList<Device>()
            try {
                RouterApi.configure(Prefs.routerUrl)
                var st = RouterApi.status(false)
                if (st.reachable && !st.loggedIn && Prefs.autoLogin) {
                    if (RouterApi.login()) st = RouterApi.status(false)
                }
                if (st.reachable && st.loggedIn) found.addAll(RouterApi.devices())
            } catch (_: Throwable) {
            }
            try {
                NetScan.sweep(net, timeout = 100, concurrency = 48).forEach { found.add(it) }
            } catch (_: Throwable) {
            }
            val (fresh, _, _) = DeviceStore.apply(ctx, found)
            if (fresh.isNotEmpty()) {
                val first = fresh.first()
                val extra = if (fresh.size > 1) " (+${fresh.size - 1} more)" else ""
                DeviceWatch.alert(
                    ctx,
                    "New device on your network",
                    "${first.label} joined with IP ${first.ip}$extra"
                )
            }
        } catch (_: Throwable) {
        }
        return Result.success()
    }
}
