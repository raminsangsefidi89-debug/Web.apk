package com.ramin.modemglass.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What the background watcher has learned about the network, kept across restarts.
 *
 * Devices remembered here are the ones we have actually seen: the modem's DHCP table,
 * the kernel ARP cache, a TCP sweep, or a previous cycle. A device that answers is
 * "online"; one that stops answering keeps its record with the last time it was seen,
 * so the list never empties itself and joins/leaves can be reported.
 */
object DeviceStore {

    data class Record(
        val ip: String,
        val mac: String,
        val name: String,
        val vendor: String,
        val firstSeen: Long,
        val lastSeen: Long,
        val online: Boolean
    ) {
        val label: String get() = name.ifEmpty { vendor.ifEmpty { mac.ifEmpty { ip } } }
        val key: String get() = if (mac.isNotEmpty()) mac else ip
    }

    data class Event(val at: Long, val kind: Kind, val label: String, val ip: String) {
        enum class Kind { JOINED, LEFT, NEW }
    }

    val records = MutableStateFlow<List<Record>>(emptyList())
    val events = MutableStateFlow<List<Event>>(emptyList())
    val lastCheckAt = MutableStateFlow(0L)
    val checking = MutableStateFlow(false)

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val raw = context.getSharedPreferences("dl2640_devices", Context.MODE_PRIVATE)
                .getString("devices", "[]") ?: "[]"
            val arr = org.json.JSONArray(raw)
            val list = ArrayList<Record>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    Record(
                        ip = o.optString("ip"),
                        mac = o.optString("mac"),
                        name = o.optString("name"),
                        vendor = o.optString("vendor"),
                        firstSeen = o.optLong("first"),
                        lastSeen = o.optLong("last"),
                        online = o.optBoolean("online")
                    )
                )
            }
            records.value = list.sortedBy { ipNum(it.ip) }
        } catch (_: Throwable) {
        }
    }

    fun save(context: Context) {
        try {
            val arr = org.json.JSONArray()
            for (r in records.value) {
                arr.put(
                    org.json.JSONObject().apply {
                        put("ip", r.ip)
                        put("mac", r.mac)
                        put("name", r.name)
                        put("vendor", r.vendor)
                        put("first", r.firstSeen)
                        put("last", r.lastSeen)
                        put("online", r.online)
                    }
                )
            }
            context.getSharedPreferences("dl2640_devices", Context.MODE_PRIVATE)
                .edit().putString("devices", arr.toString()).apply()
        } catch (_: Throwable) {
        }
    }

    /**
     * Folds one scan into the memory and returns `(newDevices, joined, left)`.
     * `newDevices` are the ones never seen before — those are worth a notification.
     */
    fun apply(context: Context, found: List<Device>): Triple<List<Record>, List<Record>, List<Record>> {
        load(context)
        val now = System.currentTimeMillis()
        val previous = records.value.associateBy { it.key }
        val byKey = LinkedHashMap<String, Record>()
        for (r in records.value) byKey[r.key] = r.copy(online = false)

        val fresh = ArrayList<Record>()
        val joined = ArrayList<Record>()
        for (d in found) {
            val key = if (d.mac.isNotEmpty()) d.mac.uppercase() else d.ip
            val old = byKey[key] ?: previous[key]
            val rec = Record(
                ip = d.ip.ifEmpty { old?.ip ?: "" },
                mac = (old?.mac?.ifEmpty { null } ?: d.mac).uppercase(),
                name = d.name.ifEmpty { old?.name ?: "" },
                vendor = d.vendor.ifEmpty { old?.vendor ?: "" },
                firstSeen = old?.firstSeen ?: now,
                lastSeen = now,
                online = true
            )
            byKey[key] = rec
            if (old == null) {
                fresh.add(rec)
                joined.add(rec)
            } else if (!old.online) {
                joined.add(rec)
            }
        }
        val left = ArrayList<Record>()
        for ((key, rec) in byKey) {
            val old = previous[key]
            if (old != null && old.online && !rec.online) left.add(rec)
        }

        records.value = byKey.values.sortedBy { ipNum(it.ip) }
        lastCheckAt.value = now
        save(context)

        // merge into the in-memory screen list as well
        Repo.merge(records.value.filter { it.online }.map {
            Device(it.ip, it.mac, it.name, it.vendor, true, "watch")
        })
        Prefs.lastScanAt = now

        pushEvents(joined.map { Event(now, Event.Kind.JOINED, it.label, it.ip) } +
            left.map { Event(now, Event.Kind.LEFT, it.label, it.ip) } +
            fresh.map { Event(now, Event.Kind.NEW, it.label, it.ip) })
        return Triple(fresh, joined, left)
    }

    private fun pushEvents(new: List<Event>) {
        if (new.isEmpty()) return
        val list = ArrayList<Event>(events.value)
        list.addAll(0, new)
        events.value = list.take(60)
    }

    fun onlineCount(): Int = records.value.count { it.online }

    fun clear(context: Context) {
        records.value = emptyList()
        events.value = emptyList()
        save(context)
    }

    fun ipNum(ip: String): Int =
        ip.split(".").fold(0) { acc, s -> acc * 256 + (s.toIntOrNull() ?: 0) }
}
