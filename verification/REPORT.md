# Freeofy 0.1.15 for Android

Build 17 adds QR pairing and sends ordered playlist and album memberships to Desktop 0.3.0. The package remains `org.freeofy.player` with Room schema 3. See the [previous report](REPORT-0.1.14.md) for build 16.

## Release checks

- Completed a clean offline build of debug, instrumentation and release APKs. The unit suite passed 55 tests and skipped four opt-in live tests. Offline lint reported zero errors and five storage warnings.
- Checked the locked release runtime graph and verified 377 vendored source files against pinned archives. APK asset and license checks passed.
- Checked APK alignment, package, version and all four supported ABIs. Verified the production signing certificate against the public 0.1.14 download.
- Decoded a synthetic desktop QR matrix with ZXing Core. Android and desktop tests used the same fingerprint authentication vector. Tests covered invalid addresses, expired and reused manual codes and altered QR responses.
- Desktop tests covered new and already synced files, repeated playlist entries, album order, unchanged repeat syncs, renamed backup paths and desktop playlist edits. Windows and Linux launch tests passed with isolated profiles. Windows also opened and canceled a QR invitation. Both public desktop archive checksums matched.

The instrumentation APK was built but was not run on a device. Camera capture, Android permission prompts and end-to-end pairing on a physical phone remain untested for this release.
