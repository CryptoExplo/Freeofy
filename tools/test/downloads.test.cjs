// SPDX-License-Identifier: AGPL-3.0-only
const assert = require('node:assert/strict')
const test = require('node:test')
const fs = require('node:fs')
const path = require('node:path')
const { readmeFor, releaseChanges, downloadInfo } = require('../downloads.cjs')
const { readFeed } = require('../../desktop/updates.cjs')

const read = name => fs.readFileSync(path.resolve(__dirname, '../..', name), 'utf8')
const feed = read('desktop/updates.json')
const summary = 'Release summary.\n\nSource and checksums.'
function releases() {
  const macTag = 'desktop-v' + downloadInfo(feed, 'darwin-arm64').version
  const desktop = {
    tag_name: 'desktop-v' + readFeed(feed, 'win32').version,
    assets: ['linux', 'win32', 'darwin-arm64', 'darwin-x64'].map(platform => {
      const { url, sha256, size } = downloadInfo(feed, platform)
      return { name: url.split('/').pop(), state: 'uploaded', size, browser_download_url: url, digest: 'sha256:' + sha256 }
    }),
    body: summary
  }
  const android = { tag_name: 'v1.0.0', body: summary,
    assets: [{ name: 'Freeofy.apk', state: 'uploaded', size: 1, digest: 'sha256:' + 'a'.repeat(64) }] }
  const mac = { tag_name: macTag, body: summary, assets: desktop.assets.filter(a => a.name.endsWith('.dmg')) }
  if (macTag === desktop.tag_name) return [desktop, android]
  desktop.assets = desktop.assets.filter(a => !a.name.endsWith('.dmg'))
  return [desktop, android, mac]
}

test('signing a new desktop feed refreshes the README buttons and portable links together', () => {
  const current = read('README.md')
  assert.equal(readmeFor(current.replaceAll(/desktop-v\d+\.\d+\.\d+/g, 'desktop-v0.0.0'), feed), current)
  for (const name of ['android', 'linux']) {
    assert.equal(read('docs/download-' + name + '.svg').replaceAll(/Android|Linux/g, 'Windows'), read('docs/download-windows.svg'))
  }
})

test('only verified releases get buttons, preserving notes, Android summary and older release assets', () => {
  const [desktop, android, ...previous] = releases()
  const draft = { ...android, draft: true, tag_name: 'v1.0.2' }
  const preview = { ...desktop, prerelease: true, tag_name: 'desktop-v1.0.3-beta' }
  const all = [draft, preview, android, desktop, ...previous]
  const apply = tag => {
    for (const { release, body } of releaseChanges(all, tag, feed)) release.body = body
  }
  apply(android.tag_name)
  assert.equal(android.body.split('\n\n')[0], 'Release summary.')
  assert.match(android.body, /latest\/download\/Freeofy\.apk/)
  assert.match(desktop.body, /download-windows\.svg/)
  assert.match(desktop.body, /download-linux\.svg/)
  assert.match(desktop.body, /download-mac-arm64\.svg.*Freeofy-macOS-arm64\.dmg/)
  assert.match(desktop.body, /download-mac-intel\.svg.*Freeofy-macOS-x64\.dmg/)
  assert.match(desktop.body, /download-ios\.svg.*cryptoexplo\.github\.io\/Freeofy\//)
  assert.equal(draft.body, summary)
  assert.equal(preview.body, summary)
  assert.deepEqual(releaseChanges(all, android.tag_name, feed), [])

  const older = { ...desktop, tag_name: 'desktop-v0.0.0', body: desktop.body.replaceAll('\n', '\r\n') }
  const next = { ...android, tag_name: 'v1.0.1', body: summary }
  all.push(older, next)
  apply(next.tag_name)
  assert.equal(older.body, summary.replaceAll('\n', '\r\n'))
  assert.equal(android.body, summary)
  assert.match(next.body, /download-android\.svg/)
  assert.deepEqual(releaseChanges(all, next.tag_name, feed), [])
})

test('incomplete, mismatched or unpublished downloads never replace a working button', () => {
  const [desktop, android, ...previous] = releases()
  const check = () => releaseChanges([desktop, android, ...previous], android.tag_name, feed)
  android.draft = true
  assert.throws(check)
  android.draft = false
  desktop.assets[0].size++
  assert.throws(check)
  desktop.assets = []
  assert.throws(check)
  assert.throws(() => releaseChanges([desktop], desktop.tag_name, feed))
})

test('Mac download links require a signed feed and the matching disk images', () => {
  const [desktop, android, ...previous] = releases()
  const owner = previous[0] || desktop
  owner.assets.find(a => a.name.endsWith('.dmg')).size++
  assert.throws(() => releaseChanges([desktop, android, ...previous], android.tag_name, feed))
  const edited = JSON.parse(feed)
  edited.macDownloads = { ...edited, signature: 'invalid' }
  assert.throws(() => readmeFor(read('README.md'), JSON.stringify(edited)))
})
