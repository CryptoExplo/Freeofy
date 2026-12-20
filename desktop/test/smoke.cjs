// SPDX-License-Identifier: AGPL-3.0-only
// Run with the pinned Electron binary. No test code is shipped in either app.
const { app, dialog } = require('electron')
const fs = require('node:fs')
const assert = require('node:assert/strict')
const path = require('node:path')
const os = require('node:os')
const { setTimeout: delay } = require('node:timers/promises')

const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'freeofy-test-'))
app.setPath('userData', temp)
const folder = path.join(temp, 'Music')
fs.mkdirSync(folder)
const sound = Buffer.alloc(44 + 160000)
sound.write('RIFF')
sound.writeUInt32LE(sound.length - 8, 4)
sound.write('WAVEfmt ', 8)
sound.writeUInt32LE(16, 16)
sound.writeUInt16LE(1, 20)
sound.writeUInt16LE(1, 22)
sound.writeUInt32LE(8000, 24)
sound.writeUInt32LE(16000, 28)
sound.writeUInt16LE(2, 32)
sound.writeUInt16LE(16, 34)
sound.write('data', 36)
sound.writeUInt32LE(sound.length - 44, 40)
for (const file of ['A & B.wav', 'Second.wav']) fs.writeFileSync(path.join(folder, file), sound)
dialog.showOpenDialog = async () => ({ filePaths: [folder] })
app.on('browser-window-created', (_, window) => {
  const page = window.webContents
  page.on('console-message', event => {
    if (event.level === 'error') console.error(event.message)
  })
  const run = script => page.executeJavaScript(script, true)
  async function waitFor(script) {
    for (let i = 0; i < 100; i++) {
      if (await run(script)) return
      await delay(80)
    }
    throw Error('Timeout waiting for ' + script + ' / ' + await run('document.body.innerText'))
  }
  page.once('did-finish-load', async () => {
    try {
      await waitFor('!busy && !welcome.hidden')
      assert.equal(await run('tracks.length'), 0)
      assert.equal(await run('$("youtube").disabled && $("phone").disabled'), true)
      await run('$("about").click()')
      await waitFor('dialog.open')
      assert.ok((await run('dialog.textContent')).includes('Version ' + require('../package.json').version + ' ·'))
      await run('dialog.close()')
      if (process.env.FREEOFY_TEST_SCREEN) {
        await delay(700)
        fs.writeFileSync(process.env.FREEOFY_TEST_SCREEN, (await page.capturePage()).toPNG())
      }
      await run('start.click()')
      await waitFor('tracks.length === 2 && document.querySelectorAll(".row").length === 2')
      await run('$("youtube").click()')
      await waitFor('!$("online").hidden')
      await run('keywords.value = "https://youtu.be/abcdefghijk"; keywords.oninput()')
      assert.equal(await run('$("direct").hidden'), false)
      await run('showHits("words", [{id:"abcdefghijk", title:"A & B"}])')
      assert.equal(await run('document.querySelectorAll(".hit button").length'), 2)
      await run('$("downloads").click()')
      assert.equal(await run('view'), 'Downloads')
      await run('$("phone").click()')
      await waitFor('dialog.open && dialog.querySelectorAll("input").length === 2')
      assert.ok(await run('dialog.textContent.includes("Show QR code")'))
      if (process.env.FREEOFY_TEST_QR) {
        await run('dialog.querySelector(".primary").click()')
        await waitFor('dialog.open && dialog.querySelector("canvas")?.width > 150')
        await run('dialog.close()')
        await waitFor('!busy')
      }
      await run('dialog.close(); navigate("Library")')
      await run('document.querySelector(".row button").click()')
      await waitFor('media.currentTime > 0 && !media.paused')
      await run('seek.value = 500; seek.oninput()')
      await waitFor('media.currentTime >= 5 && !media.seeking')
      await run('next.click()')
      await waitFor('current.title === "Second" && media.currentTime > 0')
      await run('$("queueButton").click()')
      assert.equal(await run('view === "Queue" && visible.length === 2 && !$("views").textContent.includes("Queue")'), true)
      await run('navigate("Library")')
      await run('media.pause(); document.querySelector("[title=Favorite]").click()')
      await run('document.querySelector("[title=\'Track options\']").click(); dialog.querySelectorAll("button")[1].click(); dialog.querySelector("input").value = "Test"; dialog.querySelector("button").click()')
      await run('location.reload()')
      await waitFor('!busy && tracks.length === 2')
      assert.equal(await run('state.playlists[0].tracks[0]'), 'A & B.wav')
      assert.equal(await run('favorites.size'), 1)
      await run('search.value="Second"; search.oninput()')
      assert.equal(await run('visible.length'), 1)
      const phone = { playlists: [{ name: 'Mix', source: 'id', revision: '1', tracks: ['Second.wav', 'Second.wav'] }],
        albums: [{ name: 'Album', source: 'a', revision: '1', tracks: ['Second.wav'] }] }
      const merge = () => run('importGroups(' + JSON.stringify(phone) + ')')
      assert.equal(await merge(), true)
      assert.equal(await merge(), false)
      assert.equal(await run('state.playlists.length === 2 && state.albums.length === 1'), true)
      await run('state.playlists[1].edited = true')
      phone.playlists[0].revision = '2'
      phone.playlists[0].name = 'Revised'
      await merge()
      assert.equal(await run('state.playlists.length === 3 && state.playlists[1].name === "Mix"'), true)
      console.log('PASS empty profile, folder scan, WAV playback, seek, next, playlist, favorites, reload and search')
      app.exit(0)
    } catch (error) {
      console.error(error)
      app.exit(1)
    }
  })
})
setTimeout(() => { console.error('Smoke test timed out'); app.exit(1) }, 45000)
require(process.env.FREEOFY_TEST_APP || '../main.cjs')
