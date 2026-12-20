; SPDX-License-Identifier: AGPL-3.0-only
; Keep the last installer until the newly installed app has opened successfully.
!macro customInit
  IfFileExists "$LOCALAPPDATA\${APP_INSTALLER_STORE_FILE}" 0 +2
    CopyFiles /SILENT "$LOCALAPPDATA\${APP_INSTALLER_STORE_FILE}" "$LOCALAPPDATA\freeofy-desktop-updater\recovery.exe"
!macroend
