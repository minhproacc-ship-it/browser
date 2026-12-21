package com.nova.browser.update

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.FileProvider
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nova.browser.CrashHandler
import com.nova.browser.MainActivity
import com.nova.browser.Prefs
import com.nova.browser.R
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Tu dong kiem tra & cap nhat phien ban tu GitHub Releases.
 *
 * Cach hoat dong:
 *  1. Khi mo app: cach 6 gio/lan, am tham goi API
 *     https://api.github.com/repos/minhproacc-ship-it/browser/releases/latest
 *  2. Neu tag phien ban moi > phien ban hien tai -> hoi nguoi dung tai APK
 *  3. APK duoc tai bang DownloadManager vao thu muc rieng cua app
 *     (Android/data/com.nova.browser/files/updates), roi dung FileProvider
 *     mo trinh cai dat he thong
 *  4. APK release tren GitHub duoc CI ky bang CUNG mot key
 *     (signing/debug.keystore.b64) nen ban cap nhat cai DE len ban cu,
 *     khong phai go app truoc.
 *
 * Trang thai luu trong SharedPreferences (dung chung file voi Cai dat):
 *  - update_last_check     : thoi diem kiem tra gan nhat (throttle auto-check)
 *  - update_download_id    : id DownloadManager dang tai
 *  - update_pending_apk    : duong dan APK da tai (cho cai / cai lai sau khi cap quyen)
 *  - update_pending_version: phien ban cua APK dang cho
 */
object Updater {

    private const val API_LATEST =
        "https://api.github.com/repos/minhproacc-ship-it/browser/releases/latest"
    private const val USER_AGENT = "NovaBrowser-Updater"

    private const val PREF_LAST_CHECK = "update_last_check"
    private const val PREF_DM_ID = "update_download_id"
    private const val PREF_PENDING_APK = "update_pending_apk"
    private const val PREF_PENDING_VER = "update_pending_version"

    /** Tu dong kiem tra nhieu nhat 1 lan / 6 gio. */
    private const val AUTO_CHECK_INTERVAL_MS = 6L * 3600 * 1000

    /** APK nho hon 0.5 MB coi nhu tai loi (APK that luon > 1 MB). */
    private const val MIN_VALID_APK_BYTES = 512L * 1024

    /** Chi hoi "cai ngay" mot lan moi phien lam viec cua MainActivity. */
    private var promptedInstallThisSession = false

    class Release(val version: String, val apkUrl: String, val notes: String, val sizeBytes: Long)

    // -------------------------------------------------------------- kiem tra

