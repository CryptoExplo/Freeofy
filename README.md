# Freeofy

Play music and videos from a folder you choose. A fresh installation starts empty. No account is required.

## Download Freeofy

[![Download for Windows](docs/download-windows.svg)](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.5.1/Freeofy-Setup.exe)<br>
**Windows 10 or 11 · 64-bit** — Open **Freeofy-Setup.exe** from your browser’s downloads. Freeofy installs and opens automatically.

[![Download for Android](docs/download-android.svg)](https://github.com/CryptoExplo/Freeofy/releases/latest/download/Freeofy.apk)<br>
**Android 8 or newer** — Open **Freeofy.apk** and confirm the installation on your phone or tablet.

[![Download for Linux](docs/download-linux.svg)](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.5.1/Freeofy.AppImage)<br>
**Linux · x86-64** — Save **Freeofy.AppImage** in your home folder, allow execution in Properties and open it.

<details>
<summary>Desktop setup, updates and troubleshooting</summary>

On Windows, click the blue **Freeofy** icon on your desktop or in the Start menu after installation. You can delete the installer after setup. Windows may show an unknown publisher warning because the installer has no Windows code signature.

On Linux, keep the AppImage in a writable folder. You can also make it executable with `chmod +x Freeofy.AppImage`.

On Windows and Linux, choose **Update now** inside Freeofy, keep listening during the download, then **Restart and update**. Use **Settings → Updates** to check manually or disable daily GitHub checks. Freeofy checks the signed release information and download hash. [Setup and recovery](desktop/README.md#updates) · [Release and checksums](https://github.com/CryptoExplo/Freeofy/releases/tag/desktop-v0.5.1)

</details>

<details>
<summary>Switching from an old extracted folder or looking for a portable copy?</summary>

Close the old copy and use the download above under the same account. Check your library, favorites and playlists before retiring old shortcuts or folders. Keep your music and backups separate. Freeofy leaves old portable copies alone.

The [Windows ZIP](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.5.1/Freeofy-Windows-x64.zip) and [Linux tar.gz](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.5.1/Freeofy-Linux-x64.tar.gz) require manual extraction. For in-place updates, choose the Windows installer or Linux AppImage above.

</details>

## Getting started on desktop

Choose a library folder to enable **Search YouTube**, **Downloads** and **Phone sync** in the left sidebar. Open the queue from the button beside the playing song.

- [Settings](desktop/README.md#settings) lets you customize appearance and layout, manage the library folder, back up or restore albums, playlists and favorites, pair your phone and restrict downloads to Wi-Fi.
- [Migrate a music library](desktop/README.md#migrate-a-music-library) previews CSV, TSV, Spotify JSON or ZIP, and Apple Music XML exports locally. Review sample rows and download missing songs using YouTube.
- [YouTube downloads](desktop/README.md#youtube-downloads) require yt-dlp and Deno or Node.js. Search or paste a video link to save audio or video.
- [Automatic two-way sync](desktop/README.md#automatic-phone-sync) copies media and syncs favorites. Android 0.1.15 or newer supports QR pairing and playlist and album imports.

## Getting started on Android

**Android 8.0 or newer** · One APK for phones and tablets · No account or Google Play required

Open **Freeofy.apk** and install it over your existing public app. Keep the old app installed during the upgrade. A fresh installation starts empty. Choose a library folder to get started.

Starting with the official GitHub build of 0.1.16, use **Settings → Updates** to check manually or turn off daily GitHub checks. Choose **Update now** to download while listening. Tap **Install update** when ready. Android may ask you to allow installs from Freeofy the first time. Confirm the update in the system installer. The app checks the APK size, SHA-256, package, version and production signing certificate. You can cancel and retry without uninstalling. Debug and separately signed builds keep their own update channel.

[Release notes and checksum](https://github.com/CryptoExplo/Freeofy/releases/latest) · [All releases](https://github.com/CryptoExplo/Freeofy/releases) · [Privacy](PRIVACY.md) · [License](LICENSE)

Choose a download above to run the app. GitHub's “Source code” archives are for developers.

## Freeofy for Android 0.1.16

Play local music and videos, organize albums and playlists, and search YouTube when online. In **Settings → About Freeofy**, read the license offline or open the source for your version. The appearance preview uses generic labels.

### Pair your phone with Windows and Linux

1. Update both apps, choose a library folder on each device and join the same private network. Already paired? Keep Freeofy visible on your phone and choose **Phone sync → Sync now** on your computer. This imports playlists and albums even if the songs arrived in an earlier version.
2. For a new pairing, open **Phone sync → Show QR code** on the computer. In Freeofy on Android, open **Settings → Scan desktop QR code**. Allow camera and local network access when asked, then scan your computer’s code. Review the transfer sizes and choose **Start sync** on the computer.
3. You can pair a second computer the same way. For manual pairing, choose **Settings → Pair desktop** or **Pair another desktop** and enter the address and code in **Phone sync**. Check all four fingerprint groups before confirming.

Keep both apps open. Each desktop checks about every 45 seconds while idle. Files and favorites sync both ways. Sync never deletes files, so removing one on a single device can cause it to return. Desktop imports Android playlists and albums in order, including repeated playlist entries. Desktop list edits stay on that computer. To stop, unlink the computers on Android and choose **Forget phone** on each desktop.

### Coming from a test build?

The public app (`org.freeofy.player`) installs alongside the earlier test app (`org.freeofy.player.debug`). **Keep the old app installed** until you verify your library. Back up albums, playlists and favorites from the old app's Settings, choose the same library folder in the public app, then restore the JSON backup. Keep the media files separately. App-private data and active transfers do not move automatically.

For developers updating the test installation, use a debug APK signed with the same development key. Build 18 keeps database version 3. Android 17 and newer request local network access when you start pairing. See the [verification report](verification/REPORT.md).

## Albums

**Library → Albums** shows albums you create, albums you download from YouTube and albums you choose to create during import. The automatic groups from 0.1.11 disappear when you update. Existing songs, tags, edits and playlists remain in place. Albums you manually extended in 0.1.11 stay available.

In **Settings → Migrate a music library**, choose a CSV or TSV. Each file has its own **Create albums from this file** checkbox. It starts off and works independently of the playlist option. If necessary, open **Map columns** and choose the column containing album names.

- Check **Create albums from this file** to group new music by album name and album artist, using the track artist when album artist is missing. Songs with no album name stay in Audio. Disc and track numbers determine the initial order when present. Otherwise the file order is used. Songs appear as they finish saving.
- To organize an earlier Spotify import, select that CSV again and check **Also link matching saved songs** as well. That second box starts off. It adds album links only for songs matched in the selected file. Saved files, titles, artwork and tags stay unchanged. Unmatched rows still follow the normal download process.

Tap **New album**, give it a name and tap **+** to choose songs. You can also tap a song’s **⋮ → Add to album**. Adding songs leaves their original tags and playlists intact. Edit a custom album to change its details, reorder songs, remove songs or delete the album. CSV albums are editable like custom albums. For YouTube albums, Edit applies to manually added songs. JSON backups include albums and their membership. Copy the audio files separately.

For a YouTube playlist with separate songs, tap **From YouTube** or **Search → Albums**. Search by name or paste a public playlist link. You can also share the link directly to Freeofy. If the link includes an individual video, choose Albums to get the playlist. Review the songs, edit the name and artist, then tap **Download album**. Only save media you’re authorized to download.

The app queues each listed video as audio and keeps its playlist position. Saved songs appear automatically under Albums. Existing jobs for that playlist stay in Downloads, where you can retry failures. A playlist can contain up to 500 songs. Radio mixes, private playlists and splitting a single long video into songs are unsupported.

## Home and playback

Tap a cover on Home to play from that row. Tap the mini-player to open Now Playing, use the plus button to save a favorite and tap Queue to reorder upcoming tracks. Library has audio, video, playlist, album and favorite filters. Open a playlist and tap Edit for reordering, removal, renaming or M3U8 export. The plus button in Playlists creates a playlist.

Search filters local titles, artists and albums as you type. Genre tiles fill the search field. Submit a query to search YouTube. The default theme uses blue accents. Existing custom accents and the order of the previous tabs are retained. Reset appearance in Settings to apply the new defaults.

## Recover an existing import

Check the selected folder, then open **Downloads**. A batch now includes its songs from earlier folder selections. **Resume and retry failed** in either mode sends paused and failed songs to the current folder, keeping completed files and playlist entries in place. Previous generic save errors are labeled as earlier attempts.

After three consecutive unavailable or incompatible songs in either mode, imports wait two minutes and retry the current song once. Further streaks can extend the break to four and then eight minutes. A successful import resets the delay. Manual downloads skip these local breaks. The first two failed songs remain available for retry. YouTube limits and verification requests still apply.

Freeofy first tries the same video, including WebM Opus or Vorbis audio when available. Turn on **Try another match** to allow one additional result for an unavailable or unusable import match. The title and artist channel must match and the duration must be close when known. An original recording can replace a remaster. This switch defaults to off and applies to imports in both modes. Standalone saves and manual matches picked from this version onward keep your choice. Older imports lack a record of manual choices. Leave the switch off to preserve those choices too.

## Large import mode

Turn on **Downloads → Large import mode** before starting an import, or switch it on for an existing queue. The setting stays on until you turn it off. Existing transfers can finish. For a paused batch, tap **Resume import** or **Resume and retry failed** once. If only failures remain, tap **Retry all failed**. Do not select your export again.

Large mode starts one import song at a time. It normally waits two seconds between songs and takes a 30-second break after each group of 12. After temporary network or server errors it increases the gap and reduces the group size. Six successful saves lower the delay by one step. Timed server limits pause new downloads until the deadline. Repeated limits extend the wait and large imports resume automatically. The countdown appears on Downloads. YouTube verification, insufficient space and lost folder access still require attention. After an Android process interruption, reopen Freeofy to pick up unfinished imports. Intentional pauses stay paused.

Manual downloads keep the normal transfer speed and get priority in large mode. On unmetered Wi-Fi a manual save can start alongside one import. Other connections allow one transfer at a time. A server cooldown still applies. Freeofy remembers successful searches for the current import session and reuses saved audio only for the same video in the selected library after checking its file hash. Separate tracks keep their playlist entries and edits.

## Download recovery

Use **Retry all failed** to restart eligible items. This retries failed imports and individual downloads in the currently selected library folder. Completed files stay in place, canceled songs stay canceled and queued or paused items are skipped. Use **Resume import** for paused imports. No CSV selection is needed. If several attempts refer to the same missing track, the newest failed attempt takes priority. **Find manually** now applies the selected match directly to the failed import so its pending playlist entries are preserved.

Freeofy checks the staged media tracks and duration before creating the destination. It checks the saved bytes against the original SHA-256 digest and reopens the file if the provider needs a moment after writing. A rejected filename gets a short fallback name. If an audio stream is unavailable or unusable, Freeofy can try a second AAC stream of the same video. File creation, writing, verification and library database errors have separate messages.

During an import, a connection error on one song gets two automatic retries with a short delay. If those retries fail, the song stays available under **Retry failed** while later songs continue. Previously matched songs keep their match unless you allow a replacement. Freeofy waits for a network or for Wi-Fi in Wi-Fi only mode. Downloads shows the reason while it waits. Standard mode honors HTTP server cooldowns and tries again automatically up to three times. Persistent limits, verification challenges, a missing folder or insufficient storage still require attention. A deliberate pause stays paused. If Android stops the service, reopen Downloads and use **Resume import**.

Build 7 fixes an artwork scaling error that stopped both manual and imported songs just before saving. An unreadable cover can now be skipped while the audio is still verified and added to the library. A broken media connection can trigger one fresh lookup after the block retries run out.

Freeofy now skips the extra web metadata and recommendation requests when locating streams. It requests media in 512 KiB blocks, checks each range and file validator, and can use a single full response when ranges are unsupported. Temporary read failures have a limited retry budget. Media preparation and saving errors have separate messages. Import setup reads active transfers once per batch.

New songs are saved directly in **Audio** inside your selected library. A short unique suffix keeps same-title songs separate. Existing files stay where they are and rescans still include nested folders. Video storage is unchanged. Use the Library sort button to cycle through Title, Artist, Added and Album, or type an album name in Find in library. Freeofy reads album tags and recognizes Album, Album Name and Album Title columns, Spotify album fields and Apple XML Album. Reimporting a CSV preserves the original metadata on saved songs.

On unmetered Wi-Fi, searches and player requests can overlap within the selected song limit. The shared player cache is still protected. Audio imports skip video stream selection when AAC is available. Cover requests run alongside transfers with a five-second timeout per request. Debug timing logs separate search, resolution, network, artwork, preparation, publication and verification. Actual throughput depends on the source and device.

For an import in progress, open **Downloads → Resume import** on unmetered Wi-Fi. In standard mode the default is three songs at once. Select one or two for a slower connection or if the provider limits requests. New limits apply as active songs finish. Other networks use one song at a time. Wi-Fi only mode is still respected. The app keeps completed songs and restarts any interrupted file. There is no need to select the CSV again. Failed items can be retried together. Canceled items stay separate for individual retry.

## Try it

Choose **Library → Choose library folder**. Select a writable local subfolder. On older Android versions you may need **Show internal storage** in the picker's overflow menu. Folder selection indexes supported existing files in place. **Import music** copies selected files into the tree. Settings can rescan after a file move or reselect unavailable storage.

Tap a track to play, tap the mini-player for the queue, or use the row menu for favorites, playlists and edits. Audio uses a Media3 session. Video pauses when the app goes into the background. Export a JSON backup from Settings, then copy the ordinary media separately. Save relative M3U8 exports at the root of the selected folder. Restore JSON after rescanning the copied media. If the backup is restored first, a later scan prefers a matching file at the original path before using a byte-identical copy elsewhere.

**Settings → Appearance & layout** changes the theme, accent, type, list or grid, library sorting and initial media tab, navigation order, mini-player, Now Playing and search results. Swipe the section selectors horizontally for more groups. Grid columns are a maximum. Fewer columns fit when space is limited or the font is large. Recently added uses local track insertion order. Playlist order stays manual. Reset appearance only clears appearance preferences.

**Search** accepts words and HTTPS YouTube links, including individual watch links with playlist parameters. Saving queues AAC/M4A, Opus or Vorbis in WebM, or H.264/AAC MP4 in the chosen tree. The Android foreground service overlaps up to three audio transfers from one import on unmetered Wi-Fi. Individual saves and videos run one at a time. Pause or cancel in Downloads. Retry starts that item again. The progress indicator includes preparation and destination verification. Verified, seekable audio-only AAC in MP4 can be copied without remuxing. Combined files and separate video streams keep their original samples when muxed. Debug builds log local stage times, byte counts and throughput under FreeofyTiming. No cookies supplied by users, remote resolver, runtime code installation or extractor self-update. Only use media and services you are authorized to access and save. The release still needs terms and F-Droid review.

## Android command line build

Use an OpenJDK 21 distribution, Android platform 37.0, Build Tools 36.0.0 and current platform tools. No NDK is required for Freeofy code. Install these packages using Android's SDK manager under the applicable terms. Set JAVA_HOME and ANDROID_HOME. The wrapper uses Gradle 9.4.1 with SHA-256 verification. AGP 9.2.1 targets SDK 37, minimum 26, Kotlin 2.2.21. The extractor Java module compiles for Java 17. The version catalog, app/gradle.lockfile and extractor source pins are checked in. A new build needs Google Maven, Maven Central, the Gradle distribution and plugin repositories. The app itself does not require Google Play. Gradle rejects Play, Play Services and Firebase dependency groups.

On Linux from the project root run

```sh
sh gradlew --max-workers=2 clean :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
sh gradlew :app:dependencies --configuration releaseRuntimeClasspath
python3 tools/verify_sources.py
```

On Windows use

```powershell
.\gradlew.bat --max-workers=2 clean :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
.\gradlew.bat :app:dependencies --configuration releaseRuntimeClasspath
python tools/verify_sources.py
```

The current local Windows workspace also has an untracked project-local toolchain. Use `. .\.tools\env.ps1` in PowerShell before the commands above to select it for the current shell. Add `--offline` after populating the Gradle cache. The checked-in wrapper JAR SHA-256 is `55243ef57851f12b070ad14f7f5bb8302daceeebc5bce5ece5fa6edb23e1145c`. Compare it with [Gradle's published digest](https://services.gradle.org/distributions/gradle-9.4.1-wrapper.jar.sha256). The dependency lock covers the release runtime classpath. Repeat the graph audit when updating dependencies.

Install app/build/outputs/apk/debug/app-debug.apk with adb. Its application ID ends in .debug. The unsigned release at app/build/outputs/apk/release/app-release-unsigned.apk uses org.freeofy.player, version 0.1.16, code 18. The public APK is signed separately. No signing key is part of the source tree for distribution.

## Migration formats

* Select the account export in Settings after choosing a library folder. Spotify JSON supports tracks with track, artist and uri, or playlists with name and items[].track containing trackName, artistName and trackUri. The ZIP reader accepts YourLibrary.json and numbered Playlist/Playlists JSON variants. Listening history, episodes and unrelated ZIP files are ignored. Only synthetic variants have been tested.
* Apple Music or iTunes support is partial. The importer reads UTF-8 XML property lists with Tracks, Name, Artist, Persistent ID, Playlists and Playlist Items containing Track ID. It strips the exact standard Apple PropertyList-1.0 public declaration before parsing. Other document types, entity declarations and comments are rejected. Only synthetic fixtures have been verified. No tabular format has been verified.
* CSV and TSV support UTF-8, BOM-marked UTF-16, comma, semicolon and tab, Excel separator lines, escaped quotes and multiline fields. Title aliases include Track Name, Song Name, Title, Track Title and Name. Track-level artists take priority over album artists. Spotify track URIs and open.spotify.com track links with 22-character IDs are recognized. Optional playlist and position preserve repeated tracks. Use **Map columns** for other headers. New songs from files without playlists go to Favorites and can also create a filename playlist. Each valid file is reviewed locally before **Start import**. Unsupported files are excluded and skipped rows are counted by reason.
* Select up to 64 files, 16 MiB each and 32 MiB in total. A preview accepts up to 50,000 data rows. CSV fields allow 4,096 characters and up to 64 columns. Title and artist are limited to 1,024 characters each. Each Spotify ZIP is limited to 256 members and 16 MiB expanded. Use CSV for Amazon Music until a native export is verified.

```csv
title,artist,playlist,position
Sun,Sea,Morning,1
Sun,Sea,Morning,2
Sun,Sea,Evening,1
```

The preview explains network and storage implications. One query uses each original song title and artist. Only the first video result is selected. Failed jobs offer retry and manual selection. A replacement writes and validates a new asset before committing the pointer. Check the test report before relying on migration with a real collection.

## Scope

Freeofy is open source under the [GNU Affero General Public License v3.0 only](LICENSE) (`AGPL-3.0-only`) starting with 0.1.13. Earlier versions remain under GPL-3.0-or-later. See [third-party notices](NOTICE.md) and [the development plan](DEVELOPMENT_PLAN.md).

Phone sync supports QR and manual pairing. Android and desktop can both export and restore Freeofy JSON backups and migrate music service exports.
