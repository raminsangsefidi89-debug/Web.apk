package com.ramin.modemglass.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Temporary memory of everything the scanner has read in this session.
 * The entry read the most often (and read with a label nearby) is the "best" one,
 * shown in gold at the top of the list.
 */
object MacHistory {

    data class Entry(
        val mac: String,
        val vendor: String,
        val seen: Int,
        val confident: Boolean,
        val at: Long
    ) {
        val time: String get() = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(at))
    }

    private const val MAX = 12
    private val order = LinkedHashMap<String, Entry>()

    fun entries(): List<Entry> = order.values.sortedWith(
        compareByDescending<Entry> { it.confident }
            .thenByDescending { it.seen }
            .thenByDescending { it.at }
    )

    fun best(): Entry? = entries().firstOrNull()

    fun record(mac: String, vendor: String, confident: Boolean): Boolean {
        val existing = order[mac]
        val fresh = existing == null
        order[mac] = Entry(
            mac = mac,
            vendor = vendor,
            seen = (existing?.seen ?: 0) + 1,
            confident = confident || (existing?.confident ?: false),
            at = System.currentTimeMillis()
        )
        if (fresh && order.size > MAX) {
            val oldest = order.values.minByOrNull { it.at } ?: return true
            order.remove(oldest.mac)
        }
        return fresh
    }

    fun clear() = order.clear()
}
