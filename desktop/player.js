// SPDX-License-Identifier: AGPL-3.0-only
'use strict'
const $ = id => document.getElementById(id)
const media = $('media')
const dialog = $('dialog')
const icons = {
  download: 'M12 3v12m-5-5 5 5 5-5M4 17v4h16v-4',
  phone: 'M7 2h10q2 0 2 2v16q0 2-2 2H7q-2 0-2-2V4q0-2 2-2M11 18h2',
  library: 'M4 4v16M9 4v16M14 5l5 15', music: 'M9 17V5l12-2v12M9 17a3 3 0 1 1-3-3h3M21 15a3 3 0 1 1-3-3h3',
  video: 'M3 5h18v14H3zM10 9l5 3-5 3z', heart: 'M12 21 3 12C-2 5 7 0 12 7c5-7 14-2 9 5Z',
  disc: 'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M15 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
  list: 'M3 5h17M3 11h11M3 17h7M19 11v7a2 2 0 1 1-2-2', add: 'M5 12h14M12 5v14',
  import: 'M12 3v12m-5-5 5 5 5-5M4 15v5h16v-5', info: 'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M12 11v6M12 7v.5',
  search: 'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0m-2 5 6 6',
  refresh: 'M21 10a9 9 0 1 0-1 7M21 4v6h-6', folder: 'M2 5h8l2 3h10v12H2z',
  edit: 'M4 16 16 4l4 4L8 20H4zM14 6l4 4', play: 'M7 4l13 8-13 8Z', pause: 'M6 5h3v14H6zM15 5h3v14h-3z',
  prev: 'M6 5v14M19 5 8 12l11 7Z', next: 'M18 5v14M5 5l11 7-11 7Z',
  shuffle: 'M3 5h3c5 0 7 14 12 14h3l-3-3m3 3-3 3M3 19h3q2 0 4-4M14 9q2-4 4-4h3l-3-3m3 3-3 3',
  repeat: 'M4 11V8q0-3 3-3h13l-3-3m3 3-3 3M20 13v3q0 3-3 3H4l3-3m-3 3 3 3',
  volume: 'M3 9h4l6-5v16l-6-5H3zM16 9q3 3 0 6M19 6q6 6 0 12', mute: 'M3 9h4l6-5v16l-6-5H3zM17 9l5 6m0-6-5 6',
  down: 'M5 9l7 7 7-7', more: 'M5 12h1m5 0h1m5 0h1'
}
function el(tag, text) {
  const node = document.createElement(tag)
  if (text) node.textContent = text
  return node
}
function icon(node, name, title) {
  node.querySelector('svg')?.remove()
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg')
  const path = document.createElementNS(svg.namespaceURI, 'path')
  path.setAttribute('d', icons[name])
  svg.setAttribute('viewBox', '0 0 24 24')
  svg.setAttribute('aria-hidden', 'true')
  svg.append(path)
  node.prepend(svg)
  if (title) node.title = title
  if (node.title) node.setAttribute('aria-label', node.title)
}
function button(name, title, action, text) {
  const b = el('button')
  if (name) icon(b, name, title)
  if (text) b.append(el('span', text))
  b.onclick = action
  return b
}
document.querySelectorAll('[data-icon]').forEach(node => icon(node, node.dataset.icon))
let timer
function notice(message, persistent = false) {
  clearTimeout(timer)
  $('notice').textContent = message
  $('notice').hidden = !message
  if (!persistent) timer = setTimeout(() => { $('notice').hidden = true }, 4700)
}
function popup(title, body, choices) {
  dialog.classList.remove('wide')
  dialog.replaceChildren(el('h2', title))
  if (body) dialog.append(body)
  for (const [label, action] of choices) {
    const b = el('button', label)
    b.onclick = () => { dialog.close(); action() }
    dialog.append(b)
  }
  const cancel = el('button', 'Close')
  cancel.onclick = () => dialog.close()
  dialog.append(cancel)
  dialog.showModal()
}

