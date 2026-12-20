// SPDX-License-Identifier: AGPL-3.0-only
const fs = require('node:fs/promises')
const path = require('node:path')
const { promisify } = require('node:util')
const exec = promisify(require('node:child_process').execFile)

// Require the preferred default routes to be wireless, including tied routes.
// Unknown, VPN-only and disconnected configurations fail closed.
function preferred(routes) {
  const best = Math.min(...routes.map(r => r.metric))
  return routes.filter(r => r.metric === best).map(r => r.name)
}

function linuxRoutes(v4, v6) {
  const rows = data => data.trim().split('\n').map(line => line.trim().split(/\s+/))
  return new Set([
    ...preferred(rows(v4).filter(r => r[1] === '00000000' && r[7] === '00000000' && (parseInt(r[3], 16) & 1))
      .map(r => ({ name: r[0], metric: Number(r[6]) }))),
    ...preferred(rows(v6).filter(r => /^0{32}$/.test(r[0]) && r[1] === '00' && (parseInt(r[8], 16) & 1) && r[9] !== 'lo')
      .map(r => ({ name: r[9], metric: parseInt(r[5], 16) })))
  ])
}

async function wifi() {
  try {
    if (process.platform === 'win32') {
      const script = String.raw`
        $ErrorActionPreference = 'Stop'
        $adapters = Get-NetAdapter
        $routes = Get-NetRoute -PolicyStore ActiveStore | Where-Object { $_.DestinationPrefix -in '0.0.0.0/0','::/0' }
        if (!$routes) { exit 1 }
        foreach ($family in ($routes | Group-Object AddressFamily)) {
          $sorted = $family.Group | Sort-Object { $_.RouteMetric + $_.InterfaceMetric }
          $min = $sorted[0].RouteMetric + $sorted[0].InterfaceMetric
          foreach ($route in $sorted) {
            if (($route.RouteMetric + $route.InterfaceMetric) -ne $min) { break }
            $adapter = $adapters | Where-Object { $_.ifIndex -eq $route.InterfaceIndex }
            if ($adapter.InterfaceType -ne 71 -and $adapter.NdisPhysicalMedium -notin 1,9) { exit 1 }
          }
        }
        Write-Output 'wifi'`
      const shell = path.join(process.env.SystemRoot, 'System32', 'WindowsPowerShell', 'v1.0', 'powershell.exe')
      const { stdout } = await exec(shell, ['-NoProfile', '-NonInteractive', '-Command', script],
        { windowsHide: true, timeout: 10000 })
      return stdout.trim() === 'wifi'
    }
    const names = linuxRoutes(await fs.readFile('/proc/net/route', 'utf8'),
      await fs.readFile('/proc/net/ipv6_route', 'utf8').catch(err => {
        if (err.code !== 'ENOENT') throw err
        return ''
      }))
    for (const name of names) {
      const dir = path.join('/sys/class/net', name)
      await Promise.any(['wireless', 'phy80211'].map(file => fs.access(path.join(dir, file))))
    }
    return names.size > 0
  } catch { return false }
}

module.exports = { wifi, linuxRoutes }
