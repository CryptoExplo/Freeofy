// SPDX-License-Identifier: AGPL-3.0-only
// The modal is a session boundary. No access until the two fingerprints match
// and the desktop user approves. The phone never supplies paths, URLs or IPC.
'use strict'
function webTrack(t, number) {
  return { number, title: t.title.slice(0, 300), artist: (t.artist || '').slice(0, 200),
    album: (t.album || '').slice(0, 200), favorite: favorites.has(t.id),
    type: t.type, video: t.video, name: t.id.split('/').pop().slice(-240) }
}
// Match earlier direct copies without sending folder paths or reading audio again.
async function phoneKey(value) {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value))
  return Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2,'0')).join('')
}
async function sendMusic(send, signal) {
  const songs = [], positions = new Map()
  tracks.forEach((t, number) => {
    if (t.video || !t.type.startsWith('audio/')) return
    positions.set(t.id, songs.length)
    songs.push({ t, number })
  })
  if (songs.length > 50000) throw Error('This folder has more than 50,000 songs.')
  await send({ kind:'music', source:await phoneKey('music/' + key), total:songs.length })
  // Small messages also fit WebRTC channels with a 16 KiB message limit.
  for (let i = 0; i < songs.length; i += 32) {
    signal.throwIfAborted()
    const items = await Promise.all(songs.slice(i, i + 32).map(async ({ t, number }) => ({
      number, trackKey:await phoneKey(key + '/' + t.id), bytes:t.bytes || 0
    })))
    await send({ kind:'songs', items })
  }
  // Positions refer to the audio index, preserving repeats and album order.
  for (const [kind, groups] of [['playlist', state.playlists], ['album', albums()]]) {
    for (const group of groups) {
      const name = [group.name, group.artist].filter(Boolean).join(' · ').slice(0, 1024)
      const ids = group.tracks.map(id => positions.get(id)).filter(i => i !== undefined)
      for (let i = 0; i === 0 || i < ids.length; i += 1024) {
        signal.throwIfAborted()
        await send({ kind, name, ids:ids.slice(i, i + 1024), more:i + 1024 < ids.length })
      }
    }
  }
  await send({ kind:'musicReady' })
}
async function sendTrack(t, send, signal, progress, metadata, music) {
  const res = await fetch(t.url, { signal })
  const bytes = Number(res.headers.get('Content-Length'))
  if (!res.ok || !bytes || bytes > 512 * 1024 ** 2 || (music && t.bytes !== bytes)) {
    await res.body?.cancel()
    if (bytes > 512 * 1024 ** 2) throw Error('File exceeds 512 MiB.')
    throw Error('File missing, empty or changed. Rescan the desktop folder.')
  }
  const cover = await fetch(t.url.replace('/media/', '/cover/'), { signal }).then(r => r.ok ? r.blob() : null).catch(() => null)
  const art = cover && cover.size <= 2 * 1024 ** 2 && /^image\/(jpeg|png|webp)$/.test(cover.type) ? cover : null
  const meta = webTrack(t, tracks.indexOf(t))
  meta.trackKey = await phoneKey(key + '/' + t.id)
  if (metadata) Object.assign(meta, metadata)
  await send({ kind: 'start', ...meta, bytes, art: art?.size || 0, artType: art?.type })
  let sent = 0
  for (const stream of [art?.stream(), res.body]) {
    if (!stream) continue
    for await (const part of stream) {
      for (let i = 0; i < part.length; i += 16384) {
        signal.throwIfAborted()
        await send(part.subarray(i, i + 16384))
      }
      sent += part.length
      progress('Sending ' + meta.title + ' · ' + Math.floor(100 * sent / (bytes + (art?.size || 0))) + '%')
    }
  }
  if (sent !== bytes + (art?.size || 0)) throw Error('File changed during transfer.')
  await send({ kind: 'end' })
}

