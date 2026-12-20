# Freeofy 0.1.7 for Android

Install [build 9](../dist/Freeofy-0.1.7-debug.apk) over the existing debug app in the same Android profile. Keep its data. Check that Settings shows the intended library, then open **Downloads → Retry all failed**. No new CSV selection or rescan is required. The button uses the current folder and leaves existing files in place. Paused items have separate resume controls.

## Save and retry changes

Build 8 used one generic save error for file creation, copying, checksum verification, media detection and catalog updates. Free space alone could not explain which step failed. Build 9 checks the prepared local media tracks and duration, including a timestamp fallback for missing container duration. It verifies the saved copy against the original SHA-256 digest without requiring the folder provider to support a second media metadata scan. A temporarily missing or incomplete read can be retried twice. A mismatched file is never committed. A rejected filename gets one short alternative. If the chosen audio stream is unusable, Freeofy can try another AAC stream from the same video.

The old batch controls filtered jobs by the exact saved folder URI. Standalone failures had no batch button. The new summary button follows persisted failures across restarts and folder selections. Bulk retry skips completed songs, active targets and canceled or paused jobs. Manual selection for a failed import updates the existing match and retains its pending playlist entries. An unavailable video or a YouTube limit can still require separate action.

## Verification

- The [test folder](0.1.7/before.txt) contained 980 synthetic audio files. A [build 8 test](0.1.7/seed.txt) inserted a failed import linked to a different folder and a failed standalone download. After an [in-place update](0.1.7/update.txt) and process restart, the [UI test](0.1.7/retry.txt) tapped **Retry all failed**. Both songs were saved and the pending playlist entry was restored. The folder [reached 1,014 files](0.1.7/finalFileCount.txt) after all nine additional Android regression tests passed.
- The [Android regression tests](0.1.7/androidTests.txt) include a 1,262-row Room queue. Bulk retry queued 281 failed imports and one failed manual download. All 980 completed records remained unchanged. The test checked repeated taps and manual rematching. A separate transfer recovered from unusable media with another AAC stream from the same synthetic video and verified the saved file hash.
- All 36 [offline unit tests](0.1.7/tests.txt) passed. Three opt-in host network tests were skipped. Tests cover a delayed file, partial content, permanent mismatches, denied access and cancellation. [Repeat the tests](UPDATE_TESTS.md).
- A [live Android attempt](0.1.7/letdown.txt) on build 8 for a search result titled Let Down (Remastered) encountered a YouTube request limit before the save stage. The precise failure on the phone could not be reproduced. The Android storage and queue tests used generated test media and a disposable Android 9 guest. The user's device and original CSV were not accessed.

The [build](0.1.7/build.txt) produced the debug, Android test and unsigned release APKs. The app keeps the same package, [certificate](0.1.7/signatures.txt), permissions and database schema as [build 8](REPORT-0.1.6.md). The installed app hash matched the distributed APK. [Lint](0.1.7/lint.txt) reported zero errors and four storage capacity warnings. All [377 upstream source files](0.1.7/sources.txt) matched the pinned archives.

[Checksums](../dist/SHA256SUMS-0.1.7.txt) · [Source archive](../dist/Freeofy-source-0.1.7.zip) · [Test APK](../dist/Freeofy-0.1.7-androidTest.apk) · [Unsigned release](../dist/Freeofy-0.1.7-unsigned.apk)

