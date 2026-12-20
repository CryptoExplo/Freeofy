# Freeofy 0.1.1 · Android changes after GrapheneOS testing

Implement all three changes in the existing Freeofy Android project in one pass. Deliver a tested, installable debug APK, the updated source archive and a short verification report. The user tested 0.1.0 on a GrapheneOS phone and liked the rest of the app. Preserve existing behavior by default, including Library opening first. Treat 0.1.1 and version code 2 as proposed values if the repository is still at 0.1.0.

# 1. Fix Spotify CSV migration

**Observed on the phone.** Selecting Spotify CSV files gave an error. The exact file and error text are unavailable. The current parser requires columns named `title` and `artist` and assumes comma-separated UTF-8. The UI catches most failures as a generic storage or folder error. These are likely failure points. Confirm with fixtures and handle other failures separately.

**Start in** `app/src/main/java/org/freeofy/player/Imports.kt` and the migration picker, preview and error handling in `MainActivity.kt`. Extend `app/src/test/java/org/freeofy/player/RulesTest.kt`. Check for a user-supplied sample in the workspace. Use synthetic examples in committed tests and keep real listening data private.

- Normalize headers for case, whitespace, punctuation and underscores. Recognize Track Name, Track Title, Song Name, Title and Name, plus Artist Name(s), Artist Name, Artist(s), Artists and Artist. Prefer track-level artist fields over album artist. Accept optional Track URI, Spotify track URL, Playlist Name, Playlist and Position. Ignore extra columns. Preserve accents, multiple artists and version words in actual values.
- Support comma, semicolon and tab delimiters, UTF-8 with or without BOM, BOM-marked UTF-16, CRLF, quoted separators, escaped quotes, multiline fields and blank lines. Respect Excel separator directives. Parse incrementally and retain bounded file, row and field limits. Report exceeded limits clearly. Handle multiple files in a single selection.
- For unknown headers, let the user map the title and artist columns in the preview and optionally choose playlist and position. Show the filename, a few parsed rows, song and playlist counts, and skipped rows with reasons. If a file has no playlist column, default to Favorites and offer to create a playlist from its filename. Distinguish empty, malformed, unreadable and unsupported files. Let valid files proceed after review if another file fails.
- Keep parsing local. Start searches only after the user taps Start import. Use the original title and artist, take the first YouTube video result and save audio. Preserve every playlist occurrence and order, add successful tracks to Favorites and keep Replace match working. Deduplicate downloads by verified Spotify track ID when available, otherwise use existing identity rules. Preserve prior imports and manual corrections across reimport, including older CSV rows with no provider ID.

## Regression fixture

Save as UTF-8 CSV and run through the actual Settings → Migrate a music library path.

```csv
Track URI,Track Name,Album Name,Artist Name(s),Playlist Name,Position
spotify:track:1234567890123456789012,"Night, Again",Dusk,"Ana, Jo",Drive,1
spotify:track:1234567890123456789012,"Night, Again",Dusk,"Ana, Jo",Drive,2
spotify:track:1234567890123456789012,"Night, Again",Dusk,"Ana, Jo",Evening,1
```

Expect one distinct song and two playlists in preview. With a controlled successful search and download, expect one query, one audio asset, one favorite and three playlist entries. Reimport adds nothing. Replace match updates all three entries. Verify the original title/artist CSV format, Spotify JSON/ZIP and Apple XML continue to work. Also test semicolon and tab variants, missing columns, a malformed row and a 5,000-song file.

# 2. Speed up long audio and video downloads

**Observed on the phone.** Short songs saved reasonably quickly. Longer media took much longer. Measure transfer speed and the time spent processing files separately. Larger files naturally take longer, so compare the same media at the same quality before and after.

- In `Youtube.kt` and `DownloadService.kt`, time resolution, network transfer, artwork, muxing and publication separately in debug tests. Record elapsed time, file size and throughput locally. Exclude queries, titles, signed URLs and personal paths from logs. Check whether the bottleneck is the network, CPU or phone storage.
- In `DownloadService.kt` and `Containers.kt`, skip the sample-by-sample remux when the downloaded audio is already a validated, playable audio-only AAC/M4A with a usable duration and seek behavior. Keep remuxing as a fallback for incompatible containers or audio extracted from a combined video. Preserve the original quality.
- In `Files.kt`, the publish loop calls a forced job check for each 128 KB copied. Throttle database and connectivity reads while keeping cancellation responsive. Force a final state check before commit. Compute the staged file hash while copying where practical, retain destination verification, and avoid redundant full-file reads. Preserve unique naming, recovery journaling and cleanup.
- If network transfer dominates, test bounded concurrency for separate audio and video streams. Consider parallel byte ranges only when the server reliably supports them and measurements show a benefit. Require correct range responses and stable file identity. Fall back to a single transfer if unsupported. Respect rate limits, Wi-Fi-only mode, available space and cancellation. Keep batch jobs bounded.
- Show progress for downloading, preparing and verifying so large saves visibly advance after the network transfer ends. Keep pause, retry, cancellation and existing failure recovery usable. Never expose a partial file as complete.

