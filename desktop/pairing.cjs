// SPDX-License-Identifier: AGPL-3.0-only
const { randomBytes, createHmac, timingSafeEqual } = require('node:crypto')
const { createSocket } = require('node:dgram')
const { networkInterfaces } = require('node:os')
const { privateAddress } = require('./sync.cjs')
const qrcode = require('qrcode-generator')

function matrix(hosts, key) {
  const qr = qrcode(0, 'M')
  qr.addData(['Freeofy1', hosts.join(','), key].join('|'))
  qr.make()
  const indexes = Array.from({ length: qr.getModuleCount() }, (_, i) => i)
  return indexes.map(y => indexes.map(x => qr.isDark(y, x)))
}

function verifyReply(bytes, key) {
  if (bytes.length !== 129) return
  const reply = bytes.toString()
  if (!/^[A-F0-9]{64}\.[a-f0-9]{64}$/.test(reply)) return
  const [pin, proof] = reply.split('.')
  const expected = createHmac('sha256', key).update(pin).digest()
  if (timingSafeEqual(expected, Buffer.from(proof, 'hex'))) return pin
}

// Listen only while the invitation is visible. No pairing credentials cross UDP.
function scan(signal, show) {
  const hosts = Object.values(networkInterfaces()).flat().filter(i => !i.internal && privateAddress(i.address))
    .map(i => i.address).slice(0, 8)
  if (!hosts.length) throw Error('Check your Wi-Fi or Ethernet connection. No private address found.')
  const code = randomBytes(32).toString('hex')
  const grid = matrix(hosts, code)
  signal.throwIfAborted()
  return new Promise((resolve, reject) => {
    const udp = createSocket('udp4')
    const timeout = setTimeout(() => finish(Error('QR code expired. Open Phone sync and try again.')), 300000)
    const cancel = () => finish(Error('Canceled'))
    let closed = false
    function finish(error, response) {
      if (closed) return
      closed = true
      clearTimeout(timeout)
      signal.removeEventListener('abort', cancel)
      udp.close()
      if (error) reject(error)
      else resolve(response)
    }
    signal.addEventListener('abort', cancel, { once: true })
    udp.on('error', () => finish(Error('Check UDP port 39522 or use manual pairing.')))
    udp.on('message', (bytes, { address }) => {
      if (!privateAddress(address)) return
      const pin = verifyReply(bytes, code)
      if (pin) finish(null, { host: address, code, pin })
    })
    udp.bind(39522, () => { if (!closed) show(grid) })
  })
}

module.exports = { matrix, scan, verifyReply }
