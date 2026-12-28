// SPDX-License-Identifier: AGPL-3.0-only
'use strict'
const limit = 512 * 1024 ** 2
let pending = JSON.parse(localStorage.getItem('freeofy.queue') || '[]')
let stopLink, sendMessage, active, receiving, codeCheck, paired = false, timeout, message = ''
let catalog = [], listing = false, searchKind = 'name', videoMode = false
let holdRequests = false
const persist = () => localStorage.setItem('freeofy.queue', JSON.stringify(pending))
function forgetSaved(id) {
  pending = pending.filter(job => job.saved !== id)
  persist()
}
function videoID(text) {
  let url
  try { url = new URL(text) } catch { return null }
  if (url.protocol !== 'https:' || url.username || url.password || url.port) return null
  const host = url.hostname.replace(/^www\./,'')
  const value = host === 'youtu.be' ? url.pathname.slice(1) :
    ['youtube.com','music.youtube.com','m.youtube.com'].includes(host) ?
      url.pathname === '/watch' ? url.searchParams.get('v') :
        /^\/(?:shorts|embed|live)\/([\w-]+)\/?$/.exec(url.pathname)?.[1] : ''
  return /^[\w-]{11}$/.test(value || '') ? value : null
}
function searchPage() {
  const byName = searchKind === 'name'
  const input = field(byName ? 'Song name and artist' : 'https://youtu.be/…')
  input.type = byName ? 'search' : 'url'
  input.maxLength = byName ? 300 : 2048
  const choice = (title, kind) => btn(title, () => { searchKind = kind; searchPage() }, 'pill' + (kind === searchKind ? ' active' : ''))
  const format = el('select')
  format.setAttribute('aria-label','Format')
  format.append(new Option('Audio','audio'), new Option('Video','video'))
  format.value = videoMode ? 'video' : 'audio'
  format.onchange = () => { videoMode = format.value === 'video' }
  const submit = () => {
    const query = input.value.trim()
    const id = byName ? null : videoID(query)
    if (!byName && !id) return toast('Paste an HTTPS YouTube video link.')
    if (byName && (!query || query.length > 300 || /:\/\/|[\x00-\x1f]/.test(query))) return toast('Enter a song name or choose Paste YouTube link.')
    if (pending.some(j => !j.copy && j.video === videoMode && (id ? id === j.id : j.query?.toLowerCase() === query.toLowerCase()))) {
      go('Downloads')
      return toast('Already in Downloads.')
    }
    if (pending.length >= 200) return toast('Clear old requests before adding more.')
    pending.push({ query: id ? 'https://youtu.be/' + id : query, id, video: videoMode })
    try { persist() } catch { pending.pop(); return toast('Queue could not be saved. Check available space.') }
    go('Downloads')
    pump()
  }
  input.onkeydown = e => { if (e.key === 'Enter') submit() }
  page.replaceChildren(el('h1','Download Later'),
    el('p', paired ? 'Connected to Freeofy Desktop.' : 'Save a request here. Your computer will handle it when you connect.'),
    group('bar',choice('Search by name','name'),choice('Paste YouTube link','link')),
    input,format,btn(paired ? byName ? 'Search on computer' : 'Save with computer' : 'Add to queue',submit,'primary wide'),
    el('p', byName ? 'Pick a recording from the results before saving. Searches go to YouTube through your computer.' :
      'A video link queues that exact recording. Only save media you have permission to download.'),
    btn('View downloads', () => go('Downloads'),'link wide'))
}
function refreshSync() {
  if (screenName === 'Settings' || screenName === 'Downloads') render()
}
function downloadsPage() {
  page.append(el('h1','Downloads'))
  musicStatus()
  if (music) return
  page.append(btn(paired ? 'Connected · Browse computer' : 'Connect computer', () => go('Settings'),'wide pill'))
  if (!pending.length) page.append(el('p','Queue a song by name or paste a YouTube link.'))
  page.append(btn('New request', () => go('Search'),'link wide'))
  for (const job of pending) {
    const box = group('box')
    const status = job.saved ? 'Saved on this device' : job.error || (job === active ? message :
      job.items ? 'Choose a recording' : paired ? 'Queued' : 'Waiting for computer')
    box.append(el('strong', job.title || job.query), el('small',(job.video ? 'Video' : 'Audio') + ' · ' + status))
    if (job.items) for (const hit of job.items) {
      const b = btn(hit.title, () => {
        job.id = hit.id
        job.title = hit.title
        delete job.items
        persist()
        render()
        pump()
      },'wide')
      b.append(el('small',hit.artist))
      box.append(b)
    }
    if (job.error && !job.copy) box.append(btn('Retry', () => { delete job.error; persist(); render(); pump() },'link'))
    if (job.saved) box.append(btn('Play', () => {
      const t = library.find(t => t.id === job.saved)
      if (t) play(t, library)
      else toast('Copy missing. Clear this request and add it again.')
    },'link'))
    if (job !== active) box.append(btn(job.saved ? 'Clear' : 'Remove', () => {
      pending = pending.filter(x => x !== job)
      persist()
      if (paired && !listing && !active && !pending.some(j => !j.saved && !j.error)) stopLink?.()
      render()
    }))
    else box.append(btn('Stop and disconnect', () => stopLink?.()))
    page.append(box)
  }
}
function idle() {
  clearTimeout(timeout)
  timeout = setTimeout(() => stopLink?.('Session expired. Use a new code.'), 180000)
}
function resetTimeout() {
  clearTimeout(timeout)
  timeout = setTimeout(() => stopLink?.('Transfer timed out. Reconnect to retry.'), 180000)
}
function write(value) {
  const session = stopLink
  sendMessage(value).catch(() => session?.('Connection lost.'))
}
function pump() {
  if (!paired || active || listing || music) return
  active = pending.find(j => (!holdRequests || j.copy) && !j.saved && !j.error && !j.items)
  if (!active) return
  message = active.copy ? 'Preparing transfer…' : active.id ? 'Saving on computer…' : 'Finding recordings…'
  resetTimeout()
  refreshSync()
  write(active.copy ? { kind: 'copy', number: active.number } : active.id ?
    { kind:'save', id:active.id, video:active.video } : { kind:'search', query:active.query })
}
function finish(job, error, storageFailed = false) {
  if (job !== active) return
  clearTimeout(timeout)
  if (error) job.error = error
  receiving = null
  active = null
  if (music) {
    if (error) {
      music.failed++
      music.error = error
      if (storageFailed) return stopLink(error)
    } else music.saved++
    return nextSong()
  }
  persist()
  refreshSync()
  pump()
  if (!active && !listing && (holdRequests || !pending.some(j => j.items))) stopLink?.('Finished. Disconnected.')
  else if (!active && !listing) idle()
}
function listComputer(start = 0) {
  listing = true
  if (!start) catalog = []
  resetTimeout()
  write({ kind:'list', start })
  refreshSync()
}
function enqueueCopies(items) {
  if (music) return
  let count = 0
  for (const t of items) {
    if (pending.length >= 200) break
    if (pending.some(j => j.copy && j.number === t.number && !j.saved && !j.error)) continue
    pending.push({ copy:true, number:t.number, title:t.title, video:t.video })
    count++
  }
  persist()
  go('Downloads')
  toast(count + ' queued. Up to 200 requests at a time.')
  pump()
}
function receive(msg) {
  if (!msg) throw Error()
  if (msg.kind === 'approved' && codeCheck && !paired) {
    paired = true
    musicSupported = msg.music === true
    codeCheck = ''
    idle()
    if (!holdRequests && pending.some(j => !j.saved && !j.error)) go('Downloads')
    else refreshSync()
    pump()
    return
  }
  if (!paired) throw Error()
  if (music && !music.ready) return receiveMusic(msg)
  if (listing && msg.kind === 'list') {
    if (msg.start !== catalog.length || !Array.isArray(msg.items) || msg.items.length > 16 ||
        msg.total > 50000 || msg.total < msg.start || (!msg.items.length && msg.start < msg.total)) throw Error()
    catalog.push(...msg.items)
    if (catalog.length < msg.total) {
      resetTimeout()
      write({ kind:'list', start:catalog.length })
    } else {
      listing = false
      idle()
      refreshSync()
      if (!catalog.length) toast('No tracks in this desktop folder.')
      pump()
    }
    return
  }
  if (!active) throw Error()
  if (msg.kind === 'progress' && /^Downloading · [\d.]+%$/.test(msg.text)) {
    message = msg.text
    resetTimeout()
    if (screenName === 'Downloads') render()
    return
  }
  if (msg.kind === 'error') return finish(active, String(msg.message).slice(0,250))
  if (msg.kind === 'matches' && !active.id && !active.copy && !receiving) {
    if (!Array.isArray(msg.items) || msg.items.length > 8) throw Error()
    if (!msg.items.length) return finish(active, 'No recordings found.')
    active.items = msg.items
    return finish(active)
  }
  if (msg.kind === 'start' && !receiving) {
    if (music && (msg.video !== false || !/^audio\//.test(msg.type) || msg.number !== active.number ||
        active.expected !== 'desktop:' + msg.trackKey + '/' + msg.bytes)) throw Error()
    if (!Number.isSafeInteger(msg.bytes) || msg.bytes < 1 || msg.bytes > limit ||
        !Number.isSafeInteger(msg.art) || msg.art < 0 || msg.art > 2097152 ||
        (msg.art && !/^image\/(webp|png|jpeg)$/.test(msg.artType)) ||
        !/^(audio|video)\/[a-z0-9.-]+$/i.test(msg.type) || typeof msg.name !== 'string' ||
        !/^[a-f0-9]{64}$/.test(msg.trackKey) ||
        typeof msg.title !== 'string' || typeof msg.artist !== 'string') throw Error()
    receiving = { info:msg, total:msg.bytes+msg.art, size:0, chunks:[], percent:-1 }
    resetTimeout()
    return
  }
  if (!receiving || receiving.saving) throw Error()
  const r = receiving
  if (msg instanceof ArrayBuffer && r.size + msg.byteLength <= r.total) {
    r.size += msg.byteLength
    r.chunks.push(msg)
    if (r.chunks.length === 128) r.chunks = [new Blob(r.chunks)]
    const percent = Math.floor(r.size * 100 / r.total)
    if (percent !== r.percent) {
      r.percent = percent
      message = 'Receiving ' + percent + '%'
      resetTimeout()
      if (music) updateMusic()
      else if (screenName === 'Downloads') render()
    }
    return
  }
  if (msg.kind !== 'end' || r.size !== r.total) throw Error()
  r.saving = true
  const { title, artist, name, album, video, favorite, art, artType, type, bytes } = r.info
  const job = active
  const blob = new Blob(r.chunks)
  const id = job.copy ? 'desktop:' + r.info.trackKey + '/' + bytes : 'yt:' + job.id + '/' + job.video
  const meta = { id, title, artist, name, album, video, favorite, type, trackKey:r.info.trackKey,
    art:art ? blob.slice(0,art,artType) : null }
  storeFile(meta, blob.slice(art, r.total, type)).then(() => {
    job.saved = id
    job.title = title
    finish(job)
    if (screenName === 'Home' || screenName === 'Library') render()
  }, () => finish(job, 'Could not save. Check free space.', true))
}
function join(value) {
  const code = value.replace(/\s/g,'')
  if (!phoneLink.valid(code)) return toast('Enter the 12 digits from Freeofy Desktop.')
  if (!window.RTCPeerConnection) return toast('WebRTC is unavailable. Open Freeofy in Safari on your iPhone or iPad.')
  navigator.storage?.persist?.().catch(() => {})
  try {
    stopLink = phoneLink.connect({ code,
      paired: (check, send) => {
        sendMessage = send
        codeCheck = check
        idle()
        go('Settings')
      }, receive,
      closed: reason => {
        clearTimeout(timeout)
        if (music) endMusic(reason)
        codeCheck = null
        stopLink = sendMessage = active = receiving = null
        paired = listing = musicSupported = holdRequests = false
        catalog = []
        // Desktop index positions only make sense during the approved session.
        pending = pending.filter(j => !j.copy || j.saved)
        for (const job of pending) delete job.number
        persist()
        refreshSync()
        toast(reason)
      }
    })
    refreshSync()
  } catch { toast('Unable to connect. Use Safari with WebRTC enabled.') }
}
async function scan() {
  const preview = el('video')
  preview.muted = true
  preview.playsInline = true
  let stream
  modal('Scan desktop code', preview)
  const release = () => stream?.getTracks().forEach(t => t.stop())
  sheet.addEventListener('close', release, { once:true })
  try {
    stream = await navigator.mediaDevices.getUserMedia({video:{facingMode:{ideal:'environment'},width:640}, audio:false})
    if (!sheet.open) return release()
    preview.srcObject = stream
    await preview.play()
    const canvas = el('canvas')
    const ctx = canvas.getContext('2d', {willReadFrequently:true})
    canvas.width = preview.videoWidth
    canvas.height = preview.videoHeight
    function read() {
      if (!sheet.open || !stream.active) return
      ctx.drawImage(preview,0,0)
      const frame = ctx.getImageData(0,0,canvas.width,canvas.height)
      const result = jsQR(frame.data,frame.width,frame.height)
      const match = /^Freeofy-iOS-(\d{12})$/.exec(result?.data || '')
      if (match) { sheet.close(); release(); join(match[1]) }
      else setTimeout(read,230)
    }
    read()
  } catch { release(); sheet.close(); toast('Camera unavailable. Enter the code instead.') }
}
function settingsPage() {
  page.append(el('h1','Computer sync'))
  if (stopLink) {
    if (codeCheck) page.append(el('p','Compare these groups on your computer. Approve only if both screens match.'), el('h2',codeCheck))
    else page.append(el('p',paired ? 'Connected until this batch finishes. Keep both apps open.' : 'Connecting…'))
    if (!paired) page.append(btn('Disconnect', () => stopLink(), 'pill'))
  } else {
    const input = field('12-digit connection code')
    input.inputMode = 'numeric'
    input.maxLength = 16
    page.append(el('p','On your computer, choose a library folder and open iPhone & iPad → Create connection code. Connect on the same Wi-Fi, then choose Sync all music here.'))
    if (pending.some(j => !j.saved && !j.error)) {
      const pause = el('input')
      pause.type = 'checkbox'
      pause.checked = holdRequests
      pause.onchange = () => { holdRequests = pause.checked }
      const label = el('label')
      label.append(pause, ' Leave queued requests for later')
      page.append(label, el('p','Otherwise approval starts your queued downloads.'))
    }
    page.append(btn('Scan desktop code',scan,'primary wide'), input, btn('Connect',() => join(input.value),'pill wide'),
      el('p','PeerJS helps the devices connect over the internet. Your files travel directly. You disconnect when the batch finishes.'))
  }
  if (music || !stopLink) musicStatus()
  if (paired && !music) {
    if (musicSupported) {
      const all = btn('Sync all music',syncMusic,'primary wide')
      all.disabled = !!active || listing
      page.append(all, el('p','Copy all songs, playlists and albums. Skip videos and songs already saved from this folder.'))
    } else page.append(el('p','Update Freeofy Desktop to 0.7.4 or later to sync all music, playlists and albums.'))
    const b = btn(listing ? 'Reading library…' : 'Browse computer', () => listComputer(), 'pill wide')
    b.disabled = !!active || listing
    page.append(b, btn('Disconnect', () => stopLink(), 'link wide'))
    if (catalog.length && !listing) {
      const input = field('Filter computer tracks')
      const content = group('')
      input.oninput = () => {
        const found = catalog.filter(t => (t.title + ' ' + t.artist).toLowerCase().includes(input.value.toLowerCase()))
        content.replaceChildren(btn('Copy matching tracks (' + found.length + ')', () => enqueueCopies(found), 'link'))
        for (const t of found.slice(0,100)) {
          content.append(group('row', copy(t.title,t.artist), btn('Copy', () => enqueueCopies([t]),'pill')))
        }
        if (found.length > 100) content.append(el('p','Showing 100 tracks. Filter to narrow the results.'))
      }
      input.oninput()
      page.append(input,content)
    }
  }
  const size = library.reduce((n,t) => n+t.size,0)
  const storage = el('p',library.length + (library.length === 1 ? ' track' : ' tracks') + ' · ' + (size/1048576).toFixed(1) + ' MB stored')
  navigator.storage?.estimate?.().then(s => {
    if (s.quota) storage.append(' · ' + ((s.quota-s.usage)/1073741824).toFixed(1) + ' GB available to this site')
  }).catch(() => {})
  page.append(el('h2','On this device'), storage, btn('Import from Files', () => $('files').click(),'pill wide'),
    el('p','Keep a backup. iOS may clear site storage. Use a track’s options to export a copy to Files.'),
    el('h2','Install Freeofy'),el('p','In Safari choose Share → Add to Home Screen. Open the icon before importing music.'),
    el('small','Freeofy Web · AGPL-3.0-only'))
  for (const [name,url] of [['Source','https://github.com/CryptoExplo/Freeofy/tree/main/web'],['Privacy','https://github.com/CryptoExplo/Freeofy/blob/main/PRIVACY.md'],['License','LICENSE.txt']]) {
    const a = el('a',name)
    a.href = url
    a.target = '_blank'
    a.rel = 'noopener noreferrer'
    page.append(a, '  ')
  }
}
pending = pending.filter(j => !j.copy || j.saved)
for (const job of pending) delete job.number
if (localStorage.getItem('freeofy.queue')) persist()