let key, tracks = [], index = new Map(), view = 'Library', group, visible = []
let state = {}, favorites = new Set(), current, queue = [], position = -1
let busy = false
const views = { Library: 'library', Audio: 'music', Videos: 'video', Favorites: 'heart', Albums: 'disc', Queue: 'list' }
function save() {
  state.favorites = [...favorites]
  try { localStorage.setItem(key, JSON.stringify(state)) }
  catch { notice('Storage full. Changes will last only for this session.') }
}
function navigate(name, selected) {
  group = selected
  view = name
  $('search').value = ''
  $('scroll').scrollTop = 0
  render()
}
async function openFolder(choose) {
  if (busy) return
  busy = true
  notice(choose ? 'Choose your music folder…' : 'Reading library…', true)
  try {
    const data = await (choose ? freeofy.choose() : freeofy.scan())
    notice('')
    if (!data) return
    media.pause()
    media.removeAttribute('src')
    media.load()
    $('screen').hidden = true
    current = undefined
    queue = []
    position = -1
    key = data.key
    tracks = data.tracks
    state = JSON.parse(localStorage.getItem(key)) || { playlists: [], albums: [], labels: [] }
    favorites = new Set(state.favorites)
    index = new Map(tracks.map((track, i) => {
      track.url = '/media/' + data.generation + '/' + i
      return [track.id, track]
    }))
    applyLabels()
    $('folderName').textContent = data.folder
    $('folder').title = 'Change library folder'
    navigate('Library')
    updatePlayer()
    setTimeout(automaticSync, 500)
    if (data.skipped) notice('Skipped ' + data.skipped + ' unreadable folders.')
  } catch { notice('Could not read the folder. Reconnect the drive or choose another folder.') }
  finally { busy = false }
}
function applyLabels() {
  for (const [id, labels] of state.labels) {
    const track = index.get(id)
    if (track) for (const field of ['title', 'artist', 'album']) {
      if (labels[field]) track[field] = labels[field]
    }
  }
}

