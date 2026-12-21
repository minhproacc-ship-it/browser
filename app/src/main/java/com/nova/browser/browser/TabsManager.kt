package com.nova.browser.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import com.nova.browser.Prefs
import org.json.JSONArray
import org.json.JSONObject

/** Trang thai mot tab (thẻ). */
class TabSession(
    val id: Int,
    /** @Volatile: doc tu luong IO cua WebView trong shouldInterceptRequest. */
    @Volatile var url: String,
    var title: String,
    val private: Boolean
) {
    @Volatile
    var thumbnail: Bitmap? = null
    var webView: WebView? = null
    var desktop: Boolean = false
}

/**
 * Quan ly danh sach tab, luu/phuc hoi phien, chinh sach cookie khi co tab rieng tu.
 * WebView cua tung tab duoc tao tuoi vao luc gan vao BrowserFragment.
 */
class TabsManager(private val context: Context) {

    companion object {
        const val HOME_URL = "about:home"
    }

    private var nextId = 1
    val tabs = mutableListOf<TabSession>()
    var currentId = -1

    val currentTab: TabSession? get() = tabs.find { it.id == currentId }

    fun newTab(private: Boolean, url: String = HOME_URL): TabSession {
        val t = TabSession(nextId++, if (url.isBlank()) HOME_URL else url, url, private)
        tabs.add(t)
        currentId = t.id
        persist()
        updateCookiePolicy()
        return t
    }

    fun closeTab(id: Int) {
        val t = tabs.find { it.id == id } ?: return
        t.webView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        }
        t.thumbnail?.recycle()
        t.thumbnail = null
        tabs.remove(t)
        if (tabs.isEmpty()) {
            newTab(false, HOME_URL)
        } else if (currentId == id) {
            currentId = tabs.last().id
        }
        persist()
        updateCookiePolicy()
    }

    fun switchTo(id: Int) {
        currentId = id
        persist()
    }

    fun persist() {
        try {
            val arr = JSONArray()
            for (t in tabs) {
                arr.put(
                    JSONObject()
                        .put("url", t.url)
                        .put("title", t.title)
                        .put("private", t.private)
                        .put("desktop", t.desktop)
                )
            }
            Prefs.sp.edit()
                .putString("session_tabs", arr.toString())
                .putInt("session_current", currentId)
                .apply()
        } catch (e: Exception) {
        }
    }

    /** Phuc hoi phien truoc. Tra ve true neu co tab duoc phuc hoi. */
    fun restoreSession(): Boolean {
        return try {
            val raw = Prefs.sp.getString("session_tabs", null) ?: return false
            val arr = JSONArray(raw)
            if (arr.length() == 0) return false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val url = o.optString("url")
                if (url.isBlank()) continue
                val t = TabSession(nextId++, url, o.optString("title", url), o.optBoolean("private"))
                t.desktop = o.optBoolean("desktop")
                tabs.add(t)
            }
            if (tabs.isEmpty()) return false
            val saved = Prefs.sp.getInt("session_current", -1)
            currentId = if (tabs.any { it.id == saved }) saved else tabs.last().id
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Khi co tab rieng tu dang mo: tam khong ghi cookie moi (han che cua WebView). */
    fun updateCookiePolicy() {
        try {
            CookieManager.getInstance().setAcceptCookie(tabs.none { it.private })
        } catch (e: Exception) {
        }
    }

    /** Ap dung lai moi cau hinh (JS, cỡ chữ, UA, cookie) cho tat ca WebView. */
    fun applyPrefsToAll() {
        val zoom = Prefs.textZoom
        val js = Prefs.javascriptEnabled
        val third = !Prefs.blockThirdPartyCookies
        for (t in tabs) {
            t.webView?.let { wv ->
                wv.settings.javaScriptEnabled = js
                wv.settings.textZoom = zoom
                CookieManager.getInstance().setAcceptThirdPartyCookies(wv, third)
                wv.settings.userAgentString = if (t.desktop || Prefs.desktopDefault) Prefs.DESKTOP_UA else null
            }
        }
        updateCookiePolicy()
    }

    /** Chup anh nho cua WebView lam thumbnail cho danh sach tab. */
    fun captureThumb(tab: TabSession) {
        val wv = tab.webView ?: return
        if (wv.width <= 0 || wv.height <= 0) return
        try {
            val w = wv.width / 4
            val h = wv.height / 4
            if (w <= 0 || h <= 0) return
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
            val c = Canvas(bmp)
            c.scale(0.25f, 0.25f)
            wv.draw(c)
            tab.thumbnail?.recycle()
            tab.thumbnail = bmp
        } catch (e: Throwable) {
        }
    }
}
