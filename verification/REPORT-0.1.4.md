# Freeofy 0.1.4 for Android

Install [build 6](../dist/Freeofy-0.1.4-debug.apk) over your existing debug build in the same Android profile. Leave the app installed to keep its library and queue. Use **Downloads → Retry** on a failed song. Use **Resume import** for paused batches. See the [0.1.3 report](REPORT-0.1.3.md) for the prior checks.

## Transfer measurements

The old single-request path had intermittent failures after stream lookup succeeded. In a [short comparison](0.1.4/requests.txt) on the same public test track, reading the first 256 KiB took 8.706 seconds with a full-file request and 0.192 seconds with an explicit range. This compares the first block only. The screenshot's generic error did not identify the specific exception on the phone.

The updated adapter asks for up to 512 KiB per request. Each piece must match the requested offset and length, total file size, final URL and a strong validator before Freeofy appends it. A full response replaces the partial file. A server without a usable validator can supply the whole file. A media link that becomes unavailable gets one fresh lookup. Requests stop on provider rate limits. The player lookup skips separate web metadata and watch-next calls.

| Host test | Audio duration | Bytes received in complete file | Successful transfer | Total measured |
| --- | ---: | ---: | ---: | ---: |
| Public music fixture | 2:05 | 2,025,786 | 0.773 s | 1.879 s |
| Blender sample | 10:35 | 10,271,496 | 1.908 s | 2.153 s |
| Reported music video | 5:48 | 5,633,473 | 2.185 s | 5.476 s |

[Host measurements](0.1.4/host.txt) use the JVM adapter. The music fixture total adds lookup and transfer. The Blender sample starts with a video ID. The reported video includes search, lookup, one failed request sequence at 18%, a fresh lookup and a complete retry. A separate attempt without a refresh failed. The test checked the final size, 100% progress and MP4 header, then removed the temporary song. None of these times include Android publication, artwork or playback. Phone and network performance can vary.

## Android and build checks

A disposable Android 9 x86-64 guest [opened the original library](0.1.4/before.png) and [accepted the upgrade](0.1.4/upgrade.txt) from 0.1.3. All [six Android tests](0.1.4/android.txt) passed with the same folder grant. A controlled ten-minute AAC transfer lost its first source after two blocks. The foreground service refreshed it and committed one file. The saved SHA-256 digest and duration matched the fixture. Separate tests covered three concurrent imports, pause and resume, an 801-item queue, reimporting a library, playlist occurrences and cancellation. These checks used local data. The live network tests ran on the host. [Test procedure](UPDATE_TESTS.md)

The [offline build](0.1.4/build.txt) produced the debug, test and unsigned release APKs. The new debug build keeps the [package and signing certificate](0.1.4/signatures.txt) of build 5. The permission list is unchanged. All 30 [offline tests](0.1.4/tests.txt) passed. Three live tests were excluded from the offline suite. The audio-only live case ran separately. [Lint](0.1.4/lint.txt) found zero errors and four storage capacity warnings. All [377 upstream source files](0.1.4/sources.txt) matched the pinned archives.

[Checksums](../dist/SHA256SUMS-0.1.4.txt) · [Source archive](../dist/Freeofy-source-0.1.4.zip) · [Test APK](../dist/Freeofy-0.1.4-androidTest.apk) · [Unsigned release](../dist/Freeofy-0.1.4-unsigned.apk)
