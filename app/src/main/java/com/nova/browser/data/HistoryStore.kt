package com.nova.browser.data

import android.content.Context
import com.nova.browser.Prefs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Luu tru lich su duyert web: file JSON trong filesDir/history.json (toi da 500 dong).
 */
object HistoryStore {

    data class HistoryEntry(val title: String, val url: String, val time: Long)

    private const val FILE = "history.json"
    private const val MAX = 500
    private val cache = mutableListOf<HistoryEntry>()

    @Synchronized
    private fun load(context: Context) {
        if (cache.isNotEmpty()) return
        try {
            val arr = JSONArray(File(context.filesDir, FILE).readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                cache.add(HistoryEntry(o.getString("title"), o.getString("url"), o.optLong("time")))
            }
        } catch (e: Exception) {
        }
    }

    @Synchronized
    private fun save(context: Context) {
        val arr = JSONArray()
        for (h in cache) {
            arr.put(JSONObject().put("title", h.title).put("url", h.url).put("time", h.time))
        }
        File(context.filesDir, FILE).writeText(arr.toString())
    }

    @Synchronized
    fun add(context: Context, title: String, url: String) {
        if (!Prefs.saveHistory) return
        load(context)
        if (url.isBlank()) return
        val existing = cache.indexOfFirst { it.url == url }
        if (existing >= 0) {
            val e = cache.removeAt(existing)
            cache.add(0, HistoryEntry(title.ifBlank { e.title }, url, System.currentTimeMillis()))
            save(context)
            return
        }
        cache.add(0, HistoryEntry(title.ifBlank { url }, url, System.currentTimeMillis()))
        if (cache.size > MAX) cache.subList(MAX, cache.size).clear()
        save(context)
    }

    @Synchronized
    fun updateTitle(context: Context, url: String, title: String) {
        if (!Prefs.saveHistory) return
        load(context)
        val idx = cache.indexOfFirst { it.url == url }
        if (idx >= 0 && title.isNotBlank()) {
            val e = cache[idx]
            cache[idx] = e.copy(title = title)
            save(context)
        }
    }

    @Synchronized
    fun remove(context: Context, url: String, time: Long) {
        load(context)
        if (cache.removeAll { it.url == url && it.time == time }) save(context)
    }

    @Synchronized
    fun clear(context: Context) {
        cache.clear()
        save(context)
    }

    @Synchronized
    fun list(context: Context): List<HistoryEntry> {
        load(context)
        return cache.toList()
    }

    @Synchronized
    fun query(context: Context, q: String, limit: Int): List<HistoryEntry> {
        load(context)
        val lq = q.lowercase()
        if (lq.isBlank()) return cache.take(limit)
        return cache.filter { it.url.lowercase().contains(lq) || it.title.lowercase().contains(lq) }.take(limit)
    }
}
