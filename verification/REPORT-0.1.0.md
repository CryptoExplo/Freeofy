# Freeofy 0.1.0 Android engineering report

Test date 2026-12-17 in Toronto. Version code 1. This is a development build. The physical arm64 test, independent F-Droid build and distribution review are still open. No public release, account login, production signing, firmware change or phone connection took place. QR pairing and synchronization are deferred to the desktop milestone.

## Build and source

The initial workspace contained the development plan and no Android or Git project. The project now includes a Kotlin Android application, an isolated source-built extractor module, a Gradle version catalog, wrapper, runtime dependency lock, Room version 1 schema, original vector graphics, automated tests, Fastlane material and draft F-Droid metadata.

The [build instructions](../README.md) use Temurin OpenJDK 21.0.13.1+2, Gradle 9.4.1, AGP 9.2.1, Kotlin 2.2.21, KSP 2.3.6, Android platform 37.0 and Build Tools 36.0.0. Minimum API 26, target 37. No NDK or host media tool is used to build the app. The Windows clean run with a populated dependency cache and --offline took 3 min 6 s for 143 tasks, including both app variants, the test APK, unit tests and lint. Eight deterministic JVM tests passed. Two opt-in network tests were skipped by design in that run. The separate [host smoke run](host-live.txt) passed both. Lint reported zero errors, two storage capacity suggestions and five Android KTX suggestions.

| Output | Bytes | SHA-256 |
|---|---:|---|
| Debug APK | 18,750,016 | `9227078D773D0060772BFEB50CB481C68BC4348123FA70205D3F0A3A61B7328F` |
| Android test APK | 506,397 | `EDD757C40D6ED3D2ED9081DE2E5767E89CF60F1CAAD65EB9AD459A6359DC2234` |
| Unsigned release APK | 13,947,826 | `5F6E9B9F10AC4E13C4F7C5368099BF484699659A14772260BE3DCA66DFA7375C` |

Install the debug APK for evaluation. The production ID org.freeofy.player is provisional. The release APK is unsigned. Only a separate test copy was signed with a disposable key for installation tests.

