package com.nova.browser.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Luu tru lối tắt (shortcuts) trang chu: file JSON trong filesDir/shortcuts.json
 * Nguoi dung co the them / sua / xoa / doi thu tu tuy y (khac voi bookmark).
 */
object ShortcutsStore {

    data class Shortcut(val id: Long, val title: String, val url: String)

    private const val FILE = "shortcuts.json"

    /** Lối tắt mặc định khi chạy lần đầu. */
    private val DEFAULTS = listOf(
        "Google" to "https://www.google.com",
        "YouTube" to "https://www.youtube.com",
        "Facebook" to "https://www.facebook.com",
        "TikTok" to "https://www.tiktok.com"
    )

    private var cache: MutableList<Shortcut>? = null
    private var nextId = 1L

    @Synchronized
    private fun load(context: Context): MutableList<Shortcut> {
        cache?.let { return it }
        val list = mutableListOf<Shortcut>()
        val file = File(context.filesDir, FILE)
        if (file.exists()) {
            try {
                val arr = JSONArray(file.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(Shortcut(o.getLong("id"), o.getString("title"), o.getString("url")))
                }
            } catch (e: Exception) {
                // File hong: coi nhu rong va tao lai
            }
        } else {
            // Lan chay dau tien: gieo lối tắt mặc định
            DEFAULTS.forEach { (t, u) ->
                list.add(Shortcut(nextId++, t, u))
            }
            save(context, list)
        }
        nextId = (list.maxOfOrNull { it.id } ?: 0L) + 1
        cache = list
        return list
    }

    @Synchronized
    private fun save(context: Context, list: List<Shortcut>) {
        try {
            val arr = JSONArray()
            for (s in list) {
                arr.put(JSONObject().put("id", s.id).put("title", s.title).put("url", s.url))
            }
            File(context.filesDir, FILE).writeText(arr.toString())
        } catch (e: Exception) {
            // Khong luu duoc: bo qua, bo nho trong (cache) van con
        }
    }

    @Synchronized
    fun list(context: Context): List<Shortcut> {
        return load(context).toList()
    }

    /** Them lối tắt mới. Tra ve false neu URL da ton tai. */
    @Synchronized
    fun add(context: Context, title: String, url: String): Boolean {
        val list = load(context)
        if (list.any { it.url == url }) return false
        list.add(Shortcut(nextId++, title, url))
        save(context, list)
        return true
    }

    /** Sua ten / URL cua lối tắt theo id. */
    @Synchronized
    fun update(context: Context, id: Long, title: String, url: String): Boolean {
        val list = load(context)
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return false
        list[i] = Shortcut(id, title, url)
        save(context, list)
        return true
    }

    /** Xoa lối tắt theo id. */
    @Synchronized
    fun remove(context: Context, id: Long): Boolean {
        val list = load(context)
        val removed = list.removeAll { it.id == id }
        if (removed) save(context, list)
        return removed
    }

    /** Doi cho hai lối tắt (keo sang trai/phai). */
    @Synchronized
    fun move(context: Context, from: Int, to: Int): Boolean {
        val list = load(context)
        if (from == to || from !in list.indices || to !in list.indices) return false
        val item = list.removeAt(from)
        list.add(to, item)
        save(context, list)
        return true
    }
}
