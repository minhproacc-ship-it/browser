package com.nova.browser

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import java.net.URLEncoder

/**
 * Tap hop cau hinh dung chung, luu trong SharedPreferences.
 */
object Prefs {

    const val DESKTOP_UA =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    lateinit var sp: SharedPreferences
        private set

    fun init(context: Context) {
        sp = context.applicationContext.getSharedPreferences("nova_prefs", Context.MODE_PRIVATE)
    }

    /** "0" = theo he thong, "1" = sang, "2" = toi (mac dinh: toi) */
    val themeMode: String get() = sp.getString("theme_mode", "2") ?: "2"

    val accent: String get() = sp.getString("accent", "cyan") ?: "cyan"

    fun nightMode(): Int = when (themeMode) {
        "0" -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        "1" -> AppCompatDelegate.MODE_NIGHT_NO
        else -> AppCompatDelegate.MODE_NIGHT_YES
    }

    fun themeResId(): Int = when (accent) {
        "indigo" -> R.style.Theme_Nova_Indigo
        "purple" -> R.style.Theme_Nova_Purple
        "green" -> R.style.Theme_Nova_Green
        "pink" -> R.style.Theme_Nova_Pink
        "amber" -> R.style.Theme_Nova_Amber
        else -> R.style.Theme_Nova
    }

    val searchUrlTemplate: String
        get() = sp.getString("search_engine", "https://www.google.com/search?q=%s")
            ?: "https://www.google.com/search?q=%s"

    fun searchUrl(query: String): String =
        searchUrlTemplate.replace("%s", URLEncoder.encode(query, "UTF-8"))

    val saveHistory: Boolean get() = sp.getBoolean("save_history", true)
    val blockThirdPartyCookies: Boolean get() = sp.getBoolean("block_3p_cookies", true)
    val javascriptEnabled: Boolean get() = sp.getBoolean("javascript", true)
    val desktopDefault: Boolean get() = sp.getBoolean("desktop_default", false)
    val textZoom: Int get() = sp.getInt("text_zoom", 100)

    var themeDirty: Boolean
        get() = sp.getBoolean("theme_dirty", false)
        set(value) = sp.edit().putBoolean("theme_dirty", value).apply()
}
