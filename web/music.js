// SPDX-License-Identifier: AGPL-3.0-only
'use strict'
// Session positions never enter the Download Later queue. Each folder has one
// offline snapshot whose lists refer to stable local IDs via its song table.
let music, musicSupported = false, musicResult
function syncMusic() {
  if (!paired || !musicSupported || listing || music || active) return
  const batch = music = { remaining:[], saved:0, skipped:0, failed:0, entries:0, last:-1 }
  musicResult = null
  navigator.wakeLock?.request('screen').then(lock => {
    if (music === batch) batch.lock = lock
    else lock.release()
  }).catch(() => {})
  resetTimeout()
  go('Downloads')
  write({ kind:'music' })
}
function receiveMusic(msg) {
  const batch = music
  const { data } = batch
  resetTimeout()
  if (msg.kind === 'error') return stopLink(String(msg.message).slice(0,250))
  if (!data) {
    if (msg.kind !== 'music' || !/^[a-f0-9]{64}$/.test(msg.source) ||
        !Number.isSafeInteger(msg.total) || msg.total < 0 || msg.total > 50000) throw Error()
    batch.total = msg.total
    batch.data = { source:msg.source, songs:[], playlists:[], albums:[] }
    batch.local = new Map()
    for (const t of library) if (!t.video) {
      if (t.id.startsWith('desktop:')) batch.local.set(t.id, t.id)
      else if (t.trackKey) batch.local.set('desktop:' + t.trackKey + '/' + t.size, t.id)
    }
    return
  }
  if (batch.saving) throw Error()
  if (msg.kind === 'songs') {
    if (!Array.isArray(msg.items) || !msg.items.length || msg.items.length > 32 ||
        data.songs.length + msg.items.length > batch.total) throw Error()
    for (const { number, trackKey, bytes } of msg.items) {
      if (!Number.isSafeInteger(number) || number < 0 || number <= batch.last ||
          !Number.isSafeInteger(bytes) || bytes < 0 || !/^[a-f0-9]{64}$/.test(trackKey)) throw Error()
      batch.last = number
      const id = 'desktop:' + trackKey + '/' + bytes
      const saved = batch.local.get(id)
      data.songs.push(saved || id)
      if (saved) batch.skipped++
      else batch.remaining.push({ copy:true, number, expected:id })
    }
    return
  }
  if (data.songs.length !== batch.total) throw Error()
  if (msg.kind === 'playlist' || msg.kind === 'album') {
    const { kind, name, ids, more } = msg
    if (typeof name !== 'string' || name.length > 1024 || typeof more !== 'boolean' ||
        !Array.isArray(ids) || ids.length > 1024 || (more && !ids.length) ||
        ids.some(i => !Number.isSafeInteger(i) || i < 0 || i >= batch.total)) throw Error()
    const groups = kind === 'playlist' ? data.playlists : data.albums
    batch.entries += ids.length
    if (batch.entries > 1000000 || (groups.length >= 50000 && !batch.more)) throw Error()
    if (batch.more) {
      if (batch.more !== kind || groups.at(-1).name !== name) throw Error()
      groups.at(-1).ids.push(...ids)
    } else groups.push({ name, ids })
    batch.more = more && kind
    return
  }
  if (msg.kind !== 'musicReady' || batch.more) throw Error()
  batch.saving = true
  batch.local = null
  // Commit lists together before copying. On interruption the player resolves
  // only entries with a committed file, and reconnecting fills in the gaps.
  dbWork(true, (_, __, groups) => groups.put(data, data.source)).then(() => {
    collections.set(data.source, data)
    if (music !== batch) return
    batch.ready = true
    nextSong()
  }, () => {
    if (music === batch) stopLink('Could not save playlists and albums. Check free space.')
  })
}
function nextSong() {
  active = music.remaining[music.saved + music.failed]
  if (!active) {
    music.finished = true
    return stopLink(music.failed ? 'Some songs could not be copied.' : 'Music sync complete.')
  }
  message = 'Preparing transfer…'
  resetTimeout()
  updateMusic()
  write({ kind:'copy', music:true, number:active.number })
}
function endMusic(reason) {
  const batch = music
  music = null
  batch.lock?.release().catch(() => {})
  const { saved, skipped, failed, data } = batch
  const details = [saved + ' copied', skipped + ' already saved']
  if (failed) details.push(failed + ' failed')
  if (batch.ready) details.push(data.playlists.length + ' playlists', data.albums.length + ' albums')
  musicResult = { title:batch.finished && !failed ? 'Music sync complete' : 'Music sync incomplete',
    detail:details.join(' · '), reason:batch.finished && !failed ? '' :
      (batch.error || reason) + ' Reconnect and sync again to pick up missing songs.' }
}
function updateMusic() {
  const box = $('musicProgress')
  if (!box || !music.ready) return
  const { saved, skipped, failed, total } = music
  box.querySelector('strong').textContent = (saved + skipped) + ' of ' + total + ' songs saved'
  const progress = box.querySelector('progress')
  progress.max = total
  progress.value = saved + skipped
  box.querySelector('small').textContent = message + (failed ? ' · ' + failed + ' failed' : '')
}
function musicStatus() {
  if (music) {
    const progress = el('progress')
    progress.setAttribute('aria-label','Songs saved')
    const box = group('box', el('strong','Reading music library…'), progress, el('small'),
      el('p','Keep both apps open and your phone awake.'), btn('Stop and disconnect', () => stopLink(), 'pill'))
    box.id = 'musicProgress'
    page.append(box)
    updateMusic()
  } else if (musicResult) {
    const { title, detail, reason } = musicResult
    const box = group('box', el('strong',title), el('p',detail))
    if (reason) box.append(el('p',reason))
    box.append(btn('View library', () => go('Library'),'link'))
    page.append(box)
  }
}
