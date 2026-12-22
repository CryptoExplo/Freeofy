# SPDX-License-Identifier: AGPL-3.0-only
# Run as the Windows release owner after downloading and checking all four public files.
param([switch]$Initialize, [string]$Directory, [switch]$DeferMac)
$ErrorActionPreference = 'Stop'
$folder = Join-Path $env:LOCALAPPDATA 'Freeofy\Signing'
$file = Join-Path $folder 'desktop-ed25519.dpapi'
if ($Initialize) {
    if (Test-Path -LiteralPath $file) { throw 'A signing key already exists.' }
    $key = node -e "const {privateKey}=require('node:crypto').generateKeyPairSync('ed25519'); console.log(privateKey.export({format:'der',type:'pkcs8'}).toString('base64'))"
    if ($LASTEXITCODE -ne 0 -or !$key) { throw 'Key generation failed' }
    New-Item -ItemType Directory -Force -Path $folder | Out-Null
    $protected = ConvertTo-SecureString $key -AsPlainText -Force | ConvertFrom-SecureString
    New-Item -ItemType File -Path $file -Value $protected | Out-Null
}
$secret = Get-Content -LiteralPath $file | ConvertTo-SecureString
$credential = [pscredential]::new('desktop', $secret)
$flags = @()
if ($DeferMac) {
    if (!$Directory) { throw 'Specify the verified Windows and Linux download folder.' }
    $flags += '--defer-mac'
}
$credential.GetNetworkCredential().Password | node "$PSScriptRoot/desktop-feed.cjs" $Directory @flags
if ($LASTEXITCODE -ne 0) { throw 'Desktop feed failed' }
