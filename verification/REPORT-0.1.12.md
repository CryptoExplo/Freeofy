# Freeofy 0.1.12 for Android

Install [build 14](../dist/Freeofy-0.1.12-debug.apk) over [build 13](REPORT-0.1.11.md) in the same Android profile. The [certificate check](0.1.12/signatures.txt) confirmed matching signing keys, application IDs and unchanged permissions. The database stays at version 3.

## Update check

A disposable Android 9 x86-64 guest started on 0.1.11 with three synthetic tracks sharing a test tone, a title edit, a favorite, a custom album and a playlist. One track represented an explicit YouTube album download. The [before](0.1.12/before.txt) and [after](0.1.12/after.txt) snapshots match, including the audio digest. The [updated Albums view](0.1.12/albums.png) shows the custom album and the YouTube release. Ordinary album tags no longer produce library albums. The emulator displayed a system UI timeout during startup and recovered after waiting.

## CSV import

Each file has its own album option. It starts off. Choosing it groups eligible new songs using album names and artists from that file. A second opt-in includes matching saved songs by reference. Neither option rewrites saved audio or song details. Filename playlists have an independent checkbox. Unmatched rows still use the normal import queue.

All four [Android tests](0.1.12/android.txt) passed. A two-file fixture covered an overlapping song, an unselected file, two releases with the same name, a missing album, a saved track with edits, playlist repeats, disc order, saved-song exclusion and opt-in linking. Repeated imports kept the original tracks and playlist entries without extra jobs. Other tests covered backup restoration, old CSV identities and repeated playlist occurrences.

The [offline suite](0.1.12/tests.txt) passed 51 tests. Four opt-in network tests were skipped. [Lint](0.1.12/lint.txt) found no errors and four existing storage warnings. See [build results](0.1.12/build.txt), [source checks](0.1.12/sources.txt) and [test instructions](UPDATE_TESTS.md). Tests used synthetic music data. The user's phone and original CSV were unavailable.

In the Android file picker I opened a three-song sample. The [initial review](0.1.12/csvChoice.png) showed the playlist and album boxes unchecked. [Selecting album creation](0.1.12/csvOn.png) left the playlist box off and revealed a separate unchecked saved-song option. I canceled the preview. Import execution was tested separately in Room.
