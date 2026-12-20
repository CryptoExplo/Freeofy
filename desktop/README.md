# Freeofy Desktop 0.1.0

Freeofy plays local music and videos on 64-bit Windows and Linux. Both downloads are portable and unsigned. Extract the whole archive before opening Freeofy. Keep the files together.

- On Windows 10 or 11, choose Extract All, open the Freeofy folder and double-click Freeofy.exe.
- On a recent x86-64 Linux desktop with GTK 3, NSS, ALSA and support for Chromium's sandbox, extract Freeofy-Linux-x64.tar.gz and run ./Freeofy/Freeofy from the extraction directory. Use a regular user account. Systems that restrict unprivileged user namespaces may need an administrator to configure sandbox support.

## Your library

Choose a folder containing music or videos. Freeofy reads nested folders in place. Click the folder name to change libraries or the circular arrow to rescan. A rescan stops playback. Dot files, dot folders and symbolic links are skipped. Try MP3, FLAC, WAV, Ogg, M4A, WebM or MP4. Playback depends on the codecs inside each file.

Search filters the current view. Click a track to start a queue from that view. Use the heart to save a favorite and the three dots to add tracks to playlists or the queue. Minimize a video with Escape and reopen it with the video button at bottom left. Albums come from file tags or an Android backup.

To bring over an Android library, copy its whole folder to your computer without renaming files. Select that folder in Freeofy, click Import backup, and open the JSON backup made in Android Settings. Review the match count before importing. Freeofy matches exact relative paths, including case. It does not verify file hashes. Only matched tracks contribute titles, favorites, playlists and albums. Repeated imports add new copies of lists. The backup does not contain the songs.

This first desktop release has no YouTube downloads, account migration, phone pairing or network sync. The player works offline. Opening View source uses your default browser.

## Privacy and updates

The app starts empty. Folder selection, favorites, playlists and imported metadata stay in the current user's Freeofy application profile, normally %APPDATA%\Freeofy on Windows or ~/.config/Freeofy on Linux. Each folder has separate lists. Extract updates into a new directory and start the new copy. Keep your original media and backups separately.

## Source and notices

Freeofy code is licensed under AGPL-3.0-only. See resources/app/LICENSE.txt in the archive and the corresponding source at https://github.com/CryptoExplo/Freeofy/tree/desktop-v0.1.0

The distribution uses Electron 45.8.2 (MIT). See LICENSE and LICENSES.chromium.html in the archive for Electron, Chromium, FFmpeg and other runtime notices. Runtime sources are at https://github.com/electron/electron/tree/v45.8.2 and https://releases.electronjs.org/release/v45.8.2 for component revisions. The music-metadata reader and its dependencies retain their MIT or BSD-3-Clause licenses under resources/app/node_modules. The lockfile records exact versions, upstream archives and integrity checks.

## Build from source

From desktop/ with Python 3.11+ and Node.js 24, run

    npm ci --ignore-scripts
    npm test
    python build.py

The script verifies the official Electron archives, assembles both x64 packages in ../dist, checks their contents and writes Freeofy-Desktop-SHA256SUMS.txt. Python may be called python3 on Linux. For the launch test, extract the verified archive from ../.tools and run its electron executable with test/smoke.cjs as the argument from desktop/. The test uses an isolated profile and temporary generated audio. No test fixtures are packaged.
