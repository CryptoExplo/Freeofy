// SPDX-License-Identifier: AGPL-3.0-only
'use strict'

const sections = {
  'Colors & type': {
    theme: ['Theme', ['System', 'Light', 'Dark', 'OLED'], 2],
    size: ['Text size', ['90%', '100%', '115%', '130%'], 1],
    weight: ['Title weight', ['Regular', 'Semibold', 'Bold'], 1],
    corners: ['Corners', ['Rounded', 'Square']]
  },
  Library: {
    layout: ['Library layout', ['List', 'Cover grid']],
    columns: ['Maximum columns', ['2', '3', '4', '5', '6'], 1],
    spacing: ['Row spacing', ['Compact', 'Standard', 'Spacious'], 1],
    artwork: ['Artwork size', ['Small', 'Medium', 'Large'], 1],
    shape: ['Artwork shape', ['Rounded', 'Square', 'Circle']],
    artist: ['Show artist', true], duration: ['Show duration', true], stars: ['Favorite indicators', false],
    sort: ['Sort library by', ['Title', 'Artist', 'Recently added', 'Album']],
    order: ['Order', ['Ascending', 'Descending']],
    start: ['Initial library tab', ['Audio', 'Video']]
  },
  'Navigation & mini-player': {
    labels: ['Tab labels', true], mini: ['Mini-player', ['Compact', 'Expanded']],
    miniArt: ['Mini-player artwork', true], previous: ['Previous button', true],
    next: ['Next button', true], progress: ['Progress bar', true]
  },
  'Now Playing & Search': {
    cover: ['Cover size', ['Small', 'Medium', 'Large'], 2],
    round: ['Audio cover', ['Square', 'Circle']], queue: ['Expand queue by default', false],
    detailed: ['Search results', ['Compact', 'Detailed'], 1]
  }
}
const swatches = { Blue: '429CFF', Indigo: 'B3A9FF', Ocean: '6DBDFF', Mint: '58DFC1', Leaf: '9EDC84',
  Amber: 'FFC367', Coral: 'FF917B', Rose: 'F69EC7', Orchid: 'D990FF' }
const tabs = { home: 'Home', youtube: 'Search', libraryTabs: 'Library', downloads: 'Downloads', settings: 'Settings' }
const systemDark = matchMedia('(prefers-color-scheme: dark)')
const hex = /^[0-9a-f]{6}$/i
let section = 'Colors & type', locationName = '', wifiOnly = localStorage.getItem('wifiOnly') === 'true'
function appearance(values = {}) {
  const prefs = { accent: hex.test(values?.accent) ? values.accent : swatches.Blue, tabs: Object.keys(tabs) }
  if (Array.isArray(values?.tabs) && values.tabs.length === prefs.tabs.length &&
      prefs.tabs.every(id => values.tabs.includes(id))) {
    prefs.tabs = values.tabs
  }
  for (const group of Object.values(sections)) {
    for (const [id, [, choices, fallback = 0]] of Object.entries(group)) {
      const v = values?.[id]
      if (Array.isArray(choices)) prefs[id] = Number.isInteger(v) && choices[v] ? v : fallback
      else prefs[id] = typeof v === 'boolean' ? v : choices
    }
  }
  return prefs
}
let look = appearance()
try {
  const saved = JSON.parse(localStorage.getItem('appearance'))
  look = appearance(saved)
  // Earlier versions saved the hidden default whenever any preference changed.
  if (!saved?.previousConfigured) look.previous = true
} catch { /* Use defaults. */ }

