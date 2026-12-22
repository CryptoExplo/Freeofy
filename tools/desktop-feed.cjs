// SPDX-License-Identifier: AGPL-3.0-only
const crypto = require('node:crypto')
const fs = require('node:fs')
const path = require('node:path')
const desktop = path.resolve(__dirname, '../desktop')
const privateKey = crypto.createPrivateKey({
  key: Buffer.from(fs.readFileSync(0, 'utf8').trim(), 'base64'), type: 'pkcs8', format: 'der'
})
const publicKey = crypto.createPublicKey(privateKey).export({ format: 'der', type: 'spki' }).toString('base64')
const folder = process.argv[2]
if (!folder) {
  console.log(publicKey)
} else {
  const { version } = require('../desktop/package.json')
  const { readFeed, assets } = require('../desktop/updates.cjs')
  const notes = fs.readFileSync(path.join(desktop, 'release-notes.txt'), 'utf8').trim()
  const checksums = fs.readFileSync(path.join(folder, 'Freeofy-Desktop-SHA256SUMS.txt'), 'ascii').split(/\r?\n/)
  const deferMac = process.argv[3] === '--defer-mac'
  const platforms = Object.keys(assets).filter(id => !deferMac || !id.startsWith('darwin-'))
  const macSums = path.join(folder, 'Freeofy-macOS-SHA256SUMS.txt')
  const macChecks = fs.existsSync(macSums) ? fs.readFileSync(macSums, 'ascii').split(/\r?\n/) : checksums
  const files = {}
  for (const name of [...platforms.map(id => assets[id]), 'Freeofy-Windows-x64.zip', 'Freeofy-Linux-x64.tar.gz']) {
    const data = fs.readFileSync(path.join(folder, name))
    const sha256 = crypto.hash('sha256', data)
    const expected = name.endsWith('.dmg') ? macChecks : checksums
    if (!expected.includes(sha256 + '  ' + name)) throw Error('Checksum mismatch for ' + name)
    files[name] = { size: data.length, sha256 }
  }
  const payload = JSON.stringify({ version, notes, files })
  const signature = crypto.sign(null, Buffer.from(payload), privateKey).toString('base64')
  const envelope = { payload, signature }
  if (deferMac) {
    // Only the website can point to different releases. Never advertise an old
    // Mac disk image as an update under the new Windows and Linux version.
    const old = JSON.parse(fs.readFileSync(path.join(desktop, 'updates.json'), 'utf8'))
    envelope.macDownloads = old.macDownloads || old
    for (const id of ['darwin-arm64', 'darwin-x64']) readFeed(JSON.stringify(envelope.macDownloads), id)
  }
  const feed = JSON.stringify(envelope) + '\n'
  for (const platform of platforms) readFeed(feed, platform)
  const readme = path.resolve(desktop, '../README.md')
  const next = require('./downloads.cjs').readmeFor(fs.readFileSync(readme, 'utf8'), feed)
  fs.writeFileSync(readme, next)
  fs.writeFileSync(path.join(desktop, 'updates.json'), feed)
}
