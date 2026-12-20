# Freeofy Desktop

Freeofy plays local music and videos on 64-bit Windows and Linux. Both downloads are portable and unsigned. Extract the whole archive before opening Freeofy. Keep the files together.

- On Windows 10 or 11, choose Extract All, open the Freeofy folder and double-click Freeofy.exe.
- On a recent x86-64 Linux desktop with GTK 3, NSS, ALSA and support for Chromium's sandbox, extract Freeofy-Linux-x64.tar.gz and run ./Freeofy/Freeofy from the extraction directory. Use a regular user account. Systems that restrict unprivileged user namespaces may need an administrator to configure sandbox support.

## Your library

Choose a folder containing music or videos. Freeofy reads nested folders in place. Click the folder name to change libraries or the circular arrow to rescan. A rescan stops playback. Dot files, dot folders and symbolic links are skipped. Try MP3, FLAC, WAV, Ogg, M4A, WebM or MP4. Playback depends on the codecs inside each file.

Search filters the current view. Click a track to start a queue from that view. Use the heart to save a favorite and the three dots to add tracks to playlists or the queue. Minimize a video with Escape and reopen it with the video button at bottom left. Albums come from file tags or an Android backup.

To bring over an Android library, copy its whole folder to your computer without renaming files. Select that folder in Freeofy, click Import backup, and open the JSON backup made in Android Settings. Review the match count before importing. Freeofy tries exact relative paths first, including case. When paths differ, it can match synced files by SHA-256. Checking a large library may take time. Only matched tracks contribute titles, favorites, playlists and albums. Repeated imports add new copies of lists. The backup does not contain the songs.

## Settings

Open **Settings** in the sidebar, even before choosing a folder. **Appearance & layout** has a live preview and four sections. Change the theme, accent, text and corners, choose list or cover grid, adjust artwork, labels and sorting, reorder the main tabs, and customize the mini-player, Now Playing and search results. Home starts with all tracks. Library opens Audio or Videos according to your preference. Recently added follows the order Freeofy first indexed files. Playlists and queues keep their own order. Click the current title or cover to open Now Playing. **Reset appearance** leaves your library, pairings and download preferences intact.

Choose or rescan your library in Settings. **Back up albums, playlists and favorites** saves a Freeofy version 1 JSON file for desktop or Android. Reconnect missing files before exporting. **Restore JSON backup** previews matches before changing your library. Keep the JSON private and copy media separately. Phone sync, the license, version and corresponding source are also available in Settings.

**Wi-Fi only for downloads** checks the preferred network routes before a save or migration request and periodically during transfers. Ethernet, VPNs and unknown connections may prevent downloads. Network changes can take several seconds to detect. After reconnecting, retry a save or resume the import in Downloads. Independent searches and phone sync are unaffected.

### Migrate a music library

1. Choose a library and open **Settings → Migrate a music library**. Select up to 64 CSV, TSV, Spotify JSON or ZIP, or Apple Music/iTunes XML files. Limits are 16 MiB per file, 32 MiB total and 50,000 rows. Use UTF-8 or BOM-marked UTF-16. Spotify ZIPs can have up to 256 entries and 16 MiB of expanded data.
2. Review samples and excluded files locally. For CSV or TSV, **Map columns** lets you choose title, artist, playlist, position and album. You can use the filename for a playlist when no playlist column is selected. **Create albums from this file** groups new songs by album and artist. **Also link matching saved songs** includes existing matches without editing them.
3. **Start import** reuses prior imports or a unique title and artist match. For missing songs it searches YouTube by title and artist and saves the first result as audio. This requires the tools below. Only save authorized material and review your results. New songs without a playlist go to Favorites. Repeated playlist entries keep their positions.
4. Use **Downloads** to pause, resume after reopening, retry failures or dismiss remaining rows. Desktop runs one import at a time per folder and saves one song at a time. Pause an import to use phone sync or save a different video.

## YouTube downloads

Choose a library folder to enable **Search YouTube**, **Downloads** and **Phone sync** in the left sidebar. The queue button is beside the current track at bottom left.

