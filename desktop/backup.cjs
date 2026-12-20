// SPDX-License-Identifier: AGPL-3.0-only
const { createHash, randomUUID } = require('node:crypto')
const path = require('node:path')
const fs = require('node:fs/promises')

// Only hash indexed files. Never interpret a renderer-supplied ID as a filesystem path.
async function backup(root, tracks, { favorites, playlists, albums, labels }) {
  const data = { version: 1, tracks: [], playlists: [], entries: [], favorites: [], albums: [], albumEntries: [] }
  const included = new Set(favorites)
  for (const group of [...playlists, ...albums]) for (const id of group.tracks) included.add(id)
  const ids = new Map()
  const overrides = new Map(labels)
  for (const t of tracks) {
    const label = overrides.get(t.id)
    if (!included.has(t.id) && !label && !t.album) continue
    const file = path.join(root, t.id)
    if (await fs.realpath(file) !== file || !(await fs.lstat(file)).isFile()) throw Error('Library changed')
    const hash = createHash('sha256')
    for await (const chunk of require('node:fs').createReadStream(file)) hash.update(chunk)
    const id = randomUUID()
    ids.set(t.id, id)
    const safePath = !/[:\\\p{Cc}]/u.test(t.id)
    data.tracks.push({
      id, video: t.video, path: safePath ? t.id : undefined, sha256: hash.digest('hex'), migrated: label?.migrated,
      title: label?.title || t.title, artist: label?.artist || t.artist || '',
      editTitle: label?.title || undefined, editArtist: label?.artist || undefined,
      album: label?.album || t.album || '', albumArtist: label?.albumArtist || t.albumArtist || '',
      discNumber: label?.disc || t.disc || undefined, trackNumber: label?.number || t.number || undefined
    })
  }
  if ([...included].some(id => !ids.has(id))) throw Error('Missing files')
  data.favorites = favorites.map(id => ids.get(id))
  for (const [field, groups, entries] of [['playlist', playlists, data.entries], ['album', albums, data.albumEntries]]) {
    for (const group of groups) {
      const id = randomUUID()
      data[field + 's'].push({ id, title: group.name, artist: group.artist || '' })
      group.tracks.forEach((track, position) => entries.push({
        id: randomUUID(), [field]: id, track: ids.get(track), position
      }))
    }
  }
  const json = JSON.stringify(data)
  if (Object.values(data).some(items => items.length > 50000) || Buffer.byteLength(json) > 16 * 1024 ** 2) {
    throw Error('Backup exceeds Freeofy limits')
  }
  return json
}

module.exports = { backup }
