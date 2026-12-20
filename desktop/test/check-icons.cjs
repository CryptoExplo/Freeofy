// SPDX-License-Identifier: AGPL-3.0-only
// Check the first icon group Windows Explorer uses for setup and the player.
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const { NtExecutable, NtExecutableResource, Resource, Data } = require('resedit')

const source = Data.IconFile.from(fs.readFileSync(path.join(__dirname, '../Freeofy.ico')))
for (const file of process.argv.slice(2)) {
  const exe = NtExecutable.from(fs.readFileSync(file))
  const { entries } = NtExecutableResource.from(exe)
  const [group] = Resource.IconGroupEntry.fromEntries(entries)
  const icons = group.getIconItemsFromEntries(entries)
  for (const { data } of source.icons) {
    assert(icons.some(item => item.isRaw() && Buffer.from(item.bin).equals(Buffer.from(data.bin))),
      'Missing Freeofy icon size ' + data.width + ' in ' + file)
  }
  console.log('Verified Freeofy icon in', file)
}
