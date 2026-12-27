package com.ramin.modemglass.data

import android.content.Context
import com.ramin.modemglass.App
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** وضعیت مشترک برنامه بین صفحه‌ها */
object Repo {

    val status = MutableStateFlow(RouterStatus())
    val devices = MutableStateFlow<List<Device>>(emptyList())
    val scanning = MutableStateFlow(false)
    val scanProgress = MutableStateFlow(0f)
    val refreshing = MutableStateFlow(false)
    val lastRefresh = MutableStateFlow(0L)
    val message = MutableStateFlow("")
    /** متن مرحلهٔ فعلی اسکن (برای انیمیشن مرحله‌به‌مرحله روی صفحهٔ دستگاه‌ها) */
    val scanStep = MutableStateFlow("")
    /** زمان سیستم که هر دستگاه برای آخرین بار واقعاً جواب داد */
    val seenAt = MutableStateFlow<Map<String, Long>>(emptyMap())

    private var enrichJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun init(context: Context) {
        RouterApi.configure(Prefs.routerUrl)
    }

    /**
     * Names arrive while the list is already on screen: every device is resolved in
     * parallel through NameResolver and each hit is merged immediately.
     */
    fun enrichNames() {
        if (enrichJob?.isActive == true) return
        val pending = devices.value.filter { d ->
            Prefs.deviceNames[d.mac.uppercase()].isNullOrBlank() && d.name.isBlank()
        }
        if (pending.isEmpty()) return
        enrichJob = scope.launch {
            NameResolver.enrich(pending) { named ->
                merge(listOf(named))
            }
        }
    }

    /** Same, but for everything (used after a deep scan). */
    fun enrichAllNames() {
        val list = devices.value
        if (list.isEmpty()) return
        scope.launch {
            NameResolver.enrich(list) { named -> merge(listOf(named)) }
        }
    }

    /** خواندن سریع وضعیت + دستگاه‌ها از پنل مودم */
    suspend fun quickRefresh(deep: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        refreshing.value = true
        try {
            RouterApi.configure(Prefs.routerUrl)
            var st = RouterApi.status(deep)
            if (st.reachable && !st.loggedIn && Prefs.autoLogin) {
                if (RouterApi.login()) {
                    st = RouterApi.status(deep)
                }
            }
            status.value = st
            if (st.reachable && st.loggedIn) {
                val list = RouterApi.devices()
                if (list.isNotEmpty()) {
                    merge(list)
                    enrichNames()
                }
            }
            lastRefresh.value = System.currentTimeMillis()
            message.value = when {
                !st.reachable -> "Modem is unreachable — check your Wi-Fi connection"
                !st.loggedIn -> "Auto login failed — check the password in Settings"
                else -> ""
            }
            st.reachable
        } catch (t: Throwable) {
            message.value = "Error: " + (t.message ?: "unknown")
            false
        } finally {
            refreshing.value = false
        }
    }

    /** اسکن کامل شبکه محلی (ping/tcp sweep + جدول ARP) */
    /** Always ends with a usable list: panel table, then a fast local sweep. */
    suspend fun ensureDevices(force: Boolean = false): List<Device> {
        quickRefresh(force)
        if (force || devices.value.none { it.online }) deepScan()
        return devices.value
    }

    suspend fun deepScan(): Int {
        scanning.value = true
        scanProgress.value = 0f
        try {
            val net = NetScan.currentNet(App.instance) ?: return 0
            val found = NetScan.sweep(net) { p -> scanProgress.value = p }
            merge(found)
            enrichAllNames()
            Prefs.lastScanAt = System.currentTimeMillis()
            return found.size
        } catch (t: Throwable) {
            message.value = "Scan failed: " + (t.message ?: "")
            return 0
        } finally {
            scanning.value = false
            scanProgress.value = 0f
        }
    }


