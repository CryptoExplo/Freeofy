// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import java.text.Normalizer

fun albumNumber(text: String?) = text?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }

private val spaces = Regex("\\s+")
private val guest = Regex("""(?i)\s+(?:feat\.?|ft\.?|featuring)\s+""")
private fun normalized(text: String) =
    Normalizer.normalize(text, Normalizer.Form.NFKC).trim().lowercase().replace(spaces, " ")

private fun releaseArtist(albumArtist: String?, artist: String): String = albumArtist?.trim()?.takeIf { it.isNotEmpty() }
    ?: artist.substringBefore(';').split(guest, limit = 2).first().trim()

fun Track.releaseArtist(): String = releaseArtist(albumArtist, artist)

private fun albumId(prefix: String, title: String, artist: String): String {
    val name = normalized(title)
    return stable("$prefix/${name.length}/$name/${normalized(artist)}")
}

// Keep each file's selection on its own rows, even when multiple files share a song.
// Album links are separate from Track metadata and playlist occurrences.
internal class CsvAlbumSelection {
    private val albums = linkedMapOf<String, CustomAlbum>()
    private val members = mutableMapOf<String, MutableMap<String, SongRow>>()

    fun include(row: SongRow, track: Track) {
        if (row.provider != "CSV" || row.albums == CsvAlbums.NONE || row.album.isBlank()) return
        if (track.asset != null && row.albums != CsvAlbums.INCLUDE_SAVED) return
        val artist = releaseArtist(row.albumArtist, row.artist)
        val id = albumId("csv-album", row.album, artist)
        albums.getOrPut(id) { CustomAlbum(id, row.album.trim(), artist) }
        members.getOrPut(id) { linkedMapOf() }.putIfAbsent(track.id, row)
    }

    fun save(dao: Catalog): Int {
        if (albums.isEmpty()) return 0
        dao.insertAlbums(albums.values.toList())
        val starts = dao.albumPositions().associate { it.album to (it.position + 1) }
        val links = members.flatMap { (album, songs) ->
            val start = starts[album] ?: 0
            songs.entries.sortedWith(compareBy({ it.value.discNumber ?: 1 }, { it.value.trackNumber ?: Int.MAX_VALUE }))
                .mapIndexed { i, song -> AlbumEntry(album, song.key, start + i) }
        }
        dao.addSongs(links)
        return albums.size
    }
}

data class Album(val id: String, val title: String, val artist: String,
                 val tracks: List<Track>, val custom: Boolean, val originalCount: Int) {
    val cover = tracks.firstOrNull { it.editArt != null || it.art != null } ?: tracks.firstOrNull()
    val credit = artist.ifBlank { if (custom) "Custom album" else "Unknown artist" }
    val subtitle = "$credit · " + if (tracks.size == 1) "1 song" else "${tracks.size} songs"
    fun matches(text: String) = title.contains(text,true) || artist.contains(text,true)
}

// Ordinary album tags are display metadata. Only explicit album downloads and
// albums that the user manually extended in 0.1.11 have implicit members.
fun libraryAlbums(tracks: List<Track>, custom: List<CustomAlbum>, entries: List<AlbumEntry>): List<Album> {
    val audio = tracks.filter { !it.video && (it.asset != null || it.source == null) }
    val songs = audio.associateBy { it.id }
    val additions = entries.groupBy { it.album }
    fun added(id: String) = additions[id].orEmpty().sortedBy { it.position }.mapNotNull { songs[it.track] }
    val result = custom.mapNotNullTo(mutableListOf()) {
        val ready = added(it.id)
        if (ready.isEmpty() && it.id in additions) null
        else Album(it.id, it.title, it.artist, ready, true, 0)
    }
    val implicit = additions.keys - custom.map { it.id }.toSet()
    val groups = audio.filter { it.album.isNotBlank() && it.source?.startsWith(YT_ALBUM) == true }
        .groupBy { albumId("album", it.album, it.releaseArtist()) }.toMutableMap()
    val legacy = implicit - groups.keys
    if (legacy.isNotEmpty()) {
        val extended = audio.filter { it.album.isNotBlank() }
            .groupBy { albumId("album", it.album, it.releaseArtist()) }
        groups.putAll(extended.filterKeys { it in legacy })
    }
    for ((id, members) in groups) {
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
