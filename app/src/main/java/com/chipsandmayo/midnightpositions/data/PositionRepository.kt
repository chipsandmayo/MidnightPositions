package com.chipsandmayo.midnightpositions.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.io.File

/** Stores every position in a JSON file in the app's private storage. */
object PositionRepository {
    private val lock = Any()
    private var file: File? = null
    private val _entries = MutableStateFlow<List<PositionEntry>>(emptyList())
    val entries: StateFlow<List<PositionEntry>> = _entries.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (file != null) return
            val f = File(context.applicationContext.filesDir, "positions.json")
            file = f
            _entries.value = sort(read(f))
        }
    }

    fun all(context: Context): List<PositionEntry> {
        init(context)
        return _entries.value
    }

    fun get(context: Context, id: String): PositionEntry? = all(context).find { it.id == id }

    fun upsert(context: Context, entry: PositionEntry) = mutate(context) { list ->
        val i = list.indexOfFirst { it.id == entry.id }
        val e = entry.copy(updatedAt = System.currentTimeMillis())
        if (i >= 0) list[i] = e else list.add(e)
    }

    fun deleteAll(context: Context) = mutate(context) { it.clear() }

    fun delete(context: Context, id: String) = mutate(context) { list ->
        list.removeAll { it.id == id }
    }

    fun confirm(context: Context, id: String) = mutate(context) { list ->
        val i = list.indexOfFirst { it.id == id }
        if (i >= 0) list[i] = list[i].copy(status = EntryStatus.CONFIRMED, updatedAt = System.currentTimeMillis())
    }

    /** Removes unconfirmed automatic captures for [date]; returns the removed entries. */
    fun removePendingGps(context: Context, date: String): List<PositionEntry> {
        val removed = mutableListOf<PositionEntry>()
        mutate(context) { list ->
            val it = list.iterator()
            while (it.hasNext()) {
                val e = it.next()
                if (e.date == date && e.isPending && e.source == EntrySource.GPS) {
                    removed.add(e); it.remove()
                }
            }
        }
        return removed
    }

    private fun mutate(context: Context, block: (MutableList<PositionEntry>) -> Unit) {
        init(context)
        synchronized(lock) {
            val list = _entries.value.toMutableList()
            block(list)
            val sorted = sort(list)
            persist(sorted)
            _entries.value = sorted
        }
    }

    private fun sort(list: List<PositionEntry>) =
        list.sortedWith(compareByDescending<PositionEntry> { it.date }.thenByDescending { it.time })

    private fun read(f: File): List<PositionEntry> = try {
        if (!f.exists()) emptyList() else {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull {
                runCatching { PositionEntry.fromJson(arr.getJSONObject(it)) }.getOrNull()
            }
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun persist(list: List<PositionEntry>) {
        val f = file ?: return
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(f)) {
            f.writeText(arr.toString())
            tmp.delete()
        }
    }
}
