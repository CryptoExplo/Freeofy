# Freeofy Desktop

Freeofy plays local music and videos on 64-bit Windows and Linux. Both downloads are portable and unsigned. Extract the whole archive before opening Freeofy. Keep the files together.

- On Windows 10 or 11, choose Extract All, open the Freeofy folder and double-click Freeofy.exe.
- On a recent x86-64 Linux desktop with GTK 3, NSS, ALSA and support for Chromium's sandbox, extract Freeofy-Linux-x64.tar.gz and run ./Freeofy/Freeofy from the extraction directory. Use a regular user account. Systems that restrict unprivileged user namespaces may need an administrator to configure sandbox support.

## Your library

Choose a folder containing music or videos. Freeofy reads nested folders in place. Click the folder name to change libraries or the circular arrow to rescan. A rescan stops playback. Dot files, dot folders and symbolic links are skipped. Try MP3, FLAC, WAV, Ogg, M4A, WebM or MP4. Playback depends on the codecs inside each file.

Search filters the current view. Click a track to start a queue from that view. Use the heart to save a favorite and the three dots to add tracks to playlists or the queue. Minimize a video with Escape and reopen it with the video button at bottom left. Albums come from file tags or an Android backup.

To bring over an Android library, copy its whole folder to your computer without renaming files. Select that folder in Freeofy, click Import backup, and open the JSON backup made in Android Settings. Review the match count before importing. Freeofy matches exact relative paths, including case. It does not verify file hashes. Only matched tracks contribute titles, favorites, playlists and albums. Repeated imports add new copies of lists. The backup does not contain the songs.

## YouTube downloads

Starting with Freeofy Desktop 0.2.0, **YouTube** and **Phone sync** appear directly below **Queue** in the left sidebar. Choose a library folder to enable them. Check **About Freeofy** to confirm your version.

Install a current [official yt-dlp executable](https://github.com/yt-dlp/yt-dlp#installation) and [Deno or Node.js](https://github.com/yt-dlp/yt-dlp/wiki/EJS) on your PATH, then restart Freeofy. On Windows the executable is named `yt-dlp.exe`, on Linux `yt-dlp`. For a Python installation include yt-dlp-ejs. Optional FFmpeg enables merging higher resolution H.264 video and AAC audio. Without it, video needs a combined stream. These tools are installed separately. Local playback and phone sync work without them.

Choose a library, open **YouTube** and enter keywords or paste an HTTPS video link. Choose **Save audio** (M4A or WebM) or **Save video** (MP4 or WebM). Only download material you have permission to save. Each save handles a single video, including links containing playlist parameters. Public availability and compatible formats vary. Freeofy shows progress and a Cancel button. Finished files appear under Audio or Video without stopping playback.

## Automatic phone sync

Use [Freeofy for Android](https://github.com/CryptoExplo/Freeofy/releases/latest/download/Freeofy.apk) 0.1.14 or newer. You can use YouTube downloads on the desktop independently.

1. Choose a library on each device. Use a private Wi-Fi or Ethernet network with direct access between devices. Open Android **Settings → Pair desktop**. Grant local network access if prompted.
2. In **Phone sync** on Windows or Linux, enter the phone's IPv4 address and eight-digit code within five minutes. Compare the four fingerprint groups with the phone before clicking **Matches**. Review transfer counts and sizes and choose **Start sync**.
3. Keep Freeofy visible on Android and running on the computer. After the initial merge, the computer checks on launch and about every 45 seconds while idle. **Sync now** checks immediately. If the phone address changes, update it there. Allow local TCP port 39521 if a firewall blocks the connection. Guest Wi-Fi can isolate devices.
4. Each desktop can pair with one phone. To link a second computer, choose **Pair another desktop** on Android and use the new code on that computer. Both computers can exchange files and favorites through the phone.
5. To disconnect, use **Forget phone** on desktop and **Unlink desktop** or **Unlink both desktops** on Android. Switching to another library suspends sync. Pairing from a different phone library replaces the old pairings. On Linux without a secure keyring, pair again after restarting the desktop app.

Sync copies missing files both ways and merges favorites. Later favorite changes propagate in either direction. Files with identical SHA-256 hashes share one transfer. Nothing is deleted and a file removed from just one library may be copied back. Finished transfers survive interruptions. The next check retries incomplete files from the start. Keep space for temporary files. Supported extensions are MP3, M4A, AAC, FLAC, OGG, Opus, WAV, MP4, WebM and M4V, up to 16 GiB per file. Use **Rescan folder** on Android after changes made outside Freeofy.

Synced copies get new safe filenames. Folder paths, custom playlists, albums, artwork overrides and later title edits are not mirrored. To import lists from a backup, copy the original folder structure before the first sync. Keep independent backups.

## Privacy and updates

The app starts empty. Folder selection, favorites, playlists and imported metadata stay in the current user's Freeofy application profile, normally %APPDATA%\Freeofy on Windows or ~/.config/Freeofy on Linux. Each folder has separate lists. Extract updates into a new directory and start the new copy. Keep your original media and backups separately.

## Source and notices

Freeofy code is licensed under AGPL-3.0-only. See resources/app/LICENSE.txt in the archive and the matching source linked from each [release](https://github.com/CryptoExplo/Freeofy/releases).

The distribution uses Electron 45.8.2 (MIT). See LICENSE and LICENSES.chromium.html in the archive for Electron, Chromium, FFmpeg and other runtime notices. Runtime sources are at https://github.com/electron/electron/tree/v45.8.2 and https://releases.electronjs.org/release/v45.8.2 for component revisions. The music-metadata reader and its dependencies retain their MIT or BSD-3-Clause licenses under resources/app/node_modules. The lockfile records exact versions, upstream archives and integrity checks.

## Build from source

From desktop/ with Python 3.11+ and Node.js 24, run

    npm ci --ignore-scripts
    npm test
    python build.py

The script verifies the official Electron archives, assembles both x64 packages in ../dist, checks their contents and writes Freeofy-Desktop-SHA256SUMS.txt. Python may be called python3 on Linux. For the launch test, extract the verified archive from ../.tools and run its electron executable with test/smoke.cjs as the argument from desktop/. The test uses an isolated profile and temporary generated audio. No test fixtures are packaged.
