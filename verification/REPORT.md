# Freeofy 0.1.8 for Android

Install [build 10](../dist/Freeofy-0.1.8-debug.apk) over the [previous debug build](REPORT-0.1.7.md) in the same Android profile. Keep the library and queue. Open **Downloads**, turn on **Large import mode** and tap **Resume and retry failed** once for a batch with both paused and failed songs. Use **Resume import** if just paused, or **Retry all failed** if only failures remain. No new CSV selection is needed.

## Import behavior

Large mode is optional and stays on between sessions. It imports one song at a time and normally waits two seconds between songs, with a 30-second break after 12. Temporary failures raise the gap and shorten the group. Each six consecutive successes reduce the delay by one step. Server cooldowns take priority over local timers, persist across service restarts and extend after repeated temporary limits. Timed limits can recover automatically beyond the standard three retries. Verification requests have a separate message and stop automatic attempts.

Manual saves get priority and skip the local import delays. One manual download can run alongside one import on unmetered Wi-Fi. Wi-Fi only settings, metered connection limits and server cooldowns still apply. The service caches up to 256 successful query matches in memory. For a repeated video, it checks the saved audio file's SHA-256 digest before reusing it in the same library. Track metadata and playlist occurrences remain separate.

Android may stop a long-running service. Reopen Freeofy to recover queued imports and rows interrupted by process loss. Deliberate pauses, unavailable media, folder access, full storage or verification can still require action. The app cannot guarantee that every YouTube video will be available.

## Checks

- The [installed APK](0.1.8/update.txt) upgraded in place from build 9. Its hash matches the distributed package. [Package checks](0.1.8/signatures.txt) confirmed the same signing certificate, package name and permissions.
- The [large import Android test](0.1.8/large.txt) used the Downloads switch and one tap to finish 13 paused rows and one failed row. A repeated match reused a verified file. The test submitted an extra manual download during the 30-second break and it finished in 1.589 seconds. This measured priority with a short synthetic file in an Android 9 emulator. It does not estimate real network speed.
- A [separate Android process](0.1.8/restart.txt) retained the mode and recovered the system-interrupted row. The deliberately paused row and the verification row stayed paused. The [standard mode regression tests](0.1.8/androidTests.txt) exercise queue recovery, cancellation, concurrent transfers, stream fallback, playlist handling and reimport.
- The [offline suite](0.1.8/tests.txt) passed 41 tests. Three opt-in network tests were excluded. Simulated time covered 1,200 paced rows, five consecutive temporary limits, longer server deadlines, manual priority and immediate verification stops. No live YouTube batch, personal export or physical phone was used. [Test procedure](UPDATE_TESTS.md)
- The [build](0.1.8/build.txt) produced the debug, test and unsigned release packages. [Lint](0.1.8/lint.txt) reported zero errors and four storage capacity warnings. [All 377 vendored source files](0.1.8/sources.txt) matched their pinned archives.

[Checksums](../dist/SHA256SUMS-0.1.8.txt) · [Source archive](../dist/Freeofy-source-0.1.8.zip) · [Test APK](../dist/Freeofy-0.1.8-androidTest.apk) · [Unsigned release](../dist/Freeofy-0.1.8-unsigned.apk)
