// SPDX-License-Identifier: AGPL-3.0-only
const { app, BrowserWindow, dialog, ipcMain, net, protocol, session, shell } = require('electron')
const fs = require('node:fs/promises')
const path = require('node:path')
const { pathToFileURL } = require('node:url')
const { createHash, randomUUID } = require('node:crypto')
const { scan, mediaResponse, importBackup } = require('./library.cjs')
const { inventory } = require('./sync.cjs')
const { transfers } = require('./transfers.cjs')

protocol.registerSchemesAsPrivileged([{
  scheme: 'freeofy', privileges: { standard: true, secure: true, stream: true, supportFetchAPI: true }
}])
let win, root, tracks = [], generation
const assets = new Set(['/index.html', '/style.css', '/player.js', '/mark.svg'])
async function serve(request) {
  const url = new URL(request.url)
  if (url.host !== 'app') return new Response(null, { status: 403 })
  if (assets.has(url.pathname)) {
    return net.fetch(pathToFileURL(path.join(__dirname, url.pathname)).href)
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
    ...result, generation, folder: path.basename(root) || root,
    key: createHash('sha256').update(root).digest('hex')
  }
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
  const jobs = transfers(win, () => loading ? null : root, refresh)
  async function load(choose) {
    if (jobs.busy() || loading) return null
    loading = true
    try { return await loadFolder(choose) } finally { loading = false }
  }
  const { version } = require('./package.json')
  const actions = {
    ...jobs.actions,
    choose: () => load(true), scan: () => load(false), restore,
    version: () => version,
    source: () => shell.openExternal('https://github.com/CryptoExplo/Freeofy/tree/desktop-v' + version),
    license: () => shell.openPath(path.join(__dirname, 'LICENSE.txt'))
  }
  for (const [action, handler] of Object.entries(actions)) {
    ipcMain.handle(action, (event, data) => {
      if (event.senderFrame !== win.webContents.mainFrame) throw Error('Invalid sender')
      return handler(data)
    })
  }
  await win.loadURL('freeofy://app/index.html')
  win.show()
})
app.on('window-all-closed', () => app.quit())
