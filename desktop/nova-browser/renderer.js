'use strict';
/* ============================================================
   Nova Browser for Desktop — renderer (logic giao diện)
   ============================================================ */
(() => {
  const $ = (s, r) => (r || document).querySelector(s)
  const $$ = (s, r) => Array.prototype.slice.call((r || document).querySelectorAll(s))
  const esc = (s) => String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]))

  const hostApi = window.nova || null
  const isIncognito = new URLSearchParams(location.search).get('incognito') === '1'

  /* ---------------- Dữ liệu tĩnh ---------------- */
  const ENGINES = {
    google: { name: 'Google', url: 'https://www.google.com/search?q=' },
    coccoc: { name: 'Cốc Cốc', url: 'https://coccoc.com/search?query=' },
    bing: { name: 'Bing', url: 'https://www.bing.com/search?q=' },
    duckduckgo: { name: 'DuckDuckGo', url: 'https://duckduckgo.com/?q=' }
  }
  const QUICKLINKS = [
    { name: 'Google', url: 'https://www.google.com', color: '#4285F4', letter: 'G' },
    { name: 'YouTube', url: 'https://www.youtube.com', color: '#FF0033', letter: 'Y' },
    { name: 'Facebook', url: 'https://facebook.com', color: '#1877F2', letter: 'f' },
    { name: 'TikTok', url: 'https://tiktok.com', color: '#25F4EE', letter: 'T' },
    { name: 'ZNews', url: 'https://znews.vn', color: '#2D7BF4', letter: 'Z' },
    { name: 'Wikipedia', url: 'https://vi.wikipedia.org', color: '#9aa4b8', letter: 'W' },
    { name: 'GitHub', url: 'https://github.com', color: '#5865a4', letter: 'GH' },
    { name: 'Gmail', url: 'https://mail.google.com', color: '#EA4335', letter: 'M' }
  ]

  /* ---------------- Lưu trữ ---------------- */
  const store = {
    get (k, d) { try { const v = localStorage.getItem('nova:' + k); return v == null ? d : JSON.parse(v) } catch (e) { return d } },
    set (k, v) { try { localStorage.setItem('nova:' + k, JSON.stringify(v)) } catch (e) {} }
  }
  let settings = Object.assign({ engine: 'google', accent: 'cyan', bookmarksBar: true, userscripts: [], exceptions: [] }, store.get('settings', {}))
  const saveSettings = () => store.set('settings', settings)
  let bookmarks = store.get('bookmarks', [])
  let history = store.get('history', [])
  let shieldCount = 0

  /* ---------------- Phần tử giao diện ---------------- */
  const tabsEl = $('#tabs')
  const webviewsEl = $('#webviews')
  const urlInput = $('#url')
  const suggestionsEl = $('#suggestions')
  const homeEl = $('#home')
  const homeInput = $('#home-input')
  const errEl = $('#page-error')
  const statusEl = $('#statusbar')
  const findbarEl = $('#findbar')
  const findInput = $('#find-input')
  const findCountEl = $('#find-count')
  const shieldPanel = $('#shield-panel')
  const menuDropdown = $('#menu-dropdown')
  const ctxEl = $('#ctxmenu')
  const downloadbarEl = $('#downloadbar')
  const downloadItemsEl = $('#download-items')

  /* ---------------- Quản lý thẻ ---------------- */
  let tabs = []
  let activeId = null
  let tabSeq = 1
  const byId = (id) => tabs.find((t) => t.id === id)
  const current = () => byId(activeId)

  function newTab (url, opts) {
    opts = opts || {}
    const id = tabSeq++
    const tab = {
      id, title: 'Thẻ mới', url: '', onHome: !url, firstNav: !!url,
      favicon: '', loading: false, error: null, wv: null, el: null
    }

    const el = document.createElement('div')
    el.className = 'tab'
    el.innerHTML =
      '<span class="tab-icon"><svg class="ico"><use href="#i-globe"/></svg><img alt="" style="display:none"></span>' +
      '<span class="tab-title"></span>' +
      '<button class="tab-close" title="Đóng thẻ (Ctrl+W)"><svg class="ico"><use href="#i-close"/></svg></button>'
    const wv = document.createElement('webview')
    wv.setAttribute('allowpopups', '')
    wv.setAttribute('src', 'about:blank')

    tab.el = el
    tab.wv = wv
    tabs.push(tab)
    tabsEl.appendChild(el)
    webviewsEl.appendChild(wv)
    bindTabEvents(tab)
    bindTabStripEvents(tab)

    if (opts.activate !== false) activateTab(id)
    else renderTabs()
    if (url) navigate(id, url)
    return tab
  }

  function closeTab (id) {
    const idx = tabs.findIndex((t) => t.id === id)
    if (idx < 0) return
    const tab = tabs[idx]
    tabs.splice(idx, 1)
    try { tab.el.remove(); tab.wv.remove() } catch (e) {}
    if (activeId === id) {
      const next = tabs[Math.min(idx, tabs.length - 1)]
      if (next) activateTab(next.id)
      else newTab()
    }
    renderTabs()
  }

  function activateTab (id) {
    activeId = id
    for (const t of tabs) {
      t.el.classList.toggle('active', t.id === id)
      t.wv.classList.toggle('hidden', t.id !== id)
    }
    renderTabs()
    syncToolbar()
    const t = current()
    if (t && t.onHome && homeEl.classList.contains('visible')) setTimeout(() => { try { homeInput.focus() } catch (e) {} }, 30)
  }

  function cycleTab (dir) {
    if (!tabs.length) return
    const idx = tabs.findIndex((t) => t.id === activeId)
    const next = tabs[(idx + dir + tabs.length) % tabs.length]
    if (next) activateTab(next.id)
  }

  function renderTabs () {
    for (const t of tabs) {
      const titleEl = $('.tab-title', t.el)
      if (titleEl.textContent !== t.title) titleEl.textContent = t.title
      t.el.title = t.title
      t.el.classList.toggle('loading', !!t.loading)
      const img = $('.tab-icon img', t.el)
      const svg = $('.tab-icon svg', t.el)
      if (t.favicon) {
        img.src = t.favicon
        img.style.display = 'block'
        svg.style.display = 'none'
      } else {
        img.style.display = 'none'
        svg.style.display = 'block'
      }
    }
  }

  /* ---------------- Sự kiện mỗi thẻ ---------------- */
  function bindTabStripEvents (tab) {
    tab.el.addEventListener('click', (e) => {
      if (e.target.closest('.tab-close')) { closeTab(tab.id); return }
      activateTab(tab.id)
    })
    tab.el.addEventListener('auxclick', (e) => { if (e.button === 1) closeTab(tab.id) })
  }

  function bindTabEvents (tab) {
    const wv = tab.wv
    const upd = () => { renderTabs(); if (tab.id === activeId) syncToolbar() }

    wv.addEventListener('load-commit', (e) => {
      if (!e.isMainFrame) return
      if (e.url === 'about:blank') return // trạng thái blank = đang ở trang chủ
      tab.url = e.url
      tab.onHome = false
      tab.error = null
      upd()
    })
    wv.addEventListener('did-start-loading', () => { tab.loading = true; upd() })
    wv.addEventListener('did-stop-loading', () => { tab.loading = false; upd() })
    wv.addEventListener('dom-ready', () => { injectUserScripts(tab) })
    wv.addEventListener('page-title-updated', (e) => {
      if (e.title) { tab.title = e.title; updateHistoryTitle(tab.url, tab.title); upd() }
    })
    wv.addEventListener('page-favicon-updated', (e) => {
      if (e.favicons && e.favicons.length) { tab.favicon = e.favicons[0]; upd() }
    })
    wv.addEventListener('did-navigate', (e) => {
      if (e.url === 'about:blank') {
        // thẻ trống = hiển thị trang chủ Nova
        tab.url = ''
        tab.onHome = true
        tab.error = null
        upd()
        return
      }
      tab.onHome = false
      tab.url = e.url
      tab.error = null
      if (tab.firstNav) { tab.firstNav = false; try { wv.clearHistory() } catch (err) {} }
      recordHistory(e.url, tab.title)
      upd()
    })
    wv.addEventListener('did-navigate-in-page', (e) => {
      if (e.url === 'about:blank') return
      tab.url = e.url
      tab.onHome = false
      upd()
    })
    wv.addEventListener('did-fail-load', (e, code, desc, url, isMain) => {
      if (isMain && code !== -3 && url && url !== 'about:blank') {
        tab.error = { code: code, desc: desc, url: url }
        upd()
      }
    })
    wv.addEventListener('render-process-gone', () => {
      tab.error = { desc: 'Quá trình hiển thị trang đã bị đóng', url: tab.url }
      upd()
    })
    wv.addEventListener('new-window', (e) => {
      if (e.url) newTab(e.url)
    })
    wv.addEventListener('update-target-url', (e) => {
      if (e.url && tab.id === activeId) { statusEl.textContent = e.url; statusEl.hidden = false }
      else statusEl.hidden = true
    })
    wv.addEventListener('enter-html-full-screen', () => { if (tab.id === activeId) document.body.classList.add('guest-fs') })
    wv.addEventListener('leave-html-full-screen', () => { document.body.classList.remove('guest-fs') })
    wv.addEventListener('context-menu', (e) => { if (tab.id === activeId) showContextMenu(tab, e.params) })
    wv.addEventListener('found-in-page', (e, result) => {
      if (result && result.finalUpdate) {
        findCountEl.textContent = (result.matches ? (result.activeMatchOrdinal || 0) + '/' + result.matches : '0')
      }
    })
  }

  /* ---------------- Điều hướng ---------------- */
  function looksLikeUrl (t) {
    if (/^[a-z][a-z0-9+.-]*:\/\//i.test(t)) return true
    if (t.toLowerCase().indexOf('localhost') === 0) return true
    return /^[\w-]+(\.[\w-]+)+(:\d+)?([/?#].*)?$/i.test(t)
  }

  function buildUrl (raw) {
    const t = String(raw || '').trim()
    if (!t) return null
    try {
      if (/^javascript:/i.test(t)) return null
      if (looksLikeUrl(t)) {
        if (/^https?:\/\//i.test(t) || /^file:/i.test(t)) return t
        if (/^[a-z][a-z0-9+.-]*:\/\//i.test(t)) return t
        return 'https://' + t
      }
      return ENGINES[settings.engine].url + encodeURIComponent(t)
    } catch (e) {
      return ENGINES[settings.engine].url + encodeURIComponent(t)
    }
  }

  function navigate (id, input) {
    const tab = byId(id)
    if (!tab) return
    const url = buildUrl(input)
    if (!url) return
    tab.error = null
    tab.onHome = false
    hideSuggestions()
    try { tab.wv.loadURL(url) } catch (e) {
      tab.error = { desc: String(e && e.message ? e.message : e), url: url }
    }
    syncToolbar()
  }

  function goHome () {
    const tab = current()
    if (!tab) return
    tab.onHome = true
    tab.error = null
    syncToolbar()
    setTimeout(() => { try { homeInput.focus() } catch (e) {} }, 30)
  }

  function goBack () {
    const t = current()
    if (!t) return
    try {
      if (t.onHome) { if (t.wv.canGoBack()) { t.wv.goBack() } return }
      if (t.wv.canGoBack()) t.wv.goBack()
    } catch (e) {}
  }

  function goForward () {
    const t = current()
    if (!t) return
    try { if (t.wv.canGoForward()) t.wv.goForward() } catch (e) {}
  }

  function safeNav (t, dir) {
    try { return dir === 'fwd' ? t.wv.canGoForward() : t.wv.canGoBack() } catch (e) { return false }
  }

  /* ---------------- Đồng bộ thanh công cụ ---------------- */
  function syncToolbar () {
    const t = current()
    const url = t && !t.onHome ? t.url : ''
    if (document.activeElement !== urlInput) urlInput.value = url
    const canBack = !!(t && safeNav(t, 'back'))
    const canFwd = !!(t && safeNav(t, 'fwd'))
    $('#btn-back').disabled = !canBack
    $('#btn-forward').disabled = !canFwd
    $('#btn-reload').classList.toggle('spin', !!(t && t.loading))
    homeEl.classList.toggle('visible', !!(t && t.onHome))
    const isBookmark = !!(t && t.url && bookmarks.some((b) => b.url === t.url))
    $('#btn-star').classList.toggle('active', isBookmark)
    const lock = $('#addr-lock')
    lock.style.visibility = url ? 'visible' : 'hidden'
    if (/^https:/.test(url)) { lock.classList.remove('insecure'); lock.title = 'Kết nối an toàn' }
    else if (/^http:/.test(url)) { lock.classList.add('insecure'); lock.title = 'Kết nối không an toàn' }
    errEl.hidden = !(t && t.error && !t.onHome)
    if (t && t.error) {
      $('#err-desc').textContent = (t.error.desc || 'Lỗi không rõ nguyên nhân') + ' — ' + (t.error.url || '')
    }
  }

  /* ---------------- Gợi ý địa chỉ ---------------- */
  let sugSelected = -1
  let sugItems = []

  function hideSuggestions () { suggestionsEl.hidden = true; sugSelected = -1; sugItems = [] }

  function buildSuggestions (q) {
    const list = []
    const nq = q.trim().toLowerCase()
    if (!nq) return list
    for (const b of bookmarks) {
      if (list.length >= 2) break
      if (b.title.toLowerCase().indexOf(nq) > -1 || b.url.toLowerCase().indexOf(nq) > -1) {
        list.push({ type: 'bm', title: b.title, sub: b.url, url: b.url })
      }
    }
    for (const h of history) {
      if (list.length >= 6) break
      if (h.url.toLowerCase().indexOf(nq) > -1 || (h.title || '').toLowerCase().indexOf(nq) > -1) {
        if (!list.some((x) => x.url === h.url)) list.push({ type: 'hi', title: h.title || h.url, sub: h.url, url: h.url })
      }
    }
    list.push({ type: 'search', title: 'Tìm "' + q.trim() + '" trên ' + ENGINES[settings.engine].name, url: ENGINES[settings.engine].url + encodeURIComponent(q.trim()) })
    return list
  }

  function showSuggestions () {
    const q = urlInput.value
    sugItems = buildSuggestions(q)
    if (!sugItems.length) { hideSuggestions(); return }
    suggestionsEl.innerHTML = sugItems.map((s, i) => {
      const icon = s.type === 'bm' ? '#i-star' : (s.type === 'hi' ? '#i-clock' : '#i-search')
      return '<div class="sug-item" data-i="' + i + '"><svg class="ico"><use href="' + icon + '"/></svg>' +
        '<span class="sug-text"><span class="sug-title">' + esc(s.title) + '</span>' +
        (s.sub && s.type !== 'search' ? '<span class="sug-sub">' + esc(s.sub) + '</span>' : '') + '</span></div>'
    }).join('')
    sugSelected = -1
    suggestionsEl.hidden = false
    $$('.sug-item', suggestionsEl).forEach((el) => {
      el.addEventListener('mousedown', (e) => {
        e.preventDefault()
        const s = sugItems[parseInt(el.dataset.i, 10)]
        if (s) navigate(activeId, s.url)
      })
    })
  }

  function moveSug (dir) {
    if (suggestionsEl.hidden || !sugItems.length) return
    sugSelected = (sugSelected + dir + sugItems.length) % sugItems.length
    $$('.sug-item', suggestionsEl).forEach((el, i) => { el.classList.toggle('selected', i === sugSelected) })
  }

  /* ---------------- Đánh dấu ---------------- */
  function hostOf (u) { try { return new URL(u).hostname.replace(/^www\./, '') } catch (e) { return '' } }

  function colorFor (host) {
    let h = 0
    for (let i = 0; i < host.length; i++) h = (h * 31 + host.charCodeAt(i)) % 360
    return 'hsl(' + h + ', 60%, 58%)'
  }

  function bmDotHtml (title, host, size) {
    const letter = (title || host || '?').trim().charAt(0).toUpperCase()
    const st = size === 'big' ? 'width:20px;height:20px;border-radius:7px;font-size:11px;' : ''
    return '<span class="bm-dot" style="' + st + 'background:' + colorFor(host) + '">' + esc(letter) + '</span>'
  }

  function renderBookmarkBar () {
    const bar = $('#bookmarkbar')
    bar.classList.toggle('hidden', !settings.bookmarksBar || isIncognito)
    if (isIncognito) return
    if (!bookmarks.length) {
      bar.innerHTML = '<span class="empty">Chưa có đánh dấu nào — bấm ngôi sao trên thanh địa chỉ để lưu trang</span>'
      return
    }
    bar.innerHTML = bookmarks.map((b, i) => {
      const host = hostOf(b.url)
      return '<button class="bm-item" data-i="' + i + '" title="' + esc(b.url) + '">' + bmDotHtml(b.title, host) + '<span>' + esc(b.title || host) + '</span></button>'
    }).join('')
    $$('.bm-item', bar).forEach((el) => {
      el.addEventListener('click', () => { const b = bookmarks[parseInt(el.dataset.i, 10)]; if (b) navigate(activeId, b.url) })
      el.addEventListener('contextmenu', (e) => {
        e.preventDefault()
        const b = bookmarks[parseInt(el.dataset.i, 10)]
        if (!b) return
        showCtxAt(e.clientX, e.clientY, [
          { icon: '#i-external', label: 'Mở trong thẻ mới', action: () => newTab(b.url) },
          { icon: '#i-trash', label: 'Xóa khỏi đánh dấu', action: () => { bookmarks.splice(parseInt(el.dataset.i, 1)); saveBookmarks(); renderBookmarkBar(); } }
        ])
      })
    })
  }

  function saveBookmarks () { if (!isIncognito) store.set('bookmarks', bookmarks) }

  function toggleBookmark () {
    const t = current()
    if (!t || !t.url || t.onHome) return
    const i = bookmarks.findIndex((b) => b.url === t.url)
    if (i > -1) bookmarks.splice(i, 1)
    else bookmarks.unshift({ title: t.title || t.url, url: t.url, ts: Date.now() })
    saveBookmarks()
    renderBookmarkBar()
    syncToolbar()
  }

  function renderBookmarksModal () {
    const list = $('#bookmarks-list')
    if (!bookmarks.length) {
      list.innerHTML = '<div class="empty-state"><svg class="ico"><use href="#i-star"/></svg>Chưa có đánh dấu trang nào</div>'
      return
    }
    list.innerHTML = bookmarks.map((b, i) => {
      const host = hostOf(b.url)
      return '<div class="list-row" data-i="' + i + '">' + bmDotHtml(b.title, host, 'big') +
        '<span class="lr-text"><span class="lr-title">' + esc(b.title || host) + '</span><span class="lr-sub">' + esc(b.url) + '</span></span>' +
        '<button class="icon-btn danger bm-del" title="Xóa"><svg class="ico"><use href="#i-trash"/></svg></button></div>'
    }).join('')
    $$('.list-row', list).forEach((el) => {
      el.addEventListener('click', (e) => {
        if (e.target.closest('.bm-del')) return
        const b = bookmarks[parseInt(el.dataset.i, 10)]
        if (b) navigate(activeId, b.url)
        closeModal('modal-bookmarks')
      })
      $('.bm-del', el).addEventListener('click', () => {
        bookmarks.splice(parseInt(el.dataset.i, 1)); saveBookmarks(); renderBookmarkBar(); renderBookmarksModal()
      })
    })
  }

  /* ---------------- Lịch sử ---------------- */
  function recordHistory (url, title) {
    if (isIncognito) return
    if (!/^https?:/i.test(url)) return
    if (history.length && history[0].url === url) { history[0].ts = Date.now(); if (title) history[0].title = title; store.set('history', history); return }
    history.unshift({ url: url, title: title || url, ts: Date.now() })
    if (history.length > 1000) history.length = 1000
    store.set('history', history)
  }

  function updateHistoryTitle (url, title) {
    if (isIncognito || !url) return
    for (const h of history) { if (h.url === url) { h.title = title; store.set('history', history); return } }
  }

  function timeAgo (ts) {
    const s = Math.floor((Date.now() - ts) / 1000)
    if (s < 60) return 'Vừa xong'
    if (s < 3600) return Math.floor(s / 60) + ' phút trước'
    if (s < 86400) return Math.floor(s / 3600) + ' giờ trước'
    if (s < 172800) return 'Hôm qua'
    return new Date(ts).toLocaleDateString('vi-VN')
  }

  function renderHistoryModal (filter) {
    const list = $('#history-list')
    const f = (filter || '').toLowerCase()
    const rows = history.filter((h) => !f || h.url.toLowerCase().indexOf(f) > -1 || (h.title || '').toLowerCase().indexOf(f) > -1)
    if (!rows.length) {
      list.innerHTML = '<div class="empty-state"><svg class="ico"><use href="#i-clock"/></svg>Chưa có lịch sử</div>'
      return
    }
    list.innerHTML = rows.slice(0, 300).map((h, i) => {
      const host = hostOf(h.url)
      return '<div class="list-row" data-url="' + esc(h.url) + '">' + bmDotHtml(h.title, host, 'big') +
        '<span class="lr-text"><span class="lr-title">' + esc(h.title || h.url) + '</span><span class="lr-sub">' + esc(host) + ' · ' + timeAgo(h.ts) + '</span></span></div>'
    }).join('')
    $$('.list-row', list).forEach((el) => {
      el.addEventListener('click', () => { navigate(activeId, el.dataset.url); closeModal('modal-history') })
    })
  }

  /* ---------------- Userscript ---------------- */
  function globToRe (glob) {
    const esc2 = String(glob).replace(/[.+?^${}()|[\]\\]/g, '\\$&').replace(/\*/g, '.*')
    return new RegExp('^' + esc2 + '$', 'i')
  }

  function parseUserScript (code) {
    const out = { name: '', match: '', code: code }
    const m = String(code).match(/\/\/\s*==UserScript==([\s\S]*?)\/\/\s*==\/UserScript==/)
    if (!m) return null
    const nm = m[1].match(/@name\s+(.+)/)
    const mt = m[1].match(/@match\s+(.+)/)
    if (!nm) return null
    out.name = nm[1].trim()
    if (mt) out.match = mt[1].trim()
    return out
  }

  function injectUserScripts (tab) {
    try {
      const url = tab.wv.getURL() || ''
      if (!/^https?:/i.test(url)) return
      for (const s of (settings.userscripts || [])) {
        if (!s.enabled) continue
        if (s.match && !globToRe(s.match).test(url)) continue
        try { tab.wv.executeJavaScript(s.code).catch(() => {}) } catch (e) {}
      }
    } catch (e) {}
  }

  function renderScriptsList () {
    const list = $('#scripts-list')
    const scripts = settings.userscripts || []
    if (!scripts.length) {
      list.innerHTML = '<div class="empty-state"><svg class="ico"><use href="#i-script"/></svg>Chưa cài tiện ích nào</div>'
      return
    }
    list.innerHTML = scripts.map((s, i) => {
      return '<div class="script-row' + (s.enabled ? '' : ' off') + '" data-i="' + i + '">' +
        '<svg class="ico"><use href="#i-script"/></svg>' +
        '<span class="sr-text"><span class="sr-name">' + esc(s.name) + '</span><span class="sr-match">' + esc(s.match || 'khớp mọi trang') + '</span></span>' +
        '<input type="checkbox" title="Bật/tắt"' + (s.enabled ? ' checked' : '') + '>' +
        '<button class="icon-btn danger sc-del" title="Gỡ"><svg class="ico"><use href="#i-trash"/></svg></button></div>'
    }).join('')
    $$('.script-row', list).forEach((el) => {
      const i = parseInt(el.dataset.i, 10)
      $('input[type="checkbox"]', el).addEventListener('change', (e) => {
        settings.userscripts[i].enabled = e.target.checked
        saveSettings(); renderScriptsList()
      })
      $('.sc-del', el).addEventListener('click', () => {
        settings.userscripts.splice(i, 1); saveSettings(); renderScriptsList()
      })
    })
  }

  /* ---------------- Tìm trong trang ---------------- */
  function toggleFind (force) {
    const show = force != null ? force : findbarEl.hidden
    findbarEl.hidden = !show
    if (show) { try { findInput.focus(); findInput.select() } catch (e) {} }
    else {
      const t = current()
      try { if (t && t.wv.stopFindInPage) t.wv.stopFindInPage('clearSelection') } catch (e) {}
      findCountEl.textContent = ''
    }
  }

  function findInPage (dir) {
    const t = current()
    const text = findInput.value
    if (!t || !text) return
    try {
      if (dir === 'first') t.wv.findInPage(text)
      else t.wv.findInPage(text, { findNext: dir === 'next' })
    } catch (e) {}
  }

  /* ---------------- Menu ngữ cảnh ---------------- */
  function showCtxAt (x, y, items) {
    ctxEl.innerHTML = items.map((it, i) => {
      const label = typeof it.label === 'string' ? it.label : it.label
      const span = it.label && it.label.length > 42 ? '<span class="ellipsis">' + esc(it.label) + '</span>' : esc(label)
      return '<button class="ctx-item" data-i="' + i + '" ' + (it.disabled ? 'disabled' : '') + '>' +
        (it.icon ? '<svg class="ico"><use href="' + it.icon + '"/></svg>' : '') + span + '</button>'
    }).join('')
    ctxEl.hidden = false
    const r = ctxEl.getBoundingClientRect()
    ctxEl.style.left = Math.min(x, window.innerWidth - r.width - 8) + 'px'
    ctxEl.style.top = Math.min(y, window.innerHeight - r.height - 8) + 'px'
    $$('.ctx-item', ctxEl).forEach((el) => {
      el.addEventListener('click', () => {
        const it = items[parseInt(el.dataset.i, 10)]
        closeCtx()
        if (it && it.action) it.action()
      })
    })
  }

  function closeCtx () { ctxEl.hidden = true }

  function showContextMenu (tab, p) {
    const r = tab.wv.getBoundingClientRect()
    const x = r.left + (p.x || 0)
    const y = r.top + (p.y || 0)
    const items = []
    const canNav = !tab.onHome
    if (p.linkURL) {
      items.push({ icon: '#i-external', label: 'Mở liên kết trong thẻ mới', action: () => newTab(p.linkURL) })
      items.push({ icon: '#i-globe', label: 'Sao chép địa chỉ liên kết', action: () => copyText(p.linkURL) })
    }
    if (p.mediaType === 'image' && p.srcURL) {
      items.push({ icon: '#i-external', label: 'Mở hình ảnh trong thẻ mới', action: () => newTab(p.srcURL) })
      items.push({ icon: '#i-globe', label: 'Sao chép địa chỉ hình ảnh', action: () => copyText(p.srcURL) })
    }
    if (p.selectionText && p.selectionText.trim()) {
      const q = p.selectionText.trim()
      items.push({ icon: '#i-search', label: 'Tìm "' + (q.length > 30 ? q.slice(0, 30) + '…' : q) + '"', action: () => newTab(ENGINES[settings.engine].url + encodeURIComponent(q)) })
      items.push({ icon: '#i-check', label: 'Sao chép văn bản', action: () => copyText(q) })
    }
    items.push({ icon: '#i-back', label: 'Lùi', disabled: !canNav || !tab.wv.canGoBack(), action: () => goBack() })
    items.push({ icon: '#i-forward', label: 'Tới', disabled: !tab.wv.canGoForward(), action: () => goForward() })
    items.push({ icon: '#i-refresh', label: 'Làm mới', disabled: !canNav, action: () => { try { tab.wv.reload() } catch (e) {} } })
    showCtxAt(x, y, items)
  }

  function copyText (t) {
    try { navigator.clipboard.writeText(t) } catch (e) {
      const ta = document.createElement('textarea')
      ta.value = t; document.body.appendChild(ta); ta.select()
      try { document.execCommand('copy') } catch (e2) {}
      ta.remove()
    }
  }

  /* ---------------- Tải xuống ---------------- */
  const downloadsMap = new Map()
  let downloadsClosed = false

  function renderDownloads () {
    const arr = Array.from(downloadsMap.values()).slice(-5)
    const active = arr.filter((d) => d.state === 'progressing' || d.state === 'interrupted').length
    const badge = $('#dl-badge')
    badge.hidden = !active
    badge.textContent = active
    if (downloadsClosed && active > 0) downloadsClosed = false
    if (!arr.length || downloadsClosed) { downloadbarEl.hidden = true; return }
    downloadbarEl.hidden = false
    downloadItemsEl.innerHTML = arr.map((d) => {
      let sub = ''
      if (d.state === 'progressing' && d.total > 0) {
        const pct = Math.round((d.received / d.total) * 100)
        sub = pct + '% · ' + fmtSize(d.received) + ' / ' + fmtSize(d.total)
      } else if (d.state === 'progressing') sub = fmtSize(d.received || 0)
      else if (d.state === 'completed') sub = 'Hoàn tất — ' + fmtSize(d.total || d.received || 0)
      else if (d.state === 'cancelled') sub = 'Đã hủy'
      else sub = 'Bị gián đoạn'
      const bar = (d.state === 'progressing' && d.total > 0)
        ? '<div class="dl-bar"><div style="width:' + Math.min(100, Math.round(((d.received || 0) / d.total) * 100)) + '%"></div></div>'
        : '<div class="dl-bar"><div style="width:0"></div></div>'
      let btn = ''
      if (d.state === 'progressing') btn = '<button class="icon-btn dl-act" data-id="' + d.id + '" data-a="cancel" title="Hủy"><svg class="ico"><use href="#i-close"/></svg></button>'
      else if (d.state === 'completed') {
        btn = '<button class="icon-btn dl-act" data-id="' + d.id + '" data-a="folder" title="Mở thư mục"><svg class="ico"><use href="#i-folder"/></svg></button>' +
              '<button class="icon-btn dl-act" data-id="' + d.id + '" data-a="open" title="Mở tệp"><svg class="ico"><use href="#i-external"/></svg></button>'
      }
      return '<div class="dl-item"><div class="dl-info"><div class="dl-name">' + esc(d.name || 'Tệp') + '</div><div class="dl-sub">' + esc(sub) + '</div>' + bar + '</div>' + btn + '</div>'
    }).join('')
    $$('.dl-act', downloadItemsEl).forEach((el) => {
      el.addEventListener('click', () => {
        const d = downloadsMap.get(parseInt(el.dataset.id, 10))
        if (!d || !hostApi) return
        if (el.dataset.a === 'cancel') hostApi.downloadAction(d.id, 'cancel')
        else if (el.dataset.a === 'folder') hostApi.showInFolder(d.path)
        else if (el.dataset.a === 'open') hostApi.openPath(d.path)
      })
    })
  }

  function fmtSize (n) {
    n = n || 0
    if (n > 1048576) return (n / 1048576).toFixed(1) + ' MB'
    if (n > 1024) return Math.round(n / 1024) + ' KB'
    return n + ' B'
  }

  /* ---------------- Khiên chặn quảng cáo ---------------- */
  function pushExceptions () { if (hostApi) hostApi.setAdblockExceptions(settings.exceptions || []) }

  function updateShieldPanel () {
    $('#shield-count').textContent = 'Đã chặn ' + shieldCount + ' quảng cáo/theo dõi trong phiên này'
    const t = current()
    const host = t && !t.onHome ? hostOf(t.url) : ''
    const line = $('#shield-site-line')
    const btn = $('#shield-toggle')
    if (host) {
      const off = (settings.exceptions || []).indexOf(host) > -1
      line.textContent = 'Trang hiện tại: ' + host + (off ? ' — đã tắt chặn' : '')
      btn.textContent = off ? 'Bật chặn cho trang này' : 'Tắt cho trang này'
    } else {
      line.textContent = ''
      btn.textContent = 'Tắt cho trang này'
      btn.disabled = true
    }
  }

  function toggleShieldForSite () {
    const t = current()
    const host = t && !t.onHome ? hostOf(t.url) : ''
    if (!host) return
    settings.exceptions = settings.exceptions || []
    const i = settings.exceptions.indexOf(host)
    if (i > -1) settings.exceptions.splice(i, 1)
    else settings.exceptions.push(host)
    saveSettings()
    pushExceptions()
    updateShieldPanel()
    try { if (!t.onHome) t.wv.reload() } catch (e) {}
  }

  /* ---------------- Hộp thoại ---------------- */
  function openModal (id) {
    if (id === 'modal-bookmarks') renderBookmarksModal()
    if (id === 'modal-history') renderHistoryModal('')
    if (id === 'modal-settings') fillSettingsForm()
    $('#' + id).hidden = false
  }
  function closeModal (id) { $('#' + id).hidden = true }
  function closeAllModals () { $$('.modal-overlay').forEach((m) => { m.hidden = true }) }

  function fillSettingsForm () {
    $('#set-engine').value = settings.engine
    $('#set-accent').value = settings.accent
    $('#set-bmbar').checked = !!settings.bookmarksBar
    renderScriptsList()
  }

  function applyAccent () {
    document.body.dataset.accent = settings.accent
    document.documentElement.style.setProperty('--accent-soft', 'rgba(34,211,238,.16)')
  }

  /* ---------------- Menu lệnh (phím tắt từ menu ẩn) ---------------- */
  function zoomBy (d) {
    const t = current()
    if (!t || !t.wv.getZoomLevel) return
    try {
      t.wv.getZoomLevel().then((z) => { t.wv.setZoomLevel(Math.max(-5, Math.min(5, z + d))) }).catch(() => {})
    } catch (e) {}
  }

  const commands = {
    'new-tab': () => newTab(),
    'close-tab': () => closeTab(activeId),
    'reload': () => { const t = current(); if (t && !t.onHome) { try { t.wv.reload() } catch (e) {} } },
    'back': () => goBack(),
    'forward': () => goForward(),
    'zoom-in': () => zoomBy(0.5),
    'zoom-out': () => zoomBy(-0.5),
    'zoom-reset': () => { const t = current(); if (t) { try { t.wv.setZoomLevel(0) } catch (e) {} } },
    'focus-url': () => { urlInput.focus(); urlInput.select() },
    'find': () => toggleFind(),
    'history': () => openModal('modal-history'),
    'bookmark': () => toggleBookmark(),
    'bookmarks': () => openModal('modal-bookmarks'),
    'downloads': () => { downloadsClosed = false; renderDownloads() },
    'settings': () => openModal('modal-settings'),
    'about': () => openModal('modal-about'),
    'devtools': () => { const t = current(); if (t) { try { t.wv.openDevTools() } catch (e) {} } },
    'next-tab': () => cycleTab(1),
    'prev-tab': () => cycleTab(-1)
  }

  /* ---------------- Khởi tạo ---------------- */
  function init () {
    if (isIncognito) $('#private-note').hidden = false
    applyAccent()
    renderQuicklinks()
    renderBookmarkBar()

    // Thẻ đầu tiên
    newTab()

    // --- Thanh công cụ ---
    $('#btn-newtab').addEventListener('click', () => newTab())
    $('#btn-back').addEventListener('click', goBack)
    $('#btn-forward').addEventListener('click', goForward)
    $('#btn-reload').addEventListener('click', () => commands.reload())
    $('#btn-home').addEventListener('click', goHome)
    $('#btn-star').addEventListener('click', toggleBookmark)
    $('#btn-private').addEventListener('click', () => { if (hostApi) hostApi.openPrivate() })
    $('#btn-shield').addEventListener('click', (e) => {
      e.stopPropagation()
      shieldPanel.hidden = !shieldPanel.hidden
      if (!shieldPanel.hidden) updateShieldPanel()
    })
    $('#shield-toggle').addEventListener('click', toggleShieldForSite)
    $('#btn-downloads').addEventListener('click', () => { downloadsClosed = false; renderDownloads() })
    $('#btn-menu').addEventListener('click', (e) => {
      e.stopPropagation()
      menuDropdown.hidden = !menuDropdown.hidden
    })
    $$('.dd-item', menuDropdown).forEach((el) => {
      el.addEventListener('click', () => {
        menuDropdown.hidden = true
        const cmd = el.dataset.cmd
        if (cmd === 'private') { if (hostApi) hostApi.openPrivate(); return }
        if (commands[cmd]) commands[cmd]()
      })
    })

    // --- Ô địa chỉ ---
    urlInput.addEventListener('focus', () => { urlInput.select(); showSuggestions() })
    urlInput.addEventListener('input', () => showSuggestions())
    urlInput.addEventListener('blur', () => setTimeout(hideSuggestions, 150))
    urlInput.addEventListener('keydown', (e) => {
      if (e.key === 'ArrowDown') { e.preventDefault(); moveSug(1) }
      else if (e.key === 'ArrowUp') { e.preventDefault(); moveSug(-1) }
      else if (e.key === 'Enter') {
        const sel = sugSelected > -1 ? sugItems[sugSelected] : null
        if (sel) navigate(activeId, sel.url)
        else navigate(activeId, urlInput.value)
        urlInput.blur()
      } else if (e.key === 'Escape') { hideSuggestions(); urlInput.blur() }
    })

    // --- Trang chủ ---
    homeInput.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') {
        navigate(activeId, homeInput.value)
        homeInput.value = ''
      }
    })
    homeInput.addEventListener('input', () => {
      urlInput.value = homeInput.value
    })

    // --- Lỗi tải trang ---
    $('#err-retry').addEventListener('click', () => {
      const t = current()
      const url = t && t.error ? t.error.url : null
      if (t && url) { t.error = null; navigate(activeId, url) }
    })
    $('#err-home').addEventListener('click', goHome)

    // --- Tìm trong trang ---
    findInput.addEventListener('input', () => findInPage('first'))
    findInput.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') { e.preventDefault(); findInPage(e.shiftKey ? 'prev' : 'next') }
      else if (e.key === 'Escape') toggleFind(false)
    })
    $('#find-prev').addEventListener('click', () => findInPage('prev'))
    $('#find-next').addEventListener('click', () => findInPage('next'))
    $('#find-close').addEventListener('click', () => toggleFind(false))

    // --- Tải xuống ---
    $('#dl-close').addEventListener('click', () => { downloadsClosed = true; downloadbarEl.hidden = true })

    // --- Cài đặt ---
    $('#set-engine').addEventListener('change', (e) => { settings.engine = e.target.value; saveSettings() })
    $('#set-accent').addEventListener('change', (e) => { settings.accent = e.target.value; saveSettings(); applyAccent() })
    $('#set-bmbar').addEventListener('change', (e) => { settings.bookmarksBar = e.target.checked; saveSettings(); renderBookmarkBar() })
    $('#script-install').addEventListener('click', () => {
      const code = $('#script-input').value.trim()
      if (!code) return
      const parsed = parseUserScript(code)
      if (!parsed) { alert('Lỗi: thiếu header ==UserScript== hoặc @name'); return }
      settings.userscripts = settings.userscripts || []
      settings.userscripts.push({ name: parsed.name, match: parsed.match, code: code, enabled: true })
      saveSettings()
      $('#script-input').value = ''
      renderScriptsList()
    })
    $('#btn-clear-history').addEventListener('click', (e) => {
      armButton(e.target, () => { history = []; store.set('history', history); renderHistoryModal(''); renderBookmarkBar() })
    })
    $('#btn-clear-bookmarks').addEventListener('click', (e) => {
      armButton(e.target, () => { bookmarks = []; saveBookmarks(); renderBookmarkBar() })
    })
    $('#btn-clear-data').addEventListener('click', (e) => {
      armButton(e.target, async () => {
        history = []; store.set('history', history)
        bookmarks = []; saveBookmarks(); renderBookmarkBar()
        if (hostApi) { try { await hostApi.clearBrowsingData() } catch (err) {} }
      })
    })

    // --- Lịch sử ---
    $('#history-search').addEventListener('input', (e) => renderHistoryModal(e.target.value))
    $('#history-clear').addEventListener('click', (e) => {
      armButton(e.target, () => { history = []; store.set('history', history); renderHistoryModal($('#history-search').value) })
    })

    // --- Hộp thoại: nút đóng ---
    $$('.modal-close').forEach((b) => b.addEventListener('click', () => { b.closest('.modal-overlay').hidden = true }))
    $$('.modal-overlay').forEach((m) => {
      m.addEventListener('mousedown', (e) => { if (e.target === m) m.hidden = true })
    })

    // --- Đóng menu khi bấm ra ngoài ---
    document.addEventListener('mousedown', (e) => {
      if (!e.target.closest('#ctxmenu')) closeCtx()
      if (!e.target.closest('#menu-dropdown') && !e.target.closest('#btn-menu')) menuDropdown.hidden = true
      if (!e.target.closest('#shield-panel') && !e.target.closest('#btn-shield')) shieldPanel.hidden = true
      if (!e.target.closest('#statusbar')) statusEl.hidden = true
    })
    document.addEventListener('contextmenu', (e) => {
      if (!e.target.closest('webview')) e.preventDefault()
    })

    // --- Phím toàn cục của cửa sổ UI ---
    window.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') {
        if (!ctxEl.hidden) closeCtx()
        else if (!menuDropdown.hidden) menuDropdown.hidden = true
        else if (!shieldPanel.hidden) shieldPanel.hidden = true
        else if ($$('.modal-overlay:not([hidden])').length) closeAllModals()
        else if (!findbarEl.hidden) toggleFind(false)
        hideSuggestions()
      }
    })

    // --- API từ tiến trình chính ---
    if (hostApi) {
      hostApi.onMenu((cmd) => { const f = commands[cmd]; if (f) f() })
      hostApi.onDownload((d) => { downloadsMap.set(d.id, d); renderDownloads() })
      hostApi.onShield((data) => {
        shieldCount = data.count || 0
        const badge = $('#shield-badge')
        badge.hidden = shieldCount === 0
        badge.textContent = shieldCount > 99 ? '99+' : shieldCount
        if (!shieldPanel.hidden) updateShieldPanel()
      })
      pushExceptions()
      const v = hostApi.versions
      $('#about-engines').textContent = 'Electron ' + v.electron + ' · Chromium ' + v.chrome + ' · Node ' + v.node
    } else {
      $('#about-engines').textContent = 'Bản dùng thử giao diện (chưa chạy trong Electron)'
    }
  }

  function armButton (btn, fn) {
    if (btn.dataset.armed === '1') { btn.dataset.armed = ''; btn.classList.remove('armed'); btn.textContent = btn.dataset.label; fn(); return }
    btn.dataset.label = btn.textContent
    btn.dataset.armed = '1'
    btn.classList.add('armed')
    btn.textContent = 'Xác nhận?'
    setTimeout(() => {
      if (btn.dataset.armed === '1') { btn.dataset.armed = ''; btn.classList.remove('armed'); btn.textContent = btn.dataset.label }
    }, 3000)
  }

  function renderQuicklinks () {
    const wrap = $('#quicklinks')
    wrap.innerHTML = QUICKLINKS.map((q) => {
      return '<div class="quicklink" data-url="' + esc(q.url) + '"><span class="qdot" style="background:' + q.color + '">' + esc(q.letter) + '</span><span class="ql-name">' + esc(q.name) + '</span></div>'
    }).join('')
    $$('.quicklink', wrap).forEach((el) => {
      el.addEventListener('click', () => navigate(activeId, el.dataset.url))
    })
  }

  document.readyState === 'loading'
    ? document.addEventListener('DOMContentLoaded', init)
    : init()
})()
