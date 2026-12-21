package com.nova.browser

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ghi lại mọi lỗi không xử lý (uncaught exception) cùng nhật ký sự kiện
 * chẩn đoán vào thư mục riêng của app (filesDir).
 *
 * Mục đích: lỗi "văng khi search" xảy ra trên máy người dùng nhưng không thể
 * xem logcat từ xa — nhờ class này, lần sau app chết ta có stacktrace thật:
 *  - last_crash.txt : stacktrace đầy đủ của lần crash cuối
 *  - events.log      : dấu vết (breadcrumb) các bước search/load trang
 * Người dùng gửi báo cáo qua Cài đặt -> "Gửi nhật ký chẩn đoán".
 */
object CrashHandler {

    private const val CRASH_FILE = "last_crash.txt"
    private const val EVENTS_FILE = "events.log"
    private const val MAX_EVENTS = 300

    private lateinit var appContext: Context

    fun install(context: Context) {
        appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrash(thread, throwable)
            } catch (_: Throwable) {
            }
            // Chuyen tiep cho handler he thong de Android xu ly nhu binh thuong
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** Ghi một dòng sự kiện chẩn đoán — để biết app chết ở bước nào. */
    fun logEvent(msg: String) {
        try {
            if (!this::appContext.isInitialized) return
            val f = File(appContext.filesDir, EVENTS_FILE)
            val ts = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            val lines = (if (f.exists()) f.readLines() else emptyList()) + "$ts $msg"
            f.writeText(lines.takeLast(MAX_EVENTS).joinToString("\n"))
        } catch (_: Throwable) {
        }
    }

    fun readLastCrash(): String? {
        return try {
            if (!this::appContext.isInitialized) return null
            val f = File(appContext.filesDir, CRASH_FILE)
            if (f.exists()) f.readText() else null
        } catch (_: Throwable) {
            null
        }
    }

    fun readEvents(): String {
        return try {
            if (!this::appContext.isInitialized) return ""
            val f = File(appContext.filesDir, EVENTS_FILE)
            if (f.exists()) f.readText() else ""
        } catch (_: Throwable) {
            ""
        }
    }

    fun clearLastCrash() {
        try {
            if (this::appContext.isInitialized) File(appContext.filesDir, CRASH_FILE).delete()
        } catch (_: Throwable) {
        }
    }

    /** Báo cáo đầy đủ để chia sẻ: thông tin máy + crash cuối + sự kiện gần đây. */
    fun buildReport(): String {
        val sb = StringBuilder()
        sb.append("Nova Browser diagnostics\n")
        try {
            sb.append("version=")
                .append(appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName)
                .append('\n')
        } catch (_: Exception) {
        }
        sb.append("android=").append(Build.VERSION.RELEASE)
            .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        sb.append("device=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        sb.append("webview=").append(android.webkit.WebView.getCurrentWebViewPackage()?.versionName ?: "?")
            .append('\n')
        readLastCrash()?.let { sb.append("\n--- LAST CRASH ---\n").append(it).append('\n') }
        sb.append("\n--- RECENT EVENTS ---\n").append(readEvents())
        return sb.toString()
    }

    private fun writeCrash(thread: Thread, throwable: Throwable) {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val sb = StringBuilder()
        sb.append("time: ").append(ts).append('\n')
        sb.append("thread: ").append(thread.name).append('\n')
        sb.append("exception: ").append(throwable.javaClass.name).append('\n')
        sb.append("message: ").append(throwable.message).append('\n')
        sb.append(throwable.stackTraceToString())
        sb.append("\n--- events before crash ---\n").append(readEvents())
        File(appContext.filesDir, CRASH_FILE).writeText(sb.toString())
    }
}
