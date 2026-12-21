// SPDX-License-Identifier: AGPL-3.0-only
const { test } = require('node:test')
const assert = require('node:assert/strict')
const vm = require('node:vm')
const fs = require('node:fs')
const script = fs.readFileSync(require.resolve('../migration.js'), 'utf8')

test('CSV albums prefer complete playlist order, disc and track tags take precedence', () => {
  const { csvAlbumOrder, albumNumber } = vm.runInNewContext(script + '\n;({csvAlbumOrder, albumNumber})')
  const rows = ['c', 'c', 'b', 'a'].map((track, i) => ({ track, playlist: i ? 'album' : 'mix', position: 4 - i }))
  assert.deepEqual([...csvAlbumOrder(rows)], ['a', 'b', 'c'])
  rows[0].disc = 2
  rows[2].number = albumNumber('1/3')
  rows[3].number = 2
  assert.deepEqual([...csvAlbumOrder(rows)], ['b', 'a', 'c'])
})

test('upgrade repairs stored CSV orders and leaves manual and phone albums alone', () => {
  const albums = [{ batch: 'one' }, { edited: true, batch: 'one' }, { source: 'phone' }, {}]
  for (const album of albums) album.tracks = ['b', 'a']
  const state = { albums, playlists: [{ name: 'source', batch: 'one', tracks: ['a', 'b', 'a'] }] }
  let saves = 0
  vm.runInNewContext(script + '\nrepairImportedAlbums();repairImportedAlbums()', {
    state, index: new Map(), save() { saves++ }
  })
  assert.equal(saves, 1)
  assert.deepEqual([...albums[0].tracks], ['a', 'b'])
  for (const album of albums.slice(1)) assert.deepEqual(album.tracks, ['b', 'a'])
})
