// SPDX-License-Identifier: AGPL-3.0-only
// Electron integration test. Isolated profile, localhost Pages build, generated
// WAV and a test search provider. Only the signaling service is mocked by default.
const { app, BrowserWindow, dialog } = require('electron')
const { createServer } = require('node:http')
const { setTimeout: delay } = require('node:timers/promises')
const fs = require('node:fs')
const path = require('node:path')
const assert = require('node:assert/strict')
const root = fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'freeofy-ios-'))
app.setPath('userData', root)
const folder = path.join(root,'Music')
fs.mkdirSync(folder)
const wav = Buffer.alloc(44 + 160000)
wav.write('RIFF')
wav.writeUInt32LE(wav.length - 8,4)
wav.write('WAVEfmt ',8)
wav.writeUInt32LE(16,16)
wav.writeUInt16LE(1,20)
wav.writeUInt16LE(1,22)
wav.writeUInt32LE(8000,24)
wav.writeUInt32LE(16000,28)
wav.writeUInt16LE(2,32)
wav.writeUInt16LE(16,34)
wav.write('data',36)
wav.writeUInt32LE(wav.length - 44,40)
fs.writeFileSync(path.join(folder,'Local.wav'),wav)
dialog.showOpenDialog = async () => ({ filePaths: [folder] })
const main = process.env.FREEOFY_TEST_APP || path.resolve(__dirname,'../main.cjs')
require(path.join(path.dirname(main),'youtube.cjs')).youtube = async (dir, job) => {
  if (job.mode === 'search') return [{ id:'1234567890A', title:'Chosen', channel:'Artist' }]
  assert.match(job.query, /^https:\/\/youtu\.be\/1234567890[AB]$/)
  const saved = 'Saved-' + job.query.slice(-1) + '.wav'
  fs.writeFileSync(path.join(dir,saved), wav)
  return { saved }
}
const web = path.resolve(__dirname,'../../dist/web')
const server = createServer((req,res) => {
  const file = req.url === '/' ? 'index.html' : path.basename(req.url)
  if (!/^[@\w.-]+$/.test(file) || !fs.statSync(path.join(web,file),{throwIfNoEntry:false})?.isFile()) {
    res.writeHead(404).end()
    return
  }
  res.setHeader('Content-Type', {js:'application/javascript',css:'text/css',html:'text/html',png:'image/png',
    webmanifest:'application/manifest+json'}[file.split('.').pop()] || 'text/plain')
  res.end(fs.readFileSync(path.join(web,file)))
})
function mockSignaling() {
  window.WebSocket = class {
    static OPEN = 1
    constructor(url) {
      window.socket = this
      this.id = new URL(url).searchParams.get('id')
      this.messages = []
      setTimeout(() => { this.readyState = 1; this.onopen(); this.onmessage({ data:'{"type":"OPEN"}' }) },20)
    }
    send(value) { this.messages.push({ ...JSON.parse(value), src:this.id }) }
    close() { this.readyState = 3 }
  }
}
async function wait(run, condition, limit = 200) {
  for (let i = 0; i < limit; i++) {
    if (await run(condition)) return
    await delay(100)
  }
  throw Error('Waiting for ' + condition + '  ' + await run('document.body.innerText'))
}
async function test() {
  const desktop = BrowserWindow.getAllWindows()[0].webContents
  const mobile = new BrowserWindow({ show:false, width:390, height:844, frame:false, webPreferences:{ backgroundThrottling:false } }).webContents
  for (const p of [desktop,mobile]) p.on('console-message', e => {
    if (e.level === 'error') console.error(e.message)
  })
  const pc = js => desktop.executeJavaScript(js,true)
  const phone = js => mobile.executeJavaScript(js,true)
  await wait(pc,'typeof busy !== "undefined" && !busy && !welcome.hidden')
  await pc('$("start").click()')
  await wait(pc,'tracks.length === 1 && !busy')
  await new Promise(resolve => server.listen(0,'127.0.0.1',resolve))
  const url = 'http://127.0.0.1:' + server.address().port + '/'
  await mobile.loadURL(url)
  await wait(phone,'!!document.querySelector(".tile")')
  const capture = async name => {
    if (process.env.FREEOFY_IOS_SCREEN) {
      await delay(150)
      fs.writeFileSync(path.join(process.env.FREEOFY_IOS_SCREEN, 'ios-' + name + '.png'), (await mobile.capturePage()).toPNG())
    }
  }
  assert.equal(await phone('library.length + pending.length'),0)
  await capture('empty')
  assert.equal(await phone('go("Library"); page.querySelector("h2").textContent'),'0 songs')
  await phone('go("Search")')
  await capture('search')
  const input = value => phone('page.querySelector("input").value=' + JSON.stringify(value) + ';page.querySelector(".primary").click()')
  await input('song name')
  await phone('go("Search"); page.querySelectorAll(".pill")[1].click()')
  await input('https://invalid.example/watch?v=1234567890B')
  assert.equal(await phone('pending.length'),1)
  await input('https://youtu.be/1234567890B?si=removed')
  await wait(phone,'!!navigator.serviceWorker.controller')
  await mobile.loadURL(url)
  await wait(phone,'!!document.querySelector(".tile")')
  assert.equal(await phone('pending.length'),2)
  assert.equal(await phone('pending[1].query'),'https://youtu.be/1234567890B')
  await phone('go("Downloads")')
  await capture('downloads')
  let routing
  if (!process.env.FREEOFY_REAL_SIGNAL) {
    for (const run of [pc,phone]) await run('(' + mockSignaling + ')()')
    let busy = false
    routing = setInterval(async () => {
      if (busy) return
      busy = true
      for (const [from,to] of [[pc,phone],[phone,pc]]) {
        for (const data of await from('window.socket?.messages.splice(0) || []')) {
          if (data.dst) await to('if (window.socket?.id === ' + JSON.stringify(data.dst) +
            ') socket.onmessage?.({data:' + JSON.stringify(JSON.stringify(data)) + '})')
        }
      }
      busy = false
    },40)
  }
  async function connect() {
    await wait(pc, '!busy && !$("iphone").disabled')
    await pc('$("iphone").click();dialog.querySelector(".primary").click()')
    await wait(pc,'!!dialog.querySelector("canvas")')
    const code = await pc('dialog.querySelectorAll("h2")[1].textContent')
    await phone('join(' + JSON.stringify(code) + ')')
    await wait(phone,'!!codeCheck || !stopLink',340)
    if (!await phone('codeCheck')) throw Error(await phone('document.body.innerText') + await pc('dialog.textContent'))
    await wait(pc,'!!dialog.querySelector("button.primary")')
    assert.equal(await pc('dialog.querySelectorAll("h2")[1].textContent'),await phone('codeCheck'))
    assert.equal(await phone('paired'),false)
    await pc('dialog.querySelector(".primary").click()')
  }
  async function disconnected() {
    await wait(phone,'!paired && !stopLink && !sendMessage && !catalog.length')
    await wait(pc,'dialog.textContent.includes("Disconnected")')
    await pc('new Promise(resolve => { dialog.addEventListener("close", () => resolve(true), { once:true }); dialog.close() })')
  }
  await connect()
  await wait(phone,'pending[0].items?.length && pending[1].saved')
  await phone('page.querySelector(".box button").click()')
  await wait(phone,'library.length === 2')
  await disconnected()
  await connect()
  await wait(phone,'paired')
  await phone('go("Settings"); listComputer()')
  await wait(phone,'!listing && catalog.length === 3')
  await phone('enqueueCopies([catalog.find(t=>t.name==="Local.wav")])')
  await wait(phone,'library.length === 3')
  assert.equal(await phone('fileFor(library[0]).then(f=>f.size)'),wav.length)
  await disconnected()
  // A full request history must not limit a music sync. Include repeated
  // entries across message boundaries, one unreadable song and a video.
  for (let i = 0; i < 205; i++) fs.writeFileSync(path.join(folder, 'Song ' + i + '.wav'), wav.subarray(0, 844))
  fs.writeFileSync(path.join(folder, 'Clip.mp4'), 'video')
  fs.writeFileSync(path.join(folder, 'Broken.wav'), '')
  await pc('openFolder(false)')
  await pc(`
    state.playlists = [{ name:'Mix', tracks:['Song 2.wav','Clip.mp4','Local.wav','Song 2.wav','Broken.wav'] },
      { name:'Long', tracks:Array(1025).fill('Song 3.wav') }, { name:'Empty', tracks:[] }]
    state.albums = [{ name:'Custom', tracks:['Song 4.wav','Clip.mp4','Local.wav'] }]
    for (const i of [6,7]) Object.assign(index.get('Song ' + i + '.wav'), { album:'Tagged', number:8-i })
    favorites.add('Song 2.wav')
    save()
  `)
  await phone(`
    lists.push({ name:'Mix', ids:[library[0].id] })
    saveLists()
    while (pending.length < 199) pending.push({ query:'Old', error:'Unavailable' })
    pending.push({ id:'1234567890B', video:true, query:'Next time' })
    persist()
  `)
  async function allMusic() {
    await phone('go("Settings"); page.querySelector("input[type=checkbox]").click()')
    await connect()
    await wait(phone,'paired && musicSupported')
    await capture('connected')
    await phone(`page.querySelector('[aria-label="Sync all music"]').click()`)
    await disconnected()
  }
  await allMusic()
  assert.equal(await phone('library.length'),208)
  assert.equal(await phone('library.some(t => t.video)'),false)
  assert.equal(await phone('pending.length'),200)
  assert.equal(await phone('!!pending.at(-1).saved'),false)
  assert.match(await phone('musicResult.detail'), /205 copied · 3 already saved · 1 failed/)
  assert.equal(await phone('library.find(t=>t.title==="Song 2").favorite'),true)
  const titles = (tab, i) => phone(`libraryGroups("${tab}")[${i}].ids.map(id=>library.find(t=>t.id===id).title)`)
  assert.deepEqual(await titles('Playlists',0),['Local'])
  assert.deepEqual(await titles('Playlists',1),['Song 2','Local','Song 2'])
  assert.equal(await phone('libraryGroups("Playlists")[2].ids.length'),1025)
  assert.deepEqual(await titles('Playlists',3),[])
  assert.deepEqual(await titles('Albums',0),['Song 4','Local'])
  assert.deepEqual(await titles('Albums',1),['Song 7','Song 6'])
  // Reconnect after fixing the unreadable file. Refresh just the desktop
  // lists, retaining the same-named phone playlist and already saved files.
  fs.writeFileSync(path.join(folder,'Broken.wav'),wav)
  await pc('openFolder(false)')
  await pc('state.playlists[0].tracks.push("Song 1.wav")')
  await allMusic()
  assert.match(await phone('musicResult.detail'), /1 copied · 208 already saved/)
  assert.equal(await phone('go("Library"); page.querySelector("h2").textContent'),'209 songs')
  await capture('library')
  assert.equal(await phone('libraryGroups("Playlists").length'),4)
  assert.deepEqual(await titles('Playlists',1),['Song 2','Local','Song 2','Broken','Song 1'])
  assert.equal(await phone('libraryGroups("Albums").length'),2)
  clearInterval(routing)
  await phone(`storeFile({ id:'local-video', title:'Movie', name:'Movie.mp4', type:'video/mp4', video:true,
    art:new Blob(['cover'],{type:'image/jpeg'}) }, new Blob(['clip']))`)
  assert.equal(await phone('go("Library"); page.querySelector("h2").textContent'),'209 songs')
  assert.equal(await phone('library.length'),210)
  assert.equal(await phone('!!library[0].art.bytes'),false)
  assert.equal(await phone('fileFor(library[0]).then(f=>f.text())'),'clip')
  assert.match(await phone('artworkURL(library[0])'), /^blob:/)
  // Simulate an earlier import with a video MIME label and no video stream.
  await phone(`dbWork(true, tracks => tracks.put({ ...library[1], video:true,
    type:'video/mp4', favorite:true }, library[1].id))`)
  await delay(120)
  server.close()
  await mobile.loadURL(url)
  await wait(phone,'library.length === 210 && !!document.querySelector(".tile")')
  assert.deepEqual(await titles('Playlists',1),['Song 2','Local','Song 2','Broken','Song 1'])
  assert.deepEqual(await titles('Albums',1),['Song 7','Song 6'])
  await wait(phone,'library[1].videoChecked && !library[1].video')
  assert.equal(await phone('library[1].type'), 'audio/mp4')
  assert.equal(await phone('library[1].favorite'), true)
  assert.equal(await phone(`dbWork(false, tracks => tracks.get(library[1].id)).then(t => t.video)`), false)
  await phone('play(library[1],library)')
  await wait(phone,'!media.paused && media.duration === 10')
  await capture('home')
  console.log('PASS offline install, queue restart, both request modes, WebRTC, direct copy, full music sync, retry, playlists, albums, disconnect and offline playback')
  app.exit(0)
}
app.once('browser-window-created', (_, win) => {
  win.show = () => {}
  win.webContents.setBackgroundThrottling(false)
  win.webContents.once('did-finish-load', () => test().catch(e => { console.error(e); app.exit(1) }))
})
setTimeout(() => { console.error('Test timed out'); app.exit(1) },90000)
require(main)
