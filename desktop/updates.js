// SPDX-License-Identifier: AGPL-3.0-only
'use strict'
let updateState = {}, updateHidden = false
const updateDay = 86400000
function autoUpdates() { return localStorage.getItem('autoUpdates') !== 'false' }
function requestUpdate(manual) {
  const last = Number(localStorage.getItem('lastUpdateCheck'))
  const elapsed = Date.now() - last
  if (!manual && (!autoUpdates() || elapsed >= 0 && elapsed < updateDay)) return
  if (['downloading', 'installing', 'checking'].includes(updateState.state)) return
  updateHidden = false
  localStorage.setItem('lastUpdateCheck', Date.now())
  freeofy.update(manual ? 'check' : 'auto')
}
function paintUpdate(container, banner) {
  const { state, version, percent, installed, notes, error } = updateState
  const active = ['available','ready','downloading','installing'].includes(state)
  if (banner) container.hidden = !active || updateHidden || view === 'Settings'
  container.replaceChildren()
  const label = {
    checking: 'Checking for updates…', current: 'Freeofy is up to date.',
    available: 'Freeofy ' + version + ' is available', ready: 'Freeofy ' + version + ' is ready',
    downloading: 'Downloading Freeofy ' + version + ' · ' + percent + '%', installing: 'Verifying and restarting…'
  }[state]
  const copy = el('div')
  if (label) copy.append(el('strong', label))
  if (notes && state === 'available') {
    const details = el('details')
    details.append(el('summary', 'What’s new'), el('p', notes))
    copy.append(details)
  }
  if (error) copy.append(el('p', error))
  container.append(copy)
  if (state === 'downloading') {
    const bar = el('progress')
    bar.max = 100
    bar.value = percent
    copy.append(bar)
  }
  if (state === 'ready' || state === 'available') {
    const ready = state === 'ready'
    const action = ready ? 'Restart and update' : installed ? 'Update now' : 'Get installer'
    const go = button('download', action, () => {
      if (ready && busy) return notice('Wait for the current transfer to finish.')
      updateHidden = false
      freeofy.update(ready ? 'install' : 'get')
    }, action)
    go.className = 'primary'
    container.append(go)
    if (banner) container.append(button(null, '', () => {
      updateHidden = true
      container.hidden = true
    }, 'Remind me later'))
  }
}
function updatePanel() {
  const box = panel('Updates', 'refresh')
  const status = el('div')
  status.id = 'updateStatus'
  status.role = 'status'
  paintUpdate(status, false)
  const check = button('refresh', 'Check for updates', () => requestUpdate(true), 'Check for updates')
  check.id = 'checkUpdate'
  check.className = 'setting'
  box.append(status, check, switchRow('Check GitHub daily', autoUpdates(), enabled => {
    localStorage.setItem('autoUpdates', enabled)
    if (enabled) requestUpdate(false)
  }), el('p', 'Updates download only when you choose. You can keep listening until you restart.'))
  return box
}
freeofy.onUpdate(state => {
  updateState = state
  paintUpdate($('updateBanner'), true)
  if ($('updateStatus')) paintUpdate($('updateStatus'), false)
})
freeofy.update({ wifi: wifiOnly })
setTimeout(() => requestUpdate(false), 3000)
setInterval(() => requestUpdate(false), 30 * 60 * 1000)
