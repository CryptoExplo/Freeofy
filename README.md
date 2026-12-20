# Freeofy for Android

Freeofy opens on a local audio and video library. It runs without the Play Store, Google Play Services, an account, or a Freeofy server. The YouTube features require internet access. This is a development build. See [device evidence and open gates](verification/REPORT.md), [privacy](PRIVACY.md), and [source and license notes](NOTICE.md).

## Try it

Choose **Library → Choose library folder**. Select a writable local subfolder. On older Android versions you may need **Show internal storage** in the picker's overflow menu. Folder selection indexes supported existing files in place. **Import music** copies selected files into the tree. Settings can rescan after a file move or reselect unavailable storage.

Tap a track to play, tap the mini-player for the queue, or use the row menu for favorites, playlists and edits. Audio uses a Media3 session. Video pauses when the app goes into the background. Export a JSON backup from Settings, then copy the ordinary media separately. Save relative M3U8 exports at the root of the selected folder. Restore JSON after rescanning the copied media.

**Search** accepts words and HTTPS YouTube links, including individual watch links with playlist parameters. Saving queues an AAC/M4A or H.264/AAC MP4 in the chosen tree. The Android foreground service processes one item at a time. Pause or cancel in Downloads. Retry starts that item again. No cookies supplied by users, remote resolver, runtime code installation or extractor self-update. Only use media and services you are authorized to access and save. The release still needs terms and F-Droid review.

## Command line build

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

Install app/build/outputs/apk/debug/app-debug.apk with adb. Its application ID ends in .debug. The unsigned release at app/build/outputs/apk/release/app-release-unsigned.apk uses org.freeofy.player, version 0.1.0, code 1. That ID is provisional pending owner verification. Release signing, repository publication, tagging and F-Droid submission belong to the release owner. No signing key is part of the source tree for distribution.

## Migration formats

* Select the account export in Settings after choosing a library folder. Spotify JSON supports tracks with track, artist and uri, or playlists with name and items[].track containing trackName, artistName and trackUri. The ZIP reader accepts YourLibrary.json and numbered Playlist/Playlists JSON variants. Listening history, episodes and unrelated ZIP files are ignored. Only synthetic variants have been tested.
* Apple Music or iTunes support is partial. The importer reads UTF-8 XML property lists with Tracks, Name, Artist, Persistent ID, Playlists and Playlist Items containing Track ID. It strips the exact standard Apple PropertyList-1.0 public declaration before parsing. Other document types, entity declarations and comments are rejected. Only synthetic fixtures have been verified. No tabular format has been verified.
* UTF-8 CSV requires title and artist. Optional playlist and position fields preserve occurrences. Quote fields containing commas. Without a playlist, successful matches appear in Favorites. Use CSV for Amazon Music until a native export is verified.

```csv
title,artist,playlist,position
Sun,Sea,Morning,1
Sun,Sea,Morning,2
Sun,Sea,Evening,1
```

The preview explains network and storage implications. One query uses each original song title and artist. Only the first video result is selected. Failed jobs offer retry and manual selection. A replacement writes and validates a new asset before committing the pointer. Check the test report before relying on migration with a real collection.

## Scope

GPL-3.0-or-later. See [the development plan](DEVELOPMENT_PLAN.md). The Android app has no camera, pairing or desktop sync UI. QR pairing and local network synchronization are deferred to the desktop companion.