function luminance(rgb) {
  const linear = rgb.map(c => c <= 10 ? c / 3294.6 : ((c / 255 + .055) / 1.055) ** 2.4)
  return .2126 * linear[0] + .7152 * linear[1] + .0722 * linear[2]
}
function applyLook() {
  const root = document.documentElement
  const light = look.theme === 1 || (!look.theme && !systemDark.matches)
  root.dataset.theme = light ? 'light' : look.theme === 3 ? 'oled' : 'dark'
  for (const field of ['layout', 'mini', 'corners', 'labels', 'detailed', 'duration']) {
    root.dataset[field] = look[field]
  }
  const rgb = look.accent.match(/../g).map(value => parseInt(value, 16))
  const bg = light ? [234,234,234] : [40,40,40]
  let color = rgb
  for (let i = 1; i <= 20; i++) {
    const ratio = (luminance(color) + .05) / (luminance(bg) + .05)
    if ((light ? 1 / ratio : ratio) >= 4.5) break
    color = rgb.map(c => Math.round(c + ((light ? 0 : 255) - c) * i / 20))
  }
  root.style.fontSize = [13.5, 15, 17.25, 19.5][look.size] + 'px'
  const variables = {
    blue: 'rgb(' + color.join(',') + ')', contrast: luminance(color) > .179 ? 'black' : 'white',
    weight: [400,600,700][look.weight], columns: look.columns + 2, spacing: [2,7,14][look.spacing] + 'px',
    art: [40,56,76][look.artwork] + 'px', shape: ['14%','0','50%'][look.shape],
    cover: [120,180,240][look.cover] + 'px', round: look.round ? '50%' : '0',
    footer: (look.mini ? 126 : 98) + 'px'
  }
  for (const [name, value] of Object.entries(variables)) root.style.setProperty('--' + name, value)
  for (const id of look.tabs) $('tabs').append($(id))
  $('art').hidden = !look.miniArt
  $('prev').hidden = !look.previous
  $('next').hidden = !look.next
  $('progressBar').hidden = !look.progress
}
systemDark.onchange = applyLook
function changeLook(values, focus) {
  look = appearance(values)
  try { localStorage.setItem('appearance', JSON.stringify({ ...look, previousConfigured: true })) }
  catch { notice('Storage full. Appearance will last only for this session.') }
  applyLook()
  drawSettings()
  if (focus) $(focus)?.focus({ preventScroll: true })
}
function panel(title, glyph) {
  const container = el('div')
  container.className = 'panel'
  const h = el('h2', title)
  if (glyph) icon(h, glyph)
  container.append(h)
  return container
}
function switchRow(name, value, change) {
  const row = el('label', name)
  row.className = 'switch'
  const box = el('input')
  box.type = 'checkbox'
  box.role = 'switch'
  box.checked = value
  box.onchange = () => change(box.checked)
  row.append(box)
  return row
}
function drawSettings() {
  const container = $('preferences')
  container.replaceChildren()
  if (view === 'Appearance & layout') return drawAppearance(container)
  function action(glyph, label, run, id) {
    const b = button(glyph, label, run, label)
    b.className = 'setting'
    if (id) b.id = id
    return b
  }
  const library = panel('Library folder', 'folder')
  library.append(el('p', locationName || 'No folder chosen'),
    action('folder', 'Choose library folder', () => openFolder(true)))
  const downloads = panel('Downloads', 'download')
  downloads.append(switchRow('Wi-Fi only for downloads', wifiOnly, enabled => {
    wifiOnly = enabled
    freeofy.wifiOnly(enabled)
    freeofy.update({ wifi: enabled })
    try { localStorage.setItem('wifiOnly', enabled) } catch { notice('Storage full. Setting applies this session only.') }
  }), el('p', 'If Wi-Fi can’t be confirmed, downloads stop. You can still search and sync your phone.'))
  const about = panel('About Freeofy', 'info')
  const version = el('p')
  freeofy.version().then(v => { version.textContent = v + '  ·  GNU AGPLv3 only' })
  about.append(version, action('library', 'Read the license', freeofy.license),
    action('source', 'Source code on GitHub', freeofy.source),
    el('p', 'Freeofy starts empty. No account, ads or analytics. Searching and saving send requests to YouTube and its media hosts. Only save media you’re authorized to download.'),
    el('p', 'Removing playlists leaves files intact. Clearing the application profile removes local edits, pairings, settings and queues. Your library folder and exported backups remain.'))
  container.append(action('palette', 'Appearance & layout', () => navigate('Appearance & layout'), 'appearance'), library)
  if (key) {
    library.append(action('refresh', 'Rescan folder', () => openFolder(false)),
      action('import', 'Migrate a music library', reviewImport, 'migrate'),
      action('download', 'Back up albums, playlists and favorites', exportLibrary, 'backup'),
      action('restore', 'Restore JSON backup', () => $('restore').click(), 'restoreJson'))
    const sync = panel('Phone sync', 'phone')
    const status = el('p')
    freeofy.phoneState().then(saved => {
      status.textContent = saved.error || (saved.other ? 'Paired with another library.' :
        saved.host ? [saved.host, saved.auto ? 'Automatic sync on' : 'Paired', phoneStatus].filter(Boolean).join(' · ') :
          'Pair by QR code or enter the address and code from Android Settings.')
    })
    sync.append(status, el('p', 'Copy media and sync favorites both ways on your local network. This computer also imports Android playlists and albums. Sync never deletes files.'),
      action('phone', 'Phone sync', () => $('phone').click(), 'syncSettings'))
    container.append(sync)
  }
  container.append(downloads, updatePanel(), about)
}