function editList(list, track) {
  const input = el('input')
  input.placeholder = 'Playlist name'
  input.maxLength = 120
  input.value = list?.name || ''
  const choices = [[list ? 'Save name' : 'Create playlist', () => {
    const name = input.value.trim()
    if (!name) return notice('Please enter a name.')
    if (list) list.name = name
    else {
      list = { name, tracks: track ? [track.id] : [] }
      state.playlists.push(list)
    }
    save()
    if (track) { render(); notice('Added to ' + name) }
    else navigate('Playlist', list)
  }]]
  if (list) choices.push(['Delete playlist', () => {
    popup('Delete ' + list.name + '?', el('p', 'Your media files will stay in place.'), [['Delete', () => {
      state.playlists.splice(state.playlists.indexOf(list), 1)
      save()
      navigate('Library')
    }]])
  }])
  popup(list ? 'Edit playlist' : 'New playlist', input, choices)
  input.onkeydown = event => { if (event.key === 'Enter') dialog.querySelector('button').click() }
  input.focus()
}
function trackMenu(track, slot) {
  const choices = [['Add to queue', () => {
    queue.push(track)
    render()
    notice('Added to queue')
  }], ['Add to new playlist', () => editList(null, track)]]
  if (view === 'Playlist') choices.unshift(['Remove from playlist', () => {
    group.tracks.splice(slot, 1)
    save()
    render()
  }])
  for (const list of state.playlists) choices.push(['Add to ' + list.name, () => {
    list.tracks.push(track.id)
    save()
    render()
    notice('Added to ' + list.name)
  }])
  popup(track.title, el('p', track.id), choices)
}
function albums() {
  const tagged = new Map()
  for (const t of tracks) {
    if (!t.album) continue
    const name = [t.album, t.albumArtist].filter(Boolean).join(' · ')
    if (!tagged.has(name)) tagged.set(name, [])
    tagged.get(name).push(t)
  }
  return [...state.albums, ...Array.from(tagged, ([name, items]) => ({
    name, tracks: items.sort((a, b) => a.disc - b.disc || a.number - b.number).map(t => t.id)
  }))]
}
function render() {
  $('welcome').hidden = !!key
  $('search').disabled = !key
  $('heading').hidden = !key
  for (const id of ['new', 'restore']) $(id).disabled = !key
  for (const id of ['youtube', 'phone', 'rescan']) $(id).disabled = !key || busy && !$('transfer').hidden
  $('views').replaceChildren()
  $('lists').replaceChildren()
  for (const [name, glyph] of Object.entries(views)) {
    const b = button(glyph, name, () => navigate(name), name)
    b.classList.toggle('on', view === name || (name === 'Albums' && view === 'Album'))
    b.disabled = !key
    $('views').append(b)
  }
  for (const list of state.playlists || []) {
    const b = button('list', list.name, () => navigate('Playlist', list), list.name)
    b.classList.toggle('on', group === list)
    $('lists').append(b)
  }
  if (!key) return
  const results = $('results')
  results.replaceChildren()
  $('title').textContent = group?.name || view
  $('edit').hidden = view !== 'Playlist'
  $('playAll').hidden = view === 'Albums'
  const query = $('search').value.trim().toLowerCase()
  visible = []
  if (view === 'Albums') {
    const groups = albums().filter(a => a.name.toLowerCase().includes(query))
    $('count').textContent = groups.length + ' albums'
    for (const album of groups) {
      const b = button('disc', album.name, () => navigate('Album', album), album.name)
      b.append(el('small', album.tracks.length.toString()))
      results.append(b)
    }
    if (!groups.length) results.append(el('p', query ? 'No matching albums.' : 'Album tags and imported albums will appear here.'))
    return
  }
  const source = group ? group.tracks.map(id => index.get(id)) : view === 'Queue' ? queue : tracks
  source.forEach((t, slot) => {
    if (!t || (view === 'Favorites' && !favorites.has(t.id)) ||
        (view === 'Audio' && t.video) || (view === 'Videos' && !t.video)) return
    if (query && ![t.title, t.artist, t.album, t.id].join(' ').toLowerCase().includes(query)) return
    visible.push({ track: t, slot })
  })
  $('count').textContent = visible.length + (visible.length === 1 ? ' track' : ' tracks')
  $('playAll').disabled = !visible.length
  if (!visible.length) {
    const hints = {
      Library: 'No supported media here. Add files and rescan, or choose a different folder.',
      Favorites: 'Select the heart beside a track to save it here.',
      Playlist: 'Open the ••• menu beside a track to add it to this playlist.',
      Queue: 'Play a track or use its ••• menu to add it to the queue.'
    }
    results.append(el('p', query ? 'No matches in this view.' : hints[view] || 'No tracks here yet.'))
  }
  function page(start) {
    const end = Math.min(start + 200, visible.length)
    for (let i = start; i < end; i++) {
      const { track: t, slot } = visible[i]
      const row = el('div')
      row.className = 'row'
      row.classList.toggle('active', current === t)
      const play = button(t.video ? 'video' : 'music', 'Play ' + t.title, () => begin(i))
      const label = el('div')
      label.append(el('b', t.title), el('span', t.artist || t.id))
      play.append(label)
      const heart = button('heart', favorites.has(t.id) ? 'Remove favorite' : 'Favorite', () => {
        if (favorites.has(t.id)) favorites.delete(t.id)
        else favorites.add(t.id)
        save()
        render()
      })
      heart.classList.toggle('on', favorites.has(t.id))
      row.append(play, el('span', t.album), el('time', t.duration ? clock(t.duration) : '—'),
        heart, button('more', 'Track options', () => trackMenu(t, slot)))
      results.append(row)
    }
    if (end < visible.length) {
      const more = button('down', 'Show more', () => { more.remove(); page(end) }, 'Show more')
      results.append(more)
    }
  }
  page(0)
}

