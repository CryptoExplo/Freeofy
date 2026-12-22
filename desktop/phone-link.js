// SPDX-License-Identifier: AGPL-3.0-only
// Common to the installed web app and Electron. No TURN server, cloud file
// storage or relay. PeerServer only exchanges connection setup messages.
globalThis.phoneLink = (() => {
  const prefix = 'freeofy-v2-'
  const random = () => crypto.getRandomValues(new Uint32Array(3))
    .reduce((s, n) => s + String(n % 10000).padStart(4, '0'), '')
  const valid = s => /^\d{12}$/.test(s)
  const label = s => s.match(/.{4}/g).join(' ')
  async function checkCode(pc) {
    const fingerprint = desc => {
      const fp = /^a=fingerprint:sha-256 ([a-f0-9:]{95})\r?$/im.exec(desc.sdp)?.[1]
      if (!fp) throw Error('Missing connection fingerprint')
      return fp.toUpperCase()
    }
    const pair = [fingerprint(pc.localDescription), fingerprint(pc.remoteDescription)].sort()
    const sum = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(pair.join('/')))
    return label(Array.from(new Uint8Array(sum, 0, 6), n => n.toString(16).padStart(2, '0')).join('').toUpperCase())
  }
  const delay = ms => new Promise(resolve => setTimeout(resolve, ms))
  async function send(connection, value) {
    const channel = connection.dataChannel
    while (connection.open && channel.bufferedAmount > 512 * 1024) await delay(25)
    if (!connection.open || channel.readyState !== 'open') throw Error('Connection closed')
    channel.send(value instanceof Uint8Array ? value : JSON.stringify(value))
  }
  function connect({ code, ready, paired, receive, closed }) {
    const host = !code
    const id = host ? random() : code
    if (!valid(id)) throw Error('Enter the 12 digits shown on your computer.')
    const peer = new Peer(prefix + (host ? id : crypto.randomUUID()), {
      secure: true, config: { iceServers: [] }
    })
    let conn, ended = false, timer, opened = false
    function stop(reason = 'Disconnected') {
      if (ended) return
      ended = true
      clearTimeout(timer)
      conn?.close()
      peer.destroy()
      closed(reason)
    }
    const fail = () => stop('Could not connect. Check the code, internet and local Wi-Fi access.')
    timer = setTimeout(fail, 30000)
    function bind(c) {
      if (conn || c.serialization !== 'raw' || !c.peer.startsWith(prefix)) return c.close()
      conn = c
      clearTimeout(timer)
      timer = setTimeout(fail, 30000)
      c.on('close', () => stop())
      c.on('error', fail)
      c.on('open', async () => {
        try {
          clearTimeout(timer)
          c.dataChannel.binaryType = 'arraybuffer'
          const check = await checkCode(c.peerConnection)
          if (ended) return
          opened = true
          paired(check, value => send(c, value))
        } catch { fail() }
      })
      c.on('data', value => {
        if (ended || !opened) return
        try {
          if (typeof value === 'string' && value.length <= 65536) receive(JSON.parse(value))
          else if (value instanceof ArrayBuffer && value.byteLength <= 16384) receive(value)
          else fail()
        } catch { fail() }
      })
    }
    peer.on('connection', c => host ? bind(c) : c.close())
    peer.on('call', c => c.close())
    peer.on('open', () => {
      if (host) {
        clearTimeout(timer)
        timer = setTimeout(() => stop('Code expired. Create a new connection.'), 300000)
        ready(id)
      } else bind(peer.connect(prefix + id, { serialization: 'raw', reliable: true }))
    })
    peer.on('error', () => { if (!opened) fail() })
    peer.on('disconnected', () => { if (!opened) fail() })
    return stop
  }
  return { connect, label, valid, checkCode }
})()
