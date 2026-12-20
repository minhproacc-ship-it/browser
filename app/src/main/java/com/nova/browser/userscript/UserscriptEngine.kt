package com.nova.browser.userscript

import android.content.Context
import android.net.Uri
import com.nova.browser.Prefs
import com.nova.browser.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Userscript: dang Tampermonkey — tep .js co header ==UserScript== voi
 * @name, @match, @include, @exclude, @run-at, @description, @version.
 * WebView khong chay duoc extension Chrome that; he thong nay la phuong an
 * thay the pho bien nhat cho WebView.
 */
data class Userscript(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val runAt: String, // "document-start" | "document-end" | "document-idle"
    val matches: List<String>,
    val includes: List<String>,
    val excludes: List<String>,
    val code: String,
    val builtin: Boolean,
    @Volatile var enabled: Boolean
)

object UserscriptEngine {

    private const val INDEX_FILE = "userscripts_index.json"
    private const val DIR = "userscripts"

    private lateinit var appContext: Context
    val scripts = mutableListOf<Userscript>()

    /** Shim GM API nho giao tiep voi userscript thong thuong. */
    private const val GM_SHIM = "window.GM=window.GM||{};" +
        "window.GM.getValue=function(){return Promise.resolve(null)};" +
        "window.GM.setValue=function(){return Promise.resolve()};" +
        "window.GM.info={scriptHandler:'Nova Browser'};" +
        "window.GM_addStyle=function(css){try{var s=document.createElement('style');" +
        "s.textContent=css;(document.head||document.documentElement).appendChild(s);return s}catch(e){}};" +
        "window.unsafeWindow=window;"

    fun init(context: Context) {
        appContext = context.applicationContext
        synchronized(scripts) {
            scripts.clear()
            loadBuiltins()
            loadUserScripts()
            // Dark Mode+ mac dinh TAT: filter invert(1) toan trang tren moi
            // website lam renderer WebView qua tai va chet lien tuc o trang
            // nang (Google Search...) — nguoi dung bat lai trong man hinh
            // Userscripts neu can.
            val heavyDefaultOffId = "builtin_${R.raw.userscript_dark}"
            for (s in scripts) {
                s.enabled = Prefs.sp.getBoolean("us_${s.id}", s.id != heavyDefaultOffId)
            }
        }
    }

    private fun loadBuiltins() {
        val resIds = listOf(
            R.raw.userscript_dark,
            R.raw.userscript_cookie,
            R.raw.userscript_popup,
            R.raw.userscript_youtube
        )
        for (res in resIds) {
            try {
                val code = appContext.resources.openRawResource(res).bufferedReader().use { it.readText() }
                parse("builtin_$res", code, builtin = true)?.let { scripts.add(it) }
            } catch (e: Exception) {
                // bo qua
            }
        }
    }

