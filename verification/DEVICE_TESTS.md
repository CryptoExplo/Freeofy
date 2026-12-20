# Android verification procedure

Use a new test device profile with no personal files. Do not use real export archives in CI. These instructions assume one adb target. If several are attached, set ANDROID_SERIAL to the dedicated test target. Both Android APKs in these steps use debug signing. Use a separate disposable signing key to test release installation. Never use it for distribution.

## Install and grant

Build the debug and Android test APKs as in the README. On an AOSP profile confirm Play packages are absent. On the test image used here, both were disabled for this run. Check both the disabled package list and the running processes. Run these commands from the project root.

```sh
adb devices -l
adb shell getprop ro.product.cpu.abi
adb shell getprop ro.build.version.sdk
adb shell pm list packages -d
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell mkdir -p /sdcard/Download/FreeofyTest
adb push app/src/androidTest/assets/tone.m4a /sdcard/Download/FreeofyTest/loop.m4a
adb shell am start -n org.freeofy.player.debug/org.freeofy.player.MainActivity
```

Confirm that Library opens with Audio and Video. Tap Choose library folder and select the internal storage subfolder Download/FreeofyTest in DocumentsUI. The fixture should list Freeofy Loop, Test Signal and four seconds. No runtime storage permission is needed. The optional openPicker instrumentation case launches the picker and waits for the tester to choose the fixture folder. It does not simulate a grant.

## Offline and database tests

Disable internet access while retaining adb. Confirm the network is unavailable using a separate connectivity probe. Tap the fixture, check the mini-player and Now Playing, then force-stop the app. The loop test reopens the real tree from the saved grant, rescans, checks SHA-256 and media tags, and waits for an actual Media3 repeat event. The Room test uses a separate in-memory database with one synthetic song appearing three times in two playlists.

```sh
adb shell am force-stop org.freeofy.player.debug
adb shell am instrument -w -r -e class org.freeofy.player.DeviceTest#persistedFolderAndLoop -e offline true org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -r -e class org.freeofy.player.DeviceTest#roomOccurrences org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -r -e class org.freeofy.player.DeviceTest#portableBackup -e offline true org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -r -e class org.freeofy.player.DeviceTest#offlineSession -e session save org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am force-stop org.freeofy.player.debug
adb shell am instrument -w -r -e class org.freeofy.player.DeviceTest#offlineSession -e session restore org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The backup test uses a separate in-memory library. It restores before the file scan, relinks the tone from its SHA-256, then checks edits, duplicate entries, a second restore, relative M3U8 output and refusal of an unsafe path. The session tests save a two-entry queue in the test profile and require a process stop between runs.

## Opt-in live tests

These are separate from the offline build and JVM tests. Use the authorized test case only where permitted. Restore connectivity. The live test searches for the original title and artist, resolves a youtu.be URL, then submits both jobs through DownloadService. It examines each published document using MediaExtractor and starts Media3. The service never receives a stream URL from the test host. To test another item update the fixed search phrase in DeviceTest and LiveTest as well as the video ID.

```sh
adb shell am instrument -w -r -e class org.freeofy.player.DeviceTest#live -e videoId NPdgPZ0u3zQ org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

For the process interruption scenario, use the same dedicated tree with the tone. Run the first command, wait for STAGING_STARTED in the test stream, and run the force-stop from a second shell while bytes are in progress. An interrupted runner at this step is expected. The resume test must see Paused, validate the original asset and memberships, explicitly restart the same job, and validate both the replacement and the shared original.

```sh
adb shell am instrument -w -r -e class org.freeofy.player.DeviceTest#beginInterruptedReplacement -e recoveryId NPdgPZ0u3zQ org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am force-stop org.freeofy.player.debug
adb shell am instrument -w -r -e class org.freeofy.player.DeviceTest#resumeInterruptedReplacement -e resume true org.freeofy.player.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The song used here is [Monkeys Spinning Monkeys](https://www.youtube.com/watch?v=NPdgPZ0u3zQ) by Kevin MacLeod, from [incompetech](https://incompetech.com/music/royalty-free/music.html), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The test remuxes tracks without a creative edit. No downloaded media is bundled. A content license does not grant permission for automated platform access. Examine [YouTube’s terms](https://www.youtube.com/t/terms) independently before distribution.

## Independent playback

Switch the test device offline again. Open each saved document in a separate local player. Check progress and audio from the MP4. To verify the exact files, pull only the isolated test directory and inspect the two files with ffprobe and a full ffmpeg decode to the null sink on a test host. Host inspection tools are not app dependencies. Check that original filenames and private directories do not appear in production logs.

## Release follow-up

Repeat on a physical arm64 device, a modern stock AOSP emulator, and API 26. Capture model, Android version, ABI, date, signing identity, APK hashes, tool versions, timing, denied notifications, Bluetooth, audio focus, rotation, large text, TalkBack, card removal, low storage, provider rejection, runtime network traces, force-stop, reboot and upgrade. Keep published screenshots free of personal content.
