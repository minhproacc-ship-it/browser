package com.nova.browser.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.nova.browser.CrashHandler
import com.nova.browser.MainActivity
import com.nova.browser.Prefs
import com.nova.browser.R
import com.nova.browser.adblock.AdBlocker
import com.nova.browser.data.BookmarksStore
import com.nova.browser.data.HistoryStore
import com.nova.browser.databinding.FragmentBrowserBinding
import com.nova.browser.databinding.ItemShortcutBinding
import com.nova.browser.databinding.ItemSuggestionBinding
import com.nova.browser.userscript.UserscriptEngine
import java.io.ByteArrayInputStream

class BrowserFragment : Fragment(R.layout.fragment_browser) {

    private var _b: FragmentBrowserBinding? = null
    private val b get() = _b!!

    private val main get() = requireActivity() as MainActivity
    /** MainActivity an toan — khong nem exception khi fragment da detach. */
    private val mainOrNull: MainActivity? get() = activity as? MainActivity
    private val tabs get() = main.tabsManager
    private val tab: TabSession? get() = tabs.currentTab
    private var wv: WebView? = null

    private var searching = false
    private var customView: View? = null

    /** So lan renderer WebView chet lien tiep cho cung mot trang. */
    private var renderCrashes = 0

    private lateinit var suggestionAdapter: SuggestionAdapter
    private lateinit var shortcutsAdapter: ShortcutsAdapter

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            when {
                customView != null -> exitFullscreen()
                b.findBar.isVisible -> hideFindBar()
                searching -> exitSearchMode()
                wv?.canGoBack() == true -> wv?.goBack()
                else -> requireActivity().moveTaskToBack(true)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _b = FragmentBrowserBinding.bind(view)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback)
        setupViews()

        if (tabs.tabs.isEmpty()) {
            if (!tabs.restoreSession()) tabs.newTab(false, TabsManager.HOME_URL)
        }
        attachCurrentTab()