function clock(value) {
  const seconds = Math.floor(Number.isFinite(value) ? value : 0)
  return Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0')
}
function begin(i) {
  if (!visible[i]) return
  if (view === 'Queue') return playAt(visible[i].slot)
  queue = visible.map(entry => entry.track)
  playAt(i)
}
function playAt(i) {
  if (!queue[i]) return
  position = i
  current = queue[i]
  media.src = current.url
  $('screen').hidden = !current.video
  media.play().catch(playError)
  render()
  updatePlayer()
}
function playError(err) {
  if (err.name !== 'AbortError') notice('Cannot play this file. Check the file location and codec.')
}
function advance(step) {
  if (!queue.length) return begin(0)
  let next = position + step
  if (step === 1 && $('shuffle').classList.contains('on') && queue.length > 1 && position >= 0) {
    next = (position + 1 + Math.floor(Math.random() * (queue.length - 1))) % queue.length
  }
  playAt((next + queue.length) % queue.length)
}
function toggle() {
  if (!current) return advance(1)
  if (media.paused) media.play().catch(playError)
  else media.pause()
}
function updateTime() {
  $('seek').value = media.duration ? 1000 * media.currentTime / media.duration : 0
  $('elapsed').textContent = clock(media.currentTime)
  $('length').textContent = clock(media.duration)
}
function updatePlayer() {
  icon($('play'), media.paused ? 'play' : 'pause', media.paused ? 'Play' : 'Pause')
  $('now').textContent = current?.title || 'Nothing playing'
  $('artist').textContent = current?.artist || ''
  $('art').disabled = !current?.video
  icon($('art'), current?.video ? 'video' : 'music')
  updateTime()
}
media.onplay = media.onpause = media.ondurationchange = updatePlayer
media.ontimeupdate = updateTime
media.onended = () => {
  if (position + 1 < queue.length || $('repeat').classList.contains('on') ||
      ($('shuffle').classList.contains('on') && queue.length > 1)) advance(1)
  else updatePlayer()
}
media.onloadedmetadata = () => { if (!media.videoWidth) $('screen').hidden = true }
$('seek').oninput = () => {
  if (Number.isFinite(media.duration)) media.currentTime = media.duration * $('seek').value / 1000
}
$('volume').oninput = () => {
  media.volume = $('volume').value / 100
  media.muted = false
}
$('volume').oninput()
$('mute').onclick = () => {
  media.muted = !media.muted
  icon($('mute'), media.muted ? 'mute' : 'volume', media.muted ? 'Unmute' : 'Mute')
}
$('play').onclick = toggle
$('playAll').onclick = () => begin(0)
$('next').onclick = () => advance(1)
$('prev').onclick = () => advance(-1)
for (const id of ['repeat', 'shuffle']) $(id).onclick = () => {
  $(id).setAttribute('aria-pressed', $(id).classList.toggle('on'))
}
$('art').onclick = () => { $('screen').hidden = false }
$('hide').onclick = () => { $('screen').hidden = true }
document.onkeydown = e => {
  if (dialog.open) return
  if (e.key === 'Escape') $('screen').hidden = true
  if (e.code === 'Space' && !e.target.closest('input,button')) {
    e.preventDefault()
    toggle()
  }
}
$('search').oninput = () => { $('scroll').scrollTop = 0; render() }
$('new').onclick = () => editList()
$('edit').onclick = () => editList(group)
$('start').onclick = $('folder').onclick = () => openFolder(true)
$('rescan').onclick = () => openFolder(false)
$('about').onclick = async () => popup('Freeofy Desktop', el('p',
  'Version ' + await freeofy.version() + ' · AGPL-3.0-only. YouTube requests use your installed yt-dlp. Optional phone sync shares media and favorites over your local network. Source opens in your browser.'),
  [['View source', freeofy.source], ['Read license', freeofy.license]])
