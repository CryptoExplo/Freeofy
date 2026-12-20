# Freeofy 0.1.3 for Android

Install [build 5](../dist/Freeofy-0.1.3-debug.apk) over the existing debug build. Keep the old installation and its data. On unmetered Wi-Fi, select up to three songs at once and choose **Downloads → Resume import**. Existing tracks and paths stay in place. The [0.1.2 report](REPORT-0.1.2.md) covers earlier queue, recovery and backup checks.

## Imports and organization

Freeofy can overlap searches and player requests for the songs already active in a batch. It protects the extractor's shared player state when generating stream URLs. It skips video stream selection when a suitable audio stream is available. Cover requests run alongside the download, with a five-second timeout per HTTP call. Wi-Fi preferences, provider rate-limit handling and file checks remain enabled.

New audio goes directly into the selected library's Audio folder. A unique suffix avoids enumerating all saved files for name conflicts. The app still saves the actual provider path for backup and playlist exports. Local copies read tags from the staged file and extract artwork once. Scans still include older nested folders.

Library search and sorting support album names. An export can supply album names through CSV or TSV, Spotify JSON or Apple XML. Freeofy keeps the original import title and artist when a match is downloaded. Reimporting a matching record can fill in a missing album without replacing a completed asset. Songs with no album information remain unassigned.

## Android checks

A disposable offline Android 9 x86-64 guest [opened the old library](0.1.3/before.png) and [accepted the update](0.1.3/upgrade.txt) from build 4 to build 5. The [five instrumentation tests](0.1.3/android.txt) passed with the existing folder grant. They cover an 801-item queue, interruption and retry, album recovery on reimport, playlist occurrences and parallel imports.

The parallel test uses synthetic audio. Three searches and three lookups must each reach a barrier before the test can proceed. After pause and resume, [six distinct files](0.1.3/folder.txt) shared the same title and retained six artists and two albums. The original file stayed at the library root. [Reproduction steps](UPDATE_TESTS.md)

After a fresh launch, [sorting by Album](0.1.3/albums.png) grouped the three Album 0 rows together. [Searching for Album 1](0.1.3/search.png) showed only the other three songs.

## Local processing time

For a 6,370,611-byte AAC file, three runs took 1.217, 1.190 and 1.299 seconds from local staging through verification and database commit. The median was **1.217 seconds** on this Android emulator. The test checked duration, seekability and a byte-for-byte digest match. [Raw results](0.1.3/benchmark.txt) label the current code “after” and a frozen 0.1.0 path “before”. The benchmark does not isolate the improvement over 0.1.2.

These timings exclude online matching, network transfer and artwork. The test guest uses memory-backed storage. No live provider speed or physical phone timing was measured, so the cause of a one-minute delay on the phone remains unconfirmed.

## Build checks

The [build](0.1.3/build.txt) produced the debug, Android test and unsigned release APKs. The [signing certificates](0.1.3/signatures.txt) and debug package match 0.1.2. No permissions were added. All 23 [offline unit tests](0.1.3/tests.txt) passed. Two live tests were skipped. [Lint](0.1.3/lint.txt) reported zero errors and four existing storage capacity warnings. All [377 vendored files](0.1.3/sources.txt) matched the pinned archives.

[Checksums](../dist/SHA256SUMS-0.1.3.txt) · [Source archive](../dist/Freeofy-source-0.1.3.zip) · [Unsigned release](../dist/Freeofy-0.1.3-unsigned.apk) · [Test APK](../dist/Freeofy-0.1.3-androidTest.apk)
