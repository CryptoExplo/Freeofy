// SPDX-License-Identifier: AGPL-3.0-only
const { contextBridge, ipcRenderer } = require('electron')
contextBridge.exposeInMainWorld('freeofy', {
  ...Object.fromEntries(['choose', 'scan', 'restore', 'version', 'source', 'license', 'phoneState', 'cancel', 'forget']
    .map(key => [key, () => ipcRenderer.invoke(key)])),
  transfer: data => ipcRenderer.invoke('transfer', data),
  onProgress: callback => { ipcRenderer.on('progress', (_, message) => callback(message)) }
})
