package com.nova.browser.util

import android.content.Context
import android.util.TypedValue

/** Lay mau tu theme hien tai (accent, mau mo). */
object ThemeColors {

    fun accent(context: Context): Int = resolve(context, android.R.attr.colorPrimary)

    fun muted(context: Context): Int = resolve(context, android.R.attr.textColorSecondary)

    private fun resolve(context: Context, attr: Int): Int {
        val tv = TypedValue()
        context.theme.resolveAttribute(attr, tv, true)
        return tv.data
    }
}
