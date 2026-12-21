// SPDX-License-Identifier: AGPL-3.0-only
const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs/promises')
const path = require('node:path')
const os = require('node:os')
const { scan, mediaResponse, importBackup } = require('../library.cjs')

test('scan starts empty, ignores nonmedia and preserves relative paths', async t => {
  const root = await fs.realpath(await fs.mkdtemp(path.join(os.tmpdir(), 'freeofy-')))
  t.after(() => fs.rm(root, { recursive: true }))
  assert.deepEqual(await scan(root), { tracks: [], skipped: 0 })
  await fs.mkdir(path.join(root, 'Audio'))
  await fs.writeFile(path.join(root, 'Audio', 'Café #1.mp3'), '1234567890')
  await fs.writeFile(path.join(root, 'backup.json'), '{}')
  const { tracks } = await scan(root)
  assert.equal(tracks.length, 1)
  const track = tracks[0]
  assert.equal(track.id, 'Audio/Café #1.mp3')
  assert.equal(track.title, 'Café #1')
  const partial = await mediaResponse(root, track, 'bytes=3-5')
  assert.equal(partial.status, 206)
  assert.equal(partial.headers.get('Content-Range'), 'bytes 3-5/10')
  assert.equal(await partial.text(), '456')
  assert.equal(await (await mediaResponse(root, track, 'bytes=-2')).text(), '90')
  assert.equal((await mediaResponse(root, track, 'bytes=10-')).status, 416)
  assert.equal((await mediaResponse(root, undefined)).status, 404)
})

test('hide Android sync suffixes in display names while preserving playback paths', async t => {
  const root = await fs.realpath(await fs.mkdtemp(path.join(os.tmpdir(), 'freeofy-')))
  t.after(() => fs.rm(root, { recursive: true }))
  await fs.mkdir(path.join(root, 'Audio'))
  const names = ['Audio/Song - 012345abcdef.m4a', 'Audio/Song - 123456789012-abcdef01.webm',
    'Audio/Song - abcdefghijk.wav', 'Live - 012345abcdef.mp3']
  for (const id of names) await fs.writeFile(path.join(root, id), 'synthetic')
  const tracks = new Map((await scan(root)).tracks.map(t => [t.id, t]))
  assert.equal(tracks.get(names[0]).title, 'Song')
  assert.equal(tracks.get(names[0]).displayPath, 'Audio/Song.m4a')
  assert.equal(tracks.get(names[1]).title, 'Song')
  assert.equal(tracks.get(names[2]).title, 'Song - abcdefghijk')
  assert.equal(tracks.get(names[3]).title, 'Live - 012345abcdef')
  assert.equal(await (await mediaResponse(root, tracks.get(names[0]))).text(), 'synthetic')
})

test('Android backup maps only indexed files and keeps order and repeats', () => {
  const data = {
    version: 1, tracks: [{ id: 'a', path: 'audio/a.mp3', editTitle: 'A' },
      { id: 'b', path: 'b.mp4' }, { id: 'c', path: '../bad' }],
    playlists: [{ id: 'p', title: 'Playlist' }], favorites: ['a', 'c'],
    entries: ['a', 'a', 'b', 'c'].map((track, i) => ({ playlist: 'p', track, position: 5 - i })),
    albums: [{ id: 'x', title: 'Album' }], albumEntries: [{ album: 'x', track: 'a', position: 0 }]
  }
  const result = importBackup(data, [{ id: 'audio/a.mp3' }, { id: 'b.mp4' }])
  assert.equal(result.matched, 2)
  assert.equal(result.labels[0][1].title, 'A')
  assert.deepEqual(result.favorites, ['audio/a.mp3'])
  assert.deepEqual(result.playlists[0].tracks, ['b.mp4', 'audio/a.mp3', 'audio/a.mp3'])
  assert.deepEqual(result.albums[0].tracks, ['audio/a.mp3'])
  assert.throws(() => importBackup({ ...data, version: 2 }, []))
  assert.throws(() => importBackup({ ...data, entries: {} }, []))
})

test('backup recognizes phone sync filenames by full digest for albums and playlists', () => {
  const digest = 'a'.repeat(64)
  const id = 'Audio/renamed.mp3'
  const result = importBackup({ version: 1, tracks: [{ id: 't', path: 'Original.mp3', sha256: digest }],
    albums: [{ id: 'a', title: 'Album' }], albumEntries: [{ album: 'a', track: 't', position: 0 }],
    playlists: [{ id: 'p', title: 'Playlist' }], entries: [{ playlist: 'p', track: 't', position: 0 }]
  }, [{ id }], new Map([[digest, { id }]]))
  assert.deepEqual(result.albums[0].tracks, [id])
  assert.deepEqual(result.playlists[0].tracks, [id])
})
