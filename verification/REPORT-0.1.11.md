# Freeofy 0.1.11 for Android

Install [build 13](../dist/Freeofy-0.1.11-debug.apk) over [0.1.10](REPORT-0.1.10.md) in the same Android profile. The [signature comparison](0.1.11/signatures.txt) confirmed the previous signing certificate and application ID. The permission list is unchanged.

## Library upgrade

A disposable Android 9 x86-64 guest ran 0.1.10 with a synthetic library based on the screenshot. Five tracks used a short test tone. One playlist contained six entries with one repeated song. After the in-place update, the database advanced from version 2 to 3 and retained all six playlist entries. [Albums](0.1.11/albumOverview.png) grouped the five tracks into two releases. [Lateralus](0.1.11/albumDetail.png) retained the original import order. The real phone and Spotify CSV were unavailable.

On the packaged debug build, I created [Roadtrip](0.1.11/customAlbum.png) from the Albums screen and selected Finale followed by Opening using the plus button. The [library check](0.1.11/library.txt) shows database version 3, six original playlist entries, the two custom album positions and three completed fixture downloads.

## YouTube and regression checks

A [live metadata test](0.1.11/live.txt) returned 20 playlist results for a sample search and loaded nine songs from a playlist. It made no media downloads. The [Android tests](0.1.11/android.txt) used a synthetic YouTube Music share link and a local provider. The preview and Download album button queued three distinct video IDs with different channel names. The service saved the test audio and the album retained its order. A repeat request queued zero new downloads. Other checks covered custom albums and extra songs through two JSON restores, duplicate playlist occurrences and mixed-folder download recovery. All four passed.

The [JVM suite](0.1.11/tests.txt) passed 50 offline tests with four opt-in live tests skipped. The live playlist lookup ran separately. [Lint](0.1.11/lint.txt) reported four existing storage capacity warnings and no errors. See the [build result](0.1.11/build.txt), [source checks](0.1.11/sources.txt) and [test instructions](UPDATE_TESTS.md). Live audio availability depends on the playlist, individual videos and service limits. No complete live album was downloaded.
