# Freeofy privacy

## Windows and Linux

Freeofy Desktop scans a folder you select and keeps the folder location, playlists, favorites and imported metadata in your local application profile. It reads your files in place. An Android backup import matches the relative paths in the JSON to files in that folder. Playback, search and import work offline. Opening **View source** launches GitHub in your default browser. The app has no analytics or account service. See the [desktop guide](desktop/README.md) for profile locations.

## Android

A fresh installation has an empty library and no preset user profile. Freeofy needs no account, developer backend, tracking SDK, ads or analytics. The library, player queue, favorites, migration rows, Spotify identity links, appearance preferences, transfer records, artwork and edits live in the app's local storage. The system folder picker grants access to the directory you select. Reselect the folder if the grant or card disappears. No general storage, camera or device pairing permission is requested.

Playback of a local file does not invoke the YouTube adapter. Use a local document provider for offline use. A network-backed document provider may contact its own servers independently of Freeofy.

A YouTube search sends the text you enter. Opening a link, browsing results and saving can request video metadata, thumbnails, player resources and media from YouTube and its media hosts. The service sees your network address. Starting a migration sends the original title and artist for each distinct new song to YouTube. The original export stays local. Wi-Fi only applies to downloads, not to independent searches. Android can show a media notification and a transfer notification. While an import is running, connection failures and temporary server limits can trigger automatic retries. The original query may be sent again after a failed search or to find a replacement when you enable Try another match. Freeofy stores the preference and identifiers of manually matched import tracks locally. Large import mode keeps up to 256 successful query matches in memory while the service runs. It stores the mode preference and the server cooldown deadline locally. It can automatically resume queued and system-interrupted imports when Freeofy reopens. Deliberately paused jobs need an explicit retry.

CSV previews and column mapping are local. Files are reopened from the selected provider when you change a mapping. Debug timing messages include stage names, elapsed time, byte counts and throughput. They omit paths, searches, titles and stream URLs. Freeofy does not upload these measurements.

Album grouping uses local metadata. Searching YouTube playlists sends your search text, and opening a YouTube album preview requests playlist details from YouTube. Album names and artist corrections entered on the preview stay local.

Removing a custom album, playlist or favorite does not delete media. Clearing app data removes the private database, thumbnails, settings, queue and grants. Your media and any JSON or M3U8 exports remain in shared storage. Delete them in your file manager. Backups contain identifying titles, relative paths, album and playlist membership and content hashes. Keep them private. Android backup is disabled in the manifest. Manufacturer transfer behavior and traffic isolation still need device testing.
