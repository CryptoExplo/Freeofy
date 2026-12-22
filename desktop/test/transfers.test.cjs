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
const { coverCache } = require('../covers.cjs')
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

test('video saves prefer separate H.264 and AAC and land in Video', async t => {
  const root = await temp(t)
  const id = 'abcdefghijk'
  const result = await youtube(root, { mode: 'video', query: 'https://youtu.be/' + id },
    new AbortController().signal, null, async (args, dir) => {
      assert.match(args[args.indexOf('-f') + 1], /avc\]\+ba\[ext=m4a\]\/b\[ext=mp4\]/)
      await fs.writeFile(path.join(dir, 'media.mp4'), 'synthetic')
      return [{ id, title: 'Example', ext: 'mp4' }]
    })
  assert.equal(result.saved, 'Video/Example - abcdefghijk.mp4')
  assert.deepEqual(await fs.readdir(root), ['Video'])
})

test('bundled YouTube helpers resolve inside the app even when PATH points elsewhere', async t => {
  const root = await temp(t)
  const app = path.join(root, 'app')
  const tools = path.join(root, 'tools')
  await fs.mkdir(app)
  await fs.mkdir(path.join(tools, 'bin'), { recursive: true })
  for (const name of ['youtube.cjs', 'media-files.cjs']) {
    await fs.copyFile(path.resolve(__dirname, '..', name), path.join(app, name))
  }
  const { toolCommand } = require(path.join(app, 'youtube.cjs'))
  const file = name => path.join(tools, name + (process.platform === 'win32' ? '.exe' : ''))
  const previous = process.env.PATH
  t.after(() => { process.env.PATH = previous })
  process.env.PATH = root
  await fs.writeFile(path.join(root, path.basename(file('yt-dlp'))), '', { mode: 0o755 })
  await assert.rejects(toolCommand(), { code: 'TOOLS_UNAVAILABLE' })
  for (const name of ['yt-dlp', 'deno', 'bin/ffmpeg', 'bin/ffprobe']) {
    await fs.writeFile(file(name), '', { mode: 0o755 })
  }
  const command = await toolCommand()
  assert.equal(command.file, file('yt-dlp'))
  assert.equal(command.args[command.args.indexOf('--js-runtimes') + 1], 'deno:' + file('deno'))
  assert.equal(command.args[command.args.indexOf('--ffmpeg-location') + 1], path.join(tools, 'bin'))
  for (const option of ['--ignore-config', '--no-plugin-dirs', '--no-remote-components', '--no-cache-dir',
    '--no-js-runtimes', '--no-update']) assert.ok(command.args.includes(option))
  await fs.unlink(file('bin/ffprobe'))
  await assert.rejects(toolCommand(), { code: 'TOOLS_UNAVAILABLE' })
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
async function exchange(t, root, handler, artwork) {
  const server = net.createServer()
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const accepted = once(server, 'connection')
  const socket = net.connect(server.address().port, '127.0.0.1')
  const [phone] = await accepted
  server.close()
  t.after(() => { socket.destroy(); phone.destroy() })
  const wire = channel(phone)
  const client = sync({ socket, root, artwork, signal: AbortSignal.timeout(5000), code: '12345678',
    favorites: new Set(), baseline: new Set(), cache: new Map(), progress() {} })
  assert.deepEqual(await wire.receive(), { version: 2, code: '12345678' })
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
  assert.deepEqual(repeat.labels, result.labels)
})

test('song covers backfill existing media, persist, skip unchanged images and update independently', async t => {
  const root = await temp(t)
  const profile = await temp(t)
  const songs = [Buffer.from('existing'), Buffer.from('new')]
  const existing = path.join(root, 'renamed.mp3')
  await fs.writeFile(existing, songs[0])
  const items = songs.map(data => ({ title: 'Song', artist: '', size: data.length, hash: hash(data),
    video: false, ext: 'mp3', favorite: false }))
  const images = [1, 2, 3].map(n => Buffer.from([255, 216, 255, n, 255, 217]))
  const [a, b] = items.map(item => item.hash)
  const revisions = { [a]: a, [b]: b }
  async function run(expected) {
    const cache = await coverCache(profile)
    return exchange(t, root, async (wire, phone) => {
      wire.send({ items, covers: true })
      let command = await wire.receive()
      if (command.op === 'get') {
        assert.equal(command.hash, b)
        phone.write(songs[1])
        command = await wire.receive()
      }
      assert.equal(command.op, 'covers')
      wire.send(revisions)
      for (const [hash, data] of expected) {
        assert.deepEqual(await wire.receive(), { op: 'cover', hash })
        wire.send({ size: data.length })
        if (data.length) phone.write(data)
      }
      assert.equal((await wire.receive()).op, 'done')
      wire.send({ ok: true })
    }, cache)
  }
  const first = await run([[a, images[0]], [b, images[1]]])
  assert.equal(first.coverCount, 2)
  assert.equal(first.received, 1)
  const fresh = path.join(root, first.labels[0][0])
  const reopened = await coverCache(profile)
  assert.deepEqual(await reopened.read(existing), images[0])
  assert.deepEqual(await reopened.read(fresh), images[1])
  assert.equal((await run([])).coverCount, 0)
  revisions[a] = '11111111-2222-3333-4444-555555555555'
  assert.equal((await run([[a, Buffer.alloc(0)]])).coverCount, 0)
  assert.equal((await run([[a, Buffer.from('invalid')]])).coverCount, 0)
  assert.deepEqual(await (await coverCache(profile)).read(existing), images[0])
  const edit = await run([[a, images[2]]])
  assert.equal(edit.received + edit.sent, 0)
  assert.equal(edit.coverCount, 1)
  const updated = await coverCache(profile)
  assert.deepEqual(await updated.read(existing), images[2])
  assert.deepEqual(await fs.readFile(existing), songs[0])
  assert.deepEqual(await fs.readFile(fresh), songs[1])
  await fs.writeFile(existing, 'replacement')
  assert.equal(await updated.read(existing), undefined)
})

test('oversize cover frames are rejected before reading the body', async t => {
  const root = await temp(t)
  const hash = 'a'.repeat(64)
  const replies = [{ [hash]: hash }, { size: 2097153 }]
  const wire = { send() {}, receive: () => replies.shift() }
  const cache = await coverCache(await temp(t))
  const local = new Map([[hash, { id: 'test.mp3', stamp: 'test' }]])
  await assert.rejects(cache.receive(root, local, wire, AbortSignal.timeout(5000), () => {}), /Invalid cover size/)
})

test('desktop QR pins only a response authenticated by this invitation', () => {
  const { verifyReply, matrix } = require('../pairing.cjs')
  const key = 'b'.repeat(64)
  const pin = 'A'.repeat(64)
  const bytes = Buffer.from(pin + '.d31f672d0c8655cdeb73510dd349a0e88d1f73dc0952186539c7ccb179b583ba')
  assert.ok(matrix(['192.168.1.5', '10.0.2.2'], key).length > 20)
  assert.equal(verifyReply(bytes, key), pin)
  assert.equal(verifyReply(bytes, 'a'.repeat(64)), undefined)
  bytes[0] = 66
  assert.equal(verifyReply(bytes, key), undefined)
})

test('phone collections resolve renamed, already synced and new files in order', async t => {
  const root = await temp(t)
  const existing = Buffer.from('existing')
  const fresh = Buffer.from('fresh')
  await fs.writeFile(path.join(root, 'renamed.mp3'), existing)
  const items = [existing, fresh].map(data => ({ title: 'Music', artist: '', size: data.length,
    hash: hash(data), video: false, ext: 'mp3', favorite: false }))
  async function check(wire, phone) {
    wire.send({ items, collections: true })
    let command = await wire.receive()
    if (command.op === 'get') {
      assert.equal(command.hash, hash(fresh))
      phone.write(fresh)
      command = await wire.receive()
    }
    assert.equal(command.op, 'collections')
    wire.send({
      playlists: [{ id: 'p', name: 'Mix', tracks: [hash(existing), hash(fresh), hash(existing)] }],
      albums: [{ id: 'a', name: 'Release', tracks: [hash(fresh), hash(existing), hash(fresh)],
        labels: { 0: { title: 'Part one', artist: 'Band' }, 2: { title: 'Part two', artist: 'Band' } } }]
    })
    assert.equal((await wire.receive()).op, 'done')
    wire.send({ ok: true })
  }
  const first = await exchange(t, root, check)
  const id = first.labels[0][0]
  assert.deepEqual(first.groups.playlists[0].tracks, ['renamed.mp3', id, 'renamed.mp3'])
  assert.deepEqual(first.groups.albums[0].tracks, [id, 'renamed.mp3', id])
  assert.equal(first.groups.albums[0].labels[2].title, 'Part two')
  const repeat = await exchange(t, root, check)
  assert.equal(repeat.received, 0)
  assert.deepEqual(repeat.groups, first.groups)
})
