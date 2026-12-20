# Freeofy 0.1.13 for Android

Build 15 is the first public APK for org.freeofy.player. It requires Android 8.0 or later and contains arm64-v8a, armeabi-v7a, x86 and x86_64 libraries. The development package remains separate. See [0.1.12](REPORT-0.1.12.md) for the last test build and its device checks.

## Checks

- The debug, unsigned release and instrumentation APKs built offline. Of 55 unit tests, 51 passed and four live tests were skipped. Android lint reported zero errors and four existing storage warnings.
- The 377 vendored source files matched their pinned archives. Freeofy now uses AGPL-3.0-only. The upstream licenses are unchanged.
- The [APK check](../tools/verify_apk.py) compares the legal files against the source tree and checks for unexpected assets, media, databases and private keys. Both app variants passed. The synthetic CSV and test tone are confined to the instrumentation APK.
- A source review found no database seed on startup. The appearance preview uses generic labels. No database migration or automatic import was added.

This build was not installed on a device during these checks. The first-run flow, offline license dialog and transfer between the two package IDs still need device testing.
