// SPDX-License-Identifier: AGPL-3.0-only
'use strict'
const $ = id => document.getElementById(id)
const page = $('page'), sheet = $('sheet')
const audio = new Audio()
let media = audio
const icons = {
  Home:'M3 10L12 3L21 10V21H15V14H9V21H3Z',
  Search:'M18 10a8 8 0 1 1-16 0a8 8 0 1 1 16 0M16 16l6 6',
  Library:'M4 3v18M10 3v18M15 4l6 16',
  Downloads:'M12 3v12m-5-5 5 5 5-5M4 17v4h16v-4',
  Settings:'M3 7h4m4 0h10M3 17h10m4 0h4M7 4h4v6H7zM13 14h4v6h-4z',
  heart:'M12 21 3 12C-2 5 7 0 12 7c5-7 14-2 9 5Z',
  more:'M5 12h.6M12 12h.6M19 12h.6', play:'M7 4l13 8-13 8Z', pause:'M6 5h3v14H6zM15 5h3v14h-3z',
  next:'M18 5v14M5 5l11 7-11 7Z', prev:'M6 5v14M19 5 8 12l11 7Z',
  down:'M5 9l7 7 7-7', plus:'M12 4v16M4 12h16', close:'M6 6l12 12M6 18 18 6'
}
function el(tag, text, cls) {
  const e = document.createElement(tag)
  if (text != null) e.textContent = text
  if (cls) e.className = cls
  return e
}
function group(cls, ...children) {
  const e = el('div', null, cls)
  e.append(...children)
  return e
}
function icon(key) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg')
  const path = document.createElementNS(svg.namespaceURI, 'path')
  svg.setAttribute('viewBox','0 0 24 24')
  svg.setAttribute('aria-hidden','true')
  path.setAttribute('d', icons[key])
  svg.append(path)
  return svg
}
function btn(label, action, cls, glyph) {
  const b = el('button', glyph ? '' : label, cls)
  if (glyph) b.append(icon(glyph))
  b.setAttribute('aria-label', label)
  b.onclick = action
  return b
}
function field(label) {
  const e = el('input')
  e.placeholder = label
  e.setAttribute('aria-label', label)
  return e
}
function modal(title, ...children) {
  sheet.replaceChildren(el('h2', title), ...children, btn('Close', () => sheet.close(), 'link'))
  if (!sheet.open) sheet.showModal()
}
let toastTimer
function toast(text) {
  const o = document.querySelector('output')
  clearTimeout(toastTimer)
  o.hidden = false
  o.textContent = text
  toastTimer = setTimeout(() => { o.hidden = true }, 4500)
}
const database = new Promise((resolve, reject) => {
  const req = indexedDB.open('freeofy-ios', 2)
  req.onupgradeneeded = () => {
    for (const name of ['tracks','files','collections']) {
      if (!req.result.objectStoreNames.contains(name)) req.result.createObjectStore(name)
    }
  }
  req.onblocked = () => toast('Close other Freeofy windows to finish updating.')
  req.onsuccess = () => {
    req.result.onversionchange = () => req.result.close()
    resolve(req.result)
  }
  req.onerror = () => reject(req.error)
})
async function dbWork(write, work) {
  const db = await database
  return new Promise((resolve, reject) => {
    const tx = db.transaction(['tracks','files','collections'], write ? 'readwrite' : 'readonly')
    tx.onabort = () => reject(tx.error || Error('Storage unavailable'))
    let result
    try { result = work(tx.objectStore('tracks'), tx.objectStore('files'), tx.objectStore('collections')) }
    catch (err) { tx.abort(); reject(err); return }
    tx.oncomplete = () => resolve(result?.result)
  })
}
const lists = JSON.parse(localStorage.getItem('freeofy.lists') || '[]')
const saveLists = () => localStorage.setItem('freeofy.lists', JSON.stringify(lists))
let library = [], screenName = 'Home', filter = 'All', selectedList, current, order = [], audioURL, revision = 0
let position = -1
const collections = new Map()
const artURLs = new Map()
// Keep binary data out of the metadata index. IndexedDB support for Blob
// values varies across WebKit builds. Commit the index only after all parts.
const partSize = 2 ** 20
const rangeFor = id => IDBKeyRange.bound([id, 0], [id, Number.MAX_SAFE_INTEGER])
// Safari can report video/mp4 or video/webm for an audio-only file.
// Read metadata without interrupting the player or starting playback.
async function checkVideo(meta, blob) {
  const audioOnly = { videoChecked:true, video:false, type:meta.type.replace(/^video\//i, 'audio/') }
  const video = await containerVideo(blob)
  if (video !== null) return video ? { videoChecked:true } : audioOnly
  const probe = el('video')
  const url = URL.createObjectURL(blob)
  let timer
  try {
    const loaded = await new Promise(resolve => {
      timer = setTimeout(() => resolve(false), 5000)
      probe.onloadedmetadata = () => resolve(true)
      probe.onerror = () => resolve(false)
      probe.preload = 'metadata'
      probe.muted = true
      probe.playsInline = true
      probe.src = url
      probe.load()
    })
    if (!loaded) return null
    if (probe.videoTracks?.length || probe.videoWidth || probe.videoHeight) return { videoChecked:true }
    if (probe.audioTracks ? !probe.audioTracks.length : !(probe.duration > 0)) return null
    return audioOnly
  } finally {
    clearTimeout(timer)
    probe.onloadedmetadata = probe.onerror = null
    probe.removeAttribute('src')
    probe.load()
    URL.revokeObjectURL(url)
  }
}
async function repairVideos() {
  for (const t of library.filter(t => t.video && !t.videoChecked)) {
    try {
      const changes = await checkVideo(t, await fileFor(t))
      if (!changes) continue
      // A user can remove or favorite a track while its bytes are being read.
      await dbWork(true, tracks => {
        const req = tracks.get(t.id)
        req.onsuccess = () => {
          if (req.result?.storage === t.storage) tracks.put({ ...req.result, ...changes }, t.id)
        }
      })
      Object.assign(t, changes)
      if (!t.video && screenName === 'Library') render()
    } catch { /* Leave unreadable entries intact. */ }
  }
}
async function storeFile(meta, blob) {
  if (library.some(t => t.id === meta.id)) return
  if (!blob.size) throw Error('Empty file')
  if (meta.video) Object.assign(meta, await checkVideo(meta, blob))
  // Keep new covers out of tracks.getAll() so a large library can open on a phone.
  const artwork = meta.art && await meta.art.arrayBuffer()
  if (artwork) meta.art = { type:meta.art.type }
  meta.added = Date.now()
  meta.size = blob.size
  meta.parts = Math.ceil(blob.size / partSize)
  meta.storage = crypto.randomUUID()
  try {
    for (let i = 0; i < meta.parts; i++) {
      const bytes = await blob.slice(i * partSize, (i + 1) * partSize).arrayBuffer()
      await dbWork(true, (tracks, files) => {
        files.put(bytes, [meta.storage, i])
        if (i === meta.parts - 1) {
          if (artwork) files.put(artwork, [meta.storage, Number.MAX_SAFE_INTEGER])
          tracks.put(meta, meta.id)
        }
      })
    }
  } catch (err) {
    await dbWork(true, (_, files) => files.delete(rangeFor(meta.storage))).catch(() => {})
    throw err
  }
  library.unshift(meta)
}
async function fileFor(t) {
  const parts = []
  for (let i = 0; i < t.parts; i += 8) {
    const range = IDBKeyRange.bound([t.storage, i], [t.storage, i + 7])
    const batch = await dbWork(false, (_, files) => files.getAll(range))
    parts.push(new Blob(batch))
  }
  const file = new Blob(parts, { type: t.type })
  if (file.size !== t.size) throw Error('Missing file data')
  return file
}
async function toggle(t) {
  t.favorite = !t.favorite
  await dbWork(true, tracks => tracks.put(t, t.id))
  render()
  player()
}
async function artworkURL(t) {
  if (!artURLs.has(t.id)) {
    const bytes = t.art.bytes || await dbWork(false, (_, files) => files.get([t.storage, Number.MAX_SAFE_INTEGER]))
    if (!bytes) return
    if (!artURLs.has(t.id)) {
      if (artURLs.size >= 120) {
        const oldest = artURLs.keys().next().value
        URL.revokeObjectURL(artURLs.get(oldest))
        artURLs.delete(oldest)
      }
      artURLs.set(t.id, URL.createObjectURL(new Blob([bytes], { type:t.art.type })))
    }
  }
  return artURLs.get(t.id)
}
function cover(t, n = 0) {
  const box = el('span', null, 'cover c' + (t ? t.title.length % 5 + 1 : n))
  if (t?.art) {
    const img = el('img')
    img.alt = ''
    artworkURL(t).then(url => { if (url) img.src = url }).catch(() => {})
    box.append(img)
  } else if (!t && n === 0) box.append(icon('heart'))
  return box
}
function copy(title, sub) {
  return group('copy', el('strong', title), el('small', sub))
}
function newList(track) {
  const input = field('Playlist name')
  input.maxLength = 80
  modal('New playlist', input, btn('Create', () => {
    if (!input.value.trim()) return input.focus()
    const list = { name: input.value.trim(), ids: track ? [track.id] : [] }
    lists.push(list)
    saveLists()
    sheet.close()
    go('Library', 'Playlists', list)
  }, 'primary'))
  input.focus()
}
function addToList(t) {
  modal('Add to playlist', ...lists.map(list => btn(list.name, () => {
    if (!list.ids.includes(t.id)) list.ids.push(t.id)
    saveLists()
    sheet.close()
    toast('Added to ' + list.name)
  })), btn('New playlist', () => newList(t), 'primary'))
}
function options(t) {
  const buttons = [btn('Add to playlist', () => addToList(t)), btn('Export to Files', async () => {
    const file = new File([await fileFor(t)], t.name, { type: t.type })
    try {
      if (navigator.canShare?.({ files: [file] })) await navigator.share({ files: [file] })
      else {
        const a = el('a')
        a.href = URL.createObjectURL(file)
        a.download = t.name
        a.click()
        setTimeout(() => URL.revokeObjectURL(a.href), 60000)
      }
    } catch (e) { if (e.name !== 'AbortError') toast('Could not export this file.') }
    sheet.close()
  })]
  if (lists.includes(selectedList)) buttons.push(btn('Remove from playlist', () => {
    selectedList.ids = selectedList.ids.filter(id => id !== t.id)
    saveLists()
    sheet.close()
    render()
  }))
  buttons.push(btn('Remove from this device', () => modal('Remove this copy?', el('p', 'Your computer keeps the original file.'), btn('Remove', async () => {
    await dbWork(true, (tracks, files) => { tracks.delete(t.id); files.delete(rangeFor(t.storage)) })
    library = library.filter(x => x !== t)
    position -= order.slice(0, position).filter(x => x === t).length
    order = order.filter(x => x !== t)
    if (current === t) {
      revision++
      media.pause()
      media.removeAttribute('src')
      media.load()
      URL.revokeObjectURL(audioURL)
      current = null
      $('playing').hidden = true
    }
    if (artURLs.has(t.id)) URL.revokeObjectURL(artURLs.get(t.id))
    artURLs.delete(t.id)
    for (const l of lists) l.ids = l.ids.filter(id => id !== t.id)
    saveLists()
    forgetSaved(t.id)
    sheet.close()
    render()
    player()
  }, 'primary'))))
  modal(t.title, ...buttons)
}
function tracksView(items, container = page) {
  container.replaceChildren()
  if (!items.length) return container.append(el('p','No tracks here yet.'))
  let shown = 0
  function more() {
    for (let slot = shown; slot < Math.min(shown + 80, items.length); slot++) {
      const t = items[slot]
      const b = btn(t.title, () => play(t, items, slot), 'copy')
      b.replaceChildren(el('strong',t.title), el('small',t.artist || (t.video ? 'Video' : 'Audio')))
      container.append(group('row', cover(t), b, heart(t), btn('Options', () => options(t), '', 'more')))
    }
    shown += 80
    if (shown < items.length) container.append(btn('Show more', e => { e.currentTarget.remove(); more() }, 'link wide'))
  }
  more()
}
function shelf(name, items) {
  if (!items.length) return
  const row = group('shelf')
  for (const t of items.slice(0, 18)) {
    const b = btn(t.title, () => play(t, items))
    b.replaceChildren(cover(t), el('strong',t.title), el('small',t.artist))
    row.append(b)
  }
  page.append(el('h2', name), row)
}
function home() {
  const tiles = group('grid')
  const actions = [
    ['Favorites', () => go('Library','Favorites')], ['Playlists', () => go('Library','Playlists')],
    ['Music', () => go('Library','Music')], ['Videos', () => go('Library','Videos')],
    ['Import music', () => $('files').click()], ['New playlist', () => newList()]
  ]
  actions.forEach(([name, fn], n) => {
    const b = btn(name, fn, 'tile')
    b.prepend(cover(null,n))
    tiles.append(b)
  })
  page.append(tiles)
  if (!library.length) page.append(el('h2','Start your library'),
    el('p','Import songs from Files or copy them from Freeofy on your computer.'),
    group('bar', btn('Connect computer', () => go('Settings'), 'primary'), btn('Download Later', () => go('Search'), 'pill')))
  shelf('Recently added', library)
  shelf('Your favorites', library.filter(t => t.favorite))
}
function libraryGroups(tab) {
  const playlists = tab === 'Playlists'
  const groups = playlists ? [...lists] : []
  const available = new Set(library.filter(t => !t.video).map(t => t.id))
  const grouped = new Set()
  for (const data of collections.values()) {
    for (const list of playlists ? data.playlists : data.albums) {
      const ids = list.ids.map(i => data.songs[i]).filter(id => available.has(id))
      if (!playlists) for (const id of ids) grouped.add(id)
      groups.push({ name:list.name, ids })
    }
  }
  if (!playlists) {
    // Direct copies can have album tags without a matching desktop album.
    const tagged = new Map()
    for (const t of library) if (t.album && !grouped.has(t.id)) {
      if (!tagged.has(t.album)) tagged.set(t.album, { name:t.album, ids:[] })
      tagged.get(t.album).ids.push(t.id)
    }
    groups.push(...tagged.values())
  }
  return groups
}
function browse() {
  if (selectedList) {
    const all = new Map(library.map(t => [t.id,t]))
    page.append(btn('‹ ' + filter, () => go('Library',filter),'link'), el('h2',selectedList.name))
    const rows = group('')
    page.append(rows)
    tracksView(selectedList.ids.map(id => all.get(id)).filter(Boolean), rows)
    return
  }
  if (filter === 'Playlists' || filter === 'Albums') {
    const groups = libraryGroups(filter)
    page.append(el('h2',filter))
    for (const list of groups) page.append(btn(list.name + ' · ' + list.ids.length, () => go('Library',filter,list), 'wide pill clip'))
    if (filter === 'Playlists') page.append(btn('New playlist', () => newList(), 'primary wide'))
    else if (!groups.length) page.append(el('p', 'Sync tracks with album tags to see albums here.'))
    return
  }
  if (filter === 'All') {
    const count = library.filter(t => !t.video).length
    page.append(el('h2', count + (count === 1 ? ' song' : ' songs')))
  }
  const items = library.filter(t => filter === 'All' || (filter === 'Music' && !t.video) ||
    (filter === 'Videos' && t.video) || (filter === 'Favorites' && t.favorite))
  const input = field('Search this library')
  const rows = group('')
  input.type = 'search'
  input.oninput = () => tracksView(items.filter(t => [t.title,t.artist,t.album].join(' ').toLowerCase().includes(input.value.toLowerCase())), rows)
  page.append(input, rows)
  input.oninput()
}
function go(name, choice = 'All', list) {
  screenName = name
  filter = choice
  selectedList = list
  render()
  window.scrollTo(0,0)
}
function render() {
  const nav = document.querySelector('nav')
  nav.replaceChildren()
  for (const key of ['Home','Search','Library','Downloads','Settings']) {
    const b = btn(key, () => go(key), key === screenName ? 'active' : '', key)
    b.append(key)
    nav.append(b)
  }
  const chips = $('chips')
  chips.replaceChildren()
  if (['Home','Library'].includes(screenName)) {
    for (const key of ['All','Music','Videos','Playlists','Favorites','Albums']) {
      chips.append(btn(key, () => go(key === 'All' ? screenName : 'Library',key), filter === key ? 'active' : ''))
    }
  } else chips.append(el('strong', 'Freeofy'))
  page.replaceChildren()
  if (screenName === 'Home') home()
  if (screenName === 'Library') browse()
  if (screenName === 'Search') searchPage()
  if (screenName === 'Downloads') downloadsPage()
  if (screenName === 'Settings') settingsPage()
}
$('logo').onclick = () => go('Home')
$('files').onchange = async e => {
  const files = [...e.target.files]
  e.target.value = ''
  navigator.storage?.persist?.().catch(() => {})
  for (const f of files) {
    if (!/^(audio|video)\//.test(f.type)) { toast('Unsupported file type.'); continue }
    try {
      await storeFile({ id: 'import:' + f.name + '/' + f.size + '/' + f.lastModified, title: f.name.replace(/\.[^.]+$/,''),
        type:f.type, name:f.name, video:f.type.startsWith('video/') }, f)
    } catch { toast('Import stopped. Check available space.'); break }
  }
  render()
}
function heart(t) {
  return btn(t.favorite ? 'Unfavorite' : 'Favorite', () => toggle(t), t.favorite ? 'on fill' : '', 'heart')
}
function showPlaying() { $('playing').hidden = false }
function change(step) {
  if (!order.length) return
  const next = (position + order.length + step) % order.length
  play(order[next], order, next)
}
function player() {
  const mini = $('mini')
  mini.hidden = !current
  if (!current) return
  const togglePlay = () => {
    if (media.paused) media.play().catch(() => toast('Unable to play this format.'))
    else media.pause()
  }
  const start = () => btn(media.paused ? 'Play' : 'Pause', togglePlay, 'fill', media.paused ? 'play' : 'pause')
  const next = () => btn('Next', () => change(1), 'fill', 'next')
  const text = btn(current.title, showPlaying, 'copy')
  text.replaceChildren(el('strong',current.title), el('small',current.artist))
  mini.replaceChildren(cover(current), text, start(), next(), el('progress'))
  mini.firstChild.onclick = showPlaying
  $('song').textContent = current.title
  $('artist').textContent = current.artist || current.album || ''
  $('art').replaceChildren(cover(current))
  $('art').hidden = current.video
  $('media').hidden = !current.video
  const playBtn = start()
  playBtn.classList.add('primary')
  $('controls').replaceChildren(heart(current), btn('Previous', () => change(-1), 'fill', 'prev'),
    playBtn, next(), btn('Track options', () => options(current), '', 'more'))
  time()
}
async function play(t, items, slot = items.indexOf(t)) {
  const rev = ++revision
  const blob = await fileFor(t).catch(() => { toast('Missing file data. Import this track again.') })
  if (!blob || rev !== revision) return
  media.pause()
  media = t.video ? $('media') : audio
  current = t
  order = items.slice()
  position = slot
  if (audioURL) URL.revokeObjectURL(audioURL)
  media.src = audioURL = URL.createObjectURL(blob)
  if (t.video) showPlaying()
  player()
  media.play().catch(() => { if (rev === revision) toast('Tap play to start, or check this file’s format.') })
  if ('mediaSession' in navigator && window.MediaMetadata) {
    const artwork = t.art && await artworkURL(t).catch(() => null)
    if (rev !== revision) return
    navigator.mediaSession.metadata = new MediaMetadata({ title:t.title, artist:t.artist || '', album:t.album || '',
      artwork:artwork ? [{ src:artwork, type:t.art.type }] : [] })
  }
}
function clock(value) {
  const s = Math.floor(value || 0)
  return Math.floor(s/60) + ':' + String(s%60).padStart(2,'0')
}
function time() {
  const d = Number.isFinite(media.duration) ? media.duration : 0
  const fraction = d ? media.currentTime / d : 0
  $('seek').value = fraction * 1000
  $('times').replaceChildren(el('span',clock(media.currentTime)), el('span',clock(d)))
  if ($('mini').lastChild) $('mini').lastChild.value = fraction
}
$('seek').oninput = e => { if (media.duration) media.currentTime = media.duration * e.target.value / 1000 }
$('down').append(icon('down'))
$('down').onclick = () => { $('playing').hidden = true }
for (const element of [audio,$('media')]) {
  element.onplay = element.onpause = player
  element.ontimeupdate = time
  element.onended = () => { if (position < order.length - 1) change(1) }
}
if ('mediaSession' in navigator) {
  for (const [action, fn] of Object.entries({ nexttrack: () => change(1), previoustrack: () => change(-1),
    play: () => media.play(), pause: () => media.pause() })) {
    try { navigator.mediaSession.setActionHandler(action,fn) } catch { /* optional controls */ }
  }
}
window.addEventListener('DOMContentLoaded', async () => {
  try {
    library = await dbWork(false, tracks => tracks.getAll())
    for (const data of await dbWork(false, (_, __, groups) => groups.getAll())) collections.set(data.source, data)
    library.sort((a,b) => b.added - a.added)
    render()
    repairVideos()
    if ('serviceWorker' in navigator) await navigator.serviceWorker.register('./worker.js')
  } catch { toast('Check storage and reconnect to enable offline use.') }
})
