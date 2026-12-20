# Repeating the 0.1.12 checks

Install the matching debug and Android test APKs on a disposable Android device. These four tests use temporary databases and require no network or folder grant.

```sh
adb shell am instrument -w -r -e class org.freeofy.player.DeviceTest#csvAlbumChoices,org.freeofy.player.DeviceTest#albumBackup,org.freeofy.player.DeviceTest#roomOccurrences,org.freeofy.player.UpdateTest#legacyReimport org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

For a manual check, update a test library containing tagged downloads, an explicit YouTube album and a custom album from build 13 to 14. Verify that only the intentional albums remain. In Settings choose Migrate a music library and select two CSVs with an Album column. Enable Create albums from this file for just one. Check the independent playlist checkbox and optional saved-song setting. Cancel to leave the test library unchanged.

# Repeating the 0.1.11 checks

Use a disposable Android profile. Install build 12 and add music with album names and repeated playlist entries. Update to build 13 with the data intact. Check each album's track order and the unchanged playlist. Create a custom album and add tracks with +. Select a writable folder in Settings before running the tests below. Install the matching test APK and turn Wi-Fi only off. The synthetic download test saves three copies of a test tone through the real download service.

```sh
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.DeviceTest#albumBackup,org.freeofy.player.DeviceTest#roomOccurrences,org.freeofy.player.UpdateTest#recoverMixedFolders,org.freeofy.player.UpdateTest#albumDownload org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

Run the JVM suite in README for offline tests. To exercise the live metadata preview separately, set FREEOFY_ALBUM_LOOKUP=1 and run `gradlew :app:testDebugUnitTest --rerun-tasks --tests org.freeofy.player.LiveTest.albumMetadata`. It searches for Beethoven symphonies and reads one playlist without saving audio.

# Repeating the 0.1.10 checks

Use a disposable Android profile, an empty test folder and the matching debug and test APKs. Check the upgrade by installing build 11, choosing a folder, then updating to build 12 with app data intact. Run the two 0.1.8 tests below first, then run the queue tests. To repeat largeRestart independently, run UpdateTest#enableLargeForRestart with the synthetic fixture flag in a separate process before largeRestart. Each restart test uses a unique match to prevent reuse from an earlier run. Supply the AAC test file described below for refreshMidSong. To prepare the Opus fixture, run

```sh
ffmpeg -f lavfi -i sine=frequency=456:duration=3 -vn -c:a libopus -b:a 56k tone0110.webm
adb push tone0110.webm /data/local/tmp/
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.UpdateTest#recoverMixedFolders,org.freeofy.player.UpdateTest#recoverAudio org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The mixed-folder fixture uses Room in memory. It checks 980 saved records, 14 failed jobs spread across two folders and 267 paused jobs, then repeats recovery with a duplicate failed attempt. The service fixture publishes to the selected directory, checks both playlist links and the WebM digest, and ensures the unavailable manual selection has no substitute. ImportMatchesTest covers title, artist, duration, recording type and stream order. LargeImportTest checks the temporary break after three consecutive failures in both modes using a simulated clock.

LiveAudioTest.manual accepts the videoId argument. LiveAudioTest.csv accepts liveCsv=sample, songTitle and artist. These tests write real files to the test folder and use the network. Use authorized samples only. For a routed software guest without an Android default network, pass routedNetwork=true to the CSV test to use the live provider with the test network check and allow another match. Production network checks are unchanged.

# Repeating the 0.1.8 checks

Run the offline unit tests including LargeImportTest. Its simulated clock advances through 1,200 imports and checks manual jobs, batch breaks, longer server deadlines, repeated limits, recovery of normal speed and explicit verification. It never sends a network request.

Use a disposable Android profile with an empty library, no other queued jobs and Wi-Fi only off. Install build 9 and choose a test library folder before upgrading to build 10. Install the matching Android test APK. Run these two tests in order in separate instrumentation processes.

```sh
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.UpdateTest#largeMode org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.UpdateTest#largeRestart org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The first test enables the switch in Downloads and resumes 13 paused rows and one failed row. Two rows have identical search text. Check for 13 searches and 13 imported files, an immediate additional manual save during a 30-second batch break, and completion of the last two import rows without further action. The second test checks that the setting survived a process restart, sets up three rows with different pause reasons and verifies that the app restores only the system interruption. It switches back to standard mode for the other regression tests.

# Repeating the 0.1.7 checks

