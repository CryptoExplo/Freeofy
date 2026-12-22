// SPDX-License-Identifier: AGPL-3.0-only
'use strict'
const $ = id => document.getElementById(id)
const media = $('media')
const dialog = $('dialog')
const icons = {
  home: 'M3 10 12 3l9 7v11h-6v-7H9v7H3Z', up: 'M5 15l7-7 7 7',
  settings: 'M4 6h6m4 0h6M4 12h10m4 0h2M4 18h2m4 0h10M10 4v4h4V4zM14 10v4h4v-4zM6 16v4h4v-4Z',
  source: 'M7 7l-5 5 5 5M17 7l5 5-5 5M14 4l-4 16',
  restore: 'M3 4v6h6M3 10a9 9 0 1 1 1 7M12 7v5l3 2',
  palette: 'M13 21a9 9 0 1 1 8-9q0 3-4 3h-3q-3 0-1 3t0 3M7 12h.5M9 8h.5M14 7h.5M17 11h.5',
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
  dialog.classList.remove('wide', 'review')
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

let key, tracks = [], index = new Map(), view = 'Home', group, visible = []
let state = {}, favorites = new Set(), current, queue = [], position = -1
const shuffleHistory = [], requested = new Set()
// Legacy favorite baselines only apply to a remembered phone.
for (const id of Object.keys(localStorage).filter(id => /^[a-f0-9]{64}$/.test(id))) {
  try {
    const old = JSON.parse(localStorage.getItem(id))
    if (old?.syncedFavorites) {
      delete old.syncedFavorites
      localStorage.setItem(id, JSON.stringify(old))
    }
  } catch { /* Leave unreadable libraries untouched. */ }
}
let busy = false
const views = { Audio: 'music', Videos: 'video', Favorites: 'heart', Albums: 'disc' }
function recordAdded() {
  const ordered = new Set(state.added)
  for (const t of tracks) ordered.add(t.id)
  if (ordered.size !== state.added?.length) {
    state.added = [...ordered]
    save()
  }
}
function sortedTracks() {
  const order = new Map(state.added.map((id, i) => [id, i]))
  const compare = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' }).compare
  const sorted = [...tracks].sort((a, b) => {
    if (look.sort === 2) return order.get(a.id) - order.get(b.id)
    if (look.sort === 3) {
      const album = Number(!a.album) - Number(!b.album) || compare(a.album || '', b.album || '')
      if (album) return album
    }
    return (look.sort && compare(a.artist || '', b.artist || '')) || compare(a.title, b.title)
  })
  return look.order ? sorted.reverse() : sorted
}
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
  if (busy) return notice('Wait for the current transfer to finish.')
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
    requested.clear()
    queue = []
    shuffleHistory.length = 0
    position = -1
    if (key !== data.key) {
      $('keywords').value = ''
      $('hits').replaceChildren()
      phoneStatus = ''
    }
    key = data.key
    tracks = data.tracks
    state = JSON.parse(localStorage.getItem(key)) || { playlists: [], albums: [], labels: [] }
    favorites = new Set(state.favorites)
    index = new Map(tracks.map((track, i) => {
      track.url = '/media/' + data.generation + '/' + i
      return [track.id, track]
    }))
    applyLabels()
    recordAdded()
    locationName = data.location
    await loadBatch()
    repairImportedAlbums()
    $('folderName').textContent = data.folder
    $('folder').title = 'Change library folder'
    navigate(view === 'Settings' ? 'Settings' : 'Home')
    updatePlayer()
    if (data.skipped) notice('Skipped ' + data.skipped + ' unreadable folders.')
  } catch { notice('Could not read the folder. Reconnect the drive or choose another folder.') }
  finally { busy = false }
}
function applyLabels() {
  for (const [id, labels] of state.labels) {
    const track = index.get(id)
    if (track) for (const field of ['title', 'artist', 'album', 'albumArtist', 'number', 'disc']) {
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
    if (list) { list.name = name; list.edited = true }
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
function toggleFavorite(track) {
  if (favorites.has(track.id)) favorites.delete(track.id)
  else favorites.add(track.id)
  save()
  render()
}
function trackMenu(track, slot) {
  const choices = slot === undefined ? [
    [favorites.has(track.id) ? 'Remove from Favorites' : 'Add to Favorites', () => toggleFavorite(track)],
    ['Add to new playlist', () => editList(null, track)]
  ] : [['Add to queue', () => {
    requested.add(queue.length)
    queue.push(track)
    render()
    notice('Added to queue')
  }], ['Add to new playlist', () => editList(null, track)]]
  if (slot !== undefined && view === 'Playlist') choices.unshift(['Remove from playlist', () => {
    group.edited = true
    group.tracks.splice(slot, 1)
    save()
    render()
  }])
  for (const list of state.playlists) choices.push(['Add to ' + list.name, () => {
    list.edited = true
    list.tracks.push(track.id)
    save()
    render()
    notice('Added to ' + list.name)
  }])
  popup(track.title, el('p', track.displayPath || track.id), choices)
}
function albums() {
  const tagged = new Map()
  const migrated = new Set(state.labels.filter(([, label]) => label.migrated).map(([id]) => id))
  for (const t of tracks) {
    if (!t.album || migrated.has(t.id)) continue
    const name = [t.album, t.albumArtist].filter(Boolean).join(' · ')
    if (!tagged.has(name)) tagged.set(name, [])
    tagged.get(name).push(t)
  }
  const explicit = new Set(state.albums.map(a => JSON.stringify([a.name, [...a.tracks].sort()])))
  return [...state.albums, ...Array.from(tagged, ([name, items]) => ({
    name, tracks: items.sort(albumSequence).map(t => t.id)
  })).filter(a => !explicit.has(JSON.stringify([a.name, [...a.tracks].sort()])))]
}

// Keep stable phone lists across repeated checks. If both sides change a list,
// preserve the edited desktop copy and import the new phone revision separately.
function importGroups(groups) {
  let changed = false
  for (const type of ['playlists', 'albums']) {
    const known = new Map(state[type].filter(g => g.source).map(g => [g.source, g]))
    for (const incoming of groups[type]) {
      const existing = known.get(incoming.source)
      if (existing?.revision === incoming.revision) continue
      if (existing && !existing.edited) {
        delete existing.labels
        Object.assign(existing, incoming)
      }
      else {
        if (existing) delete existing.source
        state[type].push(incoming)
      }
      changed = true
    }
  }
  return changed
}

function render() {
  const settings = view === 'Settings' || view === 'Appearance & layout'
  $('settings').classList.toggle('on', settings)
  $('preferences').hidden = !settings
  if (typeof paintUpdate === 'function') paintUpdate($('updateBanner'), true)
  $('home').classList.toggle('on', view === 'Home' || view === 'Library')
  $('library').disabled = !key
  $('batch').hidden = view !== 'Downloads'
  if (view === 'Downloads') drawBatch()
  $('youtube').disabled = !key
  $('welcome').hidden = !!key || settings
  $('search').disabled = !key
  $('heading').hidden = !key && !settings
  $('online').hidden = view !== 'Search YouTube'
  $('search').parentElement.hidden = settings || !$('online').hidden
  $('youtube').classList.toggle('on', view === 'Search YouTube')
  $('downloads').classList.toggle('on', view === 'Downloads')
  $('queueButton').classList.toggle('on', view === 'Queue')
  for (const id of ['new', 'restore', 'downloads', 'queueButton']) $(id).disabled = !key
  for (const id of ['phone', 'iphone', 'rescan']) $(id).disabled = !key || busy && !$('transfer').hidden
  $('views').replaceChildren()
  $('lists').replaceChildren()
  for (const [name, glyph] of Object.entries(views)) {
    const b = button(glyph, name, () => navigate(name), name)
    b.classList.toggle('on', view === name || (name === 'Albums' && view === 'Album'))
    b.disabled = !key
    $('views').append(b)
  }
  for (const list of state.playlists || []) {
    const b = button(null, null, () => navigate('Playlist', list), list.name)
    b.title = list.name
    b.prepend(collectionArt(list, 'list'))
    b.classList.toggle('on', group === list)
    $('lists').append(b)
  }
  const results = $('results')
  results.replaceChildren()
  results.classList.toggle('tiles', !group && ['Audio', 'Videos', 'Library', 'Home', 'Favorites'].includes(view))
  visible = []
  if (!key && !settings) return
  $('title').textContent = group?.name || view
  $('edit').hidden = view !== 'Playlist'
  $('playAll').hidden = settings || view === 'Albums' || view === 'Search YouTube'
  $('back').hidden = view !== 'Appearance & layout'
  if (settings) {
    $('count').textContent = view === 'Settings' ? 'Freeofy Desktop' : 'Settings'
    drawSettings()
    return
  }
  const query = $('search').value.trim().toLowerCase()
  if (view === 'Search YouTube') {
    $('count').textContent = 'Online'
    return
  }
  if (view === 'Albums') {
    const groups = albums().filter(a => a.name.toLowerCase().includes(query))
    $('count').textContent = groups.length + ' albums'
    for (const album of groups) {
      const b = button(null, null, () => navigate('Album', album), album.name)
      b.title = album.name
      b.prepend(collectionArt(album, 'disc'))
      b.append(el('small', album.tracks.length.toString()))
      results.append(b)
    }
    if (!groups.length) results.append(el('p', query ? 'No matching albums.' : 'Album tags and imported albums will appear here.'))
    return
  }
  const source = group ? group.tracks.map((id, slot) => {
    const track = index.get(id)
    const label = group.labels?.[slot]
    return track && label ? { ...track, title: label.title || track.title, artist: label.artist || track.artist, group, slot } : track
  }) : view === 'Queue' ? queue :
    view === 'Downloads' ? (state.downloads || []).map(id => index.get(id)) : sortedTracks()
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
      Downloads: 'Save audio or video from Search YouTube to see it here.',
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
      row.classList.toggle('active', current === t || !!t.group && current?.group === t.group && current.slot === t.slot)
      const play = button(null, null, () => begin(i))
      play.title = 'Play ' + t.title
      const label = el('div')
      label.append(el('b', (look.stars && favorites.has(t.id) ? '★ ' : '') + t.title))
      if (look.artist) label.append(el('span', t.artist || t.displayPath || t.id))
      play.append(artwork(t), label)
      const heart = button('heart', favorites.has(t.id) ? 'Remove favorite' : 'Favorite', () => toggleFavorite(t))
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
let coverVersion = 0
function collectionArt(list, glyph) {
  function* songs() {
    for (const id of new Set(list.tracks)) yield index.get(id)
  }
  return coverArt(songs(), glyph)
}
function artwork(track, style) {
  return coverArt([track], track?.video ? 'video' : 'music', style)
}
function coverArt(songs, glyph, style = 'artwork') {
  const art = el('div')
  art.className = style
  icon(art, glyph)
  const candidates = songs[Symbol.iterator]()
  const img = el('img')
  img.loading = 'lazy'
  img.alt = ''
  // Album covers follow playback order. Only request another if this one fails.
  function nextCover() {
    for (let item = candidates.next(); !item.done; item = candidates.next()) {
      const track = item.value
      if (!track?.url) continue
      img.src = track.url.replace('/media/', '/cover/') + '?v=' + coverVersion
      return
    }
    img.remove()
  }
  img.onerror = () => { if (img.isConnected) nextCover() }
  art.append(img)
  nextCover()
  return art
}
function nowPlaying(expanded = look.queue) {
  if (!current) return
  if (current.video) { $('screen').hidden = false; return }
  const body = el('div')
  body.id = 'playing'
  body.append(artwork(current, 'cover'), el('h2', current.title), el('p', current.artist))
  const controls = el('div')
  controls.className = 'chips'
  controls.append(button('prev', 'Previous', () => advance(-1)),
    button(media.paused ? 'play' : 'pause', media.paused ? 'Play' : 'Pause', toggle),
    button('next', 'Next', () => advance(1)))
  const list = el('details')
  list.open = expanded
  list.append(el('summary', 'Queue · ' + queue.length))
  function page(start) {
    for (let i = start; i < Math.min(start + 100, queue.length); i++) {
      const t = queue[i]
      const b = button(t.video ? 'video' : 'music', t.title, () => playAt(i), t.title)
      b.classList.toggle('on', i === position)
      list.append(b)
    }
    if (start + 100 < queue.length) {
      const more = button('down', 'Show more', () => { more.remove(); page(start + 100) }, 'Show more')
      list.append(more)
    }
  }
  page(0)
  body.append(controls, list)
  popup('Now Playing', body, [])
  dialog.classList.add('wide')
}
function begin(i) {
  if (!visible[i]) return
  if (view === 'Queue') return playAt(visible[i].slot)
  requested.clear()
  queue = visible.map(entry => entry.track)
  shuffleHistory.length = 0
  if (view === 'Album' && $('shuffle').classList.contains('on')) $('shuffle').click()
  playAt(i)
}
function playAt(i) {
  if (!queue[i]) return
  requested.delete(i)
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
  if ($('shuffle').classList.contains('on') && queue.length > 1 && position >= 0) {
    if (step < 0 && shuffleHistory.length) next = shuffleHistory.pop()
    if (step > 0) {
      shuffleHistory.push(position)
      if (shuffleHistory.length > 1000) shuffleHistory.shift()
      next = requested.values().next().value ??
        (position + 1 + Math.floor(Math.random() * (queue.length - 1))) % queue.length
    }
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
  $('saveTrack').disabled = $('art').disabled = $('details').disabled = !current
  $('art').title = current?.video ? 'Show video' : 'Now Playing'
  $('art').setAttribute('aria-label', $('art').title)
  $('art').replaceChildren(artwork(current))
  if (dialog.open && $('playing')) {
    const expanded = $('playing').querySelector('details').open
    dialog.close()
    nowPlaying(expanded)
  }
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
$('saveTrack').onclick = () => trackMenu(current)
$('play').onclick = toggle
$('playAll').onclick = () => begin(0)
$('next').onclick = () => advance(1)
$('prev').onclick = () => advance(-1)
for (const id of ['repeat', 'shuffle']) $(id).onclick = () => {
  if (id === 'shuffle') shuffleHistory.length = 0
  $(id).setAttribute('aria-pressed', $(id).classList.toggle('on'))
}
$('art').onclick = $('details').onclick = () => nowPlaying()
$('home').onclick = () => navigate('Home')
$('library').onclick = () => navigate(look.start ? 'Videos' : 'Audio')
$('back').onclick = $('settings').onclick = () => navigate('Settings')
$('hide').onclick = () => { $('screen').hidden = true }
document.onkeydown = e => {
  if (dialog.open) return
  if (e.key === 'Escape') $('screen').hidden = true
  if (e.code === 'Space' && !e.target.closest('input,button,select,summary')) {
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
  'Version ' + await freeofy.version() + ' · AGPL-3.0-only. Includes yt-dlp, Deno and FFmpeg with FFprobe (LGPLv3) for YouTube. Optional phone sync shares media, favorites, playlists and albums over your local network. Source opens in your browser.'),
  [['View source', freeofy.source], ['Read license', freeofy.license]])
$('restore').onclick = async () => {
  if (busy) return notice('Wait for the current transfer to finish.')
  busy = true
  $('folder').disabled = true
  try {
    notice('Matching backup to library files…', true)
    const data = await freeofy.restore()
    notice('')
    if (!data) return
    if (!data.matched && !data.playlists.length && !data.albums.length) return notice('No matching files. Choose the root of the copied library.')
    popup('Import Freeofy backup?', el('p', data.matched + ' of ' + data.total +
      ' tracks matched by path or file hash. Apply saved titles and favorites, and add ' + data.playlists.length +
      ' playlists and ' + data.albums.length + ' albums as new copies?'), [['Import', () => {
      data.favorites.forEach(id => favorites.add(id))
      state.labels = [...new Map([...state.labels, ...data.labels])]
      state.albums = state.albums.concat(data.albums)
      state.playlists = state.playlists.concat(data.playlists)
      applyLabels()
      save()
      navigate('Library')
    }]])
  } catch { notice('Check library access and choose a Freeofy version 1 JSON backup up to 16 MB.') }
  finally { busy = false; $('folder').disabled = false; updateOnline() }
}
let phoneStatus = ''
let waitingForScan = false
freeofy.onProgress(message => {
  $('progress').textContent = message
  if (waitingForScan && dialog.open) {
    waitingForScan = false
    dialog.close()
  }
})
$('cancel').onclick = () => running ? pauseBatch() : freeofy.cancel()
async function transfer(data, automatic = false, fromWeb = false) {
  if (busy || !key) return
  busy = true
  $('transfer').hidden = false
  $('progress').textContent = data.mode === 'phone' ? 'Checking phone…' : 'Contacting YouTube…'
  for (const id of ['phone', 'iphone', 'rescan', 'folder']) $(id).disabled = true
  updateOnline()
  const before = new Set(favorites)
  try {
    if (data.mode === 'phone') data.favorites = [...before]
    const result = await freeofy.transfer({ ...data, wifiOnly })
    if (data.mode === 'phone') phoneStatus = result.error || result.message
    if (result.error) {
      if (fromWeb) return result
      if (!automatic) notice(result.error)
      return
    }
    if (result.results) return fromWeb ? result : showHits(data.query, result.results)
    if (result.saved) {
      state.downloads = [result.saved, ...(state.downloads || []).filter(id => id !== result.saved)]
      save()
    }
    for (const track of result.added || []) {
      index.set(track.id, track)
      tracks.push(track)
    }
    const imported = result.groups && importGroups(result.groups)
    let relabeled = false
    if (result.next) {
      for (const [id, on] of result.changes) {
        if (before.has(id) !== favorites.has(id)) continue
        if (on) favorites.add(id)
        else favorites.delete(id)
      }
      const labels = new Map(state.labels)
      for (const [id, phone] of result.labels) {
        const prior = labels.get(id)
        if (prior && !prior.synced && (prior.title || prior.artist)) continue
        if (prior?.title === phone.title && prior?.artist === phone.artist) continue
        labels.set(id, { ...prior, ...phone, synced: true })
        relabeled = true
      }
      state.labels = [...labels]
      applyLabels()
      save()
    }
    if (result.coverCount || relabeled) {
      if (result.coverCount) coverVersion++
      updatePlayer()
    }
    if (result.added?.length || result.changes?.length || imported || result.saved || result.coverCount || relabeled) {
      recordAdded()
      render()
    }
    if (!automatic || imported || result.received || result.sent) notice(result.message)
    return result
  } catch { notice('Transfer interrupted. Check storage and try again.') }
  finally {
    busy = false
    $('transfer').hidden = true
    updateOnline()
    if (data.qr && dialog.open && dialog.querySelector('canvas')) dialog.close()
    for (const id of ['phone', 'iphone', 'rescan', 'folder']) $(id).disabled = false
    if (view === 'Settings' && data.mode === 'phone') drawSettings()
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
const keywords = $('keywords')
function formats(container, id) {
  for (const [mode, name] of [['audio', 'Save audio'], ['video', 'Save video']]) {
    container.append(button('download', name, () => transfer({
      query: id ? 'https://youtu.be/' + id : keywords.value.trim(), mode
    }), name))
  }
}
function updateOnline() {
  $('direct').hidden = !keywords.value.trim().startsWith('https://')
  $('submit').disabled = busy || !keywords.value.trim()
  document.querySelectorAll('.actions button').forEach(b => { b.disabled = busy })
}
function showHits(query, hits) {
  $('hits').replaceChildren(el('p', hits.length ? 'Results for “' + query + '”' : 'No videos found. Try another search.'))
  for (const hit of hits) {
    const row = el('div')
    row.className = 'hit'
    const description = el('div')
    description.append(el('strong', hit.title), el('p', [hit.channel, hit.duration && clock(hit.duration)].filter(Boolean).join(' · ')))
    const actions = el('div')
    actions.className = 'actions'
    formats(actions, hit.id)
    row.append(description, actions)
    $('hits').append(row)
  }
}
formats($('direct'))
keywords.oninput = updateOnline
keywords.onkeydown = event => { if (event.key === 'Enter') $('submit').click() }
$('submit').onclick = () => transfer({ mode: 'search', query: keywords.value.trim() })
$('youtube').onclick = () => {
  if ($('search').value) keywords.value = $('search').value
  navigate('Search YouTube')
  updateOnline()
  keywords.focus()
}
$('downloads').onclick = () => navigate('Downloads')
$('queueButton').onclick = () => {
  $('screen').hidden = true
  navigate('Queue')
}
function qrCanvas(grid) {
  const canvas = el('canvas')
  const scale = 5
  canvas.width = canvas.height = (grid.length + 8) * scale
  const ctx = canvas.getContext('2d')
  ctx.fillStyle = 'white'
  ctx.fillRect(0, 0, canvas.width, canvas.height)
  ctx.fillStyle = 'black'
  grid.forEach((row, y) => row.forEach((dark, x) => {
    if (dark) ctx.fillRect((x + 4) * scale, (y + 4) * scale, scale, scale)
  }))
  return canvas
}
freeofy.onQr(grid => {
  const canvas = qrCanvas(grid)
  const body = el('div')
  body.append(canvas, el('p', 'In Freeofy on Android, open Settings → Scan desktop QR code. Use the same Wi-Fi. This code expires in five minutes.'))
  waitingForScan = true
  popup('Pair your phone', body, [])
  dialog.addEventListener('close', () => {
    canvas.width = 0
    if (busy && waitingForScan) freeofy.cancel()
    waitingForScan = false
  }, { once: true })
})
$('phone').onclick = () => {
  const body = el('div')
  const host = field('Phone IPv4 address', '', 15)
  const code = field('Eight-digit pairing code', '', 8)
  code.inputMode = 'numeric'
  const qr = button('phone', 'Show QR code', () => {
    dialog.close()
    transfer({ mode: 'phone', qr: true })
  }, 'Show QR code')
  qr.className = 'primary'
  body.append(el('p', 'Use Android 0.1.20 or newer on the same Wi-Fi. Both devices disconnect and forget this pairing after one sync.'),
    qr, el('p', 'Or choose Pair desktop in Android Settings and enter the details below.'), host, code)
  popup('Phone sync', body, [['Pair phone', () => transfer({ mode: 'phone', host: host.value.trim(), code: code.value.trim() })]])
  dialog.addEventListener('close', () => { host.value = code.value = '' }, { once: true })
}
applyLook()
render()
updatePlayer()
openFolder(false)
