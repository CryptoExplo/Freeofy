# Freeofy 0.1.9 for Android

Install [build 11](../dist/Freeofy-0.1.9-debug.apk) over the [previous debug build](REPORT-0.1.8.md) in the same Android profile. Existing custom accents remain in place. To choose blue, open Settings → Appearance & layout → Blue.

## Screen previews

[Home](0.1.9/home.png) · [Search](0.1.9/search.png) · [Library](0.1.9/library.png) · [Playlist](0.1.9/playlist.png) · [Now Playing](0.1.9/player.png)

The screenshots use sample titles and a local audio fixture in a temporary Android 9 emulator. No demo tracks are bundled with the app. Home and local search use the media saved on the device. Genre tiles populate a query. Submit it to search YouTube.

## Verification

- Installed the debug update over 0.1.8. Confirmed the [certificate, app ID and permissions](0.1.9/signatures.txt) match. The final [installed APK and playback log](0.1.9/update.txt) records the APK digest, playback from a restored queue, a seek and a pause.
- The [build](0.1.9/build.txt) produced debug, instrumentation and unsigned release APKs. [41 offline unit tests](0.1.9/tests.txt) passed. The three opt-in network tests were skipped. [Lint](0.1.9/lint.txt) reported zero errors and four existing storage-capacity warnings. [377 vendored files](0.1.9/sources.txt) matched the pinned archives.
- Manually checked navigation, the mini-player and playback controls. The full instrumentation suite, live YouTube transfers and physical phone playback were not tested for this UI update.

[Checksums](../dist/SHA256SUMS-0.1.9.txt) · [Source archive](../dist/Freeofy-source-0.1.9.zip) · [Test APK](../dist/Freeofy-0.1.9-androidTest.apk) · [Unsigned release](../dist/Freeofy-0.1.9-unsigned.apk)
