// SPDX-License-Identifier: AGPL-3.0-only
const fs = require('node:fs/promises')
const path = require('node:path')
const tls = require('node:tls')
const { isIPv4 } = require('node:net')
const { once } = require('node:events')
const { createHash, randomBytes } = require('node:crypto')
const { listMedia } = require('./library.cjs')
const { fileStamp } = require('./covers.cjs')
const { extensions, stageFile, publish } = require('./media-files.cjs')

const maxSize = 16 * 1024 ** 3
const digest = /^[0-9a-f]{64}$/

function privateAddress(host) {
  return typeof host === 'string' && isIPv4(host) && /^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(host)
}

function validate(item) {
  if (!digest.test(item.hash) || !Number.isSafeInteger(item.size) || item.size <= 0 ||
      item.size > maxSize || !extensions.has(item.ext) || typeof item.video !== 'boolean' ||
      typeof item.title !== 'string' || item.title.length > 256 ||
      typeof item.artist !== 'string' || item.artist.length > 256 ||
      typeof item.favorite !== 'boolean') throw Error('Invalid phone library')
}

// JSON commands are prefixed with a big-endian length. Media follows in bounded chunks.
function channel(socket) {
  const source = socket[Symbol.asyncIterator]()
  let pending = Buffer.alloc(0)
  async function read(size) {
    const bytes = Buffer.allocUnsafe(size)
    let offset = 0
    while (offset < size) {
      if (!pending.length) {
        const next = await source.next()
        if (next.done) throw Error('Transfer interrupted')
        pending = next.value
      }
      const count = pending.copy(bytes, offset)
      offset += count
      pending = pending.subarray(count)
    }
    return bytes
  }
  async function receive() {
    const size = (await read(4)).readUInt32BE()
    if (!size || size > 32 * 1024 ** 2) throw Error('Invalid message size')
    return JSON.parse((await read(size)).toString('utf8'))
  }
  function send(data) {
    const bytes = Buffer.from(JSON.stringify(data))
    const length = Buffer.alloc(4)
    length.writeUInt32BE(bytes.length)
    socket.write(Buffer.concat([length, bytes]))
  }
  async function ack() {
    if ((await receive()).ok !== true) throw Error('Phone could not save changes')
  }
  return { read, receive, send, ack }
}

async function openTrack(root, id) {
  const file = path.join(root, id)
  if (await fs.realpath(file) !== file || !(await fs.lstat(file)).isFile()) throw Error('Library changed')
  return fs.open(file, 'r')
}

async function inventory(root, cache, favorites, signal) {
  const { tracks, skipped } = await listMedia(root)
  if (skipped) throw Error('Could not read the whole library')
  const result = new Map()
  for (const track of tracks) {
    signal.throwIfAborted()
    const id = track.id
    const ext = path.extname(id).slice(1).toLowerCase()
    if (!extensions.has(ext)) continue
    const file = await openTrack(root, id)
    try {
      const stat = await file.stat()
      const { size } = stat
      if (!size || size > maxSize) continue
      const stamp = fileStamp(stat)
      let hash = cache.get(id)?.stamp === stamp ? cache.get(id).hash : null
      if (!hash) {
        const sha = createHash('sha256')
        for await (const chunk of file.createReadStream({ autoClose: false, signal })) sha.update(chunk)
        hash = sha.digest('hex')
        cache.set(id, { stamp, hash })
      }
      const synced = !!track.syncPrefix && hash.startsWith(track.syncPrefix)
      if (!result.has(hash) || favorites.has(id)) result.set(hash, { id, stamp, synced, item: {
        hash, size, ext, title: track.title.slice(0, 256), artist: '', favorite: favorites.has(id)
      } })
    } finally { await file.close() }
  }
  return result
}

async function pull(root, wire, item, signal) {
  return stageFile(root, async dir => {
    wire.send({ op: 'get', hash: item.hash })
    const source = path.join(dir, 'received')
    const file = await fs.open(source, 'wx')
    const sha = createHash('sha256')
    try {
      let remaining = item.size
      while (remaining) {
        const bytes = await wire.read(Math.min(remaining, 131072))
        sha.update(bytes)
        await file.writeFile(bytes)
        remaining -= bytes.length
      }
    } finally { await file.close() }
    if (sha.digest('hex') !== item.hash) throw Error('Media changed during sync')
    return publish(root, source, item, item.hash.slice(0, 12), signal)
  })
}

async function push(root, socket, wire, { id, item }, signal) {
  const file = await openTrack(root, id)
  try {
    if ((await file.stat()).size !== item.size) throw Error('Library changed')
    wire.send({ op: 'put', ...item })
    for await (const chunk of file.createReadStream({ autoClose: false, signal, end: item.size - 1 })) {
      if (!socket.write(chunk)) await once(socket, 'drain', { signal })
    }
    await wire.ack()
  } finally { await file.close() }
}

// Initial union, then apply changes relative to the last successful shared snapshot.
function mergeFavorites(local, remote, baseline) {
  const next = new Set(baseline)
  const add = [], remove = [], changes = []
  for (const [hash, { id, item }] of local) {
    const here = item.favorite
    const there = remote.get(hash)?.favorite ?? here
    const favorite = item.received ? there : here === there ? here : !baseline.has(hash)
    if (favorite) next.add(hash)
    else next.delete(hash)
    if (here !== favorite) changes.push([id, favorite])
    if ((remote.get(hash)?.favorite || false) !== favorite) (favorite ? add : remove).push(hash)
  }
  return { next: [...next], changes, add, remove }
}

