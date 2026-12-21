// SPDX-License-Identifier: AGPL-3.0-only
const { app, BrowserWindow, dialog, ipcMain, net, protocol, session, shell } = require('electron')
const fs = require('node:fs/promises')
const path = require('node:path')
const { pathToFileURL } = require('node:url')
const { createHash, randomUUID } = require('node:crypto')
const { scan, mediaResponse, importBackup } = require('./library.cjs')
const { inventory } = require('./sync.cjs')
const { coverCache } = require('./covers.cjs')
const { transfers } = require('./transfers.cjs')
const { backup } = require('./backup.cjs')
const { Worker } = require('node:worker_threads')

if (process.platform === 'win32') app.setAppUserModelId('org.freeofy.desktop')

protocol.registerSchemesAsPrivileged([{
  scheme: 'freeofy', privileges: { standard: true, secure: true, stream: true, supportFetchAPI: true }
}])
let win, root, tracks = [], generation, artwork
const assets = new Set(['/index.html', '/style.css', '/settings.css', '/settings.js', '/migration.js', '/player.js', '/updates.js', '/mark.svg',
  '/peerjs.min.js', '/phone-link.js', '/iphone.js'])
async function serve(request) {
  const url = new URL(request.url)
  if (url.host !== 'app') return new Response(null, { status: 403 })
  if (assets.has(url.pathname)) {
    if (url.pathname === '/peerjs.min.js' && !app.isPackaged) {
      const dev = path.join(__dirname, 'node_modules/peerjs/dist/peerjs.min.js')
      if (require('node:fs').existsSync(dev)) return net.fetch(pathToFileURL(dev).href)
    }
    return net.fetch(pathToFileURL(path.join(__dirname, url.pathname)).href)
  }
  const cover = /^\/cover\/([a-f0-9-]+)\/(\d+)$/.exec(url.pathname)
  if (cover && cover[1] === generation) {
    const track = tracks[Number(cover[2])]
    try {
      const file = path.join(root, track.id)
      if (await fs.realpath(file) !== file) throw Error('Library changed')
      const saved = await artwork.read(file)
      if (saved) return new Response(saved, { headers: { 'Content-Type': 'image/jpeg' } })
      const { parseFile } = await import('music-metadata')
      const { common } = await parseFile(file)
      const image = common.picture?.find(p => /^image\/(png|jpeg|webp)$/.test(p.format) && p.data.length <= 8 * 1024 ** 2)
      if (image) return new Response(image.data, { headers: { 'Content-Type': image.format } })
    } catch { /* Use the media icon for missing or unreadable artwork. */ }
    return new Response(null, { status: 204 })
  }
  const media = /^\/media\/([a-f0-9-]+)\/(\d+)$/.exec(url.pathname)
  if (media && media[1] === generation) {
    try {
      return await mediaResponse(root, tracks[Number(media[2])], request.headers.get('range'))
    } catch { return new Response(null, { status: 404 }) }
  }
  return new Response(null, { status: 404 })
}

async function refresh() {
  const { tracks: added } = await scan(root, new Set(tracks.map(track => track.id)))
  const start = tracks.length
  tracks = tracks.concat(added)
  return added.map((track, i) => ({ ...track, url: '/media/' + generation + '/' + (start + i) }))
}

async function loadFolder(choose) {
  const config = path.join(app.getPath('userData'), 'library.json')
  let folder
  if (choose) {
    const result = await dialog.showOpenDialog(win, { properties: ['openDirectory'] })
    if (result.canceled) return null
    folder = result.filePaths[0]
  } else {
    try { folder = JSON.parse(await fs.readFile(config, 'utf8')).folder }
    catch (err) { if (err.code === 'ENOENT') return null; throw err }
  }
  const resolved = await fs.realpath(folder)
  const result = await scan(resolved)
  if (choose) {
    await fs.writeFile(config + '.tmp', JSON.stringify({ folder: resolved }))
    await fs.rename(config + '.tmp', config)
  }
  root = resolved
  tracks = result.tracks
  generation = randomUUID()
  return {
    ...result, generation, folder: path.basename(root) || root, location: root,
    key: createHash('sha256').update(root).digest('hex')
  }
}

