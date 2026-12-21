// SPDX-License-Identifier: AGPL-3.0-only
'use strict'

function preview(file) {
  if (!file.records) return file
  const c = file.columns
  const selected = Object.values(c).filter(i => i !== -1)
  if (c.title < 0 || c.artist < 0 || new Set(selected).size !== selected.length) {
    return { issue: 'Choose separate title and artist columns. Use each column only once.' }
  }
  const rows = [], reasons = new Map()
  file.records.forEach((data, i) => {
    const title = data[c.title], artist = data[c.artist]
    const issue = data.length !== file.headers.length ? 'wrong column count' : !title ? 'missing title' :
      !artist ? 'missing artist' : title.length > 1024 || artist.length > 1024 ? 'title or artist too long' : null
    if (issue) { reasons.set(issue, 1 + (reasons.get(issue) || 0)); return }
    const position = data[c.position]
    rows.push({ title, artist, external: data[file.uri], album: data[c.album] || '',
      albumArtist: data[file.albumArtist] || '', disc: albumNumber(data[file.disc]), number: albumNumber(data[file.number]),
      position: /^\d+$/.test(position) ? Number(position) : i,
      playlist: c.playlist < 0 && file.filename ? file.name.replace(/\.[^.]+$/, '') : data[c.playlist] || '',
      albums: file.albums, link: file.link })
  })
  return { rows, skipped: file.records.length - rows.length, reasons, issue: !rows.length && 'No usable rows.' }
}

const songName = row => [row.title, row.artist].map(value =>
  (value || '').normalize('NFKC').toLowerCase().trim().replace(/\s+/g, ' ')).join('\x1f')