    /** Tu dong kiem tra khi mo app — im lang khi khong co ban moi. */
    fun autoCheck(activity: MainActivity) {
        try {
            val last = Prefs.sp.getLong(PREF_LAST_CHECK, 0L)
            if (System.currentTimeMillis() - last < AUTO_CHECK_INTERVAL_MS) return
            Prefs.sp.edit().putLong(PREF_LAST_CHECK, System.currentTimeMillis()).apply()
            CrashHandler.logEvent("update auto-check start")
            Thread {
                val r = fetchLatest() ?: return@Thread
                if (!isNewer(r.version, currentVersion(activity))) return@Thread
                Handler(Looper.getMainLooper()).post {
                    try {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            CrashHandler.logEvent("update auto-check: new version ${r.version}")
                            showUpdateDialog(activity, r)
                        }
                    } catch (e: Exception) {
                        CrashHandler.logEvent("autoCheck show error: $e")
                    }
                }
            }.start()
        } catch (e: Exception) {
            CrashHandler.logEvent("autoCheck error: $e")
        }
    }

    /**
     * Kiem tra truc tiep (tu man hinh Cai dat). Callback luon chay tren main thread:
     *  release != null  -> co ban moi
     *  release == null + error == true  -> loi mang/API
     *  release == null + error == false  -> da la ban moi nhat
     */
    fun checkNow(context: Context, onDone: (Release?, error: Boolean) -> Unit) {
        CrashHandler.logEvent("update manual-check start")
        Thread {
            val r = fetchLatest()
            val hasNew = r != null && isNewer(r.version, currentVersion(context))
            Handler(Looper.getMainLooper()).post { onDone(if (hasNew) r else null, r == null) }
        }.start()
    }

    /** Goi API GitHub Releases; tra ve null khi loi mang/khong co ban phat hanh. */
    private fun fetchLatest(): Release? = try {
        val conn = URL(API_LATEST).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 15000
        conn.instanceFollowRedirects = true
        // GitHub API bat buoc co User-Agent, khong co thi tra ve 403
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", USER_AGENT)
        try {
            if (conn.responseCode != 200) {
                CrashHandler.logEvent("update api http ${conn.responseCode}")
                null
            } else {
                parseRelease(conn.inputStream.bufferedReader().use { it.readText() })
            }
        } finally {
            conn.disconnect()
        }
    } catch (e: Exception) {
        CrashHandler.logEvent("fetchLatest error: $e")
        null
    }

    private fun parseRelease(body: String): Release? {
        val json = JSONObject(body)
        val tag = json.optString("tag_name", "").trim().removePrefix("v")
        if (tag.isEmpty()) return null
        var apkUrl: String? = null
        var size = 0L
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name", "")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = a.optString("browser_download_url", "")
                    size = a.optLong("size", 0L)
                    break
                }
            }
        }
        if (apkUrl.isNullOrEmpty()) return null
        return Release(tag, apkUrl, json.optString("body", ""), size)
    }

    fun currentVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
    } catch (e: Exception) {
        "1.0"
    }

    /** So sanh kieu semver "1.2.3": tra ve true neu candidate > current. */
    fun isNewer(candidate: String, current: String): Boolean {
        val c = candidate.split('.').map { it.trim().toIntOrNull() ?: 0 }
        val u = current.split('.').map { it.trim().toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(c.size, u.size)) {
            val a = c.getOrElse(i) { 0 }
            val b = u.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    // ------------------------------------------------------------- tai & cai

    /** Hop thoai "co phien ban moi" — nut tai xuong chuyen sang DownloadManager. */
    fun showUpdateDialog(activity: Activity, r: Release) {
        try {
            val sb = StringBuilder(activity.getString(R.string.update_new_version, r.version))
            if (r.sizeBytes > 0) sb.append(" (").append(r.sizeBytes / 1048576).append(" MB)")
            val notes = r.notes.trim()
            if (notes.isNotEmpty()) sb.append("\n\n").append(notes.take(400))
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.update_available_title)
                .setMessage(sb.toString())
                .setPositiveButton(R.string.update_download) { _, _ -> startDownload(activity, r) }
                .setNegativeButton(R.string.update_later, null)
                .show()
        } catch (e: Exception) {
            CrashHandler.logEvent("showUpdateDialog error: $e")
        }
    }

    /** Bat dau tai APK bang DownloadManager (co tien tri trong thong bao he thong). */
    fun startDownload(context: Context, r: Release) {
        try {
            val fileName = "NovaBrowser-v${r.version}.apk"
            val req = DownloadManager.Request(Uri.parse(r.apkUrl))
                .setTitle("Nova Browser v${r.version}")
                .setDescription(context.getString(R.string.update_downloading))
                .setMimeType("application/vnd.android.package-archive")
                .setDestinationInExternalFilesDir(context, "updates", fileName)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = dm.enqueue(req)
            val file = File(context.getExternalFilesDir("updates"), fileName)
            Prefs.sp.edit()
                .putLong(PREF_DM_ID, id)
                .putString(PREF_PENDING_APK, file.absolutePath)
                .putString(PREF_PENDING_VER, r.version)
                .apply()
            CrashHandler.logEvent("update download start: ${r.version}")
            Toast.makeText(context, R.string.update_downloading, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            CrashHandler.logEvent("startDownload error: $e")
            Toast.makeText(context, R.string.update_download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * BroadcastReceiver trong MainActivity goi khi DownloadManager xong.
     * Chi xu ly download cua chinh updater (theo id da luu).
     */
    fun onDownloadComplete(context: Context, downloadId: Long) {
        if (Prefs.sp.getLong(PREF_DM_ID, -1L) != downloadId) return
        Prefs.sp.edit().putLong(PREF_DM_ID, -1L).apply()
        val path = Prefs.sp.getString(PREF_PENDING_APK, null) ?: return
        val file = File(path)
        if (!file.exists() || file.length() < MIN_VALID_APK_BYTES) {
            clearPending()
            CrashHandler.logEvent("update download failed (bad file)")
            Toast.makeText(context, R.string.update_download_failed, Toast.LENGTH_SHORT).show()
            return
        }
        CrashHandler.logEvent("update downloaded ok")
        installOrAskPermission(context, file)
    }

    /** Goi tu MainActivity.onResume: APK moi da tai + da duoc cap quyen -> hoi cai ngay. */
    fun installIfPending(activity: MainActivity) {
        try {
            val path = Prefs.sp.getString(PREF_PENDING_APK, null) ?: return
            val ver = Prefs.sp.getString(PREF_PENDING_VER, null) ?: return
            val file = File(path)
            if (!file.exists() || file.length() < MIN_VALID_APK_BYTES) {
                clearPending()
                return
            }
            if (!isNewer(ver, currentVersion(activity))) {
                // Da cai phien ban nay roi — don dep
                clearPending()
                return
            }
            if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
                // Chua cap quyen thi khong nhac — nguoi dung bam "kiem tra cap nhat" se tu hoi
                return
            }
            if (promptedInstallThisSession) return
            promptedInstallThisSession = true
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.update_available_title)
                .setMessage(activity.getString(R.string.update_ready_full, ver))
                .setPositiveButton(R.string.update_install_now) { _, _ -> installApk(activity, file) }
                .setNegativeButton(R.string.update_later, null)
                .show()
        } catch (e: Exception) {
            CrashHandler.logEvent("installIfPending error: $e")
        }
    }

    /** Cai hoac mo man hinh cap quyen "cho phep cai tu nguon nay" (Android 8+). */
    private fun installOrAskPermission(context: Context, file: File) {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            try {
                Toast.makeText(context, R.string.update_permission_hint, Toast.LENGTH_LONG).show()
                context.startActivity(
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + context.packageName)
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                CrashHandler.logEvent("open install settings error: $e")
                installApk(context, file)
            }
            return
        }
        installApk(context, file)
    }

    /** Mo trinh cai dat he thong voi APK trong thu muc rieng cua app (FileProvider). */
    private fun installApk(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            CrashHandler.logEvent("update install intent fired")
        } catch (e: Exception) {
            CrashHandler.logEvent("installApk error: $e")
            Toast.makeText(context, R.string.update_install_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun clearPending() {
        Prefs.sp.edit()
            .remove(PREF_PENDING_APK)
            .remove(PREF_PENDING_VER)
            .apply()
    }
}