function resolveCollections(data, local, pin) {
  function resolve(groups) {
    if (!Array.isArray(groups)) throw Error('Invalid collections')
    return groups.map(({ id, name, tracks, labels }) => {
      if (typeof id !== 'string' || typeof name !== 'string' || name.length > 2048 ||
          !Array.isArray(tracks)) throw Error('Invalid collection')
      const source = createHash('sha256').update(pin + '/' + id).digest('hex')
      const paths = tracks.map(hash => {
        if (!local.has(hash)) throw Error('Unknown track')
        return local.get(hash).id
      })
      const group = { source, name, tracks: paths }
      if (groups === data.albums && labels) {
        group.labels = {}
        for (const [slot, label] of Object.entries(labels)) {
          if (!/^(0|[1-9]\d*)$/.test(slot) || Number(slot) >= paths.length ||
              typeof label.title !== 'string' || label.title.length > 256 ||
              typeof label.artist !== 'string' || label.artist.length > 256) throw Error('Invalid album label')
          group.labels[slot] = { title: label.title, artist: label.artist }
        }
      }
      const revision = group.labels ? [name, paths, group.labels] : [name, paths]
      group.revision = createHash('sha256').update(JSON.stringify(revision)).digest('hex')
      return group
    })
  }
  return { playlists: resolve(data.playlists), albums: resolve(data.albums) }
}

async function sync({ socket, root, token, code, pin, signal, cache, artwork, favorites, baseline, progress, approve, paired }) {
  const wire = channel(socket)
  wire.send({ version: 1, token, code })
  const { items, collections, covers } = await wire.receive()
  if (!Array.isArray(items) || items.length > 50000) throw Error('Invalid library')
  const remote = new Map()
  for (const item of items) {
    validate(item)
    remote.set(item.hash, item)
  }
  await paired()
  progress('Comparing libraries…')
  const ping = setInterval(() => wire.send({ op: 'ping' }), 25000)
  let local, downloads, uploads
  try {
    local = await inventory(root, cache, favorites, signal)
    downloads = [...remote.values()].filter(item => !local.has(item.hash))
    uploads = [...local.values()].filter(({ item }) => !remote.has(item.hash))
    if (approve && !await approve(downloads, uploads.map(entry => entry.item))) return null
    signal.throwIfAborted()
  } finally { clearInterval(ping) }
  const labels = []
  // A transfer can finish writing files but disconnect before labels are saved.
  for (const item of remote.values()) {
    const entry = local.get(item.hash)
    if (entry?.synced) labels.push([entry.id, { title: item.title, artist: item.artist }])
  }
  let count = 0
  for (const item of downloads) {
    progress('From phone · ' + (++count) + ' of ' + downloads.length)
    const id = await pull(root, wire, item, signal)
    const stamp = fileStamp(await fs.stat(path.join(root, id)))
    local.set(item.hash, { id, stamp, item: { ...item, favorite: false, received: true } })
    labels.push([id, { title: item.title, artist: item.artist }])
  }
  count = 0
  for (const entry of uploads) {
    progress('To phone · ' + (++count) + ' of ' + uploads.length)
    await push(root, socket, wire, entry, signal)
  }
  const { add, remove, changes, next } = mergeFavorites(local, remote, baseline)
  if (add.length || remove.length) {
    wire.send({ op: 'favorites', add, remove })
    await wire.ack()
  }
  let groups
  if (collections === true) {
    progress('Importing playlists and albums…')
    wire.send({ op: 'collections' })
    groups = resolveCollections(await wire.receive(), local, pin)
  }
  const coverCount = covers === true && artwork ? await artwork.receive(root, local, wire, signal, progress) : 0
  wire.send({ op: 'done' })
  await wire.ack()
  return { groups, labels, changes, next, coverCount, received: downloads.length, sent: uploads.length }
}

async function connectPhone(options) {
  const { host, pin, code, signal, confirmPin } = options
  if (!privateAddress(host) || (!pin && !/^\d{8}$/.test(code))) throw Error('Check the phone address and code.')
  // Android has a self-signed device certificate. Compare before sending any application data.
  const socket = tls.connect({ host, port: 39521, minVersion: 'TLSv1.2', rejectUnauthorized: false, signal })
  socket.on('error', () => {})
  socket.setTimeout(10000, () => socket.destroy(Error('Phone timed out')))
  try {
    await once(socket, 'secureConnect', { signal })
    socket.setTimeout(120000)
    const fingerprint = socket.getPeerCertificate().fingerprint256.replaceAll(':', '')
    if (pin ? fingerprint !== pin : !await confirmPin(fingerprint.slice(0, 16).match(/.{4}/g).join(' '))) {
      throw Error('Phone fingerprint did not match.')
    }
    signal.throwIfAborted()
    const token = options.token || randomBytes(32).toString('hex')
    return await sync({ ...options, socket, token, pin: fingerprint, paired: () => options.paired({ host, pin: fingerprint, token }) })
  } finally { socket.destroy() }
}

module.exports = { inventory, connectPhone, sync, channel, mergeFavorites, privateAddress }
