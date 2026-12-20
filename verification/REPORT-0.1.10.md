# Freeofy 0.1.10 for Android

Install [build 12](../dist/Freeofy-0.1.10-debug.apk) over [0.1.9](REPORT-0.1.9.md) in the same profile. Check the selected folder in Settings. Open Downloads and use **Resume and retry failed** for the paused batch. **Retry all failed** also covers standalone items. Keep the existing app data and CSV queue.

## What changed

The earlier version grouped unfinished jobs by the exact storage tree URI, so reselecting a directory could hide part of a batch. Failed rows could also retain an obsolete error message or a match with no accessible audio. The new batch view includes earlier folder selections. Explicit recovery targets the current folder, skips saved and canceled jobs and keeps pending playlist links.

The download service tries another audio encoding when a match has no usable AAC. It checks WebM signatures, tracks, duration and samples, then verifies the saved bytes. **Try another match** is optional. It allows one same-artist result when the original cannot be saved as playable audio. A different mastering can qualify. Manual selections made before the update have no marker distinguishing them from automatic matches. Leave this setting off to preserve those selections.

A run of three unavailable or incompatible results triggers a local import break with one automatic retry of the current song. Earlier failures remain available for retry. Server rate limits and verification remain separate. A 403 media response has its own message.

## Live Android checks

In a disposable Android 9 x86-64 guest, [0.1.9 failed](0.1.10/oldLive.txt) to save the Led Zeppelin remaster of Stairway to Heaven after [metadata resolution](0.1.10/oldTiming.txt). An [in-place update to a 0.1.10 test build](0.1.10/update.txt) retained the failed job. [Retry succeeded](0.1.10/newLive.txt) and the test checked the file hash and audio track. The [timing log](0.1.10/newTiming.txt) shows AAC preparation, publication and verification. This confirms one successful retry. Availability can vary between requests, so it does not establish why the first attempt failed. The exact phone, its stored matches, the original CSV and the remaining songs were unavailable for testing.

The [next build](0.1.10/finalUpdate.txt) added protection against a string of failures and a duplicate-queue check. A [live CSV test](0.1.10/liveCsv.txt) used the same title and artist, the real YouTube provider and a routed test network. It checked the saved duration and digest and verified that the pending CSV row was resolved. The previously verified file was eligible for reuse. This test does not measure fresh download speed.

The [14-song test](0.1.10/large.txt) completed with one tap. An additional manual save completed during the automatic batch break. An initial cold restart hit a foreground-service startup timeout on the software emulator. The [service update](0.1.10/coldUpdate.txt) requests a regular service start while the app is visible and promotes the service before processing the queue. It retains a foreground start fallback for restricted starts.

On the first restart with this change the service saved the file, but Android still flagged the process as unresponsive while drawing Home. The [packaged build](0.1.10/idleUpdate.txt) defers automatic recovery for two animation frames so the initial screen can draw first.

## Regression coverage

The [offline unit tests](0.1.10/tests.txt) include title, artist, duration and version matching, a 1,200-song simulated queue, manual priority, real server deadlines represented by fixtures and the new local import breaks. There were 45 passes and three opt-in host network tests skipped. [Lint](0.1.10/lint.txt) found no errors and four storage capacity warnings. [Build tasks](0.1.10/build.txt), [signatures](0.1.10/signatures.txt), [source checks](0.1.10/sources.txt) and [test instructions](UPDATE_TESTS.md) are included.

The [11 Android checks](0.1.10/coldTests.txt) ran on the service update before the two-frame launch deferral. They include a mixed-folder recovery with 980 completed, 14 failed and 267 paused jobs. Another test saved a substitute and a WebM song to a playlist using local fixtures and kept a manually chosen match pinned. A 24-item queue recovered from a temporary error and a timed limit, and continued past an individual persistent failure.

The packaged build passed the [cold restart test](0.1.10/idleRestart.txt) after a [separate setup process](0.1.10/enableRestart.txt). Only interrupted work resumed. Deliberate pause and verification stayed paused. The test fixture now uses a unique song ID because the first repeat reused a verified file from a previous run. No application code changed for this test adjustment. A physical GrapheneOS phone and a complete live 1,200-song import remain untested.
