package com.nova.browser

import android.app.Application
import com.nova.browser.adblock.AdBlocker
import com.nova.browser.userscript.UserscriptEngine

class NovaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        CrashHandler.install(this)
        CrashHandler.logEvent("app start")
        AdBlocker.init(this)
        UserscriptEngine.init(this)
    }
}
