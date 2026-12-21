// SPDX-License-Identifier: AGPL-3.0-only
const { spawn } = require('node:child_process')
const fs = require('node:fs/promises')
const path = require('node:path')
const { stageFile, publish } = require('./media-files.cjs')

const validId = /^[\w-]{11}$/
const unavailable = 'Could not retrieve this video. Check your connection, update Freeofy or try another public video.'
function videoId(text) {
  let url
  try { url = new URL(text) } catch { return null }
  if (url.protocol !== 'https:' || url.port || url.username || url.password) return null
  const host = url.hostname.replace(/^www\./, '')
  let id
  if (host === 'youtu.be') id = url.pathname.slice(1)
  else if (['youtube.com', 'm.youtube.com', 'music.youtube.com'].includes(host)) {
    id = url.pathname === '/watch' ? url.searchParams.get('v') :
      /^\/(?:shorts|embed|live)\/([\w-]+)\/?$/.exec(url.pathname)?.[1]
  }
  return validId.test(id || '') ? id : null
}

function toolError() {
  return Object.assign(Error('Freeofy’s YouTube tools could not start. Reinstall Freeofy or extract the entire archive.'),
    { code: 'TOOLS_UNAVAILABLE' })
}

// Both install formats keep the native helpers beside resources/app. Never
// search the user's PATH, the media folder or the current working directory.
async function toolCommand() {
  const root = path.resolve(__dirname, '../tools')
  const bin = path.join(root, 'bin')
  const exe = name => path.join(root, name + (process.platform === 'win32' ? '.exe' : ''))
  const files = ['yt-dlp', 'deno', 'bin/ffmpeg', 'bin/ffprobe'].map(exe)
  try {
    for (const file of files) {
      await fs.access(file, fs.constants.X_OK)
      if (!(await fs.lstat(file)).isFile()) throw toolError()
    }
  } catch { throw toolError() }
  return {
    file: files[0],
    args: ['--ignore-config', '--no-plugin-dirs', '--no-remote-components', '--no-cache-dir', '--no-update',
      '--no-js-runtimes', '--js-runtimes', 'deno:' + files[1], '--ffmpeg-location', bin,
      '--no-playlist', '--socket-timeout', '20', '--encoding', 'utf-8'],
    env: { ...process.env, DENO_NO_UPDATE_CHECK: '1', DENO_NO_PROMPT: '1' }
  }
}

async function run(args, cwd, signal, progress) {
  const tool = await toolCommand()
  signal.throwIfAborted()
  return new Promise((resolve, reject) => {
    const child = spawn(tool.file, [...tool.args, ...args],
      { cwd, env: tool.env, windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] })
    let output = '', errors = '', partial = ''
    function line(value) {
      const match = /^freeofy:\s*([\d.]+)%/.exec(value)
      if (match) progress?.('Downloading · ' + match[1] + '%')
      else if (value && !value.startsWith('freeofy:')) output += value + '\n'
    }
    const cancel = () => child.kill()
    signal.addEventListener('abort', cancel, { once: true })
    child.stdout.setEncoding('utf8').on('data', chunk => {
      const lines = (partial + chunk).split(/\r?\n/)
      partial = lines.pop()
      lines.forEach(line)
      if (output.length + partial.length > 2097152) cancel()
    })
    child.stderr.setEncoding('utf8').on('data', chunk => {
      errors = (errors + chunk).slice(-2048)
      const match = /freeofy:\s*([\d.]+)%/.exec(chunk)
      if (match) progress?.('Downloading · ' + match[1] + '%')
    })
    child.once('error', () => reject(toolError()))
    child.once('close', code => {
      signal.removeEventListener('abort', cancel)
      if (signal.aborted) return reject(Error('Canceled'))
      if (code !== 0) {
        if (/requested format is not available/i.test(errors)) return reject(Error('No compatible format. Try another public video.'))
        return reject(Error(unavailable))
      }
      line(partial)
      try { resolve(output.trim().split(/\r?\n/).filter(Boolean).map(line => JSON.parse(line))) }
      catch { reject(Error(unavailable)) }
    })
  })
}

async function youtube(root, { query, mode }, signal, progress, execute = run) {
  if (typeof query !== 'string' || !query.trim() || query.length > (mode === 'import' ? 2049 : 500) || /[\x00-\x1f]/.test(query)) throw Error('Enter a YouTube link or keywords.')
  query = query.trim()
  let id = videoId(query)
  if (mode !== 'import' && !id && /:\/\/|^www\.|^youtu/i.test(query) && /[:/.]/.test(query)) throw Error('Paste an HTTPS YouTube video link.')
  return stageFile(root, async dir => {
    if (mode === 'import') {
      const [match] = await execute(['--flat-playlist', '--skip-download', '--print',
        '%(.{id})j', '--', 'ytsearch1:' + query], dir, signal)
      if (!validId.test(match?.id || '')) throw Error('No matching video found.')
      id = match.id
      mode = 'audio'
      signal.throwIfAborted()
    }
    if (mode === 'search') {
      const target = id ? 'https://www.youtube.com/watch?v=' + id : 'ytsearch8:' + query
      const rows = await execute(['--flat-playlist', '--skip-download', '--print',
        '%(.{id,title,channel,duration})j', '--', target], dir, signal)
      return rows.filter(r => validId.test(r.id) && typeof r.title === 'string').slice(0, 8)
        .map(r => ({ id: r.id, title: r.title, channel: r.channel, duration: r.duration }))
    }
    if (!id || !['audio', 'video'].includes(mode)) throw Error('Choose a result or paste a YouTube video link.')
    const video = mode === 'video'
    const format = video ? 'bv[ext=mp4][vcodec^=avc]+ba[ext=m4a]/b[ext=mp4]/b[ext=webm]' :
      'ba[ext=m4a]/ba[ext=webm]'
    const [row] = await execute([
      '--no-simulate', '--no-overwrites', '--match-filters', '!is_live', '--newline', '--progress',
      '--progress-template', 'download:freeofy:%(progress._percent_str)s',
      '--print', 'after_move:%(.{id,title,ext})j', '-o', 'media.%(ext)s', '-f', format,
      '--', 'https://www.youtube.com/watch?v=' + id
    ], dir, signal, progress)
    if (row?.id !== id || typeof row.title !== 'string' ||
        !(video ? ['mp4', 'webm'] : ['m4a', 'webm']).includes(row.ext)) throw Error(unavailable)
    const file = path.join(dir, 'media.' + row.ext)
    if (!(await fs.lstat(file)).isFile() || !(await fs.stat(file)).size) throw Error(unavailable)
    try {
      const saved = await publish(root, file, { ...row, video }, id, signal)
      return { saved }
    } catch (err) {
      if (err.code === 'EEXIST') throw Error('This file already exists in your library.')
      throw err
    }
  })
}

module.exports = { videoId, youtube, toolCommand }