async function exportLibrary() {
  if (busy) return notice('Wait for the current transfer to finish.')
  busy = true
  notice('Preparing backup and checking file hashes…', true)
  try {
    const saved = await freeofy.exportBackup({ favorites: [...favorites], playlists: state.playlists,
      albums: state.albums, labels: state.labels })
    notice(saved ? 'Backup saved. Copy your media separately.' : '')
  } catch (err) {
    notice(err.message.includes('Missing files') ? 'Reconnect missing favorites or list tracks and rescan before backing up.' :
      'Could not save backup. Check folder access, filename and the 16 MiB backup limit.')
  } finally { busy = false; updateOnline() }
}

function drawAppearance(container) {
  function choose(id, value, focus) { changeLook({ ...look, [id]: value }, focus) }
  const groups = el('div')
  groups.className = 'chips'
  for (const name of Object.keys(sections)) {
    const b = button(null, null, () => { section = name; drawSettings(); $('scroll').scrollTop = 0 }, name)
    b.setAttribute('aria-pressed', section === name)
    groups.append(b)
  }
  const sample = panel('Live preview')
  sample.classList.add('preview')
  const row = el('div')
  row.className = 'row'
  if (section === 'Now Playing & Search') sample.append(artwork(null, 'cover'))
  const title = el('div')
  title.append(el('b', (look.stars ? '★ ' : '') + 'Song title'))
  if (look.artist) title.append(el('span', 'Artist'))
  const play = el('button')
  play.disabled = true
  play.append(artwork(), title)
  row.append(play, el('span', 'Album'), el('time', '3:23'))
  const mini = el('div')
  mini.className = 'mini'
  if (look.miniArt) mini.append(artwork())
  mini.append(el('b', 'Song title'))
  for (const name of [look.previous && 'prev', 'play', look.next && 'next'].filter(Boolean)) {
    const glyph = el('span')
    icon(glyph, name)
    mini.append(glyph)
  }
  if (look.progress) {
    const progress = el('progress')
    progress.value = .42
    mini.append(progress)
  }
  sample.append(row, mini)
  const controls = panel(section)
  container.append(groups, sample, controls)
  if (section === 'Navigation & mini-player') {
    controls.append(el('h3', 'Tab order'), el('p', 'Home opens first.'))
    look.tabs.forEach((id, i) => {
      const line = el('div')
      line.className = 'tabOrder'
      line.append(el('span', tabs[id]))
      for (const step of [-1, 1]) {
        const up = step < 0
        const move = button(up ? 'up' : 'down', 'Move ' + tabs[id] + (up ? ' up' : ' down'), () => {
          const order = [...look.tabs]
          order.splice(i + step, 0, ...order.splice(i, 1))
          choose('tabs', order, move.id)
        })
        move.id = id + step
        move.disabled = !look.tabs[i + step]
        line.append(move)
      }
      controls.append(line)
    })
  }
  for (const [id, [name, choices]] of Object.entries(sections[section])) {
    if (!Array.isArray(choices)) {
      const line = switchRow(name, look[id], value => choose(id, value, 'pref-' + id))
      line.lastChild.id = 'pref-' + id
      controls.append(line)
      continue
    }
    const line = el('div')
    line.className = 'option'
    line.append(el('strong', name))
    const chips = el('div')
    chips.className = 'chips'
    choices.forEach((text, i) => {
      const b = button(null, null, () => choose(id, i, b.id), text)
      b.id = 'pref-' + id + i
      b.setAttribute('aria-pressed', look[id] === i)
      chips.append(b)
    })
    line.append(chips)
    controls.append(line)
    if (id === 'theme') {
      const palette = el('div')
      palette.className = 'chips'
      for (const [title, color] of Object.entries(swatches)) {
        const b = button(null, null, () => choose('accent', color, title), look.accent === color ? '✓' : '')
        b.id = b.title = title
        b.setAttribute('aria-label', title)
        b.setAttribute('aria-pressed', look.accent === color)
        b.className = 'swatch'
        b.style.backgroundColor = '#' + color
        palette.append(b)
      }
      const custom = field('Custom RGB', look.accent, 7)
      custom.id = 'rgb'
      const apply = button(null, null, () => choose('accent', custom.value.replace(/^#/, '').toUpperCase(), 'rgb'), 'Apply')
      custom.oninput = () => { apply.disabled = !hex.test(custom.value.replace(/^#/, '')) }
      custom.onkeydown = event => { if (event.key === 'Enter') apply.click() }
      const line = el('div')
      line.className = 'chips custom'
      line.append(el('strong', 'Custom RGB'), '#', custom, apply)
      controls.append(el('h3', 'Accent'), palette, line, el('p', 'Colors adjust for readable contrast.'))
    }
  }
  const reset = button('restore', 'Reset appearance', () => changeLook({}), 'Reset appearance')
  reset.id = 'reset'
  container.append(reset)
}
