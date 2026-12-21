// SPDX-License-Identifier: AGPL-3.0-only
const fs = require('node:fs/promises')
const { createReadStream } = require('node:fs')
const crypto = require('node:crypto')
const path = require('node:path')
const { wifi } = require('./wifi.cjs')
const { version } = require('./package.json')
const assets = { win32: 'Freeofy-Setup.exe', linux: 'Freeofy.AppImage',
  'darwin-arm64': 'Freeofy-macOS-arm64.dmg', 'darwin-x64': 'Freeofy-macOS-x64.dmg' }
const target = process.platform === 'darwin' ? 'darwin-' + process.arch : process.platform
const feedUrl = 'https://raw.githubusercontent.com/CryptoExplo/Freeofy/main/desktop/updates.json'
const key = crypto.createPublicKey({ format: 'der', type: 'spki',
  key: Buffer.from('MCowBQYDK2VwAyEA3ubzd2Vn+fb71iYrlVYSJf2qSp4v9CuNXWiUBtUjGR0=', 'base64') })

function newer(candidate, current) {
  const parts = candidate.split('.').map(Number)
  const old = current.split('.').map(Number)
  const index = parts.findIndex((v, i) => v !== old[i])
  return index >= 0 && parts[index] > old[index]
}

function readFeed(text, platform, publicKey = key) {
  const { payload, signature } = JSON.parse(text)
  if (!crypto.verify(null, Buffer.from(payload), publicKey, Buffer.from(signature, 'base64'))) throw Error('Signature')
  const { version, notes, files } = JSON.parse(payload)
  const file = assets[platform]
  const { size, sha256 } = files[file]
  if (!/^\d{1,6}\.\d{1,6}\.\d{1,6}$/.test(version) || typeof notes !== 'string' || notes.length > 2000 ||
      !Number.isSafeInteger(size) || size <= 0 || size > 512 * 1024 ** 2 || !/^[a-f0-9]{64}$/.test(sha256)) {
    throw Error('Invalid release')
  }
  return { version, notes, size, sha256, url: 'https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v' + version + '/' + file }
}

async function verify(file, release) {
  if ((await fs.stat(file)).size !== release.size) throw Error('Size')
  const hash = crypto.createHash('sha256')
  for await (const bytes of createReadStream(file)) hash.update(bytes)
  if (hash.digest('hex') !== release.sha256) throw Error('Checksum')
}

async function check() {
  const response = await fetch(feedUrl, { signal: AbortSignal.timeout(15000), redirect: 'error' })
  if (!response.ok) throw Error('Unavailable')
  let text = ''
  for await (const bytes of response.body) {
    text += Buffer.from(bytes).toString('latin1')
    if (text.length > 16384) throw Error('Oversized feed')
  }
  return readFeed(Buffer.from(text, 'latin1').toString(), target)
}

async function download(release, file, guard, progress) {
  await guard()
  const response = await fetch(release.url, { signal: AbortSignal.timeout(15 * 60 * 1000) })
  if (!response.ok || new URL(response.url).protocol !== 'https:') throw Error('Unavailable')
  const handle = await fs.open(file, 'wx', 0o600)
  let size = 0, last = -1, checked = Date.now()
  try {
    for await (const bytes of response.body) {
      if (Date.now() - checked > 5000) { await guard(); checked = Date.now() }
      size += bytes.length
      if (size > release.size) throw Error('Oversized download')
      await handle.writeFile(bytes)
      const percent = Math.floor(size * 100 / release.size)
      if (last !== percent) progress(last = percent)
    }
    await handle.sync()
  } finally { await handle.close() }
  await verify(file, release)
}

// Keep the old AppImage available until the new window opens. The final rename
// is atomic even when the download cache is on a different filesystem.
async function replaceImage(file, image, release) {
  const temp = image + '.freeofy-' + crypto.randomUUID()
  const backup = image + '.freeofy-previous'
  await fs.copyFile(file, temp, fs.constants.COPYFILE_EXCL)
  try {
    await verify(temp, release)
    await fs.chmod(temp, 0o755)
    await fs.link(image, backup)
    try { await fs.rename(temp, image) }
    catch (error) { await fs.unlink(backup); throw error }
  } finally { await fs.unlink(temp).catch(() => {}) }
}

function createUpdater(app, win, busy) {
  const windows = process.platform === 'win32'
  const image = process.env.APPIMAGE
  const folder = path.join(app.getPath('userData'), 'updates')
  const file = path.join(folder, assets[target] || 'unsupported')
  const distribution = app.isPackaged && require('node:fs').existsSync(path.join(process.resourcesPath, 'distribution'))
  const installed = distribution && (windows || process.platform === 'linux' && !!image)
  let release, ready = false, running = false, wifiOnly = false
  function send(state, extra) {
    if (!win.isDestroyed()) win.webContents.send('update-state', {
      state, installed, version: release?.version, notes: release?.notes, ...extra
    })
  }
  async function guard() {
    if (wifiOnly && !await wifi()) throw Error('Wi-Fi')
  }
  async function cleanup() {
    if (!installed) return
    await fs.unlink(file).catch(() => {})
    if (windows) {
      await fs.unlink(path.join(process.env.LOCALAPPDATA, 'freeofy-desktop-updater', 'recovery.exe'))
    } else {
      const marker = await fs.readFile(path.join(folder, 'pending'), 'utf8')
      if (marker === version + '\n' + image) {
        await fs.unlink(image + '.freeofy-previous')
        await fs.unlink(path.join(folder, 'pending'))
      }
    }
  }
  async function run(action) {
    if (typeof action?.wifi === 'boolean') { wifiOnly = action.wifi; return }
    if (running) return
    running = true
    try {
      if (action === 'auto' || action === 'check') {
        if (ready) return send('ready')
        release = null
        send('checking')
        const result = await check()
        if (!newer(result.version, version)) return send('current')
        release = result
        return send('available')
      }
      if (!release) return
      if (!installed && action === 'get') return await require('electron').shell.openExternal(release.url)
      if (!installed) return
      if (action === 'get' && !ready) {
        send('downloading', { percent: 0 })
        await fs.mkdir(folder, { recursive: true })
        await fs.rm(file, { force: true })
        await download(release, file, guard, percent => send('downloading', { percent }))
        ready = true
        send('ready')
      } else if (action === 'install' && ready) {
        if (busy()) return send('ready', { error: 'Wait for the current transfer to finish.' })
        send('installing')
        await verify(file, release)
        if (busy()) return send('ready', { error: 'Wait for the current transfer to finish.' })
        if (windows) {
          app.relaunch({ execPath: file, args: ['--updated', '--force-run'] })
        } else {
          await fs.writeFile(path.join(folder, 'pending'), release.version + '\n' + image)
          await replaceImage(file, image, release)
          app.relaunch({ execPath: image, args: [] })
        }
        app.quit()
      }
    } catch (err) {
      ready = false
      if (installed && release) await fs.unlink(file).catch(() => {})
      send(release ? 'available' : 'error', { error: err.message === 'Wi-Fi' ? 'Connect to Wi-Fi and retry.' :
        release ? 'Update failed. Check storage and folder permissions, then retry.' : 'Couldn’t verify updates. Try again later.' })
    } finally { running = false }
  }
  return { run, cleanup }
}
module.exports = { createUpdater, readFeed, newer, verify, replaceImage, assets }