async function exportBackup(data) {
  const { canceled, filePath } = await dialog.showSaveDialog(win, {
    defaultPath: 'Freeofy.json', filters: [{ name: 'Freeofy backup', extensions: ['json'] }]
  })
  if (canceled) return false
  if (path.extname(filePath).toLowerCase() !== '.json') throw Error('Select a JSON filename')
  const json = await backup(root, tracks, data)
  const temp = filePath + '.' + randomUUID() + '.tmp'
  try {
    await fs.writeFile(temp, json, { flag: 'wx', mode: 0o600 })
    await fs.rename(temp, filePath)
  } finally { await fs.rm(temp, { force: true }) }
  return true
}

async function migrate() {
  const { canceled, filePaths } = await dialog.showOpenDialog(win, {
    properties: ['openFile', 'multiSelections'],
    filters: [{ name: 'Music exports', extensions: ['csv', 'tsv', 'json', 'zip', 'xml'] }]
  })
  if (canceled) return null
  return new Promise((resolve, reject) => {
    const worker = new Worker(path.join(__dirname, 'imports.cjs'), { workerData: filePaths })
    worker.once('message', resolve)
    worker.once('error', reject)
    worker.once('exit', () => reject(Error('Import stopped')))
  })
}

async function restore() {
  const { canceled, filePaths } = await dialog.showOpenDialog(win, {
    properties: ['openFile'], filters: [{ name: 'Freeofy backup', extensions: ['json'] }]
  })
  if (canceled) return null
  const file = filePaths[0]
  if ((await fs.stat(file)).size > 16 * 1024 * 1024) throw Error('File too large')
  const data = JSON.parse(await fs.readFile(file, 'utf8'))
  const direct = importBackup(data, tracks)
  if (direct.matched === direct.total || !data.tracks.some(row => row.sha256)) return direct
  // Synced filenames differ from Android paths. Only link a renamed file by full digest.
  const hashes = await inventory(root, new Map(), new Set(), new AbortController().signal)
  return importBackup(data, tracks, hashes)
}

app.whenReady().then(async () => {
  protocol.handle('freeofy', serve)
  session.defaultSession.setPermissionRequestHandler((_wc, _permission, reply) => reply(false))
  session.defaultSession.setPermissionCheckHandler(() => false)
  win = new BrowserWindow({
    title: 'Freeofy', width: 1180, height: 780, minWidth: 820, minHeight: 580,
    backgroundColor: '#0d1018', show: false, autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      sandbox: true, contextIsolation: true, nodeIntegration: false
    }
  })
  win.setMenu(null)
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }))
  win.webContents.on('will-navigate', event => event.preventDefault())
  let loading = false
  artwork = await coverCache(app.getPath('userData'))
  const jobs = transfers(win, () => loading ? null : root, refresh, artwork)
  async function load(choose) {
    if (jobs.busy() || loading) return null
    loading = true
    try { return await loadFolder(choose) } finally { loading = false }
  }
  const { version } = require('./package.json')
  const updater = require('./updates.cjs').createUpdater(app, win, () => loading || jobs.busy())
  const actions = {
    ...jobs.actions,
    iphoneQr: code => {
      if (typeof code !== 'string' || !/^\d{12}$/.test(code)) throw Error('Invalid pairing code')
      const qr = require('qrcode-generator')(0, 'M')
      qr.addData('Freeofy-iOS-' + code)
      qr.make()
      const rows = Array.from({ length: qr.getModuleCount() }, (_, i) => i)
      return rows.map(y => rows.map(x => qr.isDark(y, x)))
    },
    update: updater.run,
    choose: () => load(true), scan: () => load(false), restore, exportBackup, migrate,
    version: () => version,
    source: () => shell.openExternal('https://github.com/CryptoExplo/Freeofy/tree/desktop-v' + version),
    license: async () => {
      const file = path.join(__dirname, 'LICENSE.txt')
      return shell.openPath(await fs.access(file).then(() => file, () => path.join(__dirname, '..', 'LICENSE')))
    }
  }
  for (const [action, handler] of Object.entries(actions)) {
    ipcMain.handle(action, (event, data) => {
      if (event.senderFrame !== win.webContents.mainFrame) throw Error('Invalid sender')
      return handler(data)
    })
  }
  await win.loadURL('freeofy://app/index.html')
  win.show()
  updater.cleanup().catch(() => {})
})
app.on('window-all-closed', () => app.quit())
