// SPDX-License-Identifier: AGPL-3.0-only
const { workerData, parentPort } = require('node:worker_threads')
const fs = require('node:fs/promises')
const path = require('node:path')
const { parse } = require('csv-parse/sync')
const { fromBufferPromise } = require('yauzl')
const sax = require('sax')
const MAX = 16 * 1024 ** 2

function check(condition, reason) {
  if (!condition) throw new RangeError(reason)
}

function decode(data) {
  const bom = data.subarray(0, 2).toString('hex')
  const text = new TextDecoder(({ fffe: 'utf-16le', feff: 'utf-16be' })[bom] || 'utf-8', { fatal: true }).decode(data)
  check(!text.includes('\0'), 'Use UTF-8 or BOM-marked UTF-16.')
  return text
}

function csv(text, tab) {
  const sep = /^\s*"?sep=([,;\t])"?\r?\n/i.exec(text)
  const choices = tab ? ['\t', ',', ';'] : [',', ';', '\t']
  const counts = new Map(choices.map(c => [c, 0]))
  let quoted = false
  for (const c of text.trimStart()) {
    if (c === '"') quoted = !quoted
    if (!quoted && /[\r\n]/.test(c)) break
    if (!quoted && counts.has(c)) counts.set(c, counts.get(c) + 1)
  }
  let count = 0
  const [headers, ...records] = parse(text.slice(sep?.[0].length || 0), {
    delimiter: sep?.[1] || choices.sort((a, b) => counts.get(b) - counts.get(a))[0],
    skip_empty_lines: true, relax_column_count: true, max_record_size: 262144,
    on_record(fields) {
      check(++count <= 50001, 'More than 50,000 rows.')
      check(fields.length <= 64 && fields.every(f => f.length <= 4096), 'Limit of 64 columns and 4,096 characters per field.')
      return fields.map(f => f.trim())
    }
  })
  check(headers?.length > 1 && records.length, 'Missing columns or data rows.')
  const keys = headers.map(h => h.toLowerCase().replace(/[^a-z0-9]/g, ''))
  const find = names => names.split(' ').map(name => keys.indexOf(name)).find(i => i >= 0) ?? -1
  const columns = {
    title: find('trackname tracktitle songname title name'),
    artist: find('trackartistnames trackartistname trackartists trackartist artistnames artistname artists artist albumartistnames albumartistname albumartists albumartist'),
    playlist: find('playlistname playlist'), position: find('position playlistposition'), album: find('albumname albumtitle album')
  }
  return { headers, records, columns, albumArtist: find('albumartistnames albumartistname albumartists albumartist'),
    disc: find('discnumber disknumber discno disc'), number: find('tracknumber trackno'),
    uri: find('trackuri spotifytrackuri trackurl spotifytrackurl spotifyurl spotifyuri') }
}

function apple(text, add) {
  const declaration = '<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">'
  const index = text.indexOf(declaration)
  if (index >= 0) {
    check(/^(<\?xml\s+[^<>?]*\?>)?$/.test(text.slice(0, index).trim()), 'Invalid Apple declaration.')
    text = text.replace(declaration, '')
  }
  check(!text.includes('<!'), 'Unsupported XML declaration.')
  const parser = sax.parser(true, { strictEntities: true })
  const stack = []
  let plist
  parser.onopentag = ({ name }) => {
    check(stack.length < 24, 'Too many nested XML elements.')
    stack.push({ name, value: name === 'dict' ? Object.create(null) : name === 'array' ? [] : name === 'true' ? true : '' })
  }
  parser.ontext = text => {
    const item = stack.at(-1)
    if (item && typeof item.value === 'string' && item.name !== 'plist') item.value += text
  }
  parser.onclosetag = () => {
    const { name, value } = stack.pop()
    const parent = stack.at(-1)
    if (!parent) check(name === 'plist', 'Expected an Apple property list.')
    else if (parent.name === 'plist') plist = value
    else if (parent.name === 'array') parent.value.push(value)
    else if (name === 'key') parent.key = value
    else {
      check(parent.name === 'dict' && typeof parent.key === 'string', 'Invalid Apple dictionary.')
      parent.value[parent.key] = value
      delete parent.key
    }
  }
  parser.write(text).close()
  const tracks = new Map()
  for (const [id, t] of Object.entries(plist.Tracks || {})) {
    if (t.Podcast === true || t['Video Kind']) continue
    tracks.set(id, { title: t.Name, artist: t.Artist, album: t.Album, albumArtist: t['Album Artist'],
      external: t['Persistent ID'] && 'apple:' + t['Persistent ID'], disc: t['Disc Number'], number: t['Track Number'] })
  }
  const listed = new Set()
  for (const list of plist.Playlists || []) {
    if ('Master' in list || 'Distinguished Kind' in list) continue
    for (const item of list['Playlist Items'] || []) {
      const id = item['Track ID']
      if (!tracks.has(id)) continue
      listed.add(id)
      add({ ...tracks.get(id), playlist: list.Name })
    }
  }
  for (const [id, track] of tracks) if (!listed.has(id)) add(track)
}

