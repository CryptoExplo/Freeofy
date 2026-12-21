// SPDX-License-Identifier: AGPL-3.0-only
const { test } = require('node:test')
const assert = require('node:assert/strict')
const crypto = require('node:crypto')
const fs = require('node:fs/promises')
const path = require('node:path')
const os = require('node:os')
const { readFeed, newer, verify, replaceImage, assets } = require('../updates.cjs')
const { privateKey, publicKey } = crypto.generateKeyPairSync('ed25519')
const data = Buffer.from('synthetic installer')
const info = { size: data.length, sha256: crypto.hash('sha256', data) }

function feed(version) {
  const files = Object.fromEntries(Object.values(assets).map(file => [file, info]))
  const payload = JSON.stringify({ version, notes: 'Test', files })
  const signature = crypto.sign(null, Buffer.from(payload), privateKey).toString('base64')
  return JSON.stringify({ payload, signature })
}

test('only a signed release for the right platform is accepted', () => {
  const text = feed('0.11.0')
  assert.throws(() => readFeed(text, 'linux'))
  assert.throws(() => readFeed(text.replace('Test','Other'), 'linux', publicKey))
  assert.throws(() => readFeed(feed('0.11.0-beta'), 'linux', publicKey))
  assert.throws(() => readFeed(text, 'android', publicKey))
  for (const platform of ['linux','win32','darwin-arm64','darwin-x64']) {
    const result = readFeed(text, platform, publicKey)
    assert.equal(result.url, 'https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.11.0/' + assets[platform])
    assert.equal(result.sha256, info.sha256)
  }
  assert.equal(newer('0.11.0','0.9.8'), true)
  assert.equal(newer('0.11.0','0.11.0'), false)
  assert.equal(newer('0.11.0','1.0.0'), false)
})

test('Mac Wi-Fi only checks the default interfaces for both families', () => {
  const { macWifi } = require('../wifi.cjs')
  const ports = 'Hardware Port: Ethernet\nDevice: en0\n\nHardware Port: Wi-Fi\nDevice: en1\n'
  assert.equal(macWifi(ports, ['   interface: en1\n', '']), true)
  assert.equal(macWifi(ports, ['interface: en0']), false)
  assert.equal(macWifi(ports, ['interface: en1', 'interface: utun0']), false)
  assert.equal(macWifi(ports, []), false)
})

test('failed or interrupted swaps leave the original intact, successful swaps keep a recovery copy', async t => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), 'freeofy-update-'))
  t.after(() => fs.rm(dir, { recursive: true, force: true }))
  const target = path.join(dir, 'Freeofy.AppImage')
  const source = path.join(dir, 'download')
  await fs.writeFile(target, 'previous')
  await fs.writeFile(source, 'partial')
  await assert.rejects(verify(source, info))
  await fs.writeFile(source, Buffer.alloc(data.length))
  await assert.rejects(replaceImage(source, target, info))
  assert.equal(await fs.readFile(target, 'utf8'), 'previous')
  await fs.writeFile(source, data)
  await replaceImage(source, target, info)
  await verify(target, info)
  await assert.rejects(replaceImage(source, target, info))
  assert.equal(await fs.readFile(target + '.freeofy-previous', 'utf8'), 'previous')
  assert.equal((await fs.readdir(dir)).length, 3)
})
