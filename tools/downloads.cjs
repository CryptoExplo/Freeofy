// SPDX-License-Identifier: AGPL-3.0-only
// GitHub has one "latest" release, reserved for Android. Desktop follows the
// verified feed used by the Windows and Linux apps.
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const { readFeed } = require('../desktop/updates.cjs')

const repo = 'CryptoExplo/Freeofy'
const base = 'https://github.com/' + repo + '/releases/'
const apk = base + 'latest/download/Freeofy.apk'
const images = 'https://raw.githubusercontent.com/' + repo + '/main/docs/'
const ios = 'https://cryptoexplo.github.io/Freeofy/'
const platforms = { Windows: 'win32', Linux: 'linux', 'Mac-ARM64': 'darwin-arm64', 'Mac-Intel': 'darwin-x64' }

function button(name, url, prefix) {
  const label = name === 'iOS' ? 'Install on iOS' : 'Download for ' + name.replace('-', ' ')
  return '[![' + label + '](' + prefix + 'download-' + name.toLowerCase() + '.svg)](' + url + ')'
}

function downloadInfo(feed, platform) {
  const prior = platform.startsWith('darwin-') && JSON.parse(feed).macDownloads
  return readFeed(prior ? JSON.stringify(prior) : feed, platform)
}

function readmeFor(text, feed) {
  const { version } = readFeed(feed, 'win32')
  const mac = downloadInfo(feed, 'darwin-arm64').version
  const notice = mac === version ? '' : 'The buttons above still download **' + mac +
    '** while GitHub Mac builds are pending. This version retains pairings. Use **Phone sync → Forget phone** to remove a saved phone. One-time sync and in-app update checks require the new Mac release. '
  const next = text.replace(/(\*\*macOS · Experimental\*\* · ).*?(?=\[Mac installation and updates\])/, '$1' + notice)
    .replace(/(https:\/\/github\.com\/CryptoExplo\/Freeofy\/releases\/(?:download|tag)\/desktop-v)\d+\.\d+\.\d+/g,
      (match, prefix, offset, input) => prefix + (input.startsWith('/Freeofy-macOS-', offset + match.length) ? mac : version))
  for (const name of ['Android', 'iOS', ...Object.keys(platforms)]) {
    const url = name === 'Android' ? apk : name === 'iOS' ? ios : downloadInfo(feed, platforms[name]).url
    assert.equal(next.split(button(name, url, 'docs/')).length, 2, 'Expected one current ' + name + ' button')
  }
  return next
}

function checkAsset(release, filename, desktop) {
  assert(release && !release.prerelease && !release.draft, 'Missing public release for ' + filename)
  const asset = release.assets.find(a => a.name === filename && a.state === 'uploaded')
  assert(asset && asset.size > 0 && /^sha256:[a-f0-9]{64}$/.test(asset.digest), 'Missing or incomplete ' + filename)
  if (desktop) {
    assert.equal(asset.browser_download_url, desktop.url)
    assert.equal(asset.size, desktop.size)
    assert.equal(asset.digest, 'sha256:' + desktop.sha256)
  }
}

function releaseChanges(releases, latest, feed) {
  assert.match(latest, /^v\d+\.\d+\.\d+$/, 'Keep Android as GitHub latest')
  const android = releases.find(r => r.tag_name === latest)
  checkAsset(android, 'Freeofy.apk')
  const desktop = releases.find(r => r.tag_name === 'desktop-v' + readFeed(feed, 'win32').version)
  const links = []
  for (const [name, platform] of Object.entries(platforms)) {
    const info = downloadInfo(feed, platform)
    const source = releases.find(r => r.tag_name === 'desktop-v' + info.version)
    checkAsset(source, info.url.split('/').pop(), info)
    if (source !== desktop && name === 'Mac-ARM64') {
      links.push('**Mac ' + info.version + ' · Previous release** · One-time sync requires the upcoming Mac update. Use **Forget phone** to remove saved pairings.')
    }
    links.push(button(name, info.url, images))
  }

  links.push(button('iOS', ios, images))
  const changes = []
  for (const release of releases) {
    if (release.draft || !/^(?:desktop-)?v\d+\.\d+\.\d+$/.test(release.tag_name)) continue
    const original = release.body || ''
    let clean = original.replace(/<!-- freeofy-downloads -->[\s\S]*?<!-- \/freeofy-downloads -->(?:\r?\n\r?\n|$)/g, '')
    // Only 0.5.1 originally embedded an unmarked, version-specific button.
    if (release.tag_name === 'desktop-v0.5.1') {
      clean = clean.replace(/^\[!\[Download for Windows\].*\/Freeofy-Setup\.exe\)\r?\n\r?\n/, '')
        .replace('[Download for Linux](' + base + 'download/desktop-v0.5.1/Freeofy.AppImage) and allow execution in file properties.',
          'On Linux, allow execution in the properties of **Freeofy.AppImage**.')
    }
    let body = clean
    if (release === desktop || release === android) {
      const buttons = release === desktop ? links : [button('Android', apk, images)]
      const block = '<!-- freeofy-downloads -->\n' + buttons.join('\n\n') + '\n<!-- /freeofy-downloads -->\n\n'
      // Android shows the first paragraph as plain text in the update prompt.
      const first = release === android ? clean.match(/^[\s\S]*?\r?\n\r?\n/)?.[0] || clean + '\n\n' : ''
      body = first + block + clean.slice(first.length)
    }
    if (body !== original) changes.push({ release, body })
  }
  return changes
}

async function sync(publish) {
  const feed = fs.readFileSync(path.join(__dirname, '../desktop/updates.json'), 'utf8')
  const readme = fs.readFileSync(path.join(__dirname, '../README.md'), 'utf8')
  assert(readmeFor(readme, feed) === readme, 'Publish the signed feed and README together')
  const headers = { Accept: 'application/vnd.github+json' }
  if (publish) {
    assert(process.env.GH_TOKEN, 'The workflow needs release write access')
    headers.Authorization = 'Bearer ' + process.env.GH_TOKEN
  }
  async function api(route, options) {
    const result = await fetch('https://api.github.com/repos/' + repo + '/releases' + route, { headers, ...options })
    if (!result.ok) throw Error(route + ' failed with HTTP ' + result.status)
    return result.json()
  }
  const releases = []
  for (let page = 1; ; page++) {
    const batch = await api('?per_page=100&page=' + page)
    releases.push(...batch)
    if (batch.length < 100) break
  }
  const latest = (await api('/latest')).tag_name
  const changes = releaseChanges(releases, latest, feed)
  for (const { release, body } of changes) {
    console.log(publish ? 'Updating' : 'Would update', release.tag_name)
    if (!publish) continue
    const route = '/' + release.id
    assert.equal((await api(route)).body, release.body, 'Release notes changed. Re-run the workflow.')
    const updated = await api(route, { method: 'PATCH', headers: { ...headers, 'Content-Type': 'application/json' },
      body: JSON.stringify({ body }) })
    assert.equal(updated.body, body)
  }
  if (publish) assert.equal((await api('/latest')).tag_name, latest)
  console.log('Checked ' + releases.length + ' releases. Changes: ' + changes.length)
}

module.exports = { readmeFor, releaseChanges, downloadInfo }
if (require.main === module) sync(process.argv[2] === '--publish').catch(error => {
  console.error(error.message)
  process.exitCode = 1
})
