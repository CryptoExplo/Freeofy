// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import java.net.URI

const val MAX_ALBUM_SONGS = 500
const val YT_ALBUM = "youtube-album/"

fun youtubePlaylistId(raw: String): String? = runCatching {
    val uri = URI(raw.trim())
    require(uri.scheme.equals("https", true) && uri.port in listOf(-1, 443) && uri.userInfo == null)
    val playlist = uri.host.lowercase() in listOf("www.youtube.com","youtube.com","music.youtube.com","m.youtube.com") &&
        uri.rawPath.trim('/') == "playlist"
    require(playlist || youtubeId(raw) != null)
    val id = uri.rawQuery.split('&').single { it.startsWith("list=") }.substringAfter('=')
    id.takeIf { it.matches(Regex("[a-zA-Z0-9_-]{10,128}")) && !it.startsWith("RD") }
}.getOrNull()

data class PlaylistResult(val id: String, val title: String, val uploader: String, val count: Long)
data class YoutubeAlbum(val id: String, val title: String, val songs: List<Hit>, val incomplete: Boolean = false) {
    val artist = songs.map { it.artist.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        .singleOrNull() ?: "Various artists"

    // Occurrence numbers keep intentional repeats, even when other tracks are missing.
    fun targets(name: String, credit: String): List<Pair<Hit, Track>> {
        require(name.isNotBlank() && credit.isNotBlank() && songs.size in 1..MAX_ALBUM_SONGS)
        val counts = mutableMapOf<String,Int>()
        return songs.mapIndexed { index, hit ->
            val n = counts.getOrDefault(hit.id, 0) + 1
            counts[hit.id] = n
            val key = "$YT_ALBUM$id/${hit.id}/$n"
            hit to Track(id = stable(key), video = false, title = hit.title, artist = hit.artist.ifBlank { credit },
                album = name, albumArtist = credit, trackNumber = index + 1, source = key)
        }
    }
}

// The queue already supports pausing, resume and individual retries. A null search
// query pins each transfer to the exact video reviewed in the album preview.
fun Store.queueAlbum(root: String, album: YoutubeAlbum, name: String, credit: String): Int {
    val dao = catalog()
    val targets = album.targets(name.trim(), credit.trim())
    return runInTransaction<Int> {
        val batch = ImportBatch(count = targets.size)
        var added = 0
        for ((hit, track) in targets) {
            // Existing failed/paused jobs stay available under Downloads.
            if (dao.track(track.id) != null) continue
            if (added == 0) dao.put(batch)
            dao.put(track)
            dao.put(Transfer(root = root, video = false, youtube = hit.id, title = track.title,
                artist = track.artist, target = track.id, batch = batch.id))
            added++
        }
        added
    }
}
