// SPDX-License-Identifier: AGPL-3.0-only
const fs = require('node:fs/promises')
const path = require('node:path')
const { Readable } = require('node:stream')

const types = new Map(Object.entries({
  '.mp3': 'audio/mpeg', '.wav': 'audio/wav', '.flac': 'audio/flac',
  '.ogg': 'audio/ogg', '.opus': 'audio/ogg', '.oga': 'audio/ogg',
  '.m4a': 'audio/mp4', '.aac': 'audio/aac', '.weba': 'audio/webm',
  '.mp4': 'video/mp4', '.m4v': 'video/mp4', '.webm': 'video/webm', '.ogv': 'video/ogg'
}))

async function listMedia(root) {
  const tracks = []
  let skipped = 0
  async function walk(dir) {
    for (const entry of await fs.readdir(dir, { withFileTypes: true })) {
      if (entry.isSymbolicLink() || entry.name.startsWith('.')) continue
      const file = path.join(dir, entry.name)
      if (entry.isDirectory()) {
        try { await walk(file) } catch { skipped++ }
        continue
      }
      const ext = path.extname(file)
      const type = types.get(ext.toLowerCase())
      if (!entry.isFile() || !type) continue
      const id = path.relative(root, file).split(path.sep).join('/')
      const name = path.basename(file, ext)
      // publish() adds a digest prefix, and on FAT an extra random suffix.
      const sync = /^(?:Audio|Video)\/[^/]+ - ([a-f0-9]{12})(?:-[a-f0-9]{8})?\.[^.]+$/i.exec(id)
      const title = sync ? name.slice(0, name.lastIndexOf(' - ')) : name
      const track = { id, type, video: type.startsWith('video/'), title }
      if (sync) {
        track.syncPrefix = sync[1]
        track.displayPath = id.slice(0, id.indexOf('/') + 1) + title + ext
      }
      tracks.push(track)
    }
  }
  await walk(root)
  return { tracks, skipped }
}

async function scan(root, known = new Set()) {
  const { parseFile } = await import('music-metadata')
  const result = await listMedia(root)
  const { skipped } = result
  const tracks = result.tracks.filter(t => !known.has(t.id))
  const pending = tracks.values()
  async function readTags() {
    for (const track of pending) {
      try {
        const file = path.join(root, track.id)
        track.bytes = (await fs.stat(file)).size
        const { common, format } = await parseFile(file, { skipCovers: true })
        // MP4, WebM and Ogg can contain just audio even with a video extension.
        // Keep the filename fallback when the parser could not identify streams.
        if (track.video && format.hasAudio && format.hasVideo === false) {
          track.video = false
          track.type = track.type.replace('video/', 'audio/')
        }
        track.title = common.title || track.title
        track.artist = common.artist || ''
        track.album = common.album || ''
        track.albumArtist = common.albumArtist || ''
        track.number = common.trackNumber || 0
        track.disc = common.discNumber || 0
        track.duration = format.duration || 0
      } catch { /* Untagged or unrecognized files may still play. */ }
    }
  }
  await Promise.all(Array.from({ length: 4 }, readTags))
  tracks.sort((a, b) => a.title.localeCompare(b.title, undefined, { numeric: true }))
  return { tracks, skipped }
}

// Only paths in the main process's current index can be played.
async function mediaResponse(root, track, range) {
  if (!track) return new Response(null, { status: 404 })
  const file = path.join(root, track.id)
  if (await fs.realpath(file) !== file) return new Response(null, { status: 403 })
  const { size } = await fs.stat(file)
  const headers = { 'Content-Type': track.type, 'Accept-Ranges': 'bytes' }
  let start = 0
  let end = size - 1
  if (range) {
    const match = /^bytes=(\d*)-(\d*)$/.exec(range)
    if (match?.[1]) {
      start = Number(match[1])
      if (match[2]) end = Math.min(end, Number(match[2]))
    } else if (match?.[2]) {
      start = Math.max(0, size - Number(match[2]))
    } else start = size
    if (start > end) return new Response(null, {
      status: 416, headers: { 'Content-Range': 'bytes */' + size }
    })
    headers['Content-Range'] = 'bytes ' + start + '-' + end + '/' + size
  }
  headers['Content-Length'] = String(end - start + 1)
  const stream = size ? require('node:fs').createReadStream(file, { start, end }) : null
  return new Response(stream && Readable.toWeb(stream), { status: range ? 206 : 200, headers })
}

function importBackup(data, tracks, hashes = new Map()) {
  if (data.version !== 1) throw Error('Unsupported version')
  function rows(name, fallback) {
    const items = data[name] ?? fallback
    if (!Array.isArray(items) || items.length > 50000) throw Error('Invalid records')
    return items
  }
  const paths = new Set(tracks.map(t => t.id))
  const matches = new Map()
  const labels = []
  const records = rows('tracks')
  const label = value => typeof value === 'string' ? value.trim().slice(0, 1024) : ''
  for (const row of records) {
    const id = paths.has(row.path) ? row.path : hashes.get(row.sha256)?.id
    if (typeof row.id !== 'string' || !paths.has(id)) continue
    matches.set(row.id, id)
    labels.push([id, {
      title: label(row.editTitle) || label(row.title),
      artist: label(row.editArtist) || label(row.artist),
      album: label(row.album), albumArtist: label(row.albumArtist),
      disc: Number(row.discNumber) || 0, number: Number(row.trackNumber) || 0, migrated: row.migrated === true
    }])
  }
  function groups(field) {
    const lists = new Map()
    for (const row of rows(field + 's', [])) {
      const name = label(row.title)
      if (name && typeof row.id === 'string') lists.set(row.id, { name, artist: label(row.artist), tracks: [] })
    }
    const entries = rows(field === 'album' ? 'albumEntries' : 'entries', [])
    entries.sort((a, b) => a.position - b.position)
    for (const row of entries) {
      const id = matches.get(row.track)
      if (id) lists.get(row[field])?.tracks.push(id)
    }
    const populated = new Set(entries.map(row => row[field]))
    return [...lists].filter(([id, group]) => group.tracks.length || !populated.has(id)).map(([, group]) => group)
  }
  return {
    favorites: rows('favorites', []).map(id => matches.get(id)).filter(Boolean),
    playlists: groups('playlist'), albums: groups('album'), labels,
    matched: matches.size, total: records.length
  }
}

module.exports = { scan, listMedia, mediaResponse, importBackup }
