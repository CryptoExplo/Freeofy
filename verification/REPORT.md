# Freeofy 0.1.5 for Android

Install [build 7](../dist/Freeofy-0.1.5-debug.apk) over the previous debug app in the same Android profile. Keep its data and library folder. In **Downloads**, use **Retry failed** for the CSV batch and **Resume import** for paused rows. Tap **Retry** on a failed manual download. No new CSV selection is required.

## Reproducing the error on Android

The [previous checks](REPORT-0.1.4.md) used live media on a computer and local fixtures without covers on Android. That combination missed a failure while saving a real song. In a disposable Android 9 x86-64 guest, build 6 displayed the [reported video details error](0.1.5/manualOld.txt) after [receiving 5,633,473 bytes and preparing the audio](0.1.5/timingOld.txt). A [separate image test](0.1.5/artOld.txt) on that APK reproduced division by zero in Library.art. Android left the default image sample size at zero after reading the image dimensions.

Build 7 starts sampling at one, bounds the decoded image size and lets audio publication continue when artwork cannot be decoded or saved. It keeps cancellation and rate limits intact. A separate [CSV attempt on build 6](0.1.5/csvOld.txt) paused on a connection failure. Build 7 permits one fresh source lookup after transient media retries run out.

## Live Android saves

The guest [updated in place](0.1.5/update.txt) from build 6 to 7. The [two existing jobs and cover decoding](0.1.5/updatedLive.txt) passed, followed by a [new one-row CSV](0.1.5/freshCsv.txt) with title and artist only. The tests used the app's foreground service and a writable Android library folder. All three saves had cover files, positive duration and a verified audio container. Each saved file's SHA-256 matched the library record.

| Request | Saved duration | Saved bytes | Elapsed |
| --- | ---: | ---: | ---: |
| Phantom Liberty, failed manual job retried | 5:48 | 5,632,571 | 24.989 s |
| Monkeys Spinning Monkeys, paused CSV job resumed | 2:10 | 2,107,571 | 12.382 s |
| Falcon Jab by Ratatat, fresh CSV search and save | 3:55 | 3,806,045 | 22.058 s |

Elapsed time starts at service launch and includes post-save checks. [Existing job timings](0.1.5/timingNew.txt) and [fresh import timings](0.1.5/freshTiming.txt) show a second lookup for the manual song and the fresh CSV song. These are individual emulator runs. Speed and availability vary by device, connection and source. The physical phone and original export were unavailable. The test media stays out of the distribution.

## Regression and packaging checks

The [Android regression suite](0.1.5/androidTests.txt) covers refreshing an interrupted transfer, retrying failed rows in an 801-job queue, cancellation, reimport, concurrent transfers and playlist occurrences. See the [test procedure](UPDATE_TESTS.md).

The [build](0.1.5/build.txt) produced the debug, Android test and unsigned release APKs. Build 7 has the [same app ID and signing certificate](0.1.5/signatures.txt) as build 6 and requests the same permissions. The installed app and distributed debug APK had matching SHA-256 hashes. All 32 [offline unit tests](0.1.5/tests.txt) passed, with three opt-in host network tests skipped. [Lint](0.1.5/lint.txt) found zero errors and four storage capacity warnings. All [377 upstream files](0.1.5/sources.txt) matched the pinned archives.

[Checksums](../dist/SHA256SUMS-0.1.5.txt) · [Source archive](../dist/Freeofy-source-0.1.5.zip) · [Test APK](../dist/Freeofy-0.1.5-androidTest.apk) · [Unsigned release](../dist/Freeofy-0.1.5-unsigned.apk)