function identity(row) {
  const id = /^(?:spotify:track:|https:\/\/open\.spotify\.com\/(?:intl-[a-z-]+\/)?track\/)([a-zA-Z0-9]{22})(?:[/?#].*)?$/.exec(row.external)
  return id ? 'spotify:' + id[1] : row.external?.startsWith('apple:') ? row.external : null
}
function distinct(rows) {
  const known = new Map(), groups = new Map()
  for (const row of rows) {
    const id = identity(row), name = songName(row)
    if (id) known.set(name, known.has(name) && known.get(name) !== id ? null : id)
  }
  for (const row of rows) {
    const name = songName(row), id = identity(row) || known.get(name) || name
    if (!groups.has(id)) groups.set(id, { id, rows: [] })
    groups.get(id).rows.push(row)
  }
  return [...groups.values()]
}

function counts(rows) {
  const songs = distinct(rows).length
  const lists = new Set(rows.map(row => row.playlist).filter(Boolean)).size
  return songs + ' distinct song' + (songs === 1 ? '' : 's') + ' · ' + lists + ' playlist' + (lists === 1 ? '' : 's')
}
async function reviewImport() {
  if (busy || running) return notice('Pause or finish the current transfer first.')
  if (batch?.jobs.some(job => !job.saved)) {
    navigate('Downloads')
    return notice('Finish or dismiss the previous import before selecting another.')
  }
  busy = true
  let files
  try {
    notice('Reading files locally…', true)
    files = await freeofy.migrate()
    notice('')
    if (!files) return
  } catch { return notice('Could not read the export. Check its format and size.') }
  finally { busy = false; updateOnline() }

  function draw() {
    const scroll = dialog.scrollTop
    const body = el('div')
    const rows = []
    const summary = el('p')
    body.append(summary, el('p', 'New songs without playlists go to Favorites. For each missing song, Freeofy sends the title and artist to YouTube and saves the first result as audio. This uses network data and disk space. Only import authorized music.'))
    for (const [source, file] of files.entries()) {
      const box = panel(file.name)
      const result = preview(file)
      const songs = result.rows || []
      if (!result.issue) {
        for (const row of songs) rows.push({ ...row, source })
        box.append(el('p', counts(songs) + ' · ' + result.skipped + ' skipped'))
      } else box.append(el('p', 'Excluded · ' + result.issue))
      if (result.skipped && !result.reasons) box.append(el('p', 'Skipped unsupported records or missing titles and artists.'))
      for (const [reason, n] of result.reasons || []) box.append(el('p', n + ' × ' + reason))
      if (file.columns) {
        const map = el('details')
        map.open = file.expanded ?? !!result.issue
        map.append(el('summary', 'Map columns'))
        for (const field of Object.keys(file.columns)) {
          const line = el('label', field[0].toUpperCase() + field.slice(1))
          line.className = 'option'
          const select = el('select')
          select.append(new Option('None', -1))
          file.headers.forEach((name, i) => select.append(new Option((i + 1) + ' · ' + name.slice(0, 60), i)))
          select.value = file.columns[field]
          select.onchange = () => {
            file.columns[field] = Number(select.value)
            file.expanded = true
            if (field === 'album') file.albums = file.link = false
            draw()
          }
          line.append(select)
          map.append(line)
        }
        file.headers.forEach((h, i) => map.append(el('p', (i + 1) + ' · ' + h + ' — ' +
          file.records.slice(0, 3).map(r => r[i]?.slice(0, 120)).join(' / '))))
        box.append(map)
        if (file.columns.playlist < 0) box.append(switchRow('Also create playlist “' + file.name.replace(/\.[^.]+$/, '') + '”',
          !!file.filename, on => { file.filename = on; draw() }))
        if (songs.some(r => r.album)) {
          box.append(switchRow('Create albums from this file', !!file.albums, on => { file.albums = on; draw() }))
          if (file.albums) box.append(switchRow('Also link matching saved songs', !!file.link, on => { file.link = on; draw() }))
        } else box.append(el('p', 'Map a column containing album names to create albums.'))
      }
      if (songs.length) box.append(el('strong', 'Sample rows'))
      for (const row of songs.slice(0, 3)) box.append(el('p', [row.title, row.artist, row.albums && row.album,
        row.playlist || 'Favorites'].filter(Boolean).join(' · ')))
      body.append(box)
    }
    summary.textContent = counts(rows)
    popup('Review import', body, rows.length ? [['Start import', () => startBatch(distinct(rows))]] : [])
    dialog.querySelector('button').classList.toggle('primary', !!rows.length)
    dialog.classList.add('review')
    dialog.scrollTop = scroll
  }
  draw()
}

let batch, running = false, pauseRequested = false, storeReady
function database() {
  if (!storeReady) storeReady = new Promise((resolve, reject) => {
    const request = indexedDB.open('freeofy-imports', 1)
    request.onupgradeneeded = () => request.result.createObjectStore('batches')
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
  })
  return storeReady
}
async function persistBatch() {
  const db = await database()
  await new Promise((resolve, reject) => {
    const tx = db.transaction('batches', 'readwrite')
    const store = tx.objectStore('batches')
    if (batch) store.put(batch, key)
    else store.delete(key)
    tx.oncomplete = resolve
    tx.onabort = () => reject(tx.error)
  })
}
async function loadBatch() {
  batch = undefined
  try {
    const db = await database()
    batch = await new Promise((resolve, reject) => {
      const request = db.transaction('batches').objectStore('batches').get(key)
      request.onsuccess = () => resolve(request.result)
      request.onerror = () => reject(request.error)
    })
    if (batch) notice('Open Downloads to resume your import.')
  } catch { notice('The import queue is unavailable.') }
}

async function startBatch(jobs) {
  const matches = new Map(), sources = new Map(state.imports)
  for (const track of tracks) {
    if (track.video) continue
    const name = songName(track)
    matches.set(name, matches.has(name) ? null : track.id)
  }
  for (const job of jobs) {
    const saved = sources.get(job.id)
    job.saved = index.has(saved) ? saved : matches.get(songName(job.rows[0]))
    job.existing = !!job.saved
  }
  batch = { jobs, id: crypto.randomUUID() }
  navigate('Downloads')
  await runBatch()
}

function albumNumber(value) {
  const n = Number(String(value).split('/')[0])
  return Number.isSafeInteger(n) && n > 0 ? n : 0
}
function albumSequence(a, b) {
  return (a.disc || 1) - (b.disc || 1) || (a.number || Infinity) - (b.number || Infinity) || 0
}

// A song can occur in a mix before its full album. Prefer the complete
// playlist with the smallest span, leaving tied, conflicting orders alone.
function csvAlbumOrder(items) {
  const tracks = new Map(), lists = new Map()
  for (const item of items) {
    if (!tracks.has(item.track)) tracks.set(item.track, item)
    const key = JSON.stringify([item.source, item.playlist])
    if (!lists.has(key)) lists.set(key, [])
    lists.get(key).push(item)
  }
  let best = Infinity, order
  for (const list of lists.values()) {
    const unique = new Map()
    for (const row of list.sort((a, b) => a.position - b.position)) {
      if (!unique.has(row.track)) unique.set(row.track, row.position)
    }
    if (unique.size !== tracks.size) continue
    const ids = [...unique.keys()]
    const span = unique.get(ids.at(-1)) - unique.get(ids[0])
    if (span < best) { order = ids; best = span }
    else if (span === best && order?.some((id, i) => id !== ids[i])) order = undefined
  }
  return (order || [...tracks.keys()]).sort((a, b) => albumSequence(tracks.get(a), tracks.get(b)))
}

function repairImportedAlbums() {
  if (state.albumOrderFixed) return
  const byTrack = new Map()
  function remember(track, row) {
    if (!byTrack.has(track)) byTrack.set(track, [])
    byTrack.get(track).push({ ...row, track })
  }
  for (const list of state.playlists) {
    if (!list.batch || list.edited || list.batch === batch?.id) continue
    list.tracks.forEach((track, position) => remember(track, {
      batch: list.batch, playlist: list.name, position, number: index.get(track)?.number, disc: index.get(track)?.disc
    }))
  }
  for (const job of batch?.jobs || []) {
    if (job.saved) for (const row of job.rows) {
      if (row.albums && (!job.existing || row.link)) remember(job.saved, { ...row, batch: batch.id })
    }
  }
  for (const album of state.albums) {
    if (!album.batch || album.edited) continue
    const items = album.tracks.flatMap(id => byTrack.get(id) || []).filter(row =>
      row.batch === album.batch && (!row.album || album.origin === JSON.stringify([row.album, row.albumArtist || row.artist])))
    if (new Set(items.map(row => row.track)).size === album.tracks.length) album.tracks = csvAlbumOrder(items)
  }
  state.albumOrderFixed = true
  save()
}

// Rebuild only lists owned by this import. Keep repeated playlist rows in
// position order, even if an earlier download completes on a later retry.
function applyBatch() {
  const playlists = new Map(), albums = new Map(), sources = new Map(state.imports)
  const labels = new Map(state.labels)
  function append(map, id, name, artist, item) {
    if (!map.has(id)) map.set(id, { id, name, artist, items: [] })
    map.get(id).items.push(item)
  }
  for (const job of batch.jobs) {
    if (!job.saved) continue
    const track = job.saved
    sources.set(job.id, track)
    if (!job.existing) {
      const { title, artist, album, albumArtist, number, disc } = job.rows.find(row => row.album) || job.rows[0]
      labels.set(track, { title, artist, album, albumArtist, number, disc, migrated: true })
    }
    for (const row of job.rows) {
      if (row.playlist) append(playlists, row.playlist, row.playlist, '', { track, position: row.position })
      else if (!job.applied) favorites.add(track)
      if (row.albums && row.album && (!job.existing || row.link)) {
        const artist = row.albumArtist || row.artist
        append(albums, JSON.stringify([row.album, artist]), row.album, artist, { track, disc: row.disc, number: row.number,
          source: row.source, playlist: row.playlist, position: row.position })
      }
    }
    job.applied = true
  }
  for (const [groups, lists] of [[playlists, state.playlists], [albums, state.albums]]) {
    for (const group of groups.values()) {
      const album = groups === albums
      const items = album ? csvAlbumOrder(group.items) :
        group.items.sort((a, b) => a.position - b.position).map(item => item.track)
      const original = lists.find(g => g.batch === batch.id && g.origin === group.id)
      if (original) {
        if (!original.edited) original.tracks = items
      } else if (!lists.some(g => g.name === group.name && JSON.stringify(g.tracks) === JSON.stringify(items))) {
        lists.push({ name: group.name, artist: group.artist, tracks: items, batch: batch.id, origin: group.id })
      }
    }
  }
  state.imports = [...sources]
  state.labels = [...labels]
  applyLabels()
  save()
}

function drawBatch() {
  const box = $('batch')
  box.replaceChildren()
  if (!batch) return
  const total = batch.jobs.length
  const done = batch.jobs.filter(job => job.saved).length
  const failed = batch.jobs.filter(job => job.error)
  const card = panel('Music import', 'import')
  card.append(el('p', done + ' of ' + total + ' saved · ' + failed.length + ' failed'))
  const progress = el('progress')
  progress.max = total
  progress.value = done
  card.append(progress)
  if (batch.message) card.append(el('p', batch.message))
  if (failed.length) card.append(el('p', failed[0].rows[0].title + ' · ' + failed[0].error))
  if (running) card.append(button('pause', 'Pause import', pauseBatch, 'Pause import'))
  else {
    if (done < total) card.append(button('play', 'Resume import', runBatch, failed.length ? 'Resume and retry failed' : 'Resume import'))
    card.append(button(null, null, () => {
      const clear = async () => { batch = undefined; drawBatch(); await persistBatch() }
      if (done === total) clear()
      else popup('Dismiss import?', el('p', 'Pending rows will be removed. Saved songs and lists stay in place.'), [['Dismiss', clear]])
    }, 'Dismiss'))
  }
  box.append(card)
}
function pauseBatch() {
  pauseRequested = true
  freeofy.cancel()
}
async function runBatch() {
  if (busy || running || !batch) return
  running = busy = true
  pauseRequested = false
  batch.message = ''
  $('transfer').hidden = false
  $('folder').disabled = true
  updateOnline()
  try {
    await persistBatch()
    applyBatch()
    render()
    for (const job of batch.jobs) {
      if (pauseRequested) break
      if (job.saved) continue
      const { title, artist } = job.rows[0]
      const query = (title + ' ' + artist).replace(/\s+/g, ' ').trim()
      $('progress').textContent = 'Finding ' + title + '…'
      delete job.error
      const result = await freeofy.transfer({ mode: 'import', query, wifiOnly, migration: true })
      if (result.saved) {
        job.saved = result.saved
        for (const t of result.added) { index.set(t.id, t); tracks.push(t) }
        recordAdded()
        state.downloads = [job.saved, ...(state.downloads || []).filter(id => id !== job.saved)]
        applyBatch()
      } else if (result.blocked || /disk space|write access/.test(result.error)) {
        batch.message = result.error
        break
      } else if (!pauseRequested) job.error = result.error
      await persistBatch()
      if (result.saved) render()
      else drawBatch()
    }
    await persistBatch()
  } catch { batch.message = 'Import interrupted. Check storage and resume from Downloads.' }
  finally {
    running = busy = false
    $('transfer').hidden = true
    $('folder').disabled = false
    updateOnline()
    render()
  }
}
