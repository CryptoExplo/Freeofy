// SPDX-License-Identifier: AGPL-3.0-only
const { app, dialog } = require('electron')
const path = require('node:path')
const fs = require('node:fs/promises')
const { connectPhone, privateAddress } = require('./sync.cjs')
const { scan } = require('./pairing.cjs')
const { youtube } = require('./youtube.cjs')
const { wifi } = require('./wifi.cjs')

function transfers(win, library, refresh, artwork) {
  const profile = path.join(app.getPath('userData'), 'phone.json')
  // Never read credentials left by earlier versions, including interrupted writes.
  const cleanup = Promise.all([profile, profile + '.tmp'].map(file => fs.rm(file, { force: true })))
    .then(() => true, () => false)
  let active, checkNetwork
  function progress(text) {
    if (!win.isDestroyed()) win.webContents.send('progress', text)
  }
  async function confirm(message, detail, label) {
    const result = await dialog.showMessageBox(win, {
      type: 'question', message, detail, buttons: ['Cancel', label], defaultId: 0, cancelId: 0
    })
    return result.response === 1
  }
  async function phone(root, data, signal) {
    if (!await cleanup) throw Error('Check access to the Freeofy profile to remove old pairing data.')
    const qr = data.qr ? await scan(signal, grid => win.webContents.send('qr', grid)) : null
    const host = qr?.host || data.host
    if (!privateAddress(host)) throw Error('Enter the private IPv4 address shown on your phone.')
    if (!qr && !/^\d{8}$/.test(data.code)) throw Error('Enter the eight-digit code.')
    const summarize = list => list.length + ' files (' +
      (list.reduce((total, item) => total + item.size, 0) / 1048576).toFixed(1) + ' MB)'
    progress('Connecting to phone…')
    const result = await connectPhone({
      host, code: data.code, ...qr, root, signal, cache: new Map(), artwork, progress,
      favorites: new Set(data.favorites), baseline: new Set(),
      confirmPin: fingerprint => confirm('Does your phone show ' + fingerprint + '?',
        'Compare all four groups in Android Settings before sending the pairing code.', 'Matches'),
      approve: (from, to) => confirm('Sync once and disconnect?',
        'From phone · ' + summarize(from) + '\nTo phone · ' + summarize(to) +
        '\n\nMerge favorites and copy missing media both ways. Import Android covers, playlists and albums. A file removed on just one device can return. Both devices forget this pairing.',
        'Start sync')
    })
    if (!result) return { message: 'Sync canceled. Disconnected.' }
    return { ...result, added: await refresh(), message: 'Synced and disconnected · ' + result.received + ' received · ' + result.sent + ' sent' +
      (result.coverCount ? ' · ' + result.coverCount + ' covers' : '') +
      (result.groups ? ' · ' + result.groups.playlists.length + ' playlists · ' + result.groups.albums.length + ' albums' :
        ' · Update Android for playlists and albums') }
  }
  async function transfer(data) {
    const root = library()
    if (!root || active) return { error: 'Choose a library and wait for any current transfer.' }
    const controller = new AbortController()
    active = controller
    let blocked = false, checking = false, interval
    async function requireWifi() {
      if (checking) return
      checking = true
      if (!await wifi() && active === controller && data.wifiOnly) {
        blocked = true
        controller.abort()
      }
      checking = false
    }
    try {
      if (data.mode === 'phone') return await phone(root, data, controller.signal)
      if (data.mode !== 'search' || data.migration) {
        checkNetwork = enabled => {
          data.wifiOnly = enabled
          if (enabled) requireWifi()
        }
        if (data.wifiOnly) await requireWifi()
        controller.signal.throwIfAborted()
        interval = setInterval(() => { if (data.wifiOnly) requireWifi() }, 5000)
      }
      const result = await youtube(root, data, controller.signal, progress)
      return result.saved ? { saved: result.saved, added: await refresh(), message: 'Saved to ' + result.saved } : { results: result }
    } catch (err) {
      if (blocked) return { blocked, error: 'Wi-Fi only is on. Connect to Wi-Fi or change Settings.' }
      if (controller.signal.aborted) return { error: 'Transfer canceled.' }
      if (err.code === 'TOOLS_UNAVAILABLE') return { blocked: true, error: err.message }
      if (err.code === 'ENOSPC') return { error: 'Not enough disk space.' }
      if (err.code === 'EACCES' || err.code === 'EPERM') return { error: 'Check write access to the library folder.' }
      if (data.mode === 'phone') {
        if (err.message === 'Phone fingerprint did not match.' || /^(Enter|Check|QR) /.test(err.message)) return { error: err.message }
        return { error: 'Sync interrupted. Use Android 0.1.20 or newer. Check the code, Wi-Fi, address, firewall and storage. Keep Freeofy open on your phone.' }
      }
      return { error: err.code ? 'Could not save. Check your library folder.' : err.message }
    } finally {
      clearInterval(interval)
      checkNetwork = active = undefined
    }
  }
  const cancel = () => active?.abort()
  win.on('closed', cancel)
  return {
    busy: () => !!active,
    actions: {
      transfer, cancel,
      wifiOnly: enabled => checkNetwork?.(enabled === true)
    }
  }
}

module.exports = { transfers }