Run the JVM tests including TransferTest.delayedSaveVerification. A read that first throws, then returns only a prefix, then matches must pass. A permanently mismatched digest must fail. Permission loss and cancellation must stop immediately.

Use a disposable Android profile. Install build 8 and select an empty test library. After choosing the folder, populate its Audio directory with 980 uniquely named copies of the short synthetic tone in the test assets. Install the build 9 test APK and run UpdateTest#seedFailed against the old application. This creates a failed import pointing to a previous folder and a failed standalone download. Then upgrade the app in place and run UpdateTest#retryAfterRestart in a separate instrumentation process. The UI must offer Retry all failed, and both jobs must complete in the selected library. Use a fresh test profile or unique fixture IDs for repeated runs.

```sh
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.UpdateTest#seedFailed org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
adb install -r -t dist/Freeofy-0.1.7-debug.apk
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.UpdateTest#retryAfterRestart org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.UpdateTest#restoreFailedQueue,org.freeofy.player.UpdateTest#alternateAudio org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The large queue test uses an in-memory Room database. The alternate audio test serves invalid bytes followed by a valid AAC file from a second stream and checks the saved hash. Both streams belong to the same synthetic result.

# Repeating the 0.1.6 import checks

Run the offline JVM suite including QueueTest.continuousImport1200 with one and three workers, QueueTest.cooldownSharedAndPauseHonored and TransferTest.httpCooldown. These tests use a simulated clock and do not contact YouTube.

For the Android regression test, install build 7 in a disposable profile and grant a writable library folder. Update to build 8 and install the matching instrumentation APK. Start with no queued jobs and Wi-Fi only off. The test resumes 24 paused rows with a single worker and injects failures at positions 11, 16 and 21. Verify that the last song completes and only song 16 fails. The service uses test audio and the real publication path.

```sh
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.UpdateTest#continuousImport org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

# Repeating the 0.1.5 checks

Use a disposable Android guest with a test folder and no personal media. Start with build 6 and a matching debug signing key. Install the build 7 Android test APK to run the cover test against the old app, then update the app in place and repeat. No network is required for this test. The corrected app must decode 320 and 1600 pixel test images, save readable JPEGs at most 768 pixels wide and reject malformed bytes.

```sh
adb shell am instrument -w -r -e class org.freeofy.player.LiveAudioTest#coverDecode org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

For live testing, use only an authorized sample. Give the app a test folder grant. The following tests use the actual foreground service, save to that folder and verify the saved container and digest. The CSV case uses one public test song. Specify songTitle and artist instrumentation arguments for another synthetic CSV. A retry in the same guest can reuse a failed or paused test job. Use a fresh profile for independent first attempts.

```sh
adb shell am instrument -w -r -e videoId NPdgPZ0u3zQ -e liveCsv sample -e class org.freeofy.player.LiveAudioTest#manual,org.freeofy.player.LiveAudioTest#csv org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

# Repeating the 0.1.4 checks

Use the same disposable profile and folder as in 0.1.3. Upgrade from build 5 to build 6. Run the five tests below with the 0.1.4 test APK. For the additional interrupted-source test, generate the ten-minute AAC fixture from the local media benchmark and use a disposable Android guest where the app can read that fixture.

```sh
adb push long011.m4a /data/local/tmp/long011.m4a
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.UpdateTest#refreshMidSong org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The service sees two valid blocks followed by HTTP 410. It must request a fresh source, save exactly one complete file and match the source digest and duration. This is an offline test. For an authorized online sample, set FREEOFY_VIDEO_ID to the public fixture in DEVICE_TESTS.md and run `./gradlew :app:testDebugUnitTest --tests '*LiveTest.audioOnly' --rerun-tasks`. The live test covers lookup and transfer only.

# Repeating the 0.1.3 checks

Install 0.1.2 in a disposable profile, place the synthetic tone in Download/FreeofyTest and choose that folder in Library. Update in place with 0.1.3 and install its matching test APK. Leave the queue empty and use the five-test command below. The updated parallelImport test requires three searches and three audio lookups to overlap before their respective barriers open. It then pauses and resumes the batch, checks six unique files directly under Audio, and verifies the original metadata for six songs with identical titles. The legacyReimport test checks album recovery without replacing an existing asset or edit.

For a manual check, tap the Library sort button until Album appears. Search for Album 1. Only the three matching rows from the fixture should appear. The original local file should still be accessible after clearing the filter. This exercise uses a local provider and measures no live transfer speeds.

# Repeating the 0.1.2 checks

Use a disposable Android profile. Select a local writable test subfolder containing the synthetic tone. Leave Wi-Fi only off on an offline emulator. From 0.1.1, import a synthetic CSV of 801 unique title and artist pairs without internet access. Confirm that the jobs pause. Upgrade in place using the signed 0.1.2 debug and Android test APKs. Check that the Library opens with the original tone and Downloads shows the existing 801 jobs and **Resume import**.

Run the following on the disposable profile with no queued or running jobs. The parallel test uses a local provider, waits for three overlapping transfers, presses Pause import and Resume import, and checks the resulting files. Test-only fixture mode permits the same parallelism on the offline guest. The isolated Room test covers an 801-job queue with two completed tracks and one interrupted job. The Gradle QueueTest runs a separate scheduler comparison.

```sh
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.UpdateTest#parallelImport,org.freeofy.player.UpdateTest#batchQueue,org.freeofy.player.UpdateTest#legacyReimport,org.freeofy.player.DeviceTest#roomOccurrences,org.freeofy.player.UpdateTest#interruption org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