After the clean run the [optional Play Console dependency metadata](https://developer.android.com/build/releases/agp-4-0-0-release-notes#dependency-metadata) was disabled. Reassembly, unit tests and lint succeeded in 34 s and the APK hashes stayed unchanged. A second copy of the code unpacked from the source archive to a fresh directory built the release in 64 s with --offline --no-build-cache. All 56 tasks ran. Both unsigned APKs matched byte for byte. This comparison used the same Windows host, SDK and dependency cache. The archive was subsequently updated with documentation, license texts and evidence.

The test-signed copy passed apksigner v2 and v3 verification and adb install -r. The [first release launch](release-launch.txt) exceeded the am start -W wait threshold under software emulation. A later focus check and [screen capture](release-library.png) confirmed Library had rendered. The release manifest contains internet, network state, foreground service, data sync, media playback, notifications, wake lock and an app-specific receiver permission. No general storage or camera permission was found. AndroidX graphics path and DataStore shared counter native libraries are packaged for arm64-v8a, armeabi-v7a, x86 and x86_64. The build reported that both native libraries were packaged without additional symbol stripping.

## 1. Foundation and feasibility

Testing used a disposable Android-x86 9.0-r2 x86_64 guest, API 28, QEMU software emulation, virtual AC97 audio and a local test volume. Hardware virtualization was unavailable. No physical phone or arm64 guest was tested. The original Android image includes Google software. Both com.android.vending and com.google.android.gms were disabled during the first run. Both were then [removed for user 0](no-play.txt). A separate setup package remains in the system image. This is not a pristine AOSP image. There was no Play account or Play API dependency. The build rejects Play, Play services and Firebase dependency groups, including transitive dependencies. See the [runtime graph](release-runtime.txt).

[Library](library.png) opened first. The Android [system picker](picker.png) selected Download/FreeofyTest. Freeofy [indexed](indexed.png) a real four-second generated AAC fixture. The [persisted read/write grant](grant.txt) survived process death. With the external route removed, a [connectivity probe](offline-route.txt) failed and the [Media3 test](loop.txt) verified the saved grant, fixture hash, metadata and a repeat transition. The first guest initially lacked an audio device. Adding a virtual sound card fixed that test environment. Playback was verified via player state, device audio events and decoded data. No human listening assessment was made.

NewPipeExtractor v0.27.1 and nanojson are compiled from pinned source. The verification script compared all 377 vendored files to two SHA-256 checked upstream archives. A Java URL form codec incompatibility found on Android 9 was fixed at compilation. See [source revisions, transformation and licensing](../NOTICE.md). No runtime package install, application update download, Python runtime, hosted resolver, FFmpeg library or extraction key is required. Bundled Rhino processes YouTube player JavaScript. The F-Droid review must address that behavior explicitly.

## 2. Offline library

Implemented local folder scanning, selected file copy, metadata and artwork, title and artist edits, audio and video views, favorites, editable playlists with duplicate occurrences, a Media3 session, mini-player, queue, shuffle, repeat, video controls, JSON backup and relative M3U8 export. The [Room fixture](room.txt) verified repeated import, one logical song, one favorite, three ordered entries across two playlists, transaction rollback and a replacement pointer. No prior released database exists for an upgrade test.

With both Play packages removed from the guest profile, the [three offline cases](device-offline.txt) passed. This included a second folder and loop check, the Room test and an isolated JSON restore before scanning. Restoring twice kept both occurrences and local edits. A scan relinked the fixture by SHA-256. Relative M3U8 output and rejection of a parent-directory path were verified. In two more instrumented runs the real Media3 service [saved the queue](session-save.txt) and [restored it after force-stop](session-restore.txt). The second occurrence, 1.6 s playhead, repeat-one and shuffle returned without autoplay.

## 3. YouTube and local files

The [Android live run](android-live.txt) used the actual app adapter, persisted jobs, foreground service, media muxer, SAF destination and Media3 on the guest. It returned 18 video results for Monkeys Spinning Monkeys Kevin MacLeod and separately resolved the short URL for NPdgPZ0u3zQ. Two AAC streams and six AVC streams were available, with no combined stream. Both saved documents passed track validation and began Media3 playback in one 165.607 s test. This instrumented workflow bypassed manual search and save button taps. It proves this sample and these formats only. The original debug APK for this run had SHA-256 `1372C855E0A33442F5E8475C6BEC8202797ECDE250328CB2E8D76064403049D6`.

| First device output | Size | Independent inspection | SHA-256 |
|---|---:|---|---|
| M4A | 2,026,504 bytes | AAC, 125.039 s | `1C9DB76EEED823E7F1AEB598652108589D5484BF1641A55546115A11A5EF852D` |
| MP4 | 2,806,822 bytes | H.264 1080 × 1080, 124.960 s and AAC, 125.120 s | `E546286A19A633BF7D9AF426AC516F15E976002AF18443143C43DB5C336CCA9B` |

Both files passed a full host FFmpeg decode to a null sink. Outside Freeofy, [Eleven](eleven.png) played the M4A and [Gallery](gallery.txt) showed video and started movie audio offline using the copied MP4. Downloads and test song artwork are excluded from the source archive. See [test instructions and song attribution](DEVICE_TESTS.md).

The [final debug run](device-live.txt) with both Play packages absent for user 0 returned 16 videos, resolved the same link, saved the same two formats and sizes and started Media3 for each in 180.694 s. Search result counts varied between runs. The [per-UID traffic counters](traffic.txt) from Android's xt_qtaguid showed no change during a 35-second connected idle interval or the offline tests. The live run added 5,359,101 received bytes and 113,716 sent bytes. The counters measure bytes only. A full destination audit is outstanding.

### Release UI check without Play

The separately signed release copy [opened to Library](release-final.png) in the same [profile without Play](release-no-play.txt). A text share intent [prefilled Search](shared.png). UI taps on Search and Save audio brought up the [folder picker](release-picker.png) for the new empty ReleaseCheck folder. The [pending request started](release-started.png) on return. Save video [queued behind audio](release-queue.png) without another picker. The app showed [two completed jobs and zero failures](release-completed.png). The [files on disk](release-files.txt) had the expected sizes. With the network route removed again, Library started [local audio](player.png) and rendered the video frame in Now Playing. The [video session](release-playback.txt) was playing at 20.619 s with audio started. Software emulation showed slow video startup and occasional pauses. Real phone performance remains unmeasured. The video artwork is omitted from the package.

The [interruption run](recovery.txt) deliberately stopped the running test process as soon as the first staged AAC bytes appeared. Android's initial runner termination was expected. In a new process the job was paused, the old track and memberships remained, explicit retry committed the replacement, and the shared original still matched the fixture hash. One favorite and all three playlist entries survived. This used the recovery debug build `8A8A3DD371E15CD2B16A88090EF35570A0B19572EA9DA5C2AFB1563457A4CD32` before later backup and XML changes. Retry restarts the item from the beginning.

## 4. Library migration

[Supported schemas](../README.md) include Spotify library and playlist JSON, selected ZIP entries, a subset of Apple Music XML and UTF-8 CSV. The JVM fixtures covered references, duplicate order, version words, unsafe input and 5,000 distinct CSV rows. Synthetic fixtures only. No private account exports were used. Native Amazon import and tabular Apple export remain unverified. CSV is the fallback. The app selects the first video in returned order for a new song and offers manual correction. A real end-to-end bulk transfer, changed exports, colliding playlist names, cross-provider matching and a 5,000-song simulated job run remain unverified.

## 5. Distribution gates

* Repeat manual folder, search, short link, Android sharing, audio, video, interruption and offline playback on a physical arm64 device when available. Test API 26, current stock AOSP, portrait, rotation, large text, TalkBack, Bluetooth, headset removal, focus, lock screen, denied notifications, long foreground work, process and device restarts. The emulator cannot establish physical compatibility.
* Test removable storage, revoked grants, full volumes, refusal by document providers, corruption, duplicate names, concurrent saves and interruption at every publication phase. Extend rate-limit and Retry-After handling, expiry and alternate streams, and full UI batch recovery. Only AAC and compatible H.264/MP4 combinations are supported for saving.
* Check idle and live destinations with a longer independent traffic capture, Android backup and device transfer settings, license obligations of the entire dependency graph, and source correspondence for AndroidX native libraries. Build on a clean Linux F-Droid builder. Complete independent reproducibility and a production-key upgrade test.
* Review [F-Droid inclusion](https://f-droid.org/docs/Inclusion_Policy/), [NonFreeNet](https://f-droid.org/docs/Anti-Features/) and [YouTube terms](https://www.youtube.com/t/terms) before distribution. A music license does not settle platform access rights. [NewPipe's listing](https://f-droid.org/packages/org.schabi.newpipe/) is precedent only. Confirm the ID and GPL-3.0-or-later choice, finalize corresponding source and notices, repository and issue URLs, a signed release process and tagged commit. The [metadata template](../fdroid/org.freeofy.player.yml.in) still has release-owner placeholders. No submission was made.
