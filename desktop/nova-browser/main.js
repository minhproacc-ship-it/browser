'use strict';
/* Nova Browser for Desktop — tiến trình chính */
const { app, BrowserWindow, Menu, session, shell, ipcMain } = require('electron')
const path = require('path')
const fs = require('fs')

/* Icon cửa sổ — tạo bằng `npm run icon` (xem tools/make-icon.py) nếu chưa có */
const ICON_PATH = path.join(__dirname, 'assets', 'icon.png')

const gotLock = app.requestSingleInstanceLock()
if (!gotLock) {
  app.quit()
} else {

app.setAppUserModelId('com.nova.browser')

/* ============ Chặn quảng cáo & theo dõi ============ */
const blockedHosts = new Set()
const exceptions = new Set()
let blockedCount = 0
let shieldNotifyTimer = null

function loadBlocklist () {
  try {
    const p = path.join(__dirname, 'blocklist.txt')
    if (!fs.existsSync(p)) return
    const lines = fs.readFileSync(p, 'utf8').split('\n')
    for (const raw of lines) {
      let line = raw.trim().toLowerCase()
      if (!line || line.startsWith('#')) continue
      const hash = line.indexOf('#')
      if (hash > -1) line = line.slice(0, hash).trim()
      const parts = line.split(/\s+/)
      const domain = parts.length > 1 ? parts[1] : parts[0]
      if (domain && domain.indexOf('.') > -1) blockedHosts.add(domain)
    }
  } catch (_) {}
  console.log('[nova] blocklist:', blockedHosts.size, 'hostname')
}

function isBlockedHost (host) {
  if (!host) return false
  if (exceptions.has(host)) return false
  if (blockedHosts.has(host)) return true
  const parts = host.split('.')
  for (let i = 1; i < parts.length - 1; i++) {
    if (blockedHosts.has(parts.slice(i).join('.'))) return true
  }
  return false
}

function notifyShield () {
  if (shieldNotifyTimer) return
  shieldNotifyTimer = setTimeout(() => {
    shieldNotifyTimer = null
    for (const w of BrowserWindow.getAllWindows()) {
      if (!w.isDestroyed()) { try { w.webContents.send('nova:shield', { count: blockedCount }) } catch (_) {} }
    }
  }, 400)
}

/* ============ Tải xuống ============ */
let downloadSeq = 0
const activeDownloads = new Map()

function uniquePath (dir, name) {
  let p = path.join(dir, name)
  let i = 1
  const ext = path.extname(name)
  const base = ext ? name.slice(0, name.length - ext.length) : name
  while (fs.existsSync(p)) { p = path.join(dir, base + ' (' + (i++) + ')' + ext) }
  return p
}

function handleDownload (_e, item) {
  const id = ++downloadSeq
  const send = (data) => {
    for (const w of BrowserWindow.getAllWindows()) {
      if (!w.isDestroyed()) { try { w.webContents.send('nova:download', data) } catch (_) {} }
    }
  }
  try { item.setSavePath(uniquePath(app.getPath('downloads'), item.getFilename())) } catch (_) {}
  activeDownloads.set(id, item)
  send({ id, state: 'progressing', name: item.getFilename(), received: 0, total: item.getTotalBytes(), path: item.getSavePath() })
  item.on('updated', (_ev, st) => send({
    id, state: st === 'interrupted' ? 'interrupted' : 'progressing',
    name: item.getFilename(), received: item.getReceivedBytes(), total: item.getTotalBytes(), path: item.getSavePath()
  }))
  item.on('done', (_ev, st) => {
    activeDownloads.delete(id)
    send({ id, state: st, name: item.getFilename(), path: item.getSavePath() })
  })
}

/* ============ Session ============ */
function permissionHandler (_wc, permission, callback) {
  const allow = ['media', 'geolocation', 'notifications', 'fullscreen', 'pointerLock', 'midi', 'midiSysex', 'clipboard-read', 'clipboard-sanitized-write', 'display-capture']
  callback(allow.indexOf(permission) > -1 ? 'allow' : 'deny')
}

function attachSession (ses) {
  try { if (ses.__nova) return } catch (_) { return }
  ses.__nova = true
  try { ses.setPermissionRequestHandler(permissionHandler) } catch (_) {}
  try { ses.on('will-download', handleDownload) } catch (_) {}
  try {
    ses.webRequest.onBeforeRequest({ urls: ['http://*/*', 'https://*/*', 'ws://*/*', 'wss://*/*'] }, (details, cb) => {
      if (details.resourceType === 'mainFrame') return cb({ cancel: false })
      try {
        const host = new URL(details.url).hostname.toLowerCase()
        if (isBlockedHost(host)) {
          blockedCount++
          notifyShield()
          return cb({ cancel: true })
        }
      } catch (_) {}
      cb({ cancel: false })
    })
  } catch (_) {}
}

/* ============ Cửa sổ ============ */
function createWindow (incognito) {
  const win = new BrowserWindow({
    width: 1280,
    height: 820,
    minWidth: 900,
    minHeight: 560,
    backgroundColor: '#05060a',
    show: false,
    autoHideMenuBar: true,
    title: incognito ? 'Nova Browser — Thẻ riêng tư' : 'Nova Browser',
    icon: fs.existsSync(ICON_PATH) ? ICON_PATH : undefined,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      webviewTag: true,
      ...(incognito ? { partition: 'private' } : {})
    }
  })
  win.loadFile('index.html', incognito ? { search: 'incognito=1' } : undefined)
  win.once('ready-to-show', () => win.show())
  win.on('page-title-updated', (e) => e.preventDefault())
  return win
}