**Acceptance.** Compare one short audio track, a long audio recording and a long video with sound using authorized fixtures. Use the same device, network, source format and quality, ideally three runs per case. Report median elapsed times and throughput, with local processing measured separately. Check duration, seek near the end, audio/video sync, playback in another app and airplane-mode playback. Interrupt a transfer and verify a clean retry. If live testing is unavailable, report local measurements and mark device throughput unverified.

# 3. Add appearance and layout controls

Add a dedicated **Settings → Appearance & layout** screen. The following controls are proposed to fulfill the request for broad personalization. Keep the current dark indigo design as the default. Group controls by purpose, apply changes immediately, show a live sample track and mini-player, and provide **Reset appearance** that leaves the library, folder, downloads and other preferences intact.

- **Colors and type** — System, Light, Dark and true-black OLED themes. Offer at least eight accent swatches, a custom color with contrast-safe foregrounds, text size, title weight and rounded or square corners. Respect Android font scaling.
- **Library** — List or cover grid, adjustable grid columns for available width, compact/standard/spacious rows, artwork size and shape, and switches for artist, duration and favorite indicators. Allow title, artist or recently added sorting and ascending or descending order. Preserve custom playlist order. Let users choose Audio or Video as the initial Library tab.
- **Navigation and mini-player** — Show icons with labels or icons alone, reorder the main tabs, choose compact or expanded mini-player, and toggle cover art, previous/next buttons and progress bar. Keep Library as the launch screen and Settings reachable in every arrangement. Keep play/pause accessible.
- **Now Playing and Search** — Choose small, medium or large cover art, square or circular audio covers, queue expanded or collapsed by default, and compact or detailed search results. Keep download controls and video aspect ratio usable.

Use the existing DataStore settings and Compose theme. Start in `MainActivity.kt`, `Widgets.kt` and `Search.kt`. Replace hard-coded surface, text and selection colors with theme values. Keep appearance preferences local. Persist changes across restarts and upgrades, supply defaults for missing or invalid preferences, and preserve the current queue and playback while adjusting settings.

**Acceptance.** Verify defaults after upgrading from 0.1.0. Change each control, restart, rotate the phone and reset appearance. Test a narrow screen, large system text, TalkBack labels, touch targets, long titles, light/dark contrast and full-screen video. Ensure grid changes preserve the correct track, queue and playlist actions. Provide screenshots of the default view, a customized library and the settings screen.

# Build, test and hand off

1. Inspect the current project, README and verification report before editing. Keep the existing Android app and source-pinned extractor. Preserve offline use, ordinary user-accessible files, minimal permissions, open-source dependencies and F-Droid compatibility. Keep accounts, telemetry, cloud services and desktop sync out of this update.
2. On this Windows workspace, load the existing local toolchain if present and run the build checks below. Use the project README for other environments. Run connected tests on an available authorized device or emulator and identify which checks ran on GrapheneOS.
3. Preserve the debug application ID and use the same local debug signing key if available. Compare signing certificates with the previous debug APK to verify an in-place update. Keep the earlier APK and source archive. Update version labels, packaging script, docs and checksums consistently. Keep signing keys out of distributed files.
4. Deliver the versioned debug APK, unsigned release build, matching source ZIP, checksums, test results, timing comparison and a short phone test checklist. Report any unverified behavior explicitly. Keep existing library data intact. Stop before public distribution.

```powershell
. .\.tools\env.ps1
.\gradlew.bat --offline --max-workers=2 :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease
python tools/verify_sources.py
python tools/package_source.py
```

**First phone check.** Install the update over the existing debug app. Confirm existing playlists and downloads are present. Preview the Spotify CSV that failed, verify the columns, then try a small import. Save a long recording, seek near the end offline, change the library layout and reopen the app to confirm the new settings persist.
