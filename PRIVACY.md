# Freeofy privacy

## App updates

The desktop app and the official GitHub Android build check GitHub for new versions at most once per day while open, plus manual checks. Disable **Check GitHub daily** under **Settings → Updates**. GitHub receives normal network request details including your IP address. Version comparisons happen locally. No library data, device identifier or pairing details are sent. Choosing **Update now** downloads a release from GitHub. Desktop checks the signed release information and file hash. Android checks the package identity, signing certificate, version and hash before requesting system confirmation. Temporary files stay in app storage or beside the Linux AppImage. Old portable folders are left alone.

## iPhone and iPad web app

GitHub Pages serves the app and receives standard web requests, including your IP address. The app caches its interface for offline use. Tracks, covers, favorites, playlists, pending requests and search results stay on your device in website storage. Clearing it can erase all of them. Export files you want to keep. No app account is required.

Creating a connection code or joining a session contacts the public PeerJS signaling service (0.peerjs.com). It receives IP addresses, temporary connection identifiers and WebRTC connection details. Keep your invitation private. The scanner reads camera frames on the device. No camera frames go to the computer or PeerJS. Compare the verification groups on both devices before granting access. A connected phone can browse the selected desktop library, including filenames, tags and favorites, request files and initiate searches and downloads. Close the desktop dialog to end access.

The transfer uses a direct encrypted WebRTC data channel without a TURN relay. Files and requests do not pass through GitHub Pages or PeerJS. After approval the phone sends queued names and video IDs to your computer. Desktop handles the YouTube requests described below. If you want to keep a search private, remove it before connecting.

<a id="windows-and-linux"></a>

## Windows, Linux and macOS

Freeofy Desktop scans a folder you select and keeps the folder location, playlists, favorites and imported metadata in your local application profile. An Android backup import matches relative paths and can compare SHA-256 hashes locally when files have moved. Playback, library search and import work offline. Opening **View source** launches GitHub in your default browser. The app has no analytics or account service. See the [desktop guide](desktop/README.md) for profile locations.

Settings and migration progress stay in your local profile. Freeofy reviews CSV, TSV, Spotify and Apple exports locally. Starting or resuming a migration sends each missing song’s title and artist to YouTube and downloads the first video result as audio. Retries can repeat the query. Wi-Fi only checks network routes and adapter types locally for downloads and migration. Independent searches and phone sync can use other connections. JSON backups contain titles, relative paths, file hashes, favorites, playlists and albums. Keep them private.

Typing in the library search box filters your files locally. Opening **Search YouTube** can copy those words into the online search box. Submitting a search sends the words or video ID to YouTube. Saving a result also contacts YouTube and its media hosts. They can see your requests and IP address. No Freeofy server handles the search. Freeofy does not request your browser cookies, YouTube login or a personal API key.

Starting with desktop 0.6.0, the installers and portable copies include yt-dlp and its JavaScript tools, Deno, FFmpeg and FFprobe. Freeofy runs them locally and disables yt-dlp configuration files, plugins, remote components, self-update checks and its disk cache. Updates to these tools come with Freeofy releases. Downloads use temporary folders inside your chosen library. A crash can leave hidden partial files there. Completed files go in Audio or Video and appear in the library automatically.

## Optional Android and desktop sync

Pairing enables a local TLS listener on the phone while the app is visible. The computer verifies the phone certificate using a manual fingerprint comparison or an authenticated QR pairing response and pins it for later connections. Android keeps a device key in Android Keystore and stores a digest of the pairing token. The desktop stores the phone address, certificate fingerprint, token and library identifier with Electron safeStorage when available. Without secure storage the pairing lasts for the session. The desktop profile also keeps hashes for synced favorites.

QR pairing briefly opens UDP port 39522 on the computer. The QR contains private network addresses and a temporary secret. The Android scanner processes camera frames locally without saving them. It sends the phone certificate fingerprint and an authentication code over the local network. Only scan a code on a computer you trust.

After code verification, the phone shares a media inventory including hashes, sizes, titles, artists and favorite status for the selected library. Approving automatic sync allows the computer to exchange missing media, including embedded tags and covers, and favorite changes with the phone on the local network while both apps are open. The desktop profile also stores saved song thumbnails and custom covers sent by Android. The desktop also receives and stores Android playlist and album names and ordered track memberships. You can pair two computers with separate codes. Media and favorites from one computer can reach the other through the phone. No external relay or account is involved. Unlink the computers on Android and forget the phone on each desktop to stop future sync. Copies already made stay on each device.

## Android

A fresh installation has an empty library and no preset user profile. Freeofy needs no account, developer backend, tracking SDK, ads or analytics. The library, player queue, favorites, migration rows, Spotify identity links, appearance preferences, transfer records, artwork and edits live in the app's local storage. The system folder picker grants access to the directory you select. Reselect the folder if the grant or card disappears. No general storage permission is requested. Only the QR scanner requests camera access. Android 17 and newer ask for local network access when pairing.

Playback of a local file does not invoke the YouTube adapter. Use a local document provider for offline use. A network-backed document provider may contact its own servers independently of Freeofy.

A YouTube search sends the text you enter. Opening a link, browsing results and saving can request video metadata, thumbnails, player resources and media from YouTube and its media hosts. The service sees your network address. Starting a migration sends the original title and artist for each distinct new song to YouTube. The original export stays local. Wi-Fi only applies to downloads, not to independent searches. Android can show a media notification and a transfer notification. While an import is running, connection failures and temporary server limits can trigger automatic retries. The original query may be sent again after a failed search or to find a replacement when you enable Try another match. Freeofy stores the preference and identifiers of manually matched import tracks locally. Large import mode keeps up to 256 successful query matches in memory while the service runs. It stores the mode preference and the server cooldown deadline locally. It can automatically resume queued and system-interrupted imports when Freeofy reopens. Deliberately paused jobs need an explicit retry.

CSV previews and column mapping are local. Files are reopened from the selected provider when you change a mapping. Debug timing messages include stage names, elapsed time, byte counts and throughput. They omit paths, searches, titles and stream URLs. Freeofy does not upload these measurements.

Album grouping uses local metadata. Searching YouTube playlists sends your search text, and opening a YouTube album preview requests playlist details from YouTube. Album names and artist corrections entered on the preview stay local.

Removing a custom album, playlist or favorite does not delete media. Clearing app data removes the private database, thumbnails, settings, queue and grants. Your media and any JSON or M3U8 exports remain in shared storage. Delete them in your file manager. Backups contain identifying titles, relative paths, album and playlist membership and content hashes. Keep them private. Android backup is disabled in the manifest. Manufacturer transfer behavior and traffic isolation still need device testing.
