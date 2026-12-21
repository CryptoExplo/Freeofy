// SPDX-License-Identifier: AGPL-3.0-only
const { contextBridge, ipcRenderer } = require('electron')
contextBridge.exposeInMainWorld('freeofy', {
  ...Object.fromEntries(['choose', 'scan', 'restore', 'migrate', 'version', 'source', 'license', 'phoneState', 'cancel', 'forget']
    .map(key => [key, () => ipcRenderer.invoke(key)])),
  transfer: data => ipcRenderer.invoke('transfer', data),
  iphoneQr: code => ipcRenderer.invoke('iphoneQr', code),
  update: action => ipcRenderer.invoke('update', action),
  onUpdate: callback => { ipcRenderer.on('update-state', (_, state) => callback(state)) },
  exportBackup: data => ipcRenderer.invoke('exportBackup', data),
  wifiOnly: enabled => ipcRenderer.invoke('wifiOnly', enabled),
  onQr: callback => { ipcRenderer.on('qr', (_, grid) => callback(grid)) },
  onProgress: callback => { ipcRenderer.on('progress', (_, message) => callback(message)) }
})
