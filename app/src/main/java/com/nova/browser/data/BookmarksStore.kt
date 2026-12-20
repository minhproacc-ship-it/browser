package com.nova.browser.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Luu tru bookmark: file JSON trong filesDir/bookmarks.json
 */
object BookmarksStore {

    data class Bookmark(val title: String, val url: String, val time: Long)

    private const val FILE = "bookmarks.json"
    private val cache = mutableListOf<Bookmark>()

    @Synchronized
    private fun load(context: Context) {
        if (cache.isNotEmpty()) return
        try {
            val arr = JSONArray(File(context.filesDir, FILE).readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                cache.add(Bookmark(o.getString("title"), o.getString("url"), o.optLong("time")))
            }
        } catch (e: Exception) {
        }
    }

    @Synchronized
    private fun save(context: Context) {
        val arr = JSONArray()
        for (b in cache) {
            arr.put(JSONObject().put("title", b.title).put("url", b.url).put("time", b.time))
        }
        File(context.filesDir, FILE).writeText(arr.toString())
    }

    @Synchronized
    fun list(context: Context): List<Bookmark> {
        load(context)
        return cache.toList()
    }

    @Synchronized
    fun query(context: Context, q: String, limit: Int): List<Bookmark> {
        load(context)
        val lq = q.lowercase()
        return cache.filter { it.url.lowercase().contains(lq) || it.title.lowercase().contains(lq) }.take(limit)
    }

    @Synchronized
    fun isBookmarked(context: Context, url: String): Boolean {
        load(context)
        return cache.any { it.url == url }
    }

    @Synchronized
    fun add(context: Context, title: String, url: String) {
        load(context)
        if (cache.none { it.url == url }) {
            cache.add(0, Bookmark(title, url, System.currentTimeMillis()))
            save(context)
        }
    }

    @Synchronized
    fun remove(context: Context, url: String) {
        load(context)
        if (cache.removeAll { it.url == url }) save(context)
    }
}
