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
  const cwd = await fs.realpath(await fs.mkdtemp(path.join(os.tmpdir(), 'Freeofy tools ')))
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
    const { scan, mediaResponse } = require(path.resolve(resources, 'app/library.cjs'))
    await fs.copyFile(path.join(cwd, 'sound.m4a'), path.join(cwd, 'audio.M4V'))
    await run(exe('ffmpeg'), ['-i', 'sound.m4a', '-c:a', 'copy', '-metadata', 'track=7/12',
      '-metadata', 'disc=2/3', '-metadata', 'album_artist=Test', 'audio.mp4'])
    const audio = [['audio.mp4', 'audio/mp4'], ['audio.M4V', 'audio/mp4']]
    // The minimal Mac build has an Opus decoder only.
    if (process.platform !== 'darwin') {
      await run(exe('ffmpeg'), ['-i', 'sound.m4a', '-c:a', 'libopus', 'audio.webm', '-c:a', 'libopus', 'audio.ogv'])
      audio.push(['audio.webm', 'audio/webm'], ['audio.ogv', 'audio/ogg'])
    }
    const tracks = new Map((await scan(cwd)).tracks.map(t => [t.id, t]))
    for (const [name, mime] of audio) {
      const track = tracks.get(name)
      assert.equal(track.video, false, name)
      const response = await mediaResponse(cwd, track, 'bytes=0-3')
      assert.equal(response.headers.get('Content-Type'), mime)
      await response.arrayBuffer()
    }
    const tagged = tracks.get('audio.mp4')
    assert.deepEqual([tagged.number, tagged.disc, tagged.albumArtist], [7, 2, 'Test'])
    assert.ok(tagged.duration > 0)
    for (const name of ['image.mp4', 'combined.mp4']) assert.equal(tracks.get(name).video, true, name)
    console.log('PASS audio-only containers, metadata, video-only and mixed streams')
    console.log('PASS packaged yt-dlp + EJS, Deno, FFmpeg merge and FFprobe without PATH')
  } finally {
    await fs.rm(cwd, { recursive: true, force: true })
  }
}

check(process.argv[2]).catch(error => { console.error(error); process.exitCode = 1 })
