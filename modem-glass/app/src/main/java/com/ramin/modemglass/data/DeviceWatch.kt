package com.ramin.modemglass.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ramin.modemglass.MainActivity
import com.ramin.modemglass.R
import java.util.concurrent.TimeUnit

/** پایش دوره‌ای دستگاه‌های شبکه و اطلاع‌رسانی ورود دستگاه جدید */
object DeviceWatch {

    const val CHANNEL_ID = "modem_glass_alerts"

    fun schedule(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<DeviceWatchWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "modem_glass_device_watch",
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        } catch (_: Throwable) {
        }
    }

    /** One immediate check when the app opens, so the alert list is never stale. */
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
            WorkManager.getInstance(context).cancelUniqueWork("modem_glass_device_watch")
        } catch (_: Throwable) {
        }
    }

    fun notify(context: Context, title: String, text: String) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val ch = NotificationChannel(CHANNEL_ID, "Network alerts", NotificationManager.IMPORTANCE_DEFAULT)
                ch.description = "Alerts when a new device joins your network"
                nm.createNotificationChannel(ch)
            }
            val intent = Intent(context, MainActivity::class.java).apply {
                putExtra("screen", "devices")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val flags = if (android.os.Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
            val pi = PendingIntent.getActivity(context, 1, intent, flags)
            val n = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(1001, n)
        } catch (_: Throwable) {
        }
    }
}

class DeviceWatchWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        try {
            if (!Prefs.notifications) return Result.success()
            val found = ArrayList<Device>()
            try {
                RouterApi.configure(Prefs.routerUrl)
                found.addAll(RouterApi.devices())
            } catch (_: Throwable) {
            }
            for ((ip, mac) in NetScan.arpTable()) {
                found.add(Device(ip, mac, "", Oui.vendorFor(mac), true, "arp"))
            }
            if (found.isEmpty()) {
                // the panel is not answering: a quick local sweep still tells us who is here
                val net = NetScan.currentNet(ctx)
                if (net != null) {
                    try {
                        found.addAll(NetScan.sweep(net, timeout = 90, concurrency = 48))
                    } catch (_: Throwable) {
                    }
                }
            }
            val known = Prefs.knownMacs.toMutableSet()
            val fresh = found.filter { it.mac.isNotEmpty() && it.mac != RouterApi.routerMac && !known.contains(it.mac) }
            if (fresh.isNotEmpty()) {
                val first = fresh.first()
                val name = first.name.ifEmpty { first.vendor.ifEmpty { "Unknown device" } }
                DeviceWatch.notify(
                    ctx,
                    "New device on the network",
                    "$name joined with IP ${first.ip}" + if (fresh.size > 1) " (+${fresh.size - 1} more)" else ""
                )
            }
            known.addAll(found.mapNotNull { it.mac.takeIf { m -> m.isNotEmpty() } })
            Prefs.knownMacs = known
        } catch (_: Throwable) {
        }
        return Result.success()
    }
}