$('restore').onclick = async () => {
  if (busy) return
  try {
    const data = await freeofy.restore()
    if (!data) return
    if (!data.matched) return notice('No matching files. Choose the root of the copied Android library.')
    popup('Import Android backup?', el('p', data.matched + ' of ' + data.total +
      ' tracks matched by path. Apply saved titles and favorites, and add ' + data.playlists.length +
      ' playlists and ' + data.albums.length + ' albums as new copies?'), [['Import', () => {
      data.favorites.forEach(id => favorites.add(id))
      state.labels = [...new Map([...state.labels, ...data.labels])]
      state.albums = state.albums.concat(data.albums)
      state.playlists = state.playlists.concat(data.playlists)
      applyLabels()
      save()
      navigate('Library')
    }]])
  } catch { notice('Choose a Freeofy version 1 JSON backup up to 16 MB.') }
}
let phoneStatus = ''
freeofy.onProgress(message => { $('progress').textContent = message })
$('cancel').onclick = () => freeofy.cancel()
async function transfer(data, automatic = false) {
  if (busy || !key) return
  busy = true
  $('transfer').hidden = false
  $('progress').textContent = data.mode === 'phone' ? 'Checking phone…' : 'Contacting YouTube…'
  for (const id of ['youtube', 'phone', 'rescan', 'folder']) $(id).disabled = true
  const before = new Set(favorites)
  try {
    if (data.mode === 'phone') Object.assign(data, { favorites: [...before], baseline: state.syncedFavorites || [] })
    const result = await freeofy.transfer(data)
    if (data.mode === 'phone') phoneStatus = result.error || result.message
    if (result.error) {
      if (!automatic) notice(result.error)
      return
    }
    if (result.results) return youtubeDialog(data.query, result.results)
    for (const track of result.added || []) {
      index.set(track.id, track)
      tracks.push(track)
    }
    if (result.next) {
      for (const [id, on] of result.changes) {
        if (before.has(id) !== favorites.has(id)) continue
        if (on) favorites.add(id)
        else favorites.delete(id)
      }
      state.syncedFavorites = result.next
      state.labels = [...new Map([...state.labels, ...result.labels])]
      applyLabels()
      save()
    }
    if (result.added?.length || result.changes?.length) {
      tracks.sort((a, b) => a.title.localeCompare(b.title, undefined, { numeric: true }))
      render()
    }
    if (!automatic || result.received || result.sent) notice(result.message)
  } catch { notice('Transfer interrupted. Check storage and try again.') }
  finally {
    busy = false
    $('transfer').hidden = true
    for (const id of ['youtube', 'phone', 'rescan', 'folder']) $(id).disabled = false
  }
}
function field(name, value, length) {
  const input = el('input')
  input.placeholder = name
  input.setAttribute('aria-label', name)
  input.value = value || ''
  input.maxLength = length
  return input
}
function youtubeDialog(query = '', results) {
  const body = el('div')
  const input = field('Keywords or YouTube video link', query, 500)
  const search = button('search', 'Search YouTube', () => start('search'), 'Search YouTube')
  search.className = 'primary'
  function start(mode, id) {
    dialog.close()
    transfer({ query: id ? 'https://youtu.be/' + id : input.value.trim(), mode })
  }
  function formats(id) {
    const row = el('div')
    row.className = 'actions'
    for (const [mode, name] of [['audio', 'Save audio'], ['video', 'Save video']]) {
      row.append(button('download', name, () => start(mode, id), name))
    }
    return row
  }
  const direct = formats()
  input.oninput = () => {
    direct.hidden = !input.value.trim().startsWith('https://')
    search.disabled = !input.value.trim()
  }
  input.oninput()
  input.onkeydown = event => { if (event.key === 'Enter') search.click() }
  body.append(input, search, direct, el('p', 'Requires yt-dlp and Deno or Node.js. Only save media you’re authorized to download.'))
  if (results && !results.length) body.append(el('p', 'No videos found. Try another search.'))
  for (const hit of results || []) {
    const row = el('div')
    row.className = 'hit'
    row.append(el('strong', hit.title), el('p', [hit.channel, hit.duration && clock(hit.duration)].filter(Boolean).join(' · ')), formats(hit.id))
    body.append(row)
  }
  popup('YouTube', body, [])
  dialog.classList.add('wide')
  dialog.scrollTop = 0
  input.focus()
}
$('youtube').onclick = () => youtubeDialog($('search').value)
$('phone').onclick = async () => {
  const saved = await freeofy.phoneState()
  const body = el('div')
  const choices = []
  if (saved.other || saved.error) body.append(el('p', saved.error || 'Paired with another library. Select it to resume.'))
  else {
    const host = field('Phone IPv4 address', saved.host, 15)
    const code = field('Eight-digit pairing code', '', 8)
    code.inputMode = 'numeric'
    body.append(el('p', saved.host ? phoneStatus || (saved.auto ? 'Automatic sync is on.' : 'Review your first sync.') :
      'On the same Wi-Fi, open Freeofy on Android and choose Settings → Pair desktop. Enter the address and code shown there.'), host)
    if (!saved.host) body.append(code)
    if (!saved.persistent) body.append(el('p', 'No secure keyring available. Pairing will last only for this session.'))
    body.append(el('p', 'While both apps are open, missing files copy both ways and favorites stay in sync. Playlists and albums stay local.'))
    choices.push([saved.host ? 'Sync now' : 'Pair phone', () => transfer({ mode: 'phone', host: host.value.trim(), code: code.value.trim() })])
  }
  if (saved.host || saved.other || saved.error) choices.push(['Forget phone', async () => {
    if (await freeofy.forget()) {
      delete state.syncedFavorites
      phoneStatus = ''
      save()
      notice('Forgot phone. Choose Unlink desktop on Android before pairing again.')
    }
  }])
  popup('Phone sync', body, choices)
}
async function automaticSync() {
  if (busy || !key || dialog.open) return
  const saved = await freeofy.phoneState()
  if (saved.auto && !busy && !dialog.open) await transfer({ mode: 'phone' }, true)
}
setInterval(automaticSync, 45000)
render()
updatePlayer()
openFolder(false)