Install a current [official yt-dlp executable](https://github.com/yt-dlp/yt-dlp#installation) and [Deno or Node.js](https://github.com/yt-dlp/yt-dlp/wiki/EJS) on your PATH, then restart Freeofy. On Windows the executable is named `yt-dlp.exe`, on Linux `yt-dlp`. For a Python installation include yt-dlp-ejs. Optional FFmpeg enables merging higher resolution H.264 video and AAC audio. Without it, video needs a combined stream. These tools are installed separately. Local playback and phone sync work without them.

Choose a library, open **Search YouTube** and enter keywords or paste an HTTPS video link. Choose **Save audio** (M4A or WebM) or **Save video** (MP4 or WebM). Only download material you have permission to save. Each save handles a single video, including links containing playlist parameters. Public availability and compatible formats vary. Freeofy shows progress and a Cancel button. Finished saves appear in **Downloads** and under Audio or Videos without stopping playback. Downloads tracks saves made in this version or newer for the current folder.

## Automatic phone sync

Use [Freeofy for Android](https://github.com/CryptoExplo/Freeofy/releases/latest/download/Freeofy.apk) 0.1.15 or newer for QR pairing and list imports. Manual pairing, media and favorites still work with 0.1.14. You can use YouTube downloads on the desktop independently.

1. Choose a library on each device. Use a private Wi-Fi or Ethernet network with direct access between devices. If already paired, open **Phone sync → Sync now** after updating both apps.
2. On the computer choose **Phone sync → Show QR code**. On Android select **Settings → Scan desktop QR code**, allow camera and local network access when prompted and scan your computer’s screen. Review the transfer and select **Start sync**. Invitations expire after five minutes. QR discovery needs UDP port 39522 on the computer.
   - To pair manually, select **Settings → Pair desktop** on Android. Enter the phone’s IPv4 address and eight-digit code in **Phone sync**. Compare the four fingerprint groups before choosing **Matches** and **Start sync**.
3. Keep Freeofy visible on Android and running on the computer. After the initial merge, the computer checks on launch and about every 45 seconds while idle. **Sync now** checks immediately. If the phone address changes, update it there. Allow local TCP port 39521 if a firewall blocks the connection. Guest Wi-Fi can isolate devices.
4. Each desktop can pair with one phone. To link a second computer, scan that computer’s QR code or choose **Pair another desktop** on Android. Both computers can exchange files and favorites through the phone.
5. To disconnect, use **Forget phone** on desktop and **Unlink desktop** or **Unlink both desktops** on Android. Switching to another library suspends sync. Pairing from a different phone library replaces the old pairings. On Linux without a secure keyring, pair again after restarting the desktop app.

Sync copies missing files both ways and merges favorites. Later favorite changes propagate in either direction. Files with identical SHA-256 hashes share one transfer. Nothing is deleted and a file removed from just one library may be copied back. Finished transfers survive interruptions. The next check retries incomplete files from the start. Keep space for temporary files. Supported extensions are MP3, M4A, AAC, FLAC, OGG, Opus, WAV, MP4, WebM and M4V, up to 16 GiB per file. Use **Rescan folder** on Android after changes made outside Freeofy.

Desktop imports Android playlists and albums containing available media in the selected folder, including custom, CSV and YouTube albums. Song order and repeated playlist entries are preserved. A check updates existing imports even when no files need copying. Changes to desktop lists stay on that computer. If you edit a playlist on both devices, the next sync keeps your desktop copy and imports the changed phone playlist separately. Deleting a list on the phone leaves the imported copy on desktop.

Synced copies get new safe filenames. Folder paths, artwork overrides and later title edits are not mirrored. Keep independent backups.

## Privacy and updates

The app starts empty. Folder selection, favorites, playlists and imported metadata stay in the current user's Freeofy application profile, normally %APPDATA%\Freeofy on Windows or ~/.config/Freeofy on Linux. Each folder has separate lists. Extract updates into a new directory and start the new copy. Keep your original media and backups separately.

## Source and notices

Freeofy code is licensed under AGPL-3.0-only. See resources/app/LICENSE.txt in the archive and the matching source linked from each [release](https://github.com/CryptoExplo/Freeofy/releases).

Migration uses csv-parse, yauzl and pend (MIT) and sax (Blue Oak Model License 1.0.0). Their licenses are included under resources/app/node_modules.

The distribution uses Electron 45.8.2 (MIT). See LICENSE and LICENSES.chromium.html in the archive for Electron, Chromium, FFmpeg and other runtime notices. Runtime sources are at https://github.com/electron/electron/tree/v45.8.2 and https://releases.electronjs.org/release/v45.8.2 for component revisions. The QR generator is qrcode-generator 2.0.4 by Kazuhiko Arase (MIT). The music-metadata reader and its dependencies retain their MIT or BSD-3-Clause licenses under resources/app/node_modules. The lockfile records exact versions, upstream archives and integrity checks.

## Build from source

From desktop/ with Python 3.11+ and Node.js 24, run

    npm ci --ignore-scripts
    npm test
    python build.py

The script verifies the official Electron archives, assembles both x64 packages in ../dist, checks their contents and writes Freeofy-Desktop-SHA256SUMS.txt. Python may be called python3 on Linux. For the launch test, extract the verified archive from ../.tools and run its electron executable with test/smoke.cjs as the argument from desktop/. The test uses an isolated profile and temporary generated audio. No test fixtures are packaged.
