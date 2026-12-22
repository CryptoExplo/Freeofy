<h1 align="center"><img src="docs/freeofy.svg" width="100%" alt="Freeofy — Your music, on your terms."></h1>

**Freeofy plays your music and videos offline.** Pick a folder, search YouTube or add your own files. Freeofy organizes them in your library. Free and open source, with no account or ads.

[Get started](#how-freeofy-works) · [All features](#feature-guide) · [Phone sync](#pair-your-phone-with-windows-and-linux)

## Download Freeofy

| [![Download for Android](docs/download-android.svg)](https://github.com/CryptoExplo/Freeofy/releases/latest/download/Freeofy.apk) | [![Download for Windows](docs/download-windows.svg)](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.7.2/Freeofy-Setup.exe) | [![Download for Linux](docs/download-linux.svg)](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.7.2/Freeofy.AppImage) |
| :---: | :---: | :---: |
| **Android 8+** · APK | **Windows 10 or 11** · x64 | **Linux** · x86-64 |

| [![Download for Mac ARM64](docs/download-mac-arm64.svg)](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.7.1/Freeofy-macOS-arm64.dmg) | [![Download for Mac Intel](docs/download-mac-intel.svg)](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.7.1/Freeofy-macOS-x64.dmg) | [![Install on iOS](docs/download-ios.svg)](https://cryptoexplo.github.io/Freeofy/) |
| :---: | :---: | :---: |
| **Mac** · Apple silicon | **Mac** · Intel | **iPhone & iPad** · Safari |

**iPhone & iPad** · In Safari choose **Share → Add to Home Screen**. Open the new icon before importing music. [Download Later and computer sync](web/README.md)

**macOS · Experimental** · The buttons above still download **0.7.1** while GitHub Mac builds are pending. This version retains pairings. Use **Phone sync → Forget phone** to remove a saved phone. One-time sync and in-app update checks require the new Mac release. [Mac installation and updates](desktop/README.md#macos)

> I don’t own a MacBook or another Mac, so I haven’t tested these builds myself. Some features may not work as expected. If you run into a problem, please [report it to me on GitHub](https://github.com/CryptoExplo/Freeofy/issues/new?title=%5BmacOS%5D%20). Include your macOS version, Mac chip and what happened.

- **Android** — Open [Freeofy.apk](https://github.com/CryptoExplo/Freeofy/releases/latest/download/Freeofy.apk) and confirm installation. Keep the existing public app installed when upgrading.
- **Windows** — Run [Freeofy-Setup.exe](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.7.2/Freeofy-Setup.exe). Setup installs and opens Freeofy. Windows may show an unknown publisher warning because the installer has no Windows code signature.
- **Linux** — Keep [Freeofy.AppImage](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.7.2/Freeofy.AppImage) in a writable folder in your home directory. Allow execution in Properties or run `chmod +x Freeofy.AppImage`, then open the file.

<details>
<summary>Portable downloads, updates and checksums</summary>

The [Windows ZIP](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.7.2/Freeofy-Windows-x64.zip) and [Linux tar.gz](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.7.2/Freeofy-Linux-x64.tar.gz) require manual extraction. For in-place updates, choose the Windows installer or Linux AppImage above.

Switching from a portable copy? Close it and open the new download under the same account. Check your library, favorites and playlists before retiring old shortcuts or folders. Keep your music and backups separate. Freeofy leaves old portable copies alone.

Open **Settings → Updates** to check for a release or disable daily GitHub checks. Choose **Update now** to download while listening. On Android, tap **Install update** and confirm in the system installer. On desktop, choose **Restart and update**.

[Android release and checksum](https://github.com/CryptoExplo/Freeofy/releases/latest) · [Desktop release and checksums](https://github.com/CryptoExplo/Freeofy/releases/tag/desktop-v0.7.2) · [Desktop recovery](desktop/README.md#updates) · [All releases](https://github.com/CryptoExplo/Freeofy/releases)

</details>

## How Freeofy works

**Freeofy starts empty.** Your *library* lists the songs and videos in a folder you choose. The files stay where they are.

![Choose a folder, pick a song from the list and play it offline.](docs/guide/start.svg)

1. Open Freeofy. Press **Choose library folder** on the blue welcome panel.
2. Pick **Music** or the folder where you keep your songs. Allow access if asked.
3. Open **Library → Audio** and select a song. To watch a video, choose **Video** or **Videos**.

**No songs yet?** Pick an empty folder, then [copy from another device](#pair-your-phone-with-windows-and-linux), [save from YouTube](#save-from-youtube) or [bring over a playlist](#bring-over-playlists).

<details>
<summary>I have music, but I can’t see it</summary>

- **Just added files?** Choose **Settings → Rescan folder**. Freeofy checks folders inside it too. On a computer, the circular arrow does the same thing and stops playback.
- **Wrong folder?** Open **Settings → Choose library folder**. On Android, choose a folder you can save files in. If a song says **Missing · tap to repair**, tap it to select the folder again.
- **Songs in different places?** On Android, **Home → Import music** copies individual files into your folder.
- **File missing?** Both apps look for MP3, M4A, AAC, FLAC, OGG, Opus, WAV, MP4, M4V and WebM. Android also looks for MKV and 3GP. Computers also look for OGA, OGV and WEBA. Playback depends on how the file was recorded.

</details>

## Feature guide

[Search](#find-a-song) · [Player](#play-music-and-videos) · [Playlists](#favorites-playlists-and-albums) · [YouTube](#save-from-youtube) · [Imports](#bring-over-playlists) · [Phone sync](#pair-your-phone-with-windows-and-linux) · [Appearance](#make-it-yours) · [Backups](#back-up-your-library)

### Find a song

![Android’s bottom menu has Home, Search, Library, Downloads and Settings.](docs/guide/navigation.svg)

- **Android** — Tap **Search** at the bottom. Type a title, artist or album to see your songs. A genre tile fills in the search box for you.
- **Computer** — Type in the box at the top to search the current list. Click **Home** on the left to search everything.

### Play music and videos

![Drag the dot to jump. From left to right, shuffle, previous, play or pause, next and repeat.](docs/guide/player.svg)

Select the title at the bottom to open **Now Playing**. **Queue** shows what plays next.

<details>
<summary>Queue, repeat and video controls</summary>

- **Shuffle** mixes the order. **Repeat** plays the queue again. On Android, tap Repeat twice to loop one song and a third time to turn it off.
- Pick a song in **Queue** to jump to it. Open the three dots beside a song and choose **Add to queue** to put it last. With shuffle on, requests play in the order you add them before random playback resumes.
- **Android** also offers **Play next**. In **Queue**, use the dots to move or remove a song. Freeofy remembers your queue and where you stopped.
- **Android audio** can keep playing in the background. Choose **Full screen** for video. Video pauses when you leave the app.
- **Windows and Linux** have **Play all**, volume and mute controls. Press **Space** to play or pause. Press **Esc** to hide a video and click its picture at the bottom left to bring it back.

</details>

### Favorites, playlists and albums

![On Android, use the circled plus for a favorite and vertical dots for options. On a computer, use the heart and horizontal dots.](docs/guide/song-menu.svg)

- **Favorite a song** with the circled **+** in Android’s **Now Playing** or the heart beside a song on a computer.
- **Save a mix** with the **three dots** beside a song. Pick a playlist or create one. On desktop, use **+** beside the playing song to choose Favorites or a playlist. Albums and sidebar playlists use the first available song cover.
- **Group songs** with **Library → Albums → New album** on Android. Computers read album names from your files.

<details>
<summary>Edit songs, artwork, playlists and albums</summary>

- **Both apps** let you name, rename and delete playlists, add songs and remove them. Removing a song from a list leaves the file alone.
- **Android** lets you open a playlist, tap **+** to add several tracks or **Edit** to change their order. **Edit → M3U8** saves a playlist for other players. Save it in your library folder.
- **Android song details** live under the three dots. Change the title or artist, **Choose artwork** or **Add to album**. Use **Save edits** for title and artist changes.
- **Android albums** can also come from YouTube or a playlist import. Edit custom and imported CSV albums to rename, reorder or remove songs. In a YouTube album, you can rearrange songs you added yourself. [Album guide](docs/android.md#albums)
- **Imported album order** follows disc and track numbers, then source playlist positions or file order. Update Android and desktop, then choose **Phone sync → Show QR code** on the computer to refresh song titles and album order.

</details>

### Save from YouTube

![Search YouTube. Save audio puts the song in the Audio folder. Save video puts the video in the Video folder. Freeofy adds both to your library automatically.](docs/guide/save.svg)

**No extra installs.** YouTube search and saving come with Android and with Freeofy 0.6.0 or later on Windows and Linux.

1. **Find it.** Open **Search** on Android or **Search YouTube** on a computer. Enter a name or paste a video link. Press **Search**.
2. **Choose a result.** Pick **Save audio** to keep just the sound or **Save video** to watch it. Only save media you have permission to download.
3. **Play offline.** Freeofy puts the file in **Audio** or **Video** inside the folder you chose and adds it to **Library** automatically.

**What does YouTube see?** Searching your own library stays on your device. An online search sends your words or video ID to YouTube, which can see your IP address. Freeofy doesn’t need your YouTube login. [Privacy details](PRIVACY.md)

<details>
<summary>How Freeofy gets the sound and picture</summary>

On **Windows and Linux**, [yt-dlp](https://github.com/yt-dlp/yt-dlp) looks up public results and downloads the recording you choose. Deno runs the JavaScript it needs. FFprobe checks media details and FFmpeg joins the picture and sound if they arrive separately. All four tools come with Freeofy.

On **Android**, NewPipeExtractor finds results and streams. OkHttp downloads the data and Android combines the tracks when needed. Both apps contact YouTube directly. There’s no Freeofy search server or personal API key to set up.

</details>

<details>
<summary>Whole albums, Wi-Fi only and retries</summary>

- **Android** can receive a shared YouTube link. For a whole album, use **Search → Albums**, enter a name or paste a public playlist link, review the songs and tap **Download album**. Each video becomes one audio track, up to 500. A single long video stays one track.
- **Downloads** shows progress on Android and lists finished saves on a computer. On Android you can pause, cancel or retry a save. **Retry all failed** leaves completed songs alone.
- **Windows and Linux** save one video at a time. You can cancel a save and keep listening. [Desktop guide](desktop/README.md#youtube-downloads)
- **Settings → Wi-Fi only for downloads** limits saves and imports. Searches and phone sync can still use other connections.

</details>

### Bring over playlists

Freeofy can rebuild playlists from **Spotify**, **Apple Music** or a **spreadsheet**.

![Preview the list on your device. When the import starts, Freeofy can reuse earlier imports and look up missing songs on YouTube.](docs/guide/import.svg)

1. Save a copy of your song list (an **export**) from the other app.
2. In Freeofy, open **Settings → Migrate a music library**. Choose the file and check the preview.
3. **Start import** sends missing titles and artists to YouTube and saves the first result as audio. Check that it’s the recording you wanted.

The export stays on your device. Only import music you have permission to save.

<details>
<summary>Accepted files and album options</summary>

- Choose a **Spotify** JSON or ZIP export, an **Apple Music or iTunes** XML export (partial support), or a **CSV or TSV** song list. You can preview several files together and see what was skipped.
- For CSV or TSV, **Map columns** tells Freeofy which column holds the title, artist, playlist, position or album. You can use the filename as the playlist name. Songs without a playlist go to Favorites.
- **Create albums from this file** groups new songs by album and artist. **Also link matching saved songs** includes earlier matches without changing the files.
- See [Android formats and limits](docs/android.md#migration-formats) or the [Windows and Linux import guide](desktop/README.md#migrate-a-music-library).

</details>

<details>
<summary>Resume an import or fix a wrong song</summary>

- Open **Downloads** to pause, resume or retry an import. Continue there after reopening Freeofy. No need to select the export again.
- **On a computer**, use **Resume and retry failed** to continue or **Dismiss** to drop unfinished entries. Completed songs stay. Pause the import before syncing or saving a separate video.
- **On Android**, use **Find manually** for a failed song or **Replace match** in an imported song’s menu. **Try another match** lets Freeofy try a second result when the first one won’t play.
- **Large import mode** on Android saves one song at a time with breaks and retries. Standard mode lets you choose one to three songs at once on unmetered Wi-Fi.
- **If YouTube asks for verification on Android**, choose **Resume slowly** to try again later. Already have the files? Copy them into your library, rescan, then choose **Downloads → Review local songs → Link selected** after checking the matches. [Recovery guide](docs/android.md#recover-an-existing-import)

</details>

### Pair your phone with Windows and Linux

![Files and favorites travel both ways. Playlists and albums go from Android to the computer only.](docs/guide/sync.svg)

Choose a folder on each device and connect both to your home Wi-Fi.

1. On the **computer**, open **Phone sync → Show QR code**.
2. On **Android**, open **Settings → Scan desktop QR code**. Point the camera at the square code.
3. On the **computer**, review the transfer and choose **Start sync**. Keep Freeofy open on both screens.

**Sync never deletes files.** A song you delete on just one device can come back.

<details>
<summary>One-time sync and manual pairing</summary>

- Use Android 0.1.20 and Desktop 0.7.2 or newer. Both apps clear old pairings. After each sync they disconnect and forget the connection. Use a fresh code next time.
- Missing files copy both ways. Favorites are combined. Unfavorite a song on both devices to keep it off the list. Desktop also imports Android covers, playlists and albums. Desktop list edits stay there.
- Without a camera, choose **Settings → Pair desktop** and follow the [manual pairing instructions](desktop/README.md#one-time-phone-sync).
- To stop early, choose **Stop sync** on Android or cancel on the computer. Completed copies stay put. [Connection help](docs/android.md#pair-your-phone-with-windows-and-linux)

</details>

### Make it yours

![The same three songs in a dark list and a light cover grid.](docs/guide/appearance.svg)

Open **Settings → Appearance & layout**. Try **Text size → 130%** for larger text. Under **Library**, choose **Cover grid** to browse by picture.

<details>
<summary>Colors, sorting, tabs and player settings</summary>

- **Colors & type** — Preview light, dark, OLED or system mode. Pick an accent color, title weight and corner shape.
- **Library** — Choose spacing, columns, artwork size and shape. Show artists, duration or favorite markers. Sort by title, artist, date added or album in either direction. Start with audio or video.
- **Navigation & mini-player** — Reorder tabs, show labels and choose the size, artwork, buttons and progress bar of the player at the bottom.
- **Now Playing & Search** — Change cover size and shape, open the queue automatically or switch between compact and detailed search results.
- **Reset appearance** restores the original look and keeps your library.

</details>

### Back up your library

![Keep both the folder with your songs and videos and the JSON file with albums, playlists and favorites.](docs/guide/backup.svg)

1. **Copy your music folder** to another drive. This saves the actual songs and videos.
2. Choose **Settings → Back up albums, playlists and favorites**. Keep the small **JSON** file with that copy.

To restore, choose the copied folder in Freeofy, then **Settings → Restore JSON backup** and select the JSON file.

[Android guide](docs/android.md) · [Windows and Linux guide](desktop/README.md) · [Privacy](PRIVACY.md) · [Back to downloads](#download-freeofy)

## Build from source

[Windows and Linux build instructions](desktop/README.md#build-from-source) · [Android verification report](verification/REPORT.md) · [Development plan](DEVELOPMENT_PLAN.md)

<details>
<summary>How each app finds and plays files</summary>

![Android uses built-in NewPipeExtractor and OkHttp for YouTube, Room for the library and Media3 ExoPlayer for playback.](docs/flow-android.svg)

![Windows includes yt-dlp, Deno, FFmpeg and FFprobe for YouTube. It uses music-metadata for tags and Chromium for playback.](docs/flow-windows.svg)

![Linux includes yt-dlp, Deno, FFmpeg and FFprobe for YouTube. It uses music-metadata for tags and Chromium for playback.](docs/flow-linux.svg)

For Wi-Fi checks, Windows uses PowerShell to identify the active network adapter. Linux reads routes from `/proc/net` and adapter information from `/sys/class/net`.

</details>

### Android command line build

<details>
<summary>Android prerequisites, build commands and checks</summary>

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

Install app/build/outputs/apk/debug/app-debug.apk with adb. Its application ID ends in .debug. The unsigned release at app/build/outputs/apk/release/app-release-unsigned.apk uses org.freeofy.player, version 0.1.20, code 22. The public APK is signed separately. No signing key is part of the source tree for distribution.

</details>

## License

Freeofy's own code is licensed under the [GNU Affero General Public License v3.0 only](LICENSE) (`AGPL-3.0-only`) starting with 0.1.13. Earlier versions remain under GPL-3.0-or-later. See [third-party notices](NOTICE.md).
