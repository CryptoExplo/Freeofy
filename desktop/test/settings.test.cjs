// SPDX-License-Identifier: AGPL-3.0-only
const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs/promises')
const os = require('node:os')
const path = require('node:path')
const { createHash } = require('node:crypto')
const { crc32 } = require('node:zlib')
const { backup } = require('../backup.cjs')
const { importBackup } = require('../library.cjs')
const { youtube } = require('../youtube.cjs')
const { readExport, review } = require('../imports.cjs')
const { linuxRoutes } = require('../wifi.cjs')

async function folder(t) {
  const root = await fs.realpath(await fs.mkdtemp(path.join(os.tmpdir(), 'freeofy-settings-')))
  t.after(() => fs.rm(root, { recursive: true, force: true }))
  return root
}

test('Android v1 backup has UUIDs and hashes, no absolute paths, preserves repeats, album order and labels', async t => {
  const root = await folder(t)
  const tracks = ['One.wav', 'Two.mp3'].map(id => ({ id, title: id, video: false }))
  for (const track of tracks) await fs.writeFile(path.join(root, track.id), track.id)
  const data = { favorites: ['One.wav'], playlists: [{ name: 'List', tracks: ['Two.mp3', 'One.wav', 'Two.mp3'] }],
    albums: [{ name: 'Album', artist: 'Artist', tracks: ['One.wav', 'Two.mp3'] }],
    labels: [['One.wav', { title: 'Edited', artist: 'Artist', number: 3, album: 'Album' }]] }
  const json = await backup(root, tracks, data)
  assert.ok(!json.includes('freeofy-settings-'))
  const exported = JSON.parse(json)
  assert.equal(exported.tracks[0].sha256, createHash('sha256').update('One.wav').digest('hex'))
  for (const row of [...exported.tracks, ...exported.playlists, ...exported.entries, ...exported.albums]) {
    assert.match(row.id, /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/)
  }
  const roundtrip = importBackup(exported, tracks)
  assert.deepEqual(roundtrip.favorites, data.favorites)
  assert.deepEqual(roundtrip.playlists[0].tracks, data.playlists[0].tracks)
  assert.deepEqual(roundtrip.albums, data.albums)
  assert.equal(roundtrip.labels[0][1].title, 'Edited')
  assert.equal(roundtrip.labels[0][1].number, 3)
  await assert.rejects(backup(root, [], data), /Missing files/)
})

test('CSV and TSV detect separators, quoting, Spotify fields, custom columns and UTF-16', async () => {
  const text = '\ufeffsep=;\r\nTrack Name;Artist Name(s);Album Name;Position;Playlist;Track URI\r\n"One;\ntwo";A;B;1;C;id'
  const file = await readExport('test.csv', Buffer.from(text, 'utf16le'))
  assert.deepEqual(file.columns, { title: 0, artist: 1, album: 2, position: 3, playlist: 4 })
  assert.equal(file.records[0][0], 'One;\ntwo')
  assert.equal(file.uri, 5)
  const custom = await readExport('test.tsv', Buffer.from('Song\tBy\nA\tB'))
  assert.equal(custom.columns.artist, -1)
  assert.deepEqual(custom.headers, ['Song', 'By'])
  await assert.rejects(readExport('size.csv', Buffer.from('Title,Artist\nA,' + 'x'.repeat(4097))), /4,096/)
  assert.ok((await review(Array(65).fill('a.csv')))[0].issue)
})

function zip(name, value) {
  const filename = Buffer.from(name), data = Buffer.from(value)
  const local = Buffer.alloc(30), central = Buffer.alloc(46), end = Buffer.alloc(22)
  local.writeUInt32LE(0x04034b50)
  local.writeUInt16LE(20, 4)
  local.writeUInt32LE(crc32(data), 14)
  local.writeUInt32LE(data.length, 18)
  local.writeUInt32LE(data.length, 22)
  local.writeUInt16LE(filename.length, 26)
  central.writeUInt32LE(0x02014b50)
  local.copy(central, 6, 4)
  end.writeUInt32LE(0x06054b50)
  end.writeUInt16LE(1, 8)
  end.writeUInt16LE(1, 10)
  end.writeUInt32LE(central.length + filename.length, 12)
  end.writeUInt32LE(local.length + filename.length + data.length, 16)
  return Buffer.concat([local, filename, data, central, filename, end])
}

test('Spotify JSON and ZIP accept playlists and tracks, exclude history and episodes', async () => {
  const json = JSON.stringify({ tracks: [{ track: 'A', artist: 'B' }], playlists: [
    { name: 'P', items: [{ track: { trackName: 'C', artistName: 'D' } }, { episode: {} }] }
  ] })
  const direct = await readExport('YourLibrary.json', Buffer.from(json))
  const zipped = await readExport('library.zip', zip('data/Playlist_1.json', json))
  assert.deepEqual(zipped, direct)
  assert.equal(zipped.rows[1].playlist, 'P')
  assert.equal(zipped.skipped, 1)
  await assert.rejects(readExport('library.zip', zip('StreamingHistory.json', json)))
  await assert.rejects(readExport('library.zip', zip('../Playlist.json', json)))
})

test('Apple XML imports repeated playlist items and rejects other declarations', async () => {
  const item = '<dict><key>Track ID</key><integer>1</integer></dict>'
  const xml = '<plist><dict><key>Tracks</key><dict><key>1</key><dict><key>Name</key><string>A &amp; B</string>' +
    '<key>Artist</key><string>Artist</string></dict></dict><key>Playlists</key><array><dict><key>Name</key>' +
    '<string>List</string><key>Playlist Items</key><array>' + item + item + '</array></dict></array></dict></plist>'
  const dtd = '<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">'
  const { rows } = await readExport('library.xml', Buffer.from(dtd + xml))
  assert.equal(rows.length, 2)
  assert.equal(rows[1].title, 'A & B')
  assert.equal(rows[1].playlist, 'List')
  await assert.rejects(readExport('library.xml', Buffer.from('<!DOCTYPE plist>' + xml)), /declaration/)
})

test('migration asks for one result, saves only that audio, and stops on cancellation', async t => {
  const root = await folder(t)
  const controller = new AbortController()
  const args = { mode: 'import', query: 'One Artist' }
  const hit = { id: 'abcdefghijk', title: 'One', ext: 'm4a' }
  const calls = []
  const result = await youtube(root, args, controller.signal, null, async (argv, dir) => {
    calls.push(argv.at(-1))
    if (calls.length === 2) await fs.writeFile(path.join(dir, 'media.m4a'), 'test')
    return [hit]
  })
  assert.deepEqual(calls, ['ytsearch1:One Artist', 'https://www.youtube.com/watch?v=abcdefghijk'])
  assert.equal(result.saved, 'Audio/One - abcdefghijk.m4a')
  await assert.rejects(youtube(root, args, controller.signal, null, async () => {
    controller.abort()
    return [hit]
  }), /abort/i)
})

test('Linux Wi-Fi detection checks preferred IPv4 and IPv6 default interfaces and ties', () => {
  const v4 = 'eth0 00000000 01000000 0003 0 0 600 00000000\nwlan0 00000000 01000000 0003 0 0 100 00000000'
  const v6 = '0'.repeat(32) + ' 00 0 00 fe80 00000001 0 0 00000003 eth1'
  assert.deepEqual([...linuxRoutes(v4, '')], ['wlan0'])
  assert.deepEqual([...linuxRoutes(v4.replace('600', '100'), v6)], ['eth0', 'wlan0', 'eth1'])
  assert.equal(linuxRoutes('', '').size, 0)
})