    private fun loadUserScripts() {
        try {
            val arr = readIndex()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val f = File(File(appContext.filesDir, DIR), o.getString("file"))
                if (!f.exists()) continue
                parse(o.getString("id"), f.readText(), builtin = false)?.let { scripts.add(it) }
            }
        } catch (e: Exception) {
        }
    }

    /** Parse header ==UserScript== thanh map key -> danh sach gia tri. */
    fun parseHeader(code: String): Map<String, List<String>> {
        val map = mutableMapOf<String, MutableList<String>>()
        var inBlock = false
        for (raw in code.lineSequence()) {
            val l = raw.trim()
            if (l.startsWith("// ==UserScript==")) {
                inBlock = true
                continue
            }
            if (l.startsWith("// ==/UserScript==")) break
            if (inBlock && l.startsWith("// @")) {
                val body = l.removePrefix("// @").trim()
                val key = body.substringBefore(' ').trim()
                val value = body.substringAfter(' ', "").trim()
                if (key.isNotEmpty()) {
                    map.getOrPut(key) { mutableListOf() }.add(value)
                }
            }
        }
        return map
    }

    private fun parse(id: String, code: String, builtin: Boolean): Userscript? {
        val h = parseHeader(code)
        val name = h["name"]?.firstOrNull() ?: return null
        return Userscript(
            id = id,
            name = name,
            version = h["version"]?.firstOrNull() ?: "1.0",
            description = h["description"]?.firstOrNull() ?: "",
            runAt = (h["run-at"]?.firstOrNull() ?: "document-idle").lowercase(),
            matches = h["match"] ?: emptyList(),
            includes = h["include"] ?: emptyList(),
            excludes = h["exclude"] ?: emptyList(),
            code = code,
            builtin = builtin,
            enabled = true
        )
    }

    /** Cai userscript tu URI (file picker). Tra ve ten script; nem Exception neu loi. */
    fun install(uri: Uri): String {
        val code = appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalArgumentException(appContext.getString(R.string.install_read_fail))
        if (code.length > 2_000_000) throw IllegalArgumentException(appContext.getString(R.string.install_too_big))
        val id = "user_${System.currentTimeMillis()}"
        val parsed = parse(id, code, builtin = false)
            ?: throw IllegalArgumentException(appContext.getString(R.string.install_no_header))
        val dir = File(appContext.filesDir, DIR).apply { mkdirs() }
        val file = File(dir, "$id.user.js")
        file.writeText(code)
        val arr = readIndex()
        arr.put(JSONObject().put("id", id).put("file", file.name))
        File(dir, INDEX_FILE).writeText(arr.toString())
        synchronized(scripts) { scripts.add(parsed) }
        return parsed.name
    }

    fun uninstall(id: String) {
        synchronized(scripts) {
            val s = scripts.find { it.id == id } ?: return
            if (s.builtin) return
            scripts.remove(s)
            val dir = File(appContext.filesDir, DIR)
            File(dir, "$id.user.js").delete()
            val arr = readIndex()
            val keep = JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.getString("id") != id) keep.put(o)
            }
            File(dir, INDEX_FILE).writeText(keep.toString())
        }
    }

    fun setEnabled(id: String, value: Boolean) {
        synchronized(scripts) {
            scripts.find { it.id == id }?.enabled = value
        }
        Prefs.sp.edit().putBoolean("us_$id", value).apply()
    }

    private fun readIndex(): JSONArray = try {
        JSONArray(File(File(appContext.filesDir, DIR), INDEX_FILE).readText())
    } catch (e: Exception) {
        JSONArray()
    }

    private fun scriptsFor(url: String?, atStart: Boolean): List<Userscript> {
        if (url == null || !url.startsWith("http")) return emptyList()
        return synchronized(scripts) {
            scripts.filter { s ->
                s.enabled && matchesUrl(s, url) &&
                    ((atStart && s.runAt == "document-start") || (!atStart && s.runAt != "document-start"))
            }
        }
    }

    fun matchesUrl(s: Userscript, url: String): Boolean {
        if (s.excludes.any { globMatch(it, url) }) return false
        val inc = s.matches + s.includes
        if (inc.isEmpty()) return true
        return inc.any { patternMatch(it, url) }
    }

    /** Ho tro cu phap @match cua Tampermonkey: scheme://host/path (host "*.<domain>" hoac "*"). */
    private fun patternMatch(pattern: String, url: String): Boolean {
        val p = pattern.trim()
        if (!p.contains("://")) return globMatch(p, url)
        val scheme = p.substringBefore("://")
        val rest = p.substringAfter("://")
        val host = rest.substringBefore('/')
        val path = "/" + rest.substringAfter('/', "")
        val u = Uri.parse(url)
        if (scheme != "*" && scheme != u.scheme) return false
        val uh = u.host ?: return false
        if (host != "*") {
            if (host.startsWith("*.")) {
                val base = host.substring(2)
                if (uh != base && !uh.endsWith(".$base")) return false
            } else if (host != uh) {
                return false
            }
        }
        val upath = u.path ?: "/"
        if (path == "/" || path == "/*" || path == "*") return true
        return globMatch(path, upath)
    }

    /** Glob: chuyen sang regex, * thanh .*, ? thanh . ; khong phan biet hoa thuong. */
    private fun globMatch(glob: String, text: String): Boolean {
        val sb = StringBuilder()
        for (c in glob) {
            when (c) {
                '*' -> sb.append(".*")
                '?' -> sb.append('.')
                else -> {
                    if ("\\".contains(c) || "+-[](){}^$|.".contains(c)) sb.append('\\')
                    sb.append(c)
                }
            }
        }
        return try {
            Regex(sb.toString(), RegexOption.IGNORE_CASE).matches(text)
        } catch (e: Exception) {
            false
        }
    }

    /** Tao doan JS inject gom shim + cac userscript khop voi url. */
    fun buildInjection(url: String?, atStart: Boolean): String? {
        val list = scriptsFor(url, atStart)
        if (list.isEmpty()) return null
        val sb = StringBuilder()
        sb.append(GM_SHIM)
        for (s in list) {
            val safeName = s.name.replace("*/", "").replace('\'', ' ')
            sb.append("\n/* ").append(safeName).append(" */\ntry{\n")
                .append(s.code)
                .append("\n}catch(e){console.log('Nova userscript error: '+e)}\n")
        }
        return sb.toString()
    }
}
