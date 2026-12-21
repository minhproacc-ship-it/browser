package com.nova.browser.browser

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.nova.browser.MainActivity
import com.nova.browser.R
import com.nova.browser.databinding.SheetMenuBinding
import com.nova.browser.util.ThemeColors

/** Menu chinh dang bottom sheet. */
class MenuSheet : BottomSheetDialogFragment() {

    private var _b: SheetMenuBinding? = null
    private val b get() = _b!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _b = SheetMenuBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val act = requireActivity() as MainActivity

        val desktopOn = act.tabsManager.currentTab?.desktop == true
        b.menuDesktopIcon.imageTintList = ColorStateList.valueOf(
            if (desktopOn) ThemeColors.accent(requireContext()) else ThemeColors.muted(requireContext())
        )

        b.menuNewTab.setOnClickListener { act.openInNewTab(); dismiss() }
        b.menuNewPrivate.setOnClickListener { act.openInNewTab(private = true); dismiss() }
        b.menuBookmarks.setOnClickListener { act.openBookmarks(); dismiss() }
        b.menuHistory.setOnClickListener { act.openHistory(); dismiss() }
        b.menuDownloads.setOnClickListener { act.openDownloads(); dismiss() }
        b.menuScripts.setOnClickListener { act.openScripts(); dismiss() }
        b.menuFind.setOnClickListener { act.browserFragment()?.showFindBar(); dismiss() }
        b.menuShare.setOnClickListener { act.shareCurrentPage(); dismiss() }
        b.menuDesktop.setOnClickListener { act.browserFragment()?.toggleDesktop(); dismiss() }
        b.menuSettings.setOnClickListener { act.openSettings(); dismiss() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }
}
