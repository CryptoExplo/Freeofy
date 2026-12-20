# Freeofy 0.1.1 · Android verification

**Install [Freeofy-0.1.1-debug.apk](../dist/Freeofy-0.1.1-debug.apk) over 0.1.0 in the same profile.** Keep the old app installed. The previous debug APK and the new one share package `org.freeofy.player.debug` and [the same signing certificate](0.1.1/signatures.txt). Version code increased from 1 to 2. Both support arm64 and API 26 or later. The release build is unsigned and has a separate package ID.

Tested December 18–19, 2026 in Toronto on Windows and an isolated Android-x86 9 guest (API 28, QEMU software emulation, virtual audio, Play services and Play Store disabled). No physical GrapheneOS phone was connected. No publication or production signing occurred. [Phone checklist](0.1.1/PHONE_CHECKLIST.md) · [Repeat the tests](UPDATE_TESTS.md) · [Prior report](REPORT-0.1.0.md)

## Results

- The [offline Gradle build](0.1.1/build.txt) passed. All [19 deterministic JVM tests](0.1.1/tests.txt) passed. The extractor has no separate test sources. [Lint](0.1.1/lint.txt) found zero errors and four storage-capacity suggestions. Debug APK alignment passed including 16 KiB native alignment. All 377 pinned upstream files matched their source archives. There are no added app permissions.
- Android accepted the upgrade with `adb install -r`. Tests verified that the original folder, asset, favorite, playlist membership and appearance defaults survived. [Upgrade and import](0.1.1/updated.txt) · [Offline loop, backup and Room](0.1.1/offline.txt) · [Queue save](0.1.1/save.txt) and [restore](0.1.1/restore.txt)
- The [synthetic Spotify CSV](../app/src/androidTest/assets/Drive.csv) went through Settings and DocumentsUI. A controlled search and download produced one query, the first result, one audio asset, one favorite and three ordered entries across two playlists. Reimport added nothing. Replace match updated all three and survived another import. The first UI run needed a corrected test selector after the import. The rerun passed. Existing ID-less CSV corrections, legacy CSV, Spotify JSON/ZIP, Apple XML, encodings, mapping, malformed rows and 5,000 songs were covered. The original failing phone file was unavailable.
- [Pause, cancellation and retry](0.1.1/interrupt.txt) passed. A [deliberate force-stop while staging](0.1.1/recovery.txt) terminated the first runner as expected. Retry preserved the shared original and memberships. Transfer tests rejected changed identities and wrong ranges, verified a complete single-stream fallback and checked cancellation.
- All 25 appearance options, accent and navigation order passed [save](0.1.1/style-save.txt), [restart](0.1.1/style-restore.txt) and [reset](0.1.1/style-reset.txt) tests. These used DataStore directly. The UI was also exercised with grid playback, icon-only navigation, 150% system type and portrait/landscape sizing. [Default library](0.1.1/default.png) · [Customized grid](0.1.1/custom-library.png) · [Settings](0.1.1/settings.png) · [Appearance](0.1.1/appearance.png)

## Local timing comparison

Three runs per case and path. Medians are in milliseconds, with effective input MiB/s over the entire local save. Staging copies existing fixture bytes into the cache. Local processing includes probing or muxing and verified publication. Individual medians may not sum. [Raw runs](0.1.1/timings.txt)

| Fixture | Path | Stage | Prepare | Publish + verify | Local processing | Total | MiB/s |
|---|---|---:|---:|---:|---:|---:|---:|
| 4 s audio | before | 3 | 180 | 703 | 873 | 876 | 0.03 |
| 4 s audio | after | 3 | 33 | 675 | 708 | 711 | 0.04 |
| 10 min audio | before | 58 | 14707 | 1461 | 16168 | 16226 | 0.37 |
| 10 min audio | after | 53 | 103 | 1158 | 1259 | 1312 | 4.63 |
| 5 min video + sound | before | 68 | 10579 | 1840 | 12328 | 12391 | 0.58 |
| 5 min video + sound | after | 66 | 10580 | 1267 | 11774 | 11840 | 0.61 |

The original audio remux dominated the long local save. The new 10-minute M4A was byte-identical to its source. Android checked durations and seeks near the end. Independent FFmpeg decoding succeeded for the 600 s AAC and 300 s H.264/AAC fixtures. Both video streams started at zero and their durations differed by 25 ms. Emulated storage was RAM-backed. These measurements exclude internet transfer, UI, notification, search and artwork time.

**Live limits.** Host search returned 16–18 results. Resolution exposed two AAC and six AVC streams. Serial and two-stream trials disconnected before a complete live save. Concurrent downloading remains disabled. The app checks identity and exact ranges before reusing partial bytes on a transient network interruption. Actual GrapheneOS speed, the original export, real provider behavior, perceived sync, other-player and airplane-mode playback, full-screen video and full TalkBack coverage still need phone checks.
