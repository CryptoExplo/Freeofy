<h1 align="center"><img src="docs/freeofy.svg" width="100%" alt="Freeofy — Your music, on your terms."></h1>

**Freeofy is an open-source music and video player for Android, Windows and Linux.** Play files from a folder you choose, build playlists and sync your collection over your home network. No account required.

## Download Freeofy

| [![Download for Android](docs/download-android.svg)](https://github.com/CryptoExplo/Freeofy/releases/latest/download/Freeofy.apk) | [![Download for Windows](docs/download-windows.svg)](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.5.1/Freeofy-Setup.exe) | [![Download for Linux](docs/download-linux.svg)](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.5.1/Freeofy.AppImage) |
| :---: | :---: | :---: |
| **Android 8+** · APK | **Windows 10 or 11** · x64 | **Linux** · x86-64 |

- **Android** — Open [Freeofy.apk](https://github.com/CryptoExplo/Freeofy/releases/latest/download/Freeofy.apk) and confirm installation. Keep the existing public app installed when upgrading.
- **Windows** — Run [Freeofy-Setup.exe](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.5.1/Freeofy-Setup.exe). Setup installs and opens Freeofy. Windows may show an unknown publisher warning because the installer has no Windows code signature.
- **Linux** — Keep [Freeofy.AppImage](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.5.1/Freeofy.AppImage) in a writable folder in your home directory. Allow execution in Properties or run `chmod +x Freeofy.AppImage`, then open the file.

<details>
<summary>Portable downloads, updates and checksums</summary>

The [Windows ZIP](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.5.1/Freeofy-Windows-x64.zip) and [Linux tar.gz](https://github.com/CryptoExplo/Freeofy/releases/download/desktop-v0.5.1/Freeofy-Linux-x64.tar.gz) require manual extraction. For in-place updates, choose the Windows installer or Linux AppImage above.

Switching from a portable copy? Close it and open the new download under the same account. Check your library, favorites and playlists before retiring old shortcuts or folders. Keep your music and backups separate. Freeofy leaves old portable copies alone.

Open **Settings → Updates** to check for a release or disable daily GitHub checks. Choose **Update now** to download while listening. On Android, tap **Install update** and confirm in the system installer. On desktop, choose **Restart and update**.

[Android release and checksum](https://github.com/CryptoExplo/Freeofy/releases/latest) · [Desktop release and checksums](https://github.com/CryptoExplo/Freeofy/releases/tag/desktop-v0.5.1) · [Desktop recovery](desktop/README.md#updates) · [All releases](https://github.com/CryptoExplo/Freeofy/releases)

</details>

## How Freeofy works

A fresh install starts empty. Select **Choose library folder** on desktop or **Library → Choose library folder** on Android. Freeofy scans the folder and its subfolders in place. Pick a track or video to play it offline.

![Android flowchart. The Android folder picker or optional YouTube saves via built-in NewPipeExtractor and OkHttp feed the Room library. Media3 ExoPlayer plays the files.](docs/flow-android.svg)

**Android** keeps the library index in Room and plays files with Media3 ExoPlayer. NewPipeExtractor and OkHttp come with the app. To [download an album](docs/android.md#albums), open **Search → Albums** and enter its name or paste a public playlist link.

![Windows flowchart. Choose a folder or save from YouTube with yt-dlp.exe and Deno or Node.js. Optional ffmpeg.exe merges streams. Freeofy reads tags with music-metadata and plays files through Electron and Chromium.](docs/flow-windows.svg)

**Windows** uses `yt-dlp.exe` with **Deno or Node.js** for YouTube. If you enable **Wi-Fi only for downloads**, Freeofy uses PowerShell to check which network adapter carries your traffic.

![Linux flowchart. Choose a folder or save from YouTube with yt-dlp and Deno or Node.js. Optional ffmpeg merges streams. Freeofy reads tags with music-metadata and plays files through Electron and Chromium.](docs/flow-linux.svg)

**Linux** uses `yt-dlp` with **Deno or Node.js** for YouTube. The Wi-Fi check reads network routes from `/proc/net` and wireless adapter information from `/sys/class/net`.

Both desktop apps use `music-metadata` to read tags and Electron’s Chromium player for playback. Local playback and phone sync need no extra tools.

For YouTube on desktop, [install the tools](desktop/README.md#youtube-downloads) on your `PATH` and restart Freeofy. **FFmpeg** is optional and lets Freeofy combine separate video and audio streams. Only save media you have permission to download.

## Pair your phone with Windows and Linux

1. Choose a library folder on both devices and join the same private network.
2. On the computer, open **Phone sync → Show QR code**. On Android, open **Settings → Scan desktop QR code** and scan the screen.
3. Review the transfer sizes and choose **Start sync** on the computer. Keep Freeofy visible on the phone and running on the computer.

**Files and favorites sync both ways.** Android playlists and albums also copy to desktop. Edits to desktop lists stay on that computer. Sync never deletes files, so a file removed from only one device may return.

[Manual pairing and multiple computers](docs/android.md#pair-your-phone-with-windows-and-linux) · [Automatic sync and troubleshooting](desktop/README.md#automatic-phone-sync)

## Make it yours

- **Bring over playlists.** In **Settings → Migrate a music library**, preview CSV, TSV, Spotify JSON or ZIP, or Apple Music XML files locally. Starting an import can send track titles and artists to YouTube to find missing songs. See the [Android formats](docs/android.md#migration-formats) and [desktop migration guide](desktop/README.md#migrate-a-music-library).
- **Customize the player.** Open **Settings → Appearance & layout** to change the accent, switch between lists and cover grids, or rearrange tabs.
- **Back up your library.** Export albums, playlists and favorites as JSON in Settings. Copy the media files separately.

[Android guide](docs/android.md) · [Desktop guide](desktop/README.md) · [Recover an Android import](docs/android.md#recover-an-existing-import) · [Privacy](PRIVACY.md)

## Build from source

[Windows and Linux build instructions](desktop/README.md#build-from-source) · [Android verification report](verification/REPORT.md) · [Development plan](DEVELOPMENT_PLAN.md)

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

Install app/build/outputs/apk/debug/app-debug.apk with adb. Its application ID ends in .debug. The unsigned release at app/build/outputs/apk/release/app-release-unsigned.apk uses org.freeofy.player, version 0.1.16, code 18. The public APK is signed separately. No signing key is part of the source tree for distribution.

</details>

## License

Freeofy's own code is licensed under the [GNU Affero General Public License v3.0 only](LICENSE) (`AGPL-3.0-only`) starting with 0.1.13. Earlier versions remain under GPL-3.0-or-later. See [third-party notices](NOTICE.md).