async function readExport(name, data) {
  check(data.length <= MAX, 'File exceeds 16 MiB.')
  const ext = path.extname(name).toLowerCase()
  if (['.csv', '.tsv'].includes(ext)) return csv(decode(data), ext === '.tsv')
  const rows = []
  let skipped = 0
  const string = value => typeof value === 'string' ? value.trim() : ''
  function add(row) {
    check(rows.length + skipped < 50000, 'More than 50,000 rows.')
    const title = string(row?.title), artist = string(row?.artist)
    if (!title || !artist || title.length > 1024 || artist.length > 1024) { skipped++; return }
    rows.push({ title, artist, playlist: string(row.playlist), album: string(row.album),
      albumArtist: string(row.albumArtist), external: string(row.external), position: rows.length,
      disc: Number(row.disc) || 0, number: Number(row.number) || 0 })
  }
  function spotify(bytes) {
    const data = JSON.parse(decode(bytes))
    function song(t, playlist) {
      const uri = string(t?.trackUri || t?.uri)
      if (!t || (uri && !/^spotify:track:|^https:\/\/open\.spotify\.com\/(?:intl-[a-z-]+\/)?track\//i.test(uri))) return add(null)
      add({ title: t.trackName || t.track, artist: t.artistName || t.artist, album: t.albumName || t.album,
        external: uri, playlist })
    }
    for (const t of data.tracks || []) song(t)
    for (const list of data.playlists || []) {
      if (typeof list.name === 'string') for (const item of list.items || []) song(item.track, list.name)
    }
  }
  if (ext === '.xml') apple(decode(data), add)
  else if (ext === '.json' && !/history/i.test(name)) spotify(data)
  else if (ext === '.zip') {
    const zip = await fromBufferPromise(data, { strictFileNames: true })
    let bytes = 0, count = 0
    try {
      for await (const entry of zip.eachEntry()) {
        bytes += entry.uncompressedSize
        check(++count <= 256 && bytes <= MAX, 'ZIP exceeds 256 entries or 16 MiB expanded.')
        if (!/^(yourlibrary|playlists?)[_\d]*\.json$/i.test(path.posix.basename(entry.fileName))) continue
        const chunks = []
        for await (const chunk of await zip.openReadStreamPromise(entry)) chunks.push(chunk)
        spotify(Buffer.concat(chunks))
      }
    } finally { zip.close() }
  }
  check(rows.length, 'No supported music records. Choose CSV, TSV, Spotify JSON/ZIP or Apple XML.')
  return { rows, skipped }
}

async function review(paths) {
  if (paths.length > 64) return [{ name: 'Selection', issue: 'Choose at most 64 files.' }]
  const files = []
  let bytes = 0, remaining = 50000
  for (const file of paths) {
    const name = path.basename(file)
    try {
      const stat = await fs.stat(file)
      check(stat.isFile() && stat.size <= MAX, 'Choose a file up to 16 MiB.')
      bytes += stat.size
      check(bytes <= MAX * 2, 'Selection exceeds 32 MiB.')
      const result = await readExport(name, await fs.readFile(file))
      const count = result.records?.length ?? result.rows.length + result.skipped
      check(count <= remaining, 'Selection exceeds 50,000 rows.')
      remaining -= count
      files.push({ name, ...result })
    } catch (error) {
      files.push({ name, issue: error instanceof RangeError ? error.message : 'Unreadable or malformed music export.' })
    }
  }
  return files
}

if (parentPort && Array.isArray(workerData)) review(workerData).then(files => parentPort.postMessage(files))
module.exports = { readExport, review }
