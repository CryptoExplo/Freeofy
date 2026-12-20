// SPDX-License-Identifier: AGPL-3.0-only
const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs/promises')
const path = require('node:path')
const os = require('node:os')
const net = require('node:net')
const { once } = require('node:events')
const { createHash } = require('node:crypto')
const { youtube, videoId } = require('../youtube.cjs')
const { privateAddress, channel, sync, mergeFavorites } = require('../sync.cjs')
const { filename } = require('../media-files.cjs')

async function temp(t) {
  const root = await fs.realpath(await fs.mkdtemp(path.join(os.tmpdir(), 'freeofy-sync-')))
  t.after(() => fs.rm(root, { recursive: true, force: true }))
  return root
}

test('single public YouTube videos are canonicalized, never arbitrary URLs or playlists', () => {
  const id = 'abcdefghijk'
  for (const url of ['youtu.be/' + id, 'music.youtube.com/watch?list=abc&v=' + id,
    'www.youtube.com/shorts/' + id, 'youtube.com/embed/' + id]) {
    assert.equal(videoId('https://' + url), id)
  }
  for (const url of ['http://youtu.be/' + id, 'https://youtube.com.evil/watch?v=' + id,
    'https://youtube.com/playlist?list=' + id, 'https://youtu.be/a', 'file:///test']) assert.equal(videoId(url), null)
  assert.equal(filename('CON'), '_CON')
  assert.equal(filename('../A?B'), '_A_B')
})

test('search, staged download, collision, interruption and unsafe destination', async t => {
  const root = await temp(t)
  const controller = new AbortController()
  const hit = { id: 'abcdefghijk', title: 'A & B', ext: 'm4a' }
  const search = await youtube(root, { mode: 'search', query: '-x & words' }, controller.signal, null, async args => {
    assert.deepEqual(args.slice(-2), ['--', 'ytsearch8:-x & words'])
    return [hit, { id: 'invalid' }]
  })
  assert.equal(search.length, 1)
  const save = () => youtube(root, { mode: 'audio', query: 'https://youtu.be/' + hit.id },
    controller.signal, null, async (args, dir) => {
      assert.equal(args.at(-1), 'https://www.youtube.com/watch?v=' + hit.id)
      await fs.writeFile(path.join(dir, 'media.m4a'), 'synthetic')
      return [hit]
    })
  const { saved } = await save()
  assert.equal(saved, 'Audio/A & B - abcdefghijk.m4a')
  await assert.rejects(save(), /already exists/)
  controller.abort()
  await assert.rejects(save())
  assert.deepEqual(await fs.readdir(root), ['Audio'])
  const outside = await temp(t)
  await fs.rename(path.join(root, 'Audio'), path.join(root, 'original'))
  await fs.symlink(outside, path.join(root, 'Audio'), 'junction')
  await assert.rejects(save(), /destination/)
  assert.deepEqual(await fs.readdir(outside), [])
})

test('only private numeric IPv4 phone addresses are accepted', () => {
  for (const host of ['192.168.1.4', '10.0.2.15', '172.31.0.1']) assert.ok(privateAddress(host))
  for (const host of ['127.0.0.1', '192.168.300.1', 'host', '172.32.0.1', '1.1.1.1']) assert.ok(!privateAddress(host))
})

test('favorite changes propagate from either side after initial union', () => {
  const local = new Map([['a', { id: 'A', item: { favorite: true } }], ['b', { id: 'B', item: { favorite: false } }]])
  const remote = new Map([['a', { favorite: false }], ['b', { favorite: true }]])
  assert.deepEqual(mergeFavorites(local, remote, new Set()), {
    changes: [['B', true]], next: ['a', 'b'], add: ['a'], remove: []
  })
  assert.deepEqual(mergeFavorites(local, remote, new Set(['a', 'b'])), {
    changes: [['A', false]], next: [], add: [], remove: ['b']
  })
})

const hash = bytes => createHash('sha256').update(bytes).digest('hex')
async function exchange(t, root, handler) {
  const server = net.createServer()
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const accepted = once(server, 'connection')
  const socket = net.connect(server.address().port, '127.0.0.1')
  const [phone] = await accepted
  server.close()
  t.after(() => { socket.destroy(); phone.destroy() })
  const wire = channel(phone)
  const client = sync({ socket, root, signal: AbortSignal.timeout(5000), token: 'test',
    favorites: new Set(), baseline: new Set(), cache: new Map(), paired() {}, progress() {} })
  assert.equal((await wire.receive()).version, 1)
  const [result] = await Promise.all([client, handler(wire, phone)])
  return result
}

test('bidirectional sync verifies bytes, skips matching content and refuses a corrupt transfer', async t => {
  const root = await temp(t)
  const desktop = Buffer.alloc(350000, 3)
  const mobile = Buffer.alloc(280000, 7)
  await fs.writeFile(path.join(root, 'local.mp3'), desktop)
  const item = { title: '../Song', artist: 'Test', size: mobile.length, hash: hash(mobile),
    video: false, ext: 'mp3', favorite: false }
  await assert.rejects(exchange(t, root, async (wire, phone) => {
    wire.send({ items: [item] })
    assert.equal((await wire.receive()).op, 'get')
    phone.write(Buffer.alloc(mobile.length))
  }), /changed/)
  assert.deepEqual(await fs.readdir(root), ['local.mp3'])
  const result = await exchange(t, root, async (wire, phone) => {
    wire.send({ items: [item] })
    assert.equal((await wire.receive()).op, 'get')
    phone.write(mobile)
    const put = await wire.receive()
    assert.equal(put.hash, hash(desktop))
    assert.deepEqual(await wire.read(put.size), desktop)
    wire.send({ ok: true })
    assert.equal((await wire.receive()).op, 'done')
    wire.send({ ok: true })
  })
  assert.equal(result.sent, 1)
  assert.equal(result.received, 1)
  assert.deepEqual(await fs.readFile(path.join(root, result.labels[0][0])), mobile)
  const repeat = await exchange(t, root, async wire => {
    wire.send({ items: [item, { ...item, hash: hash(desktop), size: desktop.length }] })
    assert.equal((await wire.receive()).op, 'done')
    wire.send({ ok: true })
  })
  assert.equal(repeat.sent + repeat.received, 0)
})
