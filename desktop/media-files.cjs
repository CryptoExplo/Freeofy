// SPDX-License-Identifier: AGPL-3.0-only
const fs = require('node:fs/promises')
const path = require('node:path')
const { randomUUID } = require('node:crypto')

const extensions = new Set(['mp3', 'm4a', 'aac', 'flac', 'ogg', 'opus', 'wav', 'mp4', 'webm', 'm4v'])

async function checkRoot(root) {
  if (!root || await fs.realpath(root) !== root) throw Error('Library unavailable')
}

async function stageFile(root, action) {
  await checkRoot(root)
  const dir = await fs.mkdtemp(path.join(root, '.freeofy-'))
  try { return await action(dir) }
  finally { await fs.rm(dir, { recursive: true, force: true }) }
}

function filename(title) {
  let name = title.normalize('NFC').replace(/[<>:"/\\|?*\p{Cc}\p{Cf}]/gu, '_')
    .slice(0, 68).replace(/^[.\s]+|[.\s\uD800-\uDBFF]+$/g, '')
  if (/^(con|prn|aux|nul|com\d|lpt\d)(\.|$)/i.test(name)) name = '_' + name
  return name || 'Untitled'
}

// Only publish complete files, never follow an Audio or Video link outside the library.
async function publish(root, file, { title, video, ext }, suffix, signal) {
  if (!extensions.has(ext) || !/^[\w-]{1,64}$/.test(suffix)) throw Error('Invalid media')
  await checkRoot(root)
  const dir = path.join(root, video ? 'Video' : 'Audio')
  await fs.mkdir(dir).catch(err => { if (err.code !== 'EEXIST') throw err })
  if (await fs.realpath(dir) !== dir || !(await fs.lstat(dir)).isDirectory()) throw Error('Invalid destination')
  const dest = path.join(dir, filename(title) + ' - ' + suffix + '.' + ext)
  signal?.throwIfAborted()
  try {
    await fs.link(file, dest)
  } catch (err) {
    // FAT and some removable drives have no hard links. Use a new, unique name.
    if (!['EPERM', 'ENOTSUP', 'ENOSYS', 'EINVAL'].includes(err.code)) throw err
    const unique = dest.slice(0, -ext.length - 1) + '-' + randomUUID().slice(0, 8) + '.' + ext
    try { await fs.lstat(unique); throw Error('Already exists') }
    catch (err) { if (err.code !== 'ENOENT') throw err }
    await fs.rename(file, unique)
    return path.relative(root, unique).split(path.sep).join('/')
  }
  return path.relative(root, dest).split(path.sep).join('/')
}

module.exports = { extensions, filename, stageFile, publish }
