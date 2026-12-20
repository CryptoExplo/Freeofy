# Freeofy 0.1.2 | Faster library imports

Install [Freeofy 0.1.2 debug, build 4](../dist/Freeofy-0.1.2-debug.apk) in the same Android profile as the existing app. Accept the update and keep the old installation in place. Open **Downloads → Resume import** on unmetered Wi-Fi. Already saved files stay in the library. An interrupted file starts again. Failed or canceled items retain their individual Retry buttons.

## What changed

- The foreground service can transfer three songs from the same library import concurrently on unmetered Wi-Fi. Choose one, two or three in Downloads. Active transfers finish when the limit is reduced. Other connections use one slot for new work. Wi-Fi only is still available in Settings.
- The app serializes source lookups and verified file publication. While a song transfers, other songs can proceed. Independent saves and videos stay sequential. A provider rate limit pauses the batch. Wait before resuming if the provider requests it.
- Percentages update in memory. Room records state changes, matches and the file recovery journal. Downloads shows active transfers first. The folder lookup reads names together to avoid asking the document provider for every artist individually. Audio quality, file verification and the database schema are unchanged from 0.1.1.

## What was verified on December 19, 2026

**Upgrade.** A synthetic CSV went through the 0.1.1 system picker and preview on Android 9 x86-64 using QEMU. It had [801 distinct songs](0.1.2/preview-011.png). The offline guest paused [all 801 jobs](0.1.2/queue-011.png). Android accepted the signed 0.1.2 update in place. These upgrade screenshots show the initial 0.1.2 build. The [existing local track](0.1.2/library-012.png) and [all 801 jobs with Resume import](0.1.2/downloads-012.png) remained visible. No CSV reselection or data reset was needed.

**Timing.** The [queue test](0.1.2/tests.txt) ran 801 simulated jobs through the production scheduler on Windows. Each job requested a six-millisecond delay. It completed each job once, with a peak of one or three active jobs as configured.

| Slots | Elapsed time | Peak active |
|---|---:|---:|
| 1 | 12.577 s | 1 |
| 3 | 4.176 s | 3 |

The test isolates scheduling. It excludes network, search, saving and verification. Live speed depends on the connection and provider. No physical GrapheneOS phone was connected. The guest had no public internet. Two opt-in live tests were excluded from this offline run. Earlier live trials resolved streams but disconnected during transfer. See the [0.1.1 report](REPORT-0.1.1.md) for the media comparison, CSV and appearance checks, screenshots and remaining device checks.

**Android tests.** All [five queue and import tests](0.1.2/android.txt) passed. A Room test resumed an 801-job batch that already had two completed songs, preserved cancellations and manual corrections, and left failed jobs available for individual review. A separate six-song test used a controlled local AAC source and the real foreground service. It reached [three active transfers](0.1.2/parallel-012.png), paused and resumed via the UI, then verified six distinct files with six searches. Interruption, cancellation, reimport and playlist occurrence tests passed. The debug-only fixture allowed parallelism on the offline emulator. No live Wi-Fi throughput or carrier switching was measured.

The first backup test exposed a problem when multiple files had identical audio bytes. Restore linked the first matching copy even if the original relative path was present. Build 4 prioritizes the saved path and falls back to another verified copy if needed. Android [accepted build 4 over the preview build](0.1.2/upgrade.txt). The installed APK matched the build output byte for byte. The [offline tests](0.1.2/offline.txt) checked the saved folder grant, file hash, playback loop, playlist backup and queue state. A [fresh process](0.1.2/restore.txt) restored playback without autoplay. [Reproduction steps](UPDATE_TESTS.md)

**Build.** The [Gradle build](0.1.2/build.txt) passed for the debug, Android test and unsigned release APKs. All 22 deterministic JVM tests passed. The extractor has no separate tests. [Lint](0.1.2/lint.txt) reported zero errors and four existing storage-capacity warnings. All [377 pinned source files](0.1.2/sources.txt) matched their cached, hash-verified upstream archives. The [signing certificate](0.1.2/signatures.txt) and debug package match 0.1.0 and 0.1.1. Version code is 4. The APK supports arm64 and API 26 or later. Alignment checks passed. No permissions were added. Signing keys are excluded from the [source archive](../dist/Freeofy-source-0.1.2.zip).

## Phone check

1. Confirm the existing library, saved tracks and import count after updating.
2. On unmetered Wi-Fi, choose **3** in Downloads and tap **Resume import**. Allow the first searches to finish. Check the active count and the increase in saved songs over five minutes.
3. Try **Pause import** and **Resume import**. If a provider limit appears, wait and then choose **1** or **2**. Verify a completed song plays offline and appears in its expected playlist.

[Checksums](../dist/SHA256SUMS-0.1.2.txt) · [Unsigned release](../dist/Freeofy-0.1.2-unsigned.apk) · [Android test APK](../dist/Freeofy-0.1.2-androidTest.apk)
