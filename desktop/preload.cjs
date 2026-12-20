// SPDX-License-Identifier: AGPL-3.0-only
const { contextBridge, ipcRenderer } = require('electron')
contextBridge.exposeInMainWorld('freeofy', Object.fromEntries(
  ['choose', 'scan', 'restore', 'source', 'license'].map(key => [key, () => ipcRenderer.invoke(key)])
))
