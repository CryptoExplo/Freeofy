# Freeofy 0.1.19 for Android

Build 21 shows Previous in the mini-player, uses playlist positions in CSV albums and checks saved import history for recoverable order. Album sync distinguishes titles when multiple songs share one recording.

- Clean debug, instrumentation and release builds passed. The unit suite passed 62 tests and skipped four optional live tests. Lint found zero errors and five existing warnings. No physical phone was used.
- Synthetic tests cover an earlier mix overlapping a full album, numbered tracks, incomplete and conflicting lists, and preserving manual moves. Verified the release dependency graph, 377 vendored source files, packaged assets, licenses and alignment.
- The public 0.1.18 and signed 0.1.19 APKs share package ID `org.freeofy.player`, permissions and certificate SHA-256 `c892bba1cb067a81725f51890b44dcba4c0365c6b803669820a2296dc705433b`.
- Signed APK SHA-256 is `937dbb79530f0a06a8648f55a9442d7bac40357f3ec962a267eea0c27a3b6361`.

## Freeofy 0.1.18 for Android

Build 20 adds optional song cover transfers for Desktop 0.6.1. The package remains `org.freeofy.player` with the same permissions.

- The clean debug, instrumentation and release builds passed. The unit suite passed 60 tests and skipped four optional live tests. Lint found zero errors and five existing storage warnings.
- Android tests covered custom cover priority, shared media, library scope and missing or oversized files. The 22 desktop tests included a simulated phone over a local socket, artwork for new and existing songs, repeated sync, cover changes and cache persistence. A packaged Windows test displayed a generated JPEG in the library, mini-player and Now Playing without interrupting playback. A physical phone was not used.
- Checked the locked runtime dependencies, 377 vendored files, APK contents, licenses, package metadata, alignment and signatures. The public 0.1.17 APK and signed 0.1.18 APK share certificate SHA-256 `c892bba1cb067a81725f51890b44dcba4c0365c6b803669820a2296dc705433b`.
- Signed APK SHA-256 is `ba1f88e34c3fa4475a00fdf1a30c9f771d8d2ae51df18bac3ccdeb6aca8e43a8`.

## Freeofy 0.1.17 for Android

Build 19 keeps `org.freeofy.player` and Room schema 3. It recognizes the verification pause stored by build 18.

- Ran a clean Android build, then rebuilt the debug, instrumentation and release APKs after the last test and UI edits. The unit suite passed 58 tests, including simulated pacing over 1,200 songs and rejection of ambiguous local matches. Four optional live tests were skipped. Lint reported zero errors and five existing storage warnings.
- Checked the locked runtime graph and verified the 377 vendored files against the pinned archives. The signed release passed APK content, license, package, ABI and alignment checks. Its permissions are unchanged.
- The public 0.1.16 download and the signed 0.1.17 APK both passed signature verification with certificate SHA-256 `c892bba1cb067a81725f51890b44dcba4c0365c6b803669820a2296dc705433b`.
- Signed APK SHA-256 is `c84f878faaac27cdfafcded854b1e1bb9ade8dbf0729c72d092142298a42ccff`.

The recovery query ran against the exported Room schema in SQLite. It preserved 1,076 completed songs and queued only the 105 paused for verification. A second invocation queued zero. Separate failed, canceled and deliberately paused rows stayed unchanged.

In a disposable Android 9 x86-64 VM, all three instrumented tests passed. They covered the verification queue, mixed library folders, and linking a local song with two playlist positions. Linking rejected canceled jobs and changed files. The signed app upgraded over public 0.1.16 with the same Android user ID and first-install time. After a temporary Android System UI timeout, Home and Downloads both opened with an empty library.

The import tests used synthetic data. They cannot establish when YouTube will allow anonymous access to resume on a particular connection. A physical phone upgrade and a live Spotify library import were not tested.

## Freeofy 0.1.16 for Android

Build 18 adds in-app updates for the production-signed GitHub APK. It keeps `org.freeofy.player` and Room schema 3.

- Clean debug, instrumentation and release assembly succeeded. After the final context and check-state changes, all three builds passed again. Unit tests passed 56 cases, including update ordering, invalid versions and check intervals. Four opt-in live tests were skipped. Lint reported zero errors and five existing storage warnings.
- Checked the locked runtime graph and all 377 vendored source files. Verified APK contents, licensing, alignment, version and all four supported ABIs.
- Both the downloaded public 0.1.15 APK and the signed 0.1.16 APK passed apksigner verification with certificate SHA-256 `c892bba1cb067a81725f51890b44dcba4c0365c6b803669820a2296dc705433b`.
- Signed APK SHA-256 is `e3bb38f9c47d907418cb09673113edeeaf7a45beb3672d2da09cf11b60da881c`.

In a disposable Android 9 x86-64 VM, installed the public 0.1.15 APK and upgraded it in place with the signed 0.1.16 APK. The Android user ID and first-install time stayed the same. After a transient System UI timeout, confirmed the empty Home screen and Settings on 0.1.16. The offline check showed a retry message. After connecting the VM to virtual Wi-Fi, **Check for updates** reached GitHub and reported Freeofy up to date. The Android installer prompt for a future release and a physical phone upgrade remain untested.

## Desktop 0.5.0

All 18 desktop tests passed. The [release workflow](https://github.com/CryptoExplo/Freeofy/actions/runs/50692088876) tested Windows installation and reinstallation and ran isolated player tests against the installed Windows files, the Linux archive and the extracted AppImage. All four public downloads matched the published SHA-256 values. The live signed feed verified for both platforms. In an isolated Windows simulation starting at 0.4.0, the updater discovered 0.5.0, downloaded it, reported 100%, verified the installer and requested a restart. The test intercepted the restart before executing the installer. Linux replacement and recovery were tested with temporary files.

## Freeofy 0.1.15 for Android

Build 17 adds QR pairing and sends ordered playlist and album memberships to Desktop 0.3.0. The package remains `org.freeofy.player` with Room schema 3. See the [previous report](REPORT-0.1.14.md) for build 16.

## Release checks

- Completed a clean offline build of debug, instrumentation and release APKs. The unit suite passed 55 tests and skipped four opt-in live tests. Offline lint reported zero errors and five storage warnings.
- Checked the locked release runtime graph and verified 377 vendored source files against pinned archives. APK asset and license checks passed.
- Checked APK alignment, package, version and all four supported ABIs. Verified the production signing certificate against the public 0.1.14 download.
- Decoded a synthetic desktop QR matrix with ZXing Core. Android and desktop tests used the same fingerprint authentication vector. Tests covered invalid addresses, expired and reused manual codes and altered QR responses.
- Desktop tests covered new and already synced files, repeated playlist entries, album order, unchanged repeat syncs, renamed backup paths and desktop playlist edits. Windows and Linux launch tests passed with isolated profiles. Windows also opened and canceled a QR invitation. Both public desktop archive checksums matched.

The instrumentation APK was built but was not run on a device. Camera capture, Android permission prompts and end-to-end pairing on a physical phone remain untested for this release.
