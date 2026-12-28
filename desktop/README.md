# Freeofy Desktop

Freeofy plays local music and videos on Windows, Linux and macOS.

## macOS

> **Experimental on Apple silicon and Intel.** I don’t have a Mac to test Freeofy on myself. The builds go through automated checks, but some features may not work as expected. Please [send me a bug report](https://github.com/CryptoExplo/Freeofy/issues/new?title=%5BmacOS%5D%20) with your macOS version, chip, Freeofy version and steps to reproduce the problem. Leave out private files and pairing codes.

Check **About This Mac**. For an Apple chip use Freeofy-macOS-arm64.dmg. For an Intel processor use Freeofy-macOS-x64.dmg. Open the disk image, drag Freeofy into Applications and launch it from there. Allow access to your chosen music folder and local network for sync. Your profile normally lives in `~/Library/Application Support/Freeofy`.

The Mac builds have local ad-hoc signatures and no Apple notarization. Gatekeeper may block first launch. Check the release source and published SHA-256 before deciding whether to use [Apple's instructions for opening trusted apps](https://support.apple.com/en-us/102445). Keep system protections enabled. Settings checks the same signed version feed as Windows and Linux. **Get installer** opens the matching disk image download. Quit Freeofy before replacing it in Applications.

## iPhone and iPad

Choose a folder and open **iPhone & iPad → Create connection code**. Follow the [phone guide](../web/README.md) to pair and approve the connection. On the phone, choose **Settings → Sync all music** to copy your songs, playlists and albums without videos. Keep both apps open. If interrupted, use a new code and repeat to copy the missing songs. **Phone sync** is the separate Android connection.

## Install once

- On Windows 10 or 11, click **Download for Windows** and open **Freeofy-Setup.exe** from your browser’s downloads. Look for the blue Freeofy icon. Setup installs the app and opens it for you. Next time, choose **Freeofy** from the Start menu or desktop. You can delete the installer once Freeofy opens.
- On Linux x86-64, put **Freeofy.AppImage** in a permanent writable folder in your home directory. Allow execution in file properties or run `chmod +x Freeofy.AppImage`, then launch that file. Use a regular account with Chromium sandbox support.

Existing portable users can switch once. Close the old player and launch the new one as the same user. Check your library and favorites before retiring old shortcuts or extracted copies. Never remove a folder containing media or backups. Windows may warn about an unknown publisher. These downloads have no OS code signature.

## Updates

Freeofy checks GitHub once a day while open. In **Settings → Updates**, disable **Check GitHub daily** or choose **Check for updates** at any time. Read **What’s new**, choose **Update now**, and keep listening until you choose **Restart and update**. **Remind me later** hides the banner until the next check. Finish active transfers before restarting. Wi-Fi only applies to the download.

The installed version verifies an Ed25519 signature over the release information and checks the file size and SHA-256 before installation. Retry a failed download in Settings. Windows retains the previous installer in `%LOCALAPPDATA%\freeofy-desktop-updater\recovery.exe` during replacement. Linux needs a filesystem that supports hard links and keeps the previous file beside the AppImage with the suffix `.freeofy-previous`. If Freeofy fails to open, run the recovery installer or rename the previous AppImage back into place. The new player cleans up recovery files after opening successfully.

### Optional portable copies

Portable archives offer a link to the new installer when an update is available. Extract the whole archive before opening Freeofy. Keep its files together.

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
3. **Start import** reuses prior imports or a unique title and artist match. For missing songs it searches YouTube by title and artist and saves the first result as audio. Only save authorized material and review your results. New songs without a playlist go to Favorites. Repeated playlist entries keep their positions.
4. Use **Downloads** to pause, resume after reopening, retry failures or dismiss remaining rows. Desktop runs one import at a time per folder and saves one song at a time. Pause an import to use phone sync or save a different video.

## YouTube downloads

**Everything needed for YouTube comes with Freeofy Desktop 0.6.0 and later**, including the portable downloads. Choose a library folder to get started.

1. Click **Search YouTube** on the left. Type a name and press **Search**, or paste a public YouTube video link.
2. Choose **Save audio** to listen or **Save video** to watch. You can cancel while the file downloads.
3. Open **Downloads** to see finished saves. Freeofy puts the file in **Audio** (M4A or WebM) or **Video** (MP4 or WebM) inside your folder and adds it to **Library** automatically. Playback can continue.

The ordinary search box filters your current list on this computer. **Search YouTube** sends the words you submit or the video ID to YouTube using yt-dlp. Deno runs the included JavaScript tools. FFprobe reads media details and FFmpeg can join separate audio and video tracks. Freeofy does not use your browser login. YouTube and its media hosts see your IP address. [Privacy details](../PRIVACY.md#windows-and-linux)

Only save media you have permission to download. Each save handles one video, even if its link includes a playlist. Some videos require verification or lack a compatible format. If a public video stops working, check **Settings → Updates**. Freeofy updates its tools with the app.

## One-time phone sync

Use [Freeofy for Android](https://github.com/CryptoExplo/Freeofy/releases/latest/download/Freeofy.apk) 0.1.20 and Desktop 0.7.2 or newer. Both apps discard previous pairings.

1. Choose a library on each device. Use a private Wi-Fi or Ethernet network with direct access between devices.
2. On the computer choose **Phone sync → Show QR code**. On Android select **Settings → Scan desktop QR code**, allow camera and local network access when prompted and scan your computer’s screen. Review the transfer and select **Start sync**. Invitations expire after five minutes. QR discovery needs UDP port 39522 on the computer.
   - To pair manually, select **Settings → Pair desktop** on Android. Enter the phone’s IPv4 address and eight-digit code in **Phone sync**. Compare the four fingerprint groups before choosing **Matches** and **Start sync**.
3. Keep both apps visible. Allow local TCP port 39521 if a firewall blocks the connection. Guest Wi-Fi can isolate devices.
4. Both sides disconnect and forget the pairing when finished. To end early, cancel the transfer or tap **Stop sync** on Android. Use a fresh code every time.

Sync copies missing files both ways and combines favorites. Remove a favorite from both libraries to keep it removed. Files with identical SHA-256 hashes share one transfer. Nothing is deleted and a file removed from just one library may be copied back. Finished transfers survive interruptions. A fresh sync retries incomplete files from the start. Keep space for temporary files. Supported extensions are MP3, M4A, AAC, FLAC, OGG, Opus, WAV, MP4, WebM and M4V, up to 16 GiB per file. Use **Rescan folder** on Android after changes made outside Freeofy.

Desktop imports Android playlists and albums containing available media in the selected folder, including custom, CSV and YouTube albums. Song order and repeated playlist entries are preserved. A check updates existing imports even when no files need copying. Changes to desktop lists stay on that computer. If you edit a playlist on both devices, the next sync keeps your desktop copy and imports the changed phone playlist separately. Deleting a list on the phone leaves the imported copy on desktop.

Desktop also imports downloaded thumbnails and custom song artwork from the phone. Start a new sync to fill in missing covers or pick up changes made with **Choose artwork**. Freeofy stores the images in the desktop profile and leaves the original media files unchanged. Songs without saved artwork still use embedded covers or the media icon.

Synced copies keep unique filenames on disk. Freeofy hides the sync suffix in the player. Start a new sync to recover missing titles and artists for existing copies. Android 0.1.19 also sends separate album titles for songs sharing the same recording. They still play the same audio. Keep independent backups.

**Previous** and **Next** are visible in the mini-player by default. Starting an album turns off shuffle. CSV albums use disc and track numbers first, then the positions in a complete source playlist or the file order. Freeofy checks saved imports for recoverable positions on upgrade. For albums from Android, update both apps and sync again.

## Privacy and updates

The app starts empty. Folder selection, favorites, playlists and imported metadata stay in the current user's Freeofy application profile, normally %APPDATA%\Freeofy on Windows or ~/.config/Freeofy on Linux. Each folder has separate lists. Keep your original media and backups separately.

## Source and notices

Freeofy code is licensed under AGPL-3.0-only. See resources/app/LICENSE.txt in the archive and the matching source linked from each [release](https://github.com/CryptoExplo/Freeofy/releases).

The YouTube tools run as separate programs in `resources/tools`. The release includes **Freeofy-Tool-Sources.zip** for developers with yt-dlp, yt-dlp-ejs, Mutagen, certifi, FFmpeg and its build scripts. See [bundled_tools.py](bundled_tools.py) for exact upstream URLs and SHA-256 values.

- [yt-dlp 2026.12.12](https://github.com/yt-dlp/yt-dlp/tree/2026.12.12) uses the Unlicense. Its official PyInstaller bundles are GPL-3.0-or-later and include yt-dlp-ejs 0.9.0. See `yt-dlp-LICENSE.txt`, `COPYING.GPLv3` and `_internal/THIRD_PARTY_LICENSES.txt` for component notices.
- [Deno 2.9.9](https://github.com/denoland/deno/tree/v2.9.9) is MIT licensed. See `Deno-LICENSE.txt`.
- [FFmpeg and FFprobe](https://github.com/FFmpeg/FFmpeg/tree/b19b76de5528db185d0887a931957afbb16d3194) use the [9.1 LGPL shared builds](https://github.com/FFmpeg-Builds/FFmpeg-Builds/releases/tag/autobuild-2026-11-30-12-45). See `FFmpeg-LICENSE.txt` and `COPYING.GPLv3`. The unmodified programs and replaceable shared libraries are separate from Electron. Build with the included FFmpeg-Builds scripts for `win64 lgpl-shared 9.1` or `linux64 lgpl-shared 9.1`. Run the bundled `bin/ffmpeg -buildconf` for the exact configuration.

Migration uses csv-parse, yauzl and pend (MIT) and sax (Blue Oak Model License 1.0.0). Their licenses are included under resources/app/node_modules.

The distribution uses Electron 45.8.2 (MIT). See LICENSE and LICENSES.chromium.html in the archive for Electron, Chromium, FFmpeg and other runtime notices. Runtime sources are at https://github.com/electron/electron/tree/v45.8.2 and https://releases.electronjs.org/release/v45.8.2 for component revisions. The QR generator is qrcode-generator 2.0.4 by Kazuhiko Arase (MIT). The music-metadata reader and its dependencies retain their MIT or BSD-3-Clause licenses under resources/app/node_modules. The lockfile records exact versions, upstream archives and integrity checks.

## Build from source

On a Mac use Python 3.12, Xcode command line tools and Node.js 24. Run `npm ci --ignore-scripts`, `npm test` and `python3 macos.py` in desktop/. Build once per architecture. The script verifies the Electron, yt-dlp and Deno downloads, compiles FFmpeg and FFprobe from the same source revision as the other platforms, signs the app locally, runs the offline media tool test and writes the DMG in dist/. The desktop workflow verifies and mounts each disk image and runs the player test against its packaged code. The matching tool sources archive includes the Mac build script and FFmpeg source.

If GitHub cannot allocate an Apple silicon runner, the desktop workflow can retry an unpublished tag with `cross_arm64`. It first builds and tests the Intel image, then runs `python3 macos.py --arm64` on that same Mac. This checks the ARM binaries and signatures, mounts the disk image and runs its packaged player code in Intel Electron. Native Apple silicon playback and tool execution remain untested in this fallback. If GitHub also cannot assign a macOS 15 Intel runner, select **alternate_intel** to retry with macOS 26 on Intel using the same tag.

If GitHub cancels both Mac jobs because no runner was assigned, **Publish tested Windows and Linux downloads** can release the successful installer and archive jobs from the original tag run. Supply the run ID. Verify the public downloads and run the feed script with **-DeferMac**. The Mac website buttons will keep pointing to the last verified disk images. Older Mac clients cannot check for updates until a complete feed is available.

When runners are available, dispatch **Freeofy Desktop** on main with the same tag. The workflow adds just the missing Mac downloads and their checksum file to the release. Verify them in the same folder and run the signing script again without **-DeferMac**. Commit the refreshed README and signed feed together.

### Windows and Linux

From desktop/ with Python 3.11+ and Node.js 24, run

    npm ci --ignore-scripts
    npm test
    python build.py
    python installers.py

The last step uses electron-builder on Windows for the per-user NSIS installer and Linux for the AppImage. It packages the previously checked archive contents. Windows setup and the app share Freeofy.ico, a multi-size export of mark.svg. The build uses resedit to set the app icon and version details on a temporary copy of the verified runtime. The desktop release workflow runs both jobs. After verifying all public downloads, the release owner runs `tools/desktop-feed.ps1 -Directory <download-folder>` from the repository root and commits the signed desktop/updates.json with the README links. The private signing key stays outside the repository in the release owner's Windows account. Preserve that account's encrypted key and recovery credentials for future releases.

The script verifies Electron, tool archives, notices and tool sources, assembles both x64 packages in ../dist, checks their contents and writes Freeofy-Desktop-SHA256SUMS.txt. The first build needs GitHub and PyPI. Tool downloads are cached by hash under ../.tools/desktop-deps. Python may be called python3 on Linux.

Extract the portable archive for your system and run `node test/check-tools.cjs <path-to-Freeofy/resources>` from desktop/. It clears PATH for the test and merges generated audio and video offline. For the launch test, extract the verified Electron archive from ../.tools and run its electron executable with test/smoke.cjs as the argument from desktop/. Set FREEOFY_TEST_APP to the absolute path of the packaged resources/app/main.cjs. The test uses an isolated profile and temporary generated audio. No test fixtures are packaged.
