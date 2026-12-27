// SPDX-License-Identifier: AGPL-3.0-only
const { test } = require('node:test')
const assert = require('node:assert/strict')
const { containerVideo } = require('../streams.js')

function box(id, ...parts) {
  const size = Buffer.alloc(4)
  size.writeUInt32BE(8 + parts.reduce((n,p) => n + p.length, 0))
  return Buffer.concat([size, Buffer.from(id), ...parts])
}
const track = type => box('trak', box('mdia', box('hdlr', Buffer.alloc(8), Buffer.from(type))))

test('MP4 skips media, artwork and text, and checks all tracks', async () => {
  const media = box('mdat', Buffer.alloc(40000), track('vide'))
  const audio = track('soun')
  assert.equal(await containerVideo(new Blob([media, box('moov', audio, track('text'), box('udta'))])), false)
  assert.equal(await containerVideo(new Blob([box('moov', audio, track('vide'))])), true)
  assert.equal(await containerVideo(new Blob([box('moov', audio, box('trak'))])), null)
  assert.equal(await containerVideo(new Blob([box('moov', audio).subarray(0, 16)])), null)
})

test('WebM handles unknown Segment length, mixed tracks and incomplete headers', async () => {
  const file = hex => new Blob([Buffer.from('1a45dfa3801853806701ffffffffffffff1654ae6b' + hex, 'hex')])
  assert.equal(await containerVideo(file('85ae83838102')), false)
  assert.equal(await containerVideo(file('8aae83838102ae83838101')), true)
  assert.equal(await containerVideo(file('8aae83838102ae83')), null)
  assert.equal(await containerVideo(file('85ae83838111')), null)
  assert.equal(await containerVideo(new Blob()), null)
})
