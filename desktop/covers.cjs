// SPDX-License-Identifier: AGPL-3.0-only
const fs = require('node:fs/promises')
const path = require('node:path')
const { createHash, randomUUID } = require('node:crypto')

const maxCover = 2 * 1024 ** 2
const revision = /^(?:[a-f0-9]{64}|[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})$/

function fileStamp({ size, mtimeMs, ctimeMs, ino }) {
  return [size, mtimeMs, ctimeMs, ino].join('/')
}

// Match the inventory's file identity so replacing a song at the same path
// cannot inherit the previous artwork. No media hashing is needed at launch.
function key(file, stamp) {
  return createHash('sha256').update(file + '\0' + stamp).digest('hex')
}

function jpeg(data) {
  return data.length >= 5 && data.length <= maxCover && data[0] === 0xff && data[1] === 0xd8 &&
    data[2] === 0xff && data.at(-2) === 0xff && data.at(-1) === 0xd9
}

async function coverCache(profile) {
  const dir = path.join(profile, 'phone-covers')
  const saved = new Map()
  const filename = (id, rev) => path.join(dir, id + '.' + rev + '.jpg')
  for (const entry of await fs.readdir(dir, { withFileTypes: true }).catch(() => [])) {
    const parts = entry.name.split('.')
    if (entry.isFile() && parts.length === 3 && parts[2] === 'jpg' &&
        /^[a-f0-9]{64}$/.test(parts[0]) && revision.test(parts[1])) saved.set(parts[0], parts[1])
  }
  async function read(file) {
    if (!saved.size) return
    const id = key(file, fileStamp(await fs.stat(file)))
    const rev = saved.get(id)
    if (!rev) return
    const image = await fs.readFile(filename(id, rev)).catch(() => null)
    if (image && jpeg(image)) return image
    if (saved.get(id) === rev) saved.delete(id)
  }
  async function receive(root, local, wire, signal, progress) {
    wire.send({ op: 'covers' })
    const revisions = await wire.receive()
    let count = 0, requested = 0
    for (const [hash, rev] of Object.entries(revisions)) {
      signal.throwIfAborted()
      const track = local.get(hash)
      if (!track || typeof rev !== 'string' || !revision.test(rev)) throw Error('Invalid cover list')
      const id = key(path.join(root, track.id), track.stamp)
      const previous = saved.get(id)
      if (previous === rev) continue
      progress('Receiving song artwork · ' + (++requested))
      wire.send({ op: 'cover', hash })
      const { size } = await wire.receive()
      if (!Number.isSafeInteger(size) || size < 0 || size > maxCover) throw Error('Invalid cover size')
      if (!size) continue
      const bytes = await wire.read(size)
      if (!jpeg(bytes)) continue
      const temp = path.join(dir, randomUUID() + '.tmp')
      try {
        if (!count) await fs.mkdir(dir, { recursive: true })
        await fs.writeFile(temp, bytes, { flag: 'wx', mode: 0o600 })
        await fs.rename(temp, filename(id, rev))
        saved.set(id, rev)
        count++
        if (previous) await fs.unlink(filename(id, previous))
      } catch {
        // Optional artwork must never discard a successful media transfer.
        await fs.rm(temp, { force: true }).catch(() => {})
      }
    }
    return count
  }
  return { read, receive }
}

module.exports = { coverCache, fileStamp }
