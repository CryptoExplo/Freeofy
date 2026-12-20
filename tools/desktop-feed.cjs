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
  const files = {}
  for (const name of [...Object.values(assets), 'Freeofy-Windows-x64.zip', 'Freeofy-Linux-x64.tar.gz']) {
    const data = fs.readFileSync(path.join(folder, name))
    const sha256 = crypto.hash('sha256', data)
    if (!checksums.includes(sha256 + '  ' + name)) throw Error('Checksum mismatch for ' + name)
    files[name] = { size: data.length, sha256 }
  }
  const payload = JSON.stringify({ version, notes, files })
  const signature = crypto.sign(null, Buffer.from(payload), privateKey).toString('base64')
  const feed = JSON.stringify({ payload, signature }) + '\n'
  for (const platform of Object.keys(assets)) readFeed(feed, platform)
  const readme = path.resolve(desktop, '../README.md')
  const next = require('./downloads.cjs').readmeFor(fs.readFileSync(readme, 'utf8'), feed)
  fs.writeFileSync(readme, next)
  fs.writeFileSync(path.join(desktop, 'updates.json'), feed)
}
