package com.nova.browser

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nova.browser.browser.BookmarksFragment
import com.nova.browser.browser.BrowserFragment
import com.nova.browser.browser.HistoryFragment
import com.nova.browser.browser.ScriptsFragment
import com.nova.browser.browser.TabsFragment
import com.nova.browser.browser.TabsManager
import com.nova.browser.settings.SettingsActivity

class MainActivity : AppCompatActivity() {

    lateinit var tabsManager: TabsManager
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(Prefs.themeResId())
        super.onCreate(savedInstanceState)
        AppCompatDelegate.setDefaultNightMode(Prefs.nightMode())
        setContentView(R.layout.activity_main)

        tabsManager = TabsManager(this)

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .add(R.id.container, BrowserFragment(), TAG_BROWSER)
                .commitNow()
            handleIntent(intent)
        }
        maybeShowCrashReport()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val url = intent.dataString
            if (!url.isNullOrBlank() && url.startsWith("http")) {
                openInNewTab(url)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.themeDirty) {
            Prefs.themeDirty = false
            recreate()
            return
        }
    }

    override fun onPause() {
        super.onPause()
        tabsManager.persist()
    }

    /** Hien thi bao cao loi lan crash truoc (neu co) de nguoi dung chia sẻ. */
    private fun maybeShowCrashReport() {
        val crash = CrashHandler.readLastCrash() ?: return
        val report = CrashHandler.buildReport()
        CrashHandler.clearLastCrash()
        CrashHandler.logEvent("crash report shown to user")
        try {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.crash_title)
                .setMessage(crash.substringBefore("\n--- events before crash ---").take(1000))
                .setPositiveButton(R.string.crash_share) { _, _ ->
                    try {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        startActivity(Intent.createChooser(send, getString(R.string.share_via)))
                    } catch (_: Exception) {
                    }
                }
                .setNegativeButton(R.string.close, null)
                .show()
        } catch (_: Exception) {
        }
    }

    fun browserFragment(): BrowserFragment? =
        supportFragmentManager.findFragmentByTag(TAG_BROWSER) as? BrowserFragment

    private fun showScreen(tag: String) {
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        for (f in fm.fragments) {
            if (f.tag == tag) tx.show(f) else tx.hide(f)
        }
        tx.commit()
    }

    private fun openScreen(tag: String, create: () -> Fragment) {
        val fm = supportFragmentManager
        if (fm.findFragmentByTag(tag) == null) {
            fm.beginTransaction().add(R.id.container, create(), tag).commitNow()
        }
        showScreen(tag)
    }

    fun showBrowser() = showScreen(TAG_BROWSER)
    fun openTabs() = openScreen(TAG_TABS) { TabsFragment() }
    fun openBookmarks() = openScreen(TAG_BOOKMARKS) { BookmarksFragment() }
    fun openHistory() = openScreen(TAG_HISTORY) { HistoryFragment() }
    fun openScripts() = openScreen(TAG_SCRIPTS) { ScriptsFragment() }
    fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))
    fun openDownloads() = DownloadsHelper.openSystemDownloads(this)

    fun switchToTab(id: Int) {
        tabsManager.switchTo(id)
        showBrowser()
        browserFragment()?.onTabChanged()
    }

    fun openInNewTab(url: String = TabsManager.HOME_URL, private: Boolean = false) {
        tabsManager.newTab(private, url)
        showBrowser()
        browserFragment()?.onTabChanged()
    }

    fun shareCurrentPage() {
        val tab = tabsManager.currentTab ?: return
        if (!tab.url.startsWith("http")) return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, tab.url)
        }
        startActivity(Intent.createChooser(send, getString(R.string.share_via)))
    }

    companion object {
        private const val TAG_BROWSER = "browser"
        private const val TAG_TABS = "tabs"
        private const val TAG_BOOKMARKS = "bookmarks"
        private const val TAG_HISTORY = "history"
        private const val TAG_SCRIPTS = "scripts"
    }
}