        AdBlocker.onBlockedCallback = { count ->
            view.post {
                _b?.let { bb -> bb.shieldBadge.text = count.toString() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        tabs.applyPrefsToAll()
        attachCurrentTab()
    }

    override fun onPause() {
        super.onPause()
        tab?.let { tabs.captureThumb(it) }
        tabs.persist()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        AdBlocker.onBlockedCallback = null
        _b = null
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        backCallback.isEnabled = !hidden
        if (!hidden) attachCurrentTab()
    }

    // ---------------------------------------------------------------- views

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupViews() {
        b.urlText.setOnClickListener { enterSearchMode() }
        b.urlEdit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                resolveInput(b.urlEdit.text.toString())
                true
            } else false
        }
        b.urlEdit.doOnTextChanged { text, _, _, _ -> updateSuggestions(text?.toString() ?: "") }

        b.shieldBtn.setOnClickListener { showShieldDialog() }
        b.starBtn.setOnClickListener { toggleBookmark() }
        b.refreshBtn.setOnClickListener {
            if (b.progressBar.isVisible) wv?.stopLoading() else if (tab?.url != TabsManager.HOME_URL) wv?.reload()
        }

        b.backBtn.setOnClickListener { wv?.goBack() }
        b.forwardBtn.setOnClickListener { wv?.goForward() }
        b.homeBtn.setOnClickListener { goHome() }
        b.tabsBtn.setOnClickListener {
            tab?.let { tabs.captureThumb(it) }
            main.openTabs()
        }
        b.menuBtn.setOnClickListener { MenuSheet().show(parentFragmentManager, "menu") }

        b.homeSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                val q = b.homeSearch.text.toString()
                if (q.isNotBlank()) {
                    b.homeSearch.setText("")
                    resolveInput(q)
                }
                true
            } else false
        }

        b.swipeRefresh.setOnRefreshListener { wv?.reload() }
        b.swipeRefresh.setOnChildScrollUpCallback { _, _ -> (wv?.scrollY ?: 0) > 0 }

        suggestionAdapter = SuggestionAdapter { item ->
            if (item.type == SuggestionAdapter.TYPE_SEARCH) resolveInput(item.title)
            else resolveInput(item.url)
        }
        b.suggestions.layoutManager = LinearLayoutManager(requireContext())
        b.suggestions.adapter = suggestionAdapter
        b.suggestions.isVisible = false

        shortcutsAdapter = ShortcutsAdapter { bookmark -> resolveInput(bookmark.url) }
        b.shortcuts.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        b.shortcuts.adapter = shortcutsAdapter

        b.findClose.setOnClickListener { hideFindBar() }
        b.findNext.setOnClickListener { wv?.findNext(true) }
        b.findPrev.setOnClickListener { wv?.findNext(false) }
        b.findInput.doOnTextChanged { t, _, _, _ ->
            val q = t?.toString() ?: ""
            if (q.isEmpty()) {
                b.findCount.text = ""
                wv?.clearMatches()
            } else {
                wv?.findAllAsync(q)
            }
        }
        b.findInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                wv?.findNext(true)
                true
            } else false
        }

        b.errorRetry.setOnClickListener {
            hideError()
            val u = tab?.url ?: ""
            if (u.startsWith("http")) wv?.loadUrl(u) else showHomeOrWeb()
        }
    }

    // ------------------------------------------------------------- webview

    private fun attachCurrentTab(): Boolean {
        val t = tab ?: return false
        var created = false
        var view = t.webView
        if (view == null) {
            view = WebView(main)
            t.webView = view
            created = true
        }
        bindWebView(t, view)
        (view.parent as? ViewGroup)?.removeView(view)
        b.webContainer.removeAllViews()
        b.webContainer.addView(
            view,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        wv = view
        showHomeOrWeb()
        refreshUi()
        if (created && t.url != TabsManager.HOME_URL) {
            CrashHandler.logEvent("attach: load ${t.url}")
            view.loadUrl(t.url)
        }
        return created
    }

    /** Gan lai settings + clients cho WebView (goi khi gan tab hoac tao moi). */
    @SuppressLint("SetJavaScriptEnabled")
    private fun bindWebView(t: TabSession, view: WebView) {
        val s = view.settings
        s.javaScriptEnabled = Prefs.javascriptEnabled
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.setSupportMultipleWindows(false)
        s.javaScriptCanOpenWindowsAutomatically = false
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.mediaPlaybackRequiresUserGesture = false
        s.textZoom = Prefs.textZoom
        s.userAgentString = if (t.desktop || Prefs.desktopDefault) Prefs.DESKTOP_UA else null
        if (t.private) {
            s.cacheMode = WebSettings.LOAD_NO_CACHE
            s.saveFormData = false
        } else {
            s.cacheMode = WebSettings.LOAD_DEFAULT
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, !Prefs.blockThirdPartyCookies)

        view.setDownloadListener { url, _, contentDisposition, mimeType, _ ->
            val ctx = mainOrNull?.applicationContext ?: context?.applicationContext
                ?: return@setDownloadListener
            com.nova.browser.DownloadsHelper.enqueue(ctx, url, contentDisposition, mimeType)
        }
        view.webViewClient = makeWebClient(t)
        view.webChromeClient = makeChromeClient(t)
        view.setFindListener { active, count, done ->
            val bb = _b ?: return@setFindListener
            try {
                if (done) bb.findCount.text = if (count > 0) "${active + 1}/$count" else "0/0"
            } catch (_: Exception) {
            }
        }
    }

    private fun makeWebClient(t: TabSession) = object : WebViewClient() {

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val scheme = request.url.scheme?.lowercase()
            // http/https va cac scheme noi bo: cho WebView tu tai trong app.
            if (scheme == "http" || scheme == "https" || scheme == "about" ||
                scheme == "data" || scheme == "blob" || scheme == "javascript" || scheme == "file"
            ) return false
            // Scheme ngoai trinh duyet (mailto:, tel:, intent://, market://...):
            // mo app tuong ung, khong hien trang loi trong trinh duyet.
            try {
                val intent = if (scheme == "intent") {
                    Intent.parseUri(request.url.toString(), Intent.URI_INTENT_SCHEME)
                } else {
                    Intent(Intent.ACTION_VIEW, request.url)
                }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } catch (e: Exception) {
                // Khong co app xu ly: bo qua
            }
            return true
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail
        ): Boolean {
            CrashHandler.logEvent("renderer died at ${t.url}")
            // Renderer chet: neu khong xu ly o day, ca app se bi kill
            // (nguoi dung bi "vang khoi trinh duyet"). Huy WebView cu,
            // tao WebView moi va tai lai trang.
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
            t.webView = null
            if (!isAdded || _b == null) return true
            renderCrashes++
            if (renderCrashes <= 2) {
                attachCurrentTab() // tao WebView moi; attachCurrentTab tu load lai t.url
            } else {
                renderCrashes = 0
                tabs.persist()
                showError(getString(R.string.error_generic))
            }
            return true
        }

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest
        ): WebResourceResponse? {
            return try {
                val url = request.url.toString()
                if (AdBlocker.shouldBlock(view.url, url)) {
                    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                } else {
                    null
                }
            } catch (e: Exception) {
                // Neu loi: cho request di binh thuong thay vi lam chet app
                null
            }
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            val bb = _b ?: return
            try {
                t.url = url
                bb.errorView.isVisible = false
                UserscriptEngine.buildInjection(url, atStart = true)
                    ?.let { view.evaluateJavascript(it, null) }
                bb.swipeRefresh.isRefreshing = false
                showHomeOrWeb()
                if (url != TabsManager.HOME_URL) {
                    bb.urlText.text = prettyUrl(url)
                }
                updateToolbarState()
            } catch (e: Exception) {
                CrashHandler.logEvent("onPageStarted error: $e")
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            super.onPageFinished(view, url)
            if (_b == null) return
            try {
                UserscriptEngine.buildInjection(url, atStart = false)
                    ?.let { view.evaluateJavascript(it, null) }
                b.swipeRefresh.isRefreshing = false
                refreshUi()
                CrashHandler.logEvent("page finished: $url")
            } catch (e: Exception) {
                CrashHandler.logEvent("onPageFinished error: $e")
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            if (url == null || url == TabsManager.HOME_URL) return
            val ctx = mainOrNull?.applicationContext ?: context?.applicationContext
            try {
                t.url = url
                if (!isReload && !t.private && url.startsWith("http") && ctx != null) {
                    HistoryStore.add(ctx, view.title ?: url, url)
                }
                tabs.persist()
                refreshUi()
            } catch (e: Exception) {
                CrashHandler.logEvent("visited history error: $e")
            }
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError
        ) {
            super.onReceivedError(view, request, error)
            if (_b == null) return
            try {
                if (request.isForMainFrame && (t.url.startsWith("http"))) {
                    showError(error.description?.toString() ?: getString(R.string.error_generic))
                }
            } catch (e: Exception) {
                CrashHandler.logEvent("onReceivedError error: $e")
            }
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            super.onReceivedSslError(view, handler, error)
            handler.cancel()
            val ctx = mainOrNull?.applicationContext ?: context?.applicationContext ?: return
            Toast.makeText(ctx, R.string.ssl_blocked, Toast.LENGTH_SHORT).show()
        }
    }

    private fun makeChromeClient(t: TabSession) = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            val bb = _b ?: return
            try {
                bb.progressBar.progress = newProgress
                bb.progressBar.isVisible = newProgress < 100
            } catch (_: Exception) {
            }
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            if (title.isNullOrBlank()) return
            val ctx = mainOrNull?.applicationContext ?: context?.applicationContext
            try {
                t.title = title
                if (!t.private && t.url.startsWith("http") && ctx != null) {
                    HistoryStore.updateTitle(ctx, t.url, title)
                }
                tabs.persist()
                refreshUi()
            } catch (e: Exception) {
                CrashHandler.logEvent("onReceivedTitle error: $e")
            }
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (customView != null) {
                callback.onCustomViewHidden()
                return
            }
            customView = view
            b.fullscreenContainer.addView(
                view,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
            b.fullscreenContainer.isVisible = true
            b.topArea.isVisible = false
            b.toolbar.isVisible = false
            hideSystemUi()
        }

        override fun onHideCustomView() {
            exitFullscreen()
        }
    }

    // ------------------------------------------------------------- actions

    /** MainActivity goi khi tab thay doi (moi/doi tab). */
    fun onTabChanged() = attachCurrentTab()

    /** Mo URL trong tab hien tai (goi tu Bookmarks/History/Menu). */
    fun openUrl(url: String) = resolveInput(url)

    fun showFindBar() {
        b.findBar.isVisible = true
        b.findInput.setText("")
        b.findInput.requestFocus()
    }

    private fun hideFindBar() {
        wv?.clearMatches()
        b.findBar.isVisible = false
        b.findCount.text = ""
    }

    fun toggleDesktop() {
        val t = tab ?: return
        t.desktop = !t.desktop
        tabs.persist()
        if (t.url != TabsManager.HOME_URL) {
            val view = wv ?: return
            bindWebView(t, view)
            view.reload()
        } else {
            refreshUi()
        }
    }

    private fun goHome() {
        val t = tab ?: return
        if (t.url != TabsManager.HOME_URL) {
            t.url = TabsManager.HOME_URL
            tabs.persist()
            showHomeOrWeb()
            refreshUi()
        }
    }

    private fun resolveInput(raw: String) {
        val input = raw.trim()
        if (input.isEmpty()) return
        CrashHandler.logEvent("search input: $input")
        renderCrashes = 0
        exitSearchMode()
        val url = try {
            smartUrl(input)
        } catch (e: Exception) {
            CrashHandler.logEvent("smartUrl error: $e")
            "https://www.google.com/search?q=" + Uri.encode(input)
        }
        if (url == TabsManager.HOME_URL) {
            goHome()
            return
        }
        val t = tab ?: return
        try {
            t.url = url
            b.homeView.isVisible = false
            b.swipeRefresh.isVisible = true
            b.homeSearch.setText("")
            hideError()
            val loadedByAttach = attachCurrentTab()
            // attachCurrentTab vua tao WebView moi da tu load t.url —
            // chi load them khi dung WebView cu (tranh load trung 2 lan).
            if (!loadedByAttach) {
                CrashHandler.logEvent("load: $url")
                wv?.loadUrl(url)
            }
            refreshUi()
        } catch (e: Exception) {
            CrashHandler.logEvent("resolveInput error: $e")
        }
    }

    private fun smartUrl(input: String): String {
        if (input.startsWith("http://") || input.startsWith("https://")) return input
        val looksDomain = !input.contains(' ') &&
            (Patterns.WEB_URL.matcher(input).matches() || (input.contains('.') && !input.endsWith(".")))
        return if (looksDomain) "https://$input" else Prefs.searchUrl(input)
    }

    private fun prettyUrl(u: String): String = u.removePrefix("https://")

    // ------------------------------------------------------------- search

    private fun enterSearchMode() {
        val bb = _b ?: return
        searching = true
        bb.urlText.isVisible = false
        bb.urlEdit.isVisible = true
        val current = tab?.url
        bb.urlEdit.setText(if (current == null || current == TabsManager.HOME_URL) "" else prettyUrl(current))
        bb.urlEdit.setSelection(bb.urlEdit.text.length)
        bb.urlEdit.requestFocus()
        (context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.showSoftInput(bb.urlEdit, 0)
        updateSuggestions(bb.urlEdit.text.toString())
    }

    private fun exitSearchMode() {
        if (!searching) return
        searching = false
        val bb = _b ?: return
        bb.urlEdit.isVisible = false
        bb.urlText.isVisible = true
        bb.suggestions.isVisible = false
        (context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(bb.urlEdit.windowToken, 0)
    }

    private fun updateSuggestions(q: String) {
        val bb = _b ?: return
        if (!searching) {
            bb.suggestions.isVisible = false
            return
        }
        try {
            val ctx = context ?: return
            val items = mutableListOf<SuggestionAdapter.Item>()
            if (q.isNotBlank()) {
                items.add(SuggestionAdapter.Item(SuggestionAdapter.TYPE_SEARCH, q, getString(R.string.search_suggestion), q))
            }
            HistoryStore.query(ctx, q, 5).forEach {
                items.add(SuggestionAdapter.Item(SuggestionAdapter.TYPE_HISTORY, it.title, it.url, it.url))
            }
            BookmarksStore.query(ctx, q, 5).forEach {
                items.add(SuggestionAdapter.Item(SuggestionAdapter.TYPE_BOOKMARK, it.title, it.url, it.url))
            }
            suggestionAdapter.submit(items)
            bb.suggestions.isVisible = items.isNotEmpty()
        } catch (e: Exception) {
            CrashHandler.logEvent("updateSuggestions error: $e")
            bb.suggestions.isVisible = false
        }
    }

    // ------------------------------------------------------------ dialogs

    private fun toggleBookmark() {
        val t = tab ?: return
        if (t.url == TabsManager.HOME_URL || !t.url.startsWith("http")) {
            Toast.makeText(requireContext(), R.string.bookmark_error, Toast.LENGTH_SHORT).show()
            return
        }
        if (BookmarksStore.isBookmarked(requireContext(), t.url)) {
            BookmarksStore.remove(requireContext(), t.url)
            Toast.makeText(requireContext(), R.string.bookmark_removed, Toast.LENGTH_SHORT).show()
        } else {
            BookmarksStore.add(requireContext(), t.title.ifBlank { t.url }, t.url)
            Toast.makeText(requireContext(), R.string.bookmark_added, Toast.LENGTH_SHORT).show()
        }
        refreshUi()
    }

    private fun showShieldDialog() {
        val t = tab ?: return
        val host = if (t.url.startsWith("http")) Uri.parse(t.url).host else null
        val allowed = AdBlocker.isSiteAllowed(host)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.shield_title)
            .setMessage(getString(R.string.shield_message, AdBlocker.sessionCount()))
            .setPositiveButton(
                if (allowed) R.string.shield_enable_for_site else R.string.shield_disable_for_site
            ) { _, _ ->
                AdBlocker.toggleSite(host)
                if (t.url != TabsManager.HOME_URL) wv?.reload()
                refreshUi()
            }
            .setNegativeButton(R.string.adblock_update_list) { _, _ ->
                AdBlocker.updateNow { ok ->
                    if (isAdded) {
                        Toast.makeText(
                            requireContext(),
                            if (ok) R.string.adblock_updated else R.string.adblock_update_failed,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .setNeutralButton(R.string.close, null)
            .show()
    }

    // --------------------------------------------------------------- ui

    private fun refreshUi() {
        val t = tab ?: return
        if (t.url == TabsManager.HOME_URL) {
            b.urlText.text = getString(R.string.home_hint)
        } else {
            b.urlText.text = prettyUrl(t.url)
        }
        b.tabsBadge.text = tabs.tabs.size.toString()
        val host = if (t.url.startsWith("http")) Uri.parse(t.url).host else null
        val shieldActive = AdBlocker.enabled && !AdBlocker.isSiteAllowed(host)
        b.shieldBadge.isVisible = AdBlocker.sessionCount() > 0
        b.shieldBadge.text = AdBlocker.sessionCount().toString()
        b.shieldIcon.imageTintList = android.content.res.ColorStateList.valueOf(
            if (shieldActive) com.nova.browser.util.ThemeColors.accent(requireContext())
            else com.nova.browser.util.ThemeColors.muted(requireContext())
        )
        b.starBtn.setImageResource(
            if (BookmarksStore.isBookmarked(requireContext(), t.url)) R.drawable.ic_star_filled
            else R.drawable.ic_star
        )
        b.homePrivate.isVisible = t.private
        updateToolbarState()
        showHomeOrWeb()
    }

    private fun updateToolbarState() {
        val canBack = wv?.canGoBack() == true
        val canForward = wv?.canGoForward() == true
        b.backBtn.isEnabled = canBack
        b.backBtn.alpha = if (canBack) 1f else 0.35f
        b.forwardBtn.isEnabled = canForward
        b.forwardBtn.alpha = if (canForward) 1f else 0.35f
    }

    private fun showHomeOrWeb() {
        val isHome = tab?.url == TabsManager.HOME_URL
        b.homeView.isVisible = isHome
        b.swipeRefresh.isVisible = !isHome
        if (isHome) refreshHomeShortcuts()
    }

    private fun refreshHomeShortcuts() {
        val list = BookmarksStore.list(requireContext()).take(10)
        shortcutsAdapter.submit(list)
        b.shortcutsEmpty.isVisible = list.isEmpty()
    }

    private fun showError(message: String) {
        b.errorText.text = message
        b.errorView.isVisible = true
    }

    private fun hideError() {
        b.errorView.isVisible = false
    }

    private fun exitFullscreen() {
        customView = null
        b.fullscreenContainer.removeAllViews()
        b.fullscreenContainer.isVisible = false
        b.topArea.isVisible = true
        b.toolbar.isVisible = true
        showSystemUi()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        if (Build.VERSION.SDK_INT >= 30) {
            requireActivity().window.insetsController?.hide(WindowInsets.Type.systemBars())
        } else {
            requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }
    }

    @Suppress("DEPRECATION")
    private fun showSystemUi() {
        if (Build.VERSION.SDK_INT >= 30) {
            requireActivity().window.insetsController?.show(WindowInsets.Type.systemBars())
        } else {
            requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }
    }
}

// ------------------------------------------------------------------ adapters

class SuggestionAdapter(private val onClick: (Item) -> Unit) :
    RecyclerView.Adapter<SuggestionAdapter.VH>() {

    data class Item(val type: Int, val title: String, val subtitle: String, val url: String)

    class VH(val binding: ItemSuggestionBinding) : RecyclerView.ViewHolder(binding.root)

    private val items = mutableListOf<Item>()

    fun submit(list: List<Item>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemSuggestionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.binding.sugIcon.setImageResource(
            when (item.type) {
                TYPE_SEARCH -> R.drawable.ic_search
                TYPE_HISTORY -> R.drawable.ic_history
                else -> R.drawable.ic_star
            }
        )
        holder.binding.sugTitle.text = item.title
        holder.binding.sugSub.text = item.subtitle
        holder.binding.root.setOnClickListener { onClick(item) }
    }

    companion object {
        const val TYPE_SEARCH = 0
        const val TYPE_HISTORY = 1
        const val TYPE_BOOKMARK = 2
    }
}

class ShortcutsAdapter(private val onClick: (BookmarksStore.Bookmark) -> Unit) :
    RecyclerView.Adapter<ShortcutsAdapter.VH>() {

    class VH(val binding: ItemShortcutBinding) : RecyclerView.ViewHolder(binding.root)

    private val items = mutableListOf<BookmarksStore.Bookmark>()

    fun submit(list: List<BookmarksStore.Bookmark>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemShortcutBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val bm = items[position]
        val host = try {
            Uri.parse(bm.url).host ?: bm.url
        } catch (e: Exception) {
            bm.url
        }
        holder.binding.shortcutLetter.text =
            if (host.isNotEmpty()) host.substring(0, 1).uppercase() else "?"
        holder.binding.shortcutName.text = host
        holder.binding.root.setOnClickListener { onClick(bm) }
    }
}
