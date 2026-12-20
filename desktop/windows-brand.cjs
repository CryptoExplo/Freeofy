// SPDX-License-Identifier: AGPL-3.0-only
// Apply the same icon used by NSIS to the player in both Windows packages.
const fs = require('node:fs')
const path = require('node:path')
const { NtExecutable, NtExecutableResource, Resource, Data } = require('resedit')
const { productName, version, author } = require('./package.json')

const file = process.argv[2]
const exe = NtExecutable.from(fs.readFileSync(file))
const resources = NtExecutableResource.from(exe)
const ico = Data.IconFile.from(fs.readFileSync(path.join(__dirname, 'Freeofy.ico')))
const [group] = Resource.IconGroupEntry.fromEntries(resources.entries)
Resource.IconGroupEntry.replaceIconsForResource(resources.entries, group.id, group.lang, ico.icons.map(i => i.data))

const [info] = Resource.VersionInfo.fromEntries(resources.entries)
for (const locale of info.getAllLanguagesForStringValues()) {
  info.setFileVersion(version, locale.lang)
  info.setProductVersion(version, locale.lang)
  info.setStringValues(locale, {
    CompanyName: author, FileDescription: productName, ProductName: productName,
    InternalName: productName, OriginalFilename: productName + '.exe'
  })
}
info.outputToResourceEntries(resources.entries)
resources.outputResource(exe)
fs.writeFileSync(file, Buffer.from(exe.generate()))
