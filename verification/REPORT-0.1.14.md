# Freeofy 0.1.14 for Android

Build 16 adds optional desktop pairing to the public package `org.freeofy.player`. It supports Android 8.0 and newer. The Room schema stays at version 3. See the [previous report](REPORT-0.1.13.md) for build 15.

## Build and package

- Built the debug, instrumentation and release APKs offline with the project's Gradle wrapper. The unit suite passed 54 tests. Four opt-in live tests were skipped. Lint found zero errors and five storage warnings.
- Verified 377 vendored source files against the pinned archives and checked the release dependency graph. The APK asset and license checks passed. The synthetic test media and CSV are excluded from the app.
- Verified APK signatures, alignment, package ID, version, ABI list and signing certificate against the previous public APK. The APK contains arm64-v8a, armeabi-v7a, x86 and x86_64 libraries.
- The new local network permission is requested for pairing on Android 17 and newer. A fresh installation has no pairing credentials or configured library.

## Upgrade and sync checks


- In an Android 9 x86_64 virtual machine, installed the public 0.1.13 APK, selected a folder with a synthetic WAV file, then installed the signed 0.1.14 update over it. The folder and track remained available.
- Paired two independent desktop profiles using separate codes. The phone rejected reuse of the first code. The first profile sent a synthetic M4A and received the WAV. An immediate reconnect transferred nothing. The second profile received both tracks and the favorite. SHA-256 hashes matched on all three copies. Clearing the favorite on the second profile propagated to the first.
- Restarted the Android app and confirmed both profiles reconnected without pairing again or retransferring files. **Unlink both desktops** closed the sync port and left the media intact.

The integration check used the shared Node.js sync module from Desktop 0.2.0, compared against both published Windows and Linux packages, with a forwarded TCP port to the virtual machine. It did not exercise the desktop interfaces, physical devices, or the Android 17 permission dialog.
