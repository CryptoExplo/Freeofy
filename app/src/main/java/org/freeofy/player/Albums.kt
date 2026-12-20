// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import java.text.Normalizer

fun albumNumber(text: String?) = text?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }

private val spaces = Regex("\\s+")
private val guest = Regex("""(?i)\s+(?:feat\.?|ft\.?|featuring)\s+""")
private fun normalized(text: String) =
    Normalizer.normalize(text, Normalizer.Form.NFKC).trim().lowercase().replace(spaces, " ")

fun Track.releaseArtist(): String = albumArtist?.trim()?.takeIf { it.isNotEmpty() }
    ?: artist.substringBefore(';').split(guest, limit = 2).first().trim()

data class Album(val id: String, val title: String, val artist: String,
                 val tracks: List<Track>, val custom: Boolean, val originalCount: Int) {
    val cover = tracks.firstOrNull { it.editArt != null || it.art != null } ?: tracks.firstOrNull()
    val credit = artist.ifBlank { if (custom) "Custom album" else "Unknown artist" }
    val subtitle = "$credit · " + if (tracks.size == 1) "1 song" else "${tracks.size} songs"
    fun matches(text: String) = title.contains(text,true) || artist.contains(text,true)
}

// Group the library itself, so a song in multiple playlists is counted once.
// Stable sorting preserves the import order for old CSVs with no track numbers.
fun libraryAlbums(tracks: List<Track>, custom: List<CustomAlbum>, entries: List<AlbumEntry>): List<Album> {
    val audio = tracks.filter { !it.video && (it.asset != null || it.source == null) }
    val songs = audio.associateBy { it.id }
    val additions = entries.groupBy { it.album }
    fun added(id: String) = additions[id].orEmpty().sortedBy { it.position }.mapNotNull { songs[it.track] }
    val result = custom.mapTo(mutableListOf()) {
        Album(it.id, it.title, it.artist, added(it.id), true, 0)
    }
    val groups = audio.filter { it.album.isNotBlank() }.groupBy {
        normalized(it.album) to normalized(it.releaseArtist())
    }
    for ((key, members) in groups) {
        val id = stable("album/${key.first.length}/${key.first}/${key.second}")
        val ordered = members.sortedWith(compareBy({ it.discNumber ?: 1 }, { it.trackNumber ?: Int.MAX_VALUE }))
        val first = ordered.first()
        val all = if (id in additions) (ordered + added(id)).distinctBy { it.id } else ordered
        result += Album(id, first.album.trim(), first.releaseArtist(), all, false, ordered.size)
    }
    return result.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { a: Album -> a.title }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.artist })
}

fun Store.appendSongs(album: String, ids: List<String>) = runInTransaction {
    val dao = catalog()
    val start = dao.nextAlbumPosition(album)
    dao.addSongs(ids.mapIndexed { i, track -> AlbumEntry(album, track, start + i) })
}