    /**
     * اسکن «سخت‌گیرانه»: فقط دستگاهی که همین لحظه جواب می‌دهد.
     *
     *  • هیچ ردیفی از جدول ARP یا جدول اجارهٔ DHCP به‌عنوان «حاضر» پذیرفته نمی‌شود؛
     *    آن دو فقط برای «نام» و «MAC» استفاده می‌شوند.
     *  • هر دستگاهی که ICMP یا یکی از پورت‌های واقعی را جواب دهد، همان لحظه
     *    به فهرست اضافه می‌شود (رادار یکی‌یکی روشن می‌شود).
     *  • در پایان، فهرست به‌طور کامل جایگزین می‌شود؛ پس دستگاهی که در این اسکن
     *    جواب نداده باشد از صفحه حذف می‌شود.
     */
    suspend fun liveScan(): Int = withContext(Dispatchers.IO) {
        scanning.value = true
        scanProgress.value = 0f
        try {
            val net = NetScan.currentNet(App.instance) ?: run {
                message.value = "به وای‌فای وصل نیستی"
                scanStep.value = ""
                scanning.value = false
                return@withContext 0
            }
            scanStep.value = "شبکهٔ محلی: ${net.base}.0/24"

            // نام‌ها از پنل مودم خوانده می‌شوند — فقط برای نام، نه برای حضورداشتن
            val panelNames = HashMap<String, Device>()
            try {
                if (RouterApi.status(false).reachable) {
                    scanStep.value = "خواندن نام دستگاه‌ها از پنل مودم…"
                    RouterApi.devices().forEach { panelNames[it.ip] = it }
                }
            } catch (_: Throwable) {
            }

            scanStep.value = "پینگ + تست پورت روی ۲۵۴ آدرس…"
            val arp = NetScan.arpTable()
            val found = LinkedHashMap<String, Device>()
            val lock = Any()
            val started = System.currentTimeMillis()
            val seen = HashMap<String, Long>()

            NetScan.sweepStrict(
                net = net,
                onProgress = { p -> scanProgress.value = p },
                onFound = { ip ->
                    val known = panelNames[ip]
                    val mac = arp[ip] ?: known?.mac ?: ""
                    val cachedName = NameResolver.cached(ip, mac)
                    val d = Device(
                        ip = ip,
                        mac = mac,
                        name = cachedName.ifEmpty { known?.name ?: "" },
                        vendor = Oui.vendorFor(mac).ifEmpty { known?.vendor ?: "" },
                        online = true,
                        source = "live"
                    )
                    synchronized(lock) {
                        found[ip] = d
                        seen[ip] = System.currentTimeMillis()
                        applyLive(found.values.toList())
                        seenAt.value = HashMap(seen)
                    }
                }
            )

            scanStep.value = "حذف دستگاه‌هایی که جواب ندادند…"
            applyLive(found.values.toList())
            scanStep.value = ""
            Prefs.lastScanAt = System.currentTimeMillis()
            try {
                DeviceStore.apply(App.instance, devices.value)
            } catch (_: Throwable) {
            }
            enrichAllNames()
            message.value = if (found.isEmpty()) "هیچ دستگاهی جواب نداد" else ""
            scanning.value = false
            scanProgress.value = 0f
            found.size
        } catch (t: Throwable) {
            message.value = "اسکن نشد: " + (t.message ?: "")
            scanStep.value = ""
            scanning.value = false
            scanProgress.value = 0f
            0
        }
    }

    /** ادغام نتایج مودم و اسکن محلی (بدون تکرار) */
    fun merge(incoming: List<Device>) {
        val map = LinkedHashMap<String, Device>()
        for (d in devices.value) {
            map[key(d)] = d
        }
        for (d in incoming) {
            val k = key(d)
            val old = map[k]
            map[k] = if (old == null) {
                d
            } else {
                d.copy(
                    name = d.name.ifEmpty { old.name },
                    vendor = d.vendor.ifEmpty { old.vendor },
                    mac = d.mac.ifEmpty { old.mac }
                )
            }
        }
        devices.value = map.values.sortedBy { ipNum(it.ip) }
    }

    /**
     * لیست «واقعی» شبکه: فقط دستگاه‌هایی که همین حالا جواب داده‌اند.
     * هر دستگاهی که قطع شود از لیست بیرون می‌رود (نه اینکه با نقطه‌ی خاکستری بماند).
     */
    fun applyLive(found: List<Device>) {
        val previous = devices.value.associateBy { key(it) }
        val out = ArrayList<Device>()
        for (d in found) {
            val old = previous[key(d)]
            out.add(
                d.copy(
                    name = d.name.ifEmpty { old?.name ?: "" },
                    vendor = d.vendor.ifEmpty { old?.vendor ?: "" },
                    mac = d.mac.ifEmpty { old?.mac ?: "" },
                    online = true
                )
            )
        }
        addSelf(out)
        devices.value = out.distinctBy { key(it) }.sortedBy { ipNum(it.ip) }
        lastRefresh.value = System.currentTimeMillis()
    }

    /** گوشی خودمان هم در شبکه آدرس دارد: همان یک ردیف با برچسب «این دستگاه». */
    private fun addSelf(list: MutableList<Device>) {
        val ip = NetScan.selfIp()
        if (ip.isEmpty()) return
        val mac = NetScan.selfMac()
        val existing = list.firstOrNull { it.ip == ip || (mac.isNotEmpty() && it.mac.equals(mac, true)) }
        if (existing != null) {
            list.remove(existing)
            list.add(
                existing.copy(
                    ip = existing.ip.ifEmpty { ip },
                    mac = existing.mac.ifEmpty { mac },
                    name = "این دستگاه",
                    source = "self"
                )
            )
        } else {
            list.add(Device(ip, mac, "این دستگاه", android.os.Build.MODEL, true, "self"))
        }
    }

    /** Does this row belong to the phone that is running the app? */
    fun isSelf(d: Device): Boolean =
        d.source == "self" || d.name == "این دستگاه" || (d.ip.isNotEmpty() && d.ip == NetScan.selfIp())

    /**
     * نام واقعی یک دستگاه. اگر هیچ نامی وجود نداشته باشد رشته‌ی خالی برمی‌گردد،
     * پس نوتیفیکیشن هرگز MAC را به جای نام نشان نمی‌دهد.
     */
    fun nameOf(ip: String, mac: String, discovered: String): String {
        val custom = Prefs.deviceNames[mac.uppercase()]
        if (!custom.isNullOrBlank()) return custom
        if (discovered.isNotBlank()) return discovered
        if (ip.isNotEmpty() && ip == NetScan.selfIp()) return "این دستگاه"
        return ""
    }

    private fun key(d: Device): String = if (d.mac.isNotEmpty()) d.mac else d.ip

    fun ipNum(ip: String): Int =
        ip.split(".").fold(0) { acc, s -> acc * 256 + (s.toIntOrNull() ?: 0) }

    fun count(): Int = devices.value.count { it.online }
}