app.on('second-instance', () => {
  const wins = BrowserWindow.getAllWindows()
  if (wins.length) {
    const w = wins[0]
    if (w.isMinimized()) w.restore()
    w.focus()
  }
})

app.on('window-all-closed', () => app.quit())

/* ============ Menu (ẩn, dùng phím tắt) ============ */
function sendTo (win, cmd) {
  try { if (win && !win.isDestroyed()) win.webContents.send('nova:menu', cmd) } catch (_) {}
}
function mSend (label, accelerator, cmd) {
  const item = { label, click: (_i, win) => sendTo(win, cmd) }
  if (accelerator) item.accelerator = accelerator
  return item
}
function buildMenu () {
  return [
    {
      label: 'Tệp',
      submenu: [
        mSend('Thẻ mới', 'CmdOrCtrl+T', 'new-tab'),
        mSend('Đóng thẻ', 'CmdOrCtrl+W', 'close-tab'),
        { type: 'separator' },
        { label: 'Cửa sổ riêng tư', accelerator: 'CmdOrCtrl+Shift+N', click: () => createWindow(true) },
        { type: 'separator' },
        { label: 'Thoát', accelerator: 'CmdOrCtrl+Q', click: () => app.quit() }
      ]
    },
    {
      label: 'Chỉnh sửa',
      submenu: [
        { role: 'copy', label: 'Sao chép' },
        { role: 'cut', label: 'Cắt' },
        { role: 'paste', label: 'Dán' },
        { role: 'selectAll', label: 'Chọn tất cả' }
      ]
    },
    {
      label: 'Xem',
      submenu: [
        mSend('Làm mới', 'CmdOrCtrl+R', 'reload'),
        mSend('Lùi', 'Alt+Left', 'back'),
        mSend('Tới', 'Alt+Right', 'forward'),
        { type: 'separator' },
        mSend('Phóng to', 'CmdOrCtrl+=', 'zoom-in'),
        mSend('Thu nhỏ', 'CmdOrCtrl+-', 'zoom-out'),
        mSend('Kích thước mặc định', 'CmdOrCtrl+0', 'zoom-reset'),
        { type: 'separator' },
        mSend('Tìm trong trang', 'CmdOrCtrl+F', 'find'),
        mSend('Thanh địa chỉ', 'CmdOrCtrl+L', 'focus-url'),
        { role: 'togglefullscreen', label: 'Toàn màn hình' },
        mSend('Công cụ phát triển', 'F12', 'devtools')
      ]
    },
    {
      label: 'Lịch sử',
      submenu: [
        mSend('Lịch sử', 'CmdOrCtrl+H', 'history'),
        mSend('Đánh dấu trang này', 'CmdOrCtrl+D', 'bookmark'),
        mSend('Tải xuống', 'CmdOrCtrl+J', 'downloads')
      ]
    },
    { label: 'Cài đặt', submenu: [mSend('Cài đặt', 'CmdOrCtrl+Alt+S', 'settings')] },
    { label: 'Trợ giúp', submenu: [mSend('Giới thiệu Nova Browser', '', 'about')] }
  ]
}

/* ============ IPC ============ */
ipcMain.handle('nova:open-private', () => { createWindow(true); return true })
ipcMain.handle('nova:download-action', (_e, id, action) => {
  const item = activeDownloads.get(id)
  if (!item) return false
  try {
    if (action === 'cancel') item.cancel()
    else if (action === 'pause') item.pause()
    else if (action === 'resume') item.resume()
  } catch (_) {}
  return true
})
ipcMain.handle('nova:show-in-folder', (_e, p) => { try { shell.showItemInFolder(String(p || '')) } catch (_) {} })
ipcMain.handle('nova:open-path', (_e, p) => { try { shell.openPath(String(p || '')) } catch (_) {} })
ipcMain.handle('nova:adblock-exceptions', (_e, arr) => {
  exceptions.clear()
  try { for (const x of (arr || [])) exceptions.add(String(x).toLowerCase()) } catch (_) {}
  return true
})
ipcMain.handle('nova:clear-browsing-data', async () => {
  const jobs = []
  for (const ses of [session.defaultSession, session.fromPartition('private')]) {
    jobs.push(new Promise((res) => { try { ses.clearStorageData(() => res()) } catch (_) { res() } }))
    try { ses.clearCache(() => {}) } catch (_) {}
  }
  await Promise.all(jobs)
  return true
})

/* ============ Khởi động ============ */
app.whenReady().then(() => {
  loadBlocklist()
  attachSession(session.defaultSession)
  attachSession(session.fromPartition('private'))
  Menu.setApplicationMenu(Menu.buildFromTemplate(buildMenu()))
  createWindow(false)
  app.on('activate', () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(false) })
})

} // gotLock
