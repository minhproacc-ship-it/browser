package com.nova.browser.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nova.browser.CrashHandler
import com.nova.browser.MainActivity
import com.nova.browser.Prefs
import com.nova.browser.R
import com.nova.browser.adblock.AdBlocker
import com.nova.browser.data.HistoryStore
import com.nova.browser.browser.TabsManager

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(Prefs.themeResId())
        super.onCreate(savedInstanceState)
        AppCompatDelegate.setDefaultNightMode(Prefs.nightMode())
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, SettingsFragment())
                .commit()
        }
    }
}

class SettingsFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.preferences, rootKey)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val sp = Prefs.sp

        // ------------------------------------------------- Ad blocking
        findPreference<SwitchPreferenceCompat>("adblock_enabled")?.setOnPreferenceChangeListener { _, value ->
            AdBlocker.setEnabled(value as Boolean)
            true
        }

        findPreference<Preference>("adblock_update_now")?.setOnPreferenceClickListener {
            AdBlocker.updateNow { ok ->
                if (isAdded) {
                    Toast.makeText(
                        requireContext(),
                        if (ok) R.string.adblock_updated else R.string.adblock_update_failed,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            true
        }

        // ------------------------------------------------- Privacy
        findPreference<Preference>("clear_data")?.setOnPreferenceClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.clear_data_title)
                .setMessage(R.string.clear_data_confirm)
                .setPositiveButton(R.string.delete) { _, _ -> clearBrowsingData() }
                .setNegativeButton(R.string.cancel, null)
                .show()
            true
        }

        // ------------------------------------------------- Appearance
        // Luu y: gia tri preference chi duoc ghi SAU khi listener tra ve true,
        // nen phai dung view.post de recreate chay sau khi ghi xong —
        // neu khong, activity tao lai van doc gia tri theme cu.
        findPreference<ListPreference>("theme_mode")?.setOnPreferenceChangeListener { _, _ ->
            Prefs.themeDirty = true
            val act = requireActivity()
            view.post { act.recreate() }
            true
        }

        findPreference<ListPreference>("accent")?.setOnPreferenceChangeListener { _, _ ->
            Prefs.themeDirty = true
            val act = requireActivity()
            view.post { act.recreate() }
            true
        }

        // ------------------------------------------------- About
        findPreference<Preference>("about_version")?.summary = try {
            val pi = requireContext().packageManager.getPackageInfo(requireContext().packageName, 0)
            pi.versionName
        } catch (e: Exception) {
            "1.0"
        }

        findPreference<Preference>("source_code")?.setOnPreferenceClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/minhproacc-ship-it/browser")))
            } catch (e: Exception) {
            }
            true
        }

        // Gửi nhật ký chẩn đoán (crash + sự kiện) để người dùng báo lỗi kèm dữ liệu thật
        findPreference<Preference>("send_diagnostics")?.setOnPreferenceClickListener {
            try {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, CrashHandler.buildReport())
                }
                startActivity(Intent.createChooser(send, getString(R.string.share_via)))
            } catch (e: Exception) {
            }
            true
        }
    }

    private fun clearBrowsingData() {
        val ctx = requireContext()
        android.webkit.CookieManager.getInstance().removeAllCookies(null)
        android.webkit.CookieManager.getInstance().removeSessionCookies(null)
        HistoryStore.clear(ctx)
        val act = activity
        if (act is MainActivity) {
            for (t in act.tabsManager.tabs.toList()) {
                t.webView?.clearCache(true)
                t.webView?.clearHistory()
            }
        }
        Toast.makeText(ctx, R.string.clear_data_done, Toast.LENGTH_SHORT).show()
    }
}