let reportDownload
freeofy.onProgress(text => reportDownload?.(text))
$('iphone').onclick = () => {
  if (!key || busy) return notice('Choose a folder and finish the current transfer first.')
  const body = el('div'), status = el('p')
  body.append(el('p', 'Open cryptoexplo.github.io/Freeofy/ in Safari and add it to your Home Screen. Choose Settings → Connect on the same network.'),
    el('p', 'PeerJS sets up the connection over the internet. Your songs transfer directly. Keep this window open. Only save authorized media.'), status)
  popup('iPhone & iPad', body, [])
  const controller = new AbortController()
  const progress = text => { status.textContent = text }
  let stop, send, approved = false, working = false, downloading = false
  let idleTimer
  function idle() {
    clearTimeout(idleTimer)
    idleTimer = setTimeout(() => stop?.('Session expired. Use a new code.'), 180000)
  }
  async function request(msg) {
    if (!approved || working || !msg) return
    clearTimeout(idleTimer)
    working = true
    try {
      if (msg.kind === 'music') {
        progress('Preparing songs, playlists and albums…')
        await sendMusic(send, controller.signal)
        progress('Music library sent. Waiting for song requests…')
        return
      }
      if (msg.kind === 'list') {
        const start = msg.start
        if (!Number.isSafeInteger(start) || start < 0 || start > tracks.length) throw Error('Check the library again.')
        const items = tracks.slice(start, start + 16).map((t, i) => webTrack(t, start + i))
        return await send({ kind: 'list', start, total: tracks.length, items })
      }
      let t, metadata
      if (msg.kind === 'copy' && Number.isSafeInteger(msg.number)) {
        t = tracks[msg.number]
        if (msg.music && (t?.video || !t?.type.startsWith('audio/'))) throw Error('Audio track unavailable.')
      } else if (msg.kind === 'search' || msg.kind === 'save') {
        const search = msg.kind === 'search'
        if (search ? typeof msg.query !== 'string' || !msg.query.trim() || msg.query.length > 300 :
          typeof msg.id !== 'string' || !/^[\w-]{11}$/.test(msg.id)) throw Error('Check the request.')
        const mode = search ? 'search' : msg.video === true ? 'video' : 'audio'
        if (!search) {
          const suffix = ' - ' + msg.id + '.'
          t = tracks.find(item => item.video === (mode === 'video') && item.id.startsWith(mode === 'video' ? 'Video/' : 'Audio/') &&
            item.id.slice(0, item.id.lastIndexOf('.') + 1).endsWith(suffix))
        }
        if (!t) {
          progress(search ? 'Looking up a recording…' : 'Saving to your computer…')
          downloading = true
          reportDownload = text => {
            if (!downloading || controller.signal.aborted || !/^Downloading · [\d.]+%$/.test(text)) return
            progress(text)
            send({ kind:'progress', text }).catch(() => stop?.())
          }
          const out = await transfer({ mode, query: search ? msg.query : 'https://youtu.be/' + msg.id }, true, true)
          downloading = false
          controller.signal.throwIfAborted()
          if (!out || out.error) throw Error(out?.error || 'Desktop is busy. Retry shortly.')
          if (search) {
            const items = out.results.map(item => ({ id: item.id, title: item.title.slice(0, 300), artist: String(item.channel || '').slice(0, 200) }))
            progress('Choose a recording on your phone.')
            return await send({ kind: 'matches', items })
          }
          t = index.get(out.saved)
        }
        if (t) metadata = { title: t.title.replace(' - ' + msg.id, '').slice(0, 300) }
      }
      if (!t) throw Error('Track unavailable. Refresh the library.')
      await sendTrack(t, send, controller.signal, progress, metadata, msg.music)
      progress('Sent to phone. Ready for the next track.')
    } catch (err) {
      if (controller.signal.aborted) return
      progress('Transfer interrupted. Retry on your phone.')
      const title = msg.music && Number.isSafeInteger(msg.number) && tracks[msg.number]?.title
      const reason = title ? title.slice(0, 120) + ' · ' + err.message : err.message
      await send({ kind: 'error', message: reason.slice(0, 250) }).catch(() => stop?.())
    } finally {
      working = downloading = false
      reportDownload = null
      if (approved) idle()
    }
  }
  function close(reason) {
    clearTimeout(idleTimer)
    controller.abort()
    send = stop = null
    if (downloading) freeofy.cancel()
    reportDownload = null
    approved = false
    body.replaceChildren(el('p', reason))
  }
  function start() {
    progress('Creating a private session…')
    try {
      stop = phoneLink.connect({
        ready: async code => {
          progress('In Settings, scan this square or enter these digits within five minutes.')
          const qr = await freeofy.iphoneQr(code)
          if (!send && !controller.signal.aborted) body.append(qrCanvas(qr), el('h2', phoneLink.label(code)))
        },
        paired: (check, writer) => {
          idle()
          send = writer
          const allow = el('button', 'Codes match · Allow sync')
          allow.className = 'primary'
          body.replaceChildren(el('p', 'Compare this code on your phone.'), el('h2', check),
            el('p', 'Allow this phone to copy songs, videos, playlists and albums and request YouTube searches and saves for this batch?'), allow)
          allow.onclick = () => {
            idle()
            approved = true
            progress('Connected. On your phone, choose Settings → Sync all music to copy songs, playlists and albums without videos. Keep both apps open.')
            body.replaceChildren(status, el('p', 'Disconnects after the batch or three idle minutes. Close to stop now.'))
            send({ kind: 'approved', music: true }).catch(() => stop?.())
          }
        },
        receive: request, closed: close
      })
    } catch { close('Unable to start. Check your internet connection.') }
  }
  const pair = el('button', 'Create connection code')
  pair.className = 'primary'
  pair.onclick = () => { pair.remove(); start() }
  body.append(pair)
  dialog.addEventListener('beforetoggle', () => stop?.(), { once: true })
}