# Repeating the 0.1.1 checks

Use a disposable Android profile and a folder containing only synthetic files. The opt-in cases write to that folder and to the test profile's library. Do not run them on a personal library. Use the [base device procedure](DEVICE_TESTS.md) for SDK setup and the four-second tone.

## Upgrade and migration

1. Install the signed 0.1.0 debug APK. Select Download/FreeofyTest containing loop.m4a, favorite Freeofy Loop and add it to a playlist called Before. Put the synthetic [Drive.csv](../app/src/androidTest/assets/Drive.csv) in Download. Compare APK certificates with apksigner. Use `adb install -r -t` for both 0.1.1 debug and its Android test APK.
2. Run the tests with the template below. For the initial import, open Drive.csv in the picker if the system opens another folder. The test uses the app's real foreground service and a controlled in-process provider with two search results and local AAC bytes. It verifies the original query, first result, placement, reimport, replacement and reimport again. A rerun on the same profile verifies reuse. The identity test uses an isolated in-memory database.
3. Run the offline, backup, queue save and queue restore cases in DEVICE_TESTS.md. Force-stop the app between save and restore. Test the interruption case. For the two process-death cases pass `-e fixture synthetic` in both runs and `-e recoveryId fixture` for the first. Stop just after STAGING_STARTED. Pass `-e resume true` for the next run.
4. Run stylePersistence three times with `-e style save`, `-e style restore`, then `-e style reset`. Stop the process between runs. Check the customized screen before resetting, including the initial Video tab, new tab order, audio grid, mini-player and ability to get to Settings with icon labels hidden.

```sh
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.UpdateTest#upgrade,org.freeofy.player.UpdateTest#legacyReimport,org.freeofy.player.UpdateTest#pickerImport org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -r -e fixture synthetic -e class org.freeofy.player.UpdateTest#interruption org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

## Local media benchmark

Generate fixtures on the test host. Use the same bytes for both paths. The dedicated Android-x86 test guest allowed test-only access to /data/local/tmp. On a device that disallows it, put fixtures in the debug app's private cache using run-as and adjust the test source location. No app storage permissions are necessary.

```sh
ffmpeg -f lavfi -i sine=frequency=440:sample_rate=44100:duration=600 -c:a aac -b:a 128k -movflags faststart long011.m4a
ffmpeg -f lavfi -i testsrc2=size=320x180:rate=12:duration=300 -c:v libx264 -threads 2 -preset veryfast -bf 0 -crf 30 -g 24 -pix_fmt yuv420p -movflags faststart picture011.mp4
ffmpeg -i long011.m4a -t 300 -c copy sound011.m4a
adb push app/src/androidTest/assets/tone.m4a /data/local/tmp/loop.m4a
adb push long011.m4a picture011.mp4 sound011.m4a /data/local/tmp/
adb shell am instrument -w -r -e class org.freeofy.player.TimingTest#compare -e bench synthetic org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The BENCH records contain case, path, run number, input bytes, staging ms, preparation ms, publication including verification ms, total ms, output bytes and duration ms. Baseline.kt contains copies of the original mux and publication paths in the Android test package only. Both paths use the same guest, folder provider, in-memory Room database and inputs. No internet, search, image retrieval or notification/UI latency is included. Probe each retained output independently and decode it in full. The optional host LiveTest uses FREEOFY_VIDEO_ID from the project test procedure and FREEOFY_COMPARE=1 to compare overlapping versus sequential streams with a digest check. Run live requests only where authorized.
