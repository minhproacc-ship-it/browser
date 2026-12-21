'use strict';
/* Nova Browser for Desktop — preload (cầu nối an toàn giữa UI và tiến trình chính) */
const { contextBridge, ipcRenderer } = require('electron')

contextBridge.exposeInMainWorld('nova', {
  versions: {
    app: '1.0.0',
    electron: process.versions.electron,
    chrome: process.versions.chrome,
    node: process.versions.node
  },
  onMenu: (cb) => ipcRenderer.on('nova:menu', (_e, cmd) => cb(cmd)),
  onDownload: (cb) => ipcRenderer.on('nova:download', (_e, data) => cb(data)),
  onShield: (cb) => ipcRenderer.on('nova:shield', (_e, data) => cb(data)),
  downloadAction: (id, action) => ipcRenderer.invoke('nova:download-action', id, action),
  showInFolder: (p) => ipcRenderer.invoke('nova:show-in-folder', p),
  openPath: (p) => ipcRenderer.invoke('nova:open-path', p),
  openPrivate: () => ipcRenderer.invoke('nova:open-private'),
  setAdblockExceptions: (arr) => ipcRenderer.invoke('nova:adblock-exceptions', arr),
  clearBrowsingData: () => ipcRenderer.invoke('nova:clear-browsing-data')
})
