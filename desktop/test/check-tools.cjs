// SPDX-License-Identifier: AGPL-3.0-only
// Exercise a packaged copy offline, with no system tools and no user media.
const assert = require('node:assert/strict')
const { execFile } = require('node:child_process')
const fs = require('node:fs/promises')
const os = require('node:os')
const path = require('node:path')
const { pathToFileURL } = require('node:url')
const exec = require('node:util').promisify(execFile)

async function check(resources) {
  const { toolCommand } = require(path.resolve(resources, 'app/youtube.cjs'))
  process.env.PATH = ''
  const { file, args, env } = await toolCommand()
  const bin = path.resolve(resources, 'tools/bin')
  assert.equal(args[args.indexOf('--ffmpeg-location') + 1], bin)
  const exe = name => path.join(bin, name + (process.platform === 'win32' ? '.exe' : ''))
  const cwd = await fs.mkdtemp(path.join(os.tmpdir(), 'Freeofy tools '))
  try {
    const run = (program, params) => exec(program, params, { cwd, env, windowsHide: true, timeout: 60000 })
    await run(exe('ffmpeg'), ['-f', 'lavfi', '-i', 'color=size=64x64:duration=1',
      '-f', 'lavfi', '-i', 'anullsrc=duration=1',
      '-map', '0:v', '-c:v', 'mpeg4', 'image.mp4', '-map', '1:a', '-c:a', 'aac', 'sound.m4a'])
    const source = name => pathToFileURL(path.join(cwd, name)).href
    await fs.writeFile(path.join(cwd, 'local.json'), JSON.stringify({
      id: 'abcdefghijk', title: 'Offline', extractor: 'generic', extractor_key: 'Generic',
      formats: [
        { format_id: 'v', url: source('image.mp4'), ext: 'mp4', vcodec: 'mpeg4', acodec: 'none' },
        { format_id: 'a', url: source('sound.m4a'), ext: 'm4a', vcodec: 'none', acodec: 'aac' }
      ]
    }))
    // file: is enabled for these generated fixtures only, never by the app.
    const { stderr } = await run(file, [...args, '--verbose', '--enable-file-urls', '--load-info-json', 'local.json',
      '-f', 'v+a', '-o', 'combined.%(ext)s'])
    assert.match(stderr, /JS runtimes: deno-\d/)
    assert.match(stderr, /yt_dlp_ejs-\d/)
    assert.match(stderr, /exe versions: .*ffmpeg .*ffprobe /)
    const { stdout } = await run(exe('ffprobe'), ['-v', 'error', '-show_entries', 'stream=codec_type',
      '-of', 'json', 'combined.mp4'])
    assert.deepEqual(JSON.parse(stdout).streams.map(s => s.codec_type).sort(), ['audio', 'video'])
    console.log('PASS packaged yt-dlp + EJS, Deno, FFmpeg merge and FFprobe without PATH')
  } finally {
    await fs.rm(cwd, { recursive: true, force: true })
  }
}

check(process.argv[2]).catch(error => { console.error(error); process.exitCode = 1 })
