# Freeofy on iPhone and iPad

[Open Freeofy in Safari](https://cryptoexplo.github.io/Freeofy/). Choose **Share → Add to Home Screen**, enable **Open as Web App** if shown and tap **Add**. Open the new icon while online to finish caching the player. Use this icon consistently. The Safari tab can have separate storage.

**Import music** opens Files. Play an item to build a queue from that view, tap the mini-player for controls, tap the heart to favorite a song, or use the three dots to export a file or add it to a playlist. Playback formats and lock-screen behavior depend on iOS. Start with MP3 or AAC in M4A for music and H.264 with AAC in MP4 for video.

## Download Later

In **Search**, pick **Audio** or **Video** and one of two options.

- **Search by name** saves the words you enter. After connecting, choose the recording you want from the results in **Downloads**.
- **Paste YouTube link** saves the exact video ID. Extra link parameters are discarded. The computer starts processing it after you approve the connection.

You can queue requests offline. No YouTube key is needed. Freeofy Desktop contacts YouTube when connected. Only save content you have permission to download. Some recordings are unavailable. Remove a pending request before connecting if you no longer want it processed. Retry a failed request from Downloads.

## Connect to Windows, Mac or Linux

1. Connect both devices to the same private network with internet access. Open Freeofy Desktop 0.7.4 or newer and choose your library folder. Choose **iPhone & iPad → Create connection code**. Keep the dialog open.
2. On your phone open **Settings**. If you have Download Later requests and only want to copy music, check **Leave queued requests for later**. Scan the square with **Scan desktop code** or enter the 12 digits and tap **Connect**. Allow local network access if prompted.
3. Compare the three groups on both screens. If they match, approve on the computer. This lets the phone browse and copy the selected library and request downloads. Keep both apps visible and your phone awake. Sharing ends automatically when the batch finishes or after three minutes of inactivity. Close the desktop dialog to stop early. Create a fresh code for the next session.
4. In phone **Settings**, tap **Sync all music**. This copies songs with available artwork and favorite status, plus desktop playlists and albums in order. Videos are excluded, even in mixed playlists. **Downloads** shows progress and any failures. **Library → All** shows the number of songs saved on this device, excluding videos.

If interrupted, reconnect and tap **Sync all music** again. Freeofy skips copies already saved from the same desktop folder and refreshes its lists. These lists are read-only on the phone. Playlists you create on the phone stay separate, even with the same name. Neither device deletes songs during sync.

To copy individual files, including videos, use **Settings → Browse computer**. Open **Downloads** to review name matches or watch progress. If you still see the older interface, close all Freeofy windows and reopen the Home Screen icon online. Keep your website data to retain your library.

**Saved on this device** means the phone has committed the file to local storage. You can now listen with the computer off. Keep backups. iOS may reclaim website storage, and clearing it removes your library and pending queue. Use **Track options → Export to Files** for a separate copy.

Connections use the free public PeerJS service for setup and a direct WebRTC data channel for content. The service can be unavailable. Guest Wi-Fi, VPNs, firewalls, or blocked local network access may prevent a connection. Try a private home network and a fresh code. No router port forwarding is needed. A fresh session retries unfinished Download Later requests from the beginning. Re-select unfinished direct computer copies. Transfers support files up to 512 MiB each. **Sync all music** handles up to 50,000 songs independently of the 200-request queue used by Download Later and individual copies. Clear completed requests to make room without deleting songs.

## Build and test

From the checkout root with Python 3.12 and Node.js 24 run

```sh
npm ci --prefix desktop --ignore-scripts
python web/build.py
python -m http.server 8080 --bind 127.0.0.1 --directory dist/web
```

Open http://127.0.0.1:8080 locally. A phone needs an HTTPS deployment for offline caching and camera access. The Pages workflow uploads only dist/web. The worker caches the allowlisted shell and updates on a new build once old windows close. Run the pinned Electron runtime with desktop/test/iphone.cjs after building the site. It uses generated test audio, a temporary profile, simulated search results and real WebRTC. To also exercise public signaling set FREEOFY_REAL_SIGNAL=1 for the test.

[Privacy](../PRIVACY.md) · [AGPL-3.0-only](../LICENSE) · [Notices](../NOTICE.md)

Bundled browser notices are available for [PeerJS](https://cryptoexplo.github.io/Freeofy/peerjs-LICENSE.txt), [eventemitter3](https://cryptoexplo.github.io/Freeofy/eventemitter3-LICENSE.txt), [BinaryPack](https://cryptoexplo.github.io/Freeofy/peerjs-js-binarypack-LICENSE.txt), [webrtc-adapter](https://cryptoexplo.github.io/Freeofy/webrtc-adapter-LICENSE.txt), [sdp](https://cryptoexplo.github.io/Freeofy/sdp-LICENSE.txt), [MessagePack](https://cryptoexplo.github.io/Freeofy/@msgpack-msgpack-LICENSE.txt) and [jsQR](https://cryptoexplo.github.io/Freeofy/jsQR-LICENSE.txt).
