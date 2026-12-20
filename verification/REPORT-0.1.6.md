# Freeofy 0.1.6 for Android

Install [build 8](../dist/Freeofy-0.1.6-debug.apk) over the existing debug app in the same Android profile. Open **Downloads** and tap **Resume import** once for each paused batch. Keep the library folder selected. You do not need to open the CSV again. **Retry failed** is available for songs that have exhausted their retries.

## Why a large import could stop

In build 7, a single network error could mark all queued transfers as paused. There was no ten-song cap. The exact event on the phone is unknown. A manual resume could restart the queue until the next interruption.

Build 8 retries an interrupted song after 2 seconds and again after 8 seconds. It reuses an existing video match. A song that still fails is left for individual or batch retry while other songs continue. Freeofy waits for connectivity and honors Wi-Fi only mode. HTTP cooldowns are shared across import workers, with up to three automatic retries. Downloads shows the reason for the wait.

A deliberate pause, lost folder access, full storage, a provider verification challenge or a persistent rate limit can still require user action. If Android stops the foreground service, reopen Downloads and resume the import.

## Verification

The [offline tests](0.1.6/tests.txt) exercised 1,200 simulated jobs with one worker and again with three. The test injected temporary failures on every tenth song, cooldowns, a simulated Wi-Fi interruption and one persistent network failure. Each run finished song 1,200 with 1,199 successes and only the deliberately broken job left for retry. Separate checks cover pausing during a shared cooldown and reading both HTTP dates and numeric retry intervals. All 35 offline unit tests passed. Three opt-in host network tests were skipped.

The disposable Android 9 emulator [updated from build 7 to 8](0.1.6/update.txt). The installed APK hash matches the distributed debug package. The [Android checks](0.1.6/androidTests.txt) used synthetic songs and an Android library folder. In a 24-row import with one resume, song 11 recovered from a connection error and song 21 recovered after a server cooldown. Song 16 exhausted its retries and failed alone. The service saved all other songs through the final row. See [how to repeat the checks](UPDATE_TESTS.md). Testing did not use the user's phone or personal CSV, or run 1,200 live YouTube requests. See the [0.1.5 report](REPORT-0.1.5.md) for the previous live transfer checks.

The [build](0.1.6/build.txt) produced debug, test and unsigned release APKs. The app ID, signing certificate and permission list are unchanged from build 7. [Package checks](0.1.6/signatures.txt) passed. [Lint](0.1.6/lint.txt) reported zero errors and four storage capacity warnings. [Source verification](0.1.6/sources.txt) matched all 377 upstream source files against the pinned archives.

[Checksums](../dist/SHA256SUMS-0.1.6.txt) · [Source archive](../dist/Freeofy-source-0.1.6.zip) · [Test APK](../dist/Freeofy-0.1.6-androidTest.apk) · [Unsigned release](../dist/Freeofy-0.1.6-unsigned.apk)
