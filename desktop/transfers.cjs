// SPDX-License-Identifier: AGPL-3.0-only
const { app, dialog, safeStorage } = require('electron')
const path = require('node:path')
const fs = require('node:fs/promises')
const { createHash } = require('node:crypto')
const { connectPhone, privateAddress } = require('./sync.cjs')
const { scan } = require('./pairing.cjs')
const { youtube } = require('./youtube.cjs')
const { wifi } = require('./wifi.cjs')

function transfers(win, library, refresh, artwork) {
  const profile = path.join(app.getPath('userData'), 'phone.json')
  let peer, active, checkNetwork
  const cache = new Map()
  function key(root) { return createHash('sha256').update(root).digest('hex') }
  async function canStore() {
    return await safeStorage.isAsyncEncryptionAvailable() &&
      (process.platform !== 'linux' || !['basic_text', 'unknown'].includes(safeStorage.getSelectedStorageBackend()))
  }
  async function remember(data) {
    peer = data
    if (!await canStore()) return
    const encrypted = await safeStorage.encryptStringAsync(JSON.stringify(peer))
    await fs.writeFile(profile + '.tmp', encrypted, { mode: 0o600 })
    await fs.rename(profile + '.tmp', profile)
  }
  async function state() {
    const persistent = await canStore()
    if (!peer && persistent) {
      try { peer = JSON.parse((await safeStorage.decryptStringAsync(await fs.readFile(profile))).result) }
      catch (err) {
        if (err.code !== 'ENOENT') return { error: 'Cannot unlock pairing. Unlock your keyring or forget this phone.' }
      }
    }
    if (!peer) return { persistent }
    if (!library() || peer.key !== key(library())) return { other: true }
    return { host: peer.host, auto: peer.auto, persistent }
  }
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
    const saved = await state()
    if (saved.other || saved.error) throw Error('Check the paired library.')
    const qr = !saved.host && data.qr ? await scan(signal, grid => win.webContents.send('qr', grid)) : null
    const host = qr?.host || data.host || saved.host
    if (!privateAddress(host)) throw Error('Enter the private IPv4 address shown on your phone.')
    if (!saved.host && !qr && !/^\d{8}$/.test(data.code)) throw Error('Enter the eight-digit code.')
    const summarize = list => list.length + ' files (' +
      (list.reduce((total, item) => total + item.size, 0) / 1048576).toFixed(1) + ' MB)'
    progress('Connecting to phone…')
    const result = await connectPhone({
      ...peer, host, code: saved.host ? undefined : data.code, ...qr, root, signal, cache, artwork, progress,
      favorites: new Set(data.favorites), baseline: new Set(saved.host ? data.baseline : []),
      confirmPin: fingerprint => confirm('Does your phone show ' + fingerprint + '?',
        'Compare all four groups in Android Settings before sending the pairing code.', 'Matches'),
      paired: async identity => {
        if (!peer || peer.host !== host) await remember({ ...identity, key: key(root), auto: !!saved.auto })
      },
      approve: saved.auto ? undefined : async (from, to) => {
        if (!await confirm('Turn on automatic sync?',
          'From phone · ' + summarize(from) + '\nTo phone · ' + summarize(to) +
          '\n\nMerge favorites and copy missing media both ways while both apps are open. Import Android song covers, playlists and albums. A file removed on just one device can return.',
          'Start sync')) return false
        signal.throwIfAborted()
        await remember({ ...peer, auto: true })
        return true
      }
    })
    if (!result) return { message: 'Paired. Choose Sync now to review and enable automatic sync.' }
    return { ...result, added: await refresh(), message: 'Synced · ' + result.received + ' received · ' + result.sent + ' sent' +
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
        return { error: 'Sync interrupted. Check the code, Wi-Fi, address, firewall and storage. Keep Freeofy open on your phone.' }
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
      transfer, phoneState: state, cancel,
      wifiOnly: enabled => checkNetwork?.(enabled === true),
      forget: async () => {
        if (active) return false
        await fs.rm(profile, { force: true })
        peer = undefined
        cache.clear()
        return true
      }
    }
  }
}

module.exports = { transfers }
