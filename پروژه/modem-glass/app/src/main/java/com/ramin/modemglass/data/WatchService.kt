package com.ramin.modemglass.data

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import com.ramin.modemglass.MainActivity
import com.ramin.modemglass.R

/**
 * Always-on network watcher.
 *
 * A foreground service keeps a low-priority notification alive and re-reads the LAN
 * every [INTERVAL_MS]: the modem's DHCP table first, then the kernel ARP cache, then a
 * fast TCP sweep when needed. Every device that answers is remembered, joins/leaves are
 * logged, and a brand-new device raises its own alert.
 */
class WatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null
    private var cycle = 0

    override fun onCreate() {
        super.onCreate()
        DeviceStore.load(this)
        running = true
        DeviceWatch.ensureChannels(this)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIF_ID,
                    buildNotification(DeviceStore.onlineCount(), "Watching the network…"),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIF_ID, buildNotification(DeviceStore.onlineCount(), "Watching the network…"))
            }
        } catch (t: Throwable) {
            // the system refused the foreground start: schedule the fallback worker instead
            running = false
            DeviceWatch.schedule(this)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (loop == null) {
            loop = scope.launch {
                while (isActive) {
                    try {
                        tick()
                    } catch (_: Throwable) {
                    }
                    delay(INTERVAL_MS)
                }
            }
        }
        return START_STICKY
    }

    private suspend fun tick() {
        DeviceStore.checking.value = true
        val found = withContext(Dispatchers.IO) { collect() }
        // live list: only what actually answered right now
        Repo.applyLive(found)
        val (fresh, _, left) = DeviceStore.apply(this, found)
        cycle++

        // ---- notifications: only devices that HAVE a real name, and never a MAC
        val named = { ip: String, mac: String, discovered: String ->
            Repo.nameOf(ip, mac, discovered).takeIf { it.isNotBlank() }
        }
        val freshNamed = fresh.mapNotNull { r -> named(r.ip, r.mac, r.name)?.let { n -> n to r } }
        val leftNamed = left.mapNotNull { r -> named(r.ip, r.mac, r.name)?.let { n -> n to r } }

        if (Prefs.notifications) {
            if (freshNamed.isNotEmpty()) {
                val first = freshNamed.first()
                val extra = if (freshNamed.size > 1) " and ${freshNamed.size - 1} more devices" else ""
                DeviceWatch.alert(
                    this,
                    "New device: ${first.first}",
                    "${first.first} joined the network$extra",
                    id = 4301
                )
            }
            for ((name, _) in leftNamed.take(3)) {
                DeviceWatch.alert(
                    this,
                    "$name left the network",
                    "$name stopped answering and was removed from the device list",
                    id = 4302
                )
            }
        }

        val online = Repo.count()
        val onlineNames = Repo.devices.value
            .filter { it.online }
            .map { it.name.trim() }
            .filter { it.isNotEmpty() && it != "This device" }
        val summary = when {
            online == 0 -> "No device answered · checked ${timeText()}"
            onlineNames.isEmpty() -> "$online devices online · no names yet · ${timeText()}"
            else -> onlineNames.take(3).joinToString(" · ") +
                (if (onlineNames.size > 3) " · +${onlineNames.size - 3}" else "") +
                " · ${timeText()}"
        }
        DeviceWatch.updateOngoing(this, buildNotification(onlineNames.size, summary))
        DeviceStore.checking.value = false
    }

    /** DHCP table → ARP cache → fast sweep (full sweep every fifth cycle). */
    private suspend fun collect(): List<Device> {
        val out = LinkedHashMap<String, Device>()
        fun put(d: Device) {
            val key = if (d.mac.isNotEmpty()) d.mac.uppercase() else d.ip
            if (key.isEmpty()) return
            val old = out[key]
            if (old == null || (old.name.isEmpty() && d.name.isNotEmpty())) out[key] = d
        }

        try {
            RouterApi.configure(Prefs.routerUrl)
            var st = RouterApi.status(false)
            if (st.reachable && !st.loggedIn && Prefs.autoLogin) {
                if (RouterApi.login()) st = RouterApi.status(false)
            }
            if (st.reachable && st.loggedIn) RouterApi.devices().forEach { put(it) }
        } catch (_: Throwable) {
        }

        for ((ip, mac) in NetScan.arpTable()) {
            if (ip.startsWith("0.") || mac == "FF:FF:FF:FF:FF:FF") continue
            put(Device(ip, mac, "", Oui.vendorFor(mac), true, "arp"))
        }

        val known = DeviceStore.records.value.filter { it.ip.isNotEmpty() }.take(64)
        val net = NetScan.currentNet(this)
        if (net != null) {
            // probe the addresses we already know, in parallel, so a cycle stays short
            val self = NetScan.selfIp()
            val pending = known.filter { it.ip != self && out.values.none { d -> d.ip == it.ip } }
            withContext(Dispatchers.IO) {
                val gate = kotlinx.coroutines.sync.Semaphore(24)
                kotlinx.coroutines.coroutineScope {
                    pending.map { rec ->
                        async {
                            gate.withPermit {
                                if (NetScan.alive(rec.ip, 110)) {
                                    put(Device(rec.ip, rec.mac, rec.name, rec.vendor, true, "known"))
                                }
                            }
                        }
                    }.forEach { it.await() }
                }
            }
            // a full sweep now and then catches devices that ignore the ports we probe
            if (out.size <= 2 || cycle % 4 == 0) {
                try {
                    NetScan.sweep(net, timeout = 110, concurrency = 48).forEach { put(it) }
                } catch (_: Throwable) {
                }
            }
        }
        return out.values.toList()
    }

    private fun timeText(): String =
        android.text.format.DateFormat.format("HH:mm", System.currentTimeMillis()).toString()

    private fun buildNotification(online: Int, text: String): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra("screen", "devices")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = android.app.PendingIntent.getActivity(
            this, 1, intent, android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val stop = android.app.PendingIntent.getService(
            this, 2, Intent(this, WatchService::class.java).setAction(ACTION_STOP),
            android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val title = when {
            online > 0 -> "$online named devices online"
            else -> "Watching the network"
        }
        return NotificationCompat.Builder(this, DeviceWatch.CHANNEL_WATCH)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .addAction(0, "Stop watching", stop)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        running = false
        loop = null
        scope.cancel()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }

    companion object {
        const val NOTIF_ID = 1001
        const val ACTION_STOP = "com.ramin.modemglass.STOP_WATCH"
        private const val INTERVAL_MS = 60_000L

        @Volatile
        var running: Boolean = false

        fun start(context: Context) {
            try {
                val intent = Intent(context, WatchService::class.java)
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Throwable) {
                // background start not allowed right now; the periodic worker covers us
                DeviceWatch.schedule(context)
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, WatchService::class.java))
            } catch (_: Throwable) {
            }
        }
    }
}
