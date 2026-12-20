package com.nova.browser.adblock

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.nova.browser.Prefs
import com.nova.browser.R
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicInteger

/**
 * Ad blocker tich hop san:
 *  - Danh sach hostname ban cung cap (res/raw/blocklist_hosts)
 *  - Danh sach tai ve tu nguon xa (mac dinh hosts AdAway) + cache local
 *  - Loc theo pattern URL (pagead, adserver, popunder...)
 *  - Cho phep tat chan cho tung trang (allowlist)
 */
object AdBlocker {

    private const val PREF_ENABLED = "adblock_enabled"
    private const val PREF_SOURCE = "adblock_source"
    private const val PREF_LAST_UPDATE = "adblock_last_update"
    private const val DEFAULT_SOURCE = "https://adaway.org/hosts.txt"
    private const val CACHE_FILE = "adblock_hosts_cache.txt"
    private const val UPDATE_INTERVAL_MS = 3L * 24 * 3600 * 1000

    private lateinit var appContext: Context

    private val hosts: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val siteAllowlist: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val patterns = listOf(
        "/pagead/", "pagead2", "/adserver", "/adsserver", "/adframe", "/adrequest",
        "/banner_ad", "popunder", "/show_ad", "/adcall", "/vast?", "/prebid"
    )

    @Volatile
    var enabled: Boolean = true
        private set

    val sessionBlocked = AtomicInteger()

    /** Callback duoc goi tu luong IO cua WebView khi mot request bi chan (tra ve so luong da chan). */
    @Volatile
    var onBlockedCallback: ((Int) -> Unit)? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        enabled = Prefs.sp.getBoolean(PREF_ENABLED, true)
        siteAllowlist.addAll(Prefs.sp.getStringSet("adblock_allowlist", emptySet()) ?: emptySet())
        loadBuiltinList()
        loadCache()
        maybeUpdateRemote()
    }

    private fun loadBuiltinList() {
        try {
            appContext.resources.openRawResource(R.raw.blocklist_hosts).bufferedReader().useLines { lines ->
                for (raw in lines) {
                    val l = raw.trim().lowercase()
                    if (l.isNotEmpty() && !l.startsWith("#")) hosts.add(l)
                }
            }
        } catch (e: Exception) {
            // khong duoc thi van dung pattern + remote list
        }
    }

    private fun loadCache() {
        try {
            val f = File(appContext.filesDir, CACHE_FILE)
            if (f.exists()) {
                f.useLines { lines ->
                    for (raw in lines) {
                        val l = raw.trim().lowercase()
                        if (l.isNotEmpty()) hosts.add(l)
                    }
                }
            }
        } catch (e: Exception) {
        }
    }

    private fun maybeUpdateRemote() {
        val last = Prefs.sp.getLong(PREF_LAST_UPDATE, 0L)
        if (System.currentTimeMillis() - last > UPDATE_INTERVAL_MS) {
            Thread { updateRemote() }.start()
        }
    }

    /** Cap nhat danh sach ngay lap tuc (tu Settings), goi callback tren main thread. */
    fun updateNow(onDone: (Boolean) -> Unit) {
        Thread {
            val ok = updateRemote()
            Handler(Looper.getMainLooper()).post { onDone(ok) }
        }.start()
    }

    /** Doc va parse danh sach tu xa. Tra ve true neu thanh cong. */
    private fun updateRemote(): Boolean {
        try {
            val source = Prefs.sp.getString(PREF_SOURCE, DEFAULT_SOURCE) ?: DEFAULT_SOURCE
            val conn = URL(source).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.instanceFollowRedirects = true
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            if (body.length < 100) return false

            val parsed = mutableSetOf<String>()
            for (raw in body.lineSequence()) {
                val l = raw.trim()
                if (l.isEmpty() || l.startsWith("#")) continue
                var h = l
                // dang hosts: "127.0.0.1 domain"
                val spIdx = l.lastIndexOf(' ')
                if (spIdx > 0 && !l.contains('/')) h = l.substring(spIdx + 1)
                // dang EasyList: ||domain^
                if (h.startsWith("||")) h = h.substring(2)
                h = h.substringBefore('^').lowercase()
                if (h.contains('.') && !h.contains('/') && !h.contains(' ')) parsed.add(h)
            }
            if (parsed.size < 100) return false

            hosts.addAll(parsed)
            File(appContext.filesDir, CACHE_FILE).writeText(parsed.joinToString("\n"))
            Prefs.sp.edit().putLong(PREF_LAST_UPDATE, System.currentTimeMillis()).apply()
            return true
        } catch (e: Exception) {
            return false
        }
    }

    /** Kiem tra mot request co bi chan khong. */
    fun shouldBlock(pageUrl: String?, requestUrl: String): Boolean {
        if (!enabled) return false
        val u = requestUrl.lowercase()
        if (!u.startsWith("http://") && !u.startsWith("https://")) return false
        val host = Uri.parse(u).host ?: return false
        if (host.isEmpty()) return false

        // trang hien tai nam trong allowlist thi khong chan gi ca
        if (pageUrl != null) {
            val pageHost = Uri.parse(pageUrl).host
            if (pageHost != null && pageHost in siteAllowlist) return false
        }

        if (hostBlocked(host)) {
            notifyBlocked()
            return true
        }
        for (p in patterns) {
            if (u.contains(p)) {
                notifyBlocked()
                return true
            }
        }
        return false
    }

    private fun hostBlocked(host: String): Boolean {
        if (host in hosts) return true
        var i = host.indexOf('.')
        while (i > -1) {
            if (host.substring(i + 1) in hosts) return true
            i = host.indexOf('.', i + 1)
        }
        return false
    }

    private fun notifyBlocked() {
        val count = sessionBlocked.incrementAndGet()
        onBlockedCallback?.invoke(count)
    }

    fun sessionCount(): Int = sessionBlocked.get()

    fun resetSession() = sessionBlocked.set(0)

    fun isSiteAllowed(host: String?): Boolean = host != null && host in siteAllowlist

    /** Bat/tat chan cho mot hostname. Tra ve true neu sau lenh nay trang duoc phep (allowlist). */
    fun toggleSite(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        return if (host in siteAllowlist) {
            siteAllowlist.remove(host)
            false
        } else {
            siteAllowlist.add(host)
            true
        }.also {
            Prefs.sp.edit().putStringSet("adblock_allowlist", siteAllowlist.toSet()).apply()
        }
    }

    fun setEnabled(value: Boolean) {
        enabled = value
        Prefs.sp.edit().putBoolean(PREF_ENABLED, value).apply()
    }
}
