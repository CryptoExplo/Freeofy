// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import java.text.Normalizer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first

fun albumNumber(text: String?) = text?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }

private val spaces = Regex("\\s+")
private val guest = Regex("""(?i)\s+(?:feat\.?|ft\.?|featuring)\s+""")
private fun normalized(text: String) =
    Normalizer.normalize(text, Normalizer.Form.NFKC).trim().lowercase().replace(spaces, " ")

private fun releaseArtist(albumArtist: String?, artist: String): String = albumArtist?.trim()?.takeIf { it.isNotEmpty() }
    ?: artist.substringBefore(';').split(guest, limit = 2).first().trim()

fun Track.releaseArtist(): String = releaseArtist(albumArtist, artist)

internal fun albumId(prefix: String, title: String, artist: String): String {
    val name = normalized(title)
    return stable("$prefix/${name.length}/$name/${normalized(artist)}")
}

// Keep each file's selection on its own rows, even when multiple files share a song.
// Album links are separate from Track metadata and playlist occurrences.
internal class CsvAlbumSelection {
    private val albums = linkedMapOf<String, CustomAlbum>()
    private val members = mutableMapOf<String, MutableList<Pair<String, SongRow>>>()

    fun include(row: SongRow, track: Track) {
        if (row.provider != "CSV" || row.albums == CsvAlbums.NONE || row.album.isBlank()) return
        if (track.asset != null && row.albums != CsvAlbums.INCLUDE_SAVED) return
        val artist = releaseArtist(row.albumArtist, row.artist)
        val id = albumId("csv-album", row.album, artist)
        albums.getOrPut(id) { CustomAlbum(id, row.album.trim(), artist) }
        members.getOrPut(id) { mutableListOf() }.add(track.id to row)
    }

    fun save(dao: Catalog): Int {
        if (albums.isEmpty()) return 0
        dao.insertAlbums(albums.values.toList())
        val starts = dao.albumPositions().associate { it.album to (it.position + 1) }
        val links = members.flatMap { (album, songs) ->
            val start = starts[album] ?: 0
            csvAlbumOrder(songs).mapIndexed { i, track -> AlbumEntry(album, track, start + i) }
        }
        dao.addSongs(links)
        return albums.size
    }
}

// Identity grouping can put a song from an earlier mix ahead of its album.
// Use a complete source list, preferring the one with the fewest gaps.
internal fun sourceOrder(members: Set<String>, sources: Collection<List<Pair<String, Int>>>): List<String>? {
    val candidates = sources.mapNotNull { rows ->
        val ordered = rows.sortedBy { it.second }.distinctBy { it.first }
        if (ordered.size != members.size || ordered.isEmpty() || ordered.any { it.first !in members }) null
        else (ordered.last().second - ordered.first().second) to ordered.map { it.first }
    }
    val span = candidates.minOfOrNull { it.first } ?: return null
    return candidates.filter { it.first == span }.map { it.second }.distinct().singleOrNull()
}

internal fun csvAlbumOrder(songs: List<Pair<String, SongRow>>): List<String> {
    val tracks = songs.distinctBy { it.first }.toMap()
    val lists = songs.groupBy { (_, row) -> row.origin.substringBeforeLast('/') to row.list }
    val order = sourceOrder(tracks.keys, lists.values.map { rows -> rows.map { it.first to it.second.position } })
    return (order ?: tracks.keys.toList()).sortedWith(compareBy(
        { tracks.getValue(it).discNumber ?: 1 }, { tracks.getValue(it).trackNumber ?: Int.MAX_VALUE }))
}

// Upserts for manual moves change position but retain the original SQLite rowid.
// Never overwrite those moves, custom albums, or an ambiguous import.
internal fun repairedAlbumEntries(albums: List<CustomAlbum>, insertionOrder: List<AlbumEntry>,
                                 tracks: List<Track>, imports: List<ImportRow>): List<AlbumEntry> {
    val songs = tracks.associateBy { it.id }
    val rows = imports.groupBy { it.track }
    val entries = insertionOrder.groupBy { it.album }
    return albums.flatMap { album ->
        val original = entries[album.id].orEmpty()
        if (original.size < 2 || album.id != albumId("csv-album", album.title, album.artist) ||
            original.withIndex().any { (i, e) -> i != e.position }) return@flatMap emptyList()
        val ids = original.map { it.track }
        val sources = ids.flatMap { rows[it].orEmpty() }.groupBy { it.batch to it.playlist }
        val order = sourceOrder(ids.toSet(), sources.values.map { list -> list.map { it.track to it.position } })
            ?: return@flatMap emptyList()
        val sorted = order.sortedWith(compareBy({ songs[it]?.discNumber ?: 1 }, { songs[it]?.trackNumber ?: Int.MAX_VALUE }))
        if (sorted == ids) emptyList() else sorted.mapIndexed { i, id -> AlbumEntry(album.id, id, i) }
    }
}

internal suspend fun Store.repairCsvAlbums(context: android.content.Context) {
    val done = booleanPreferencesKey("csvAlbumOrderV1")
    if (context.settings.data.first()[done] == true) return
    val dao = catalog()
    runInTransaction {
        val albums = dao.storedAlbums()
        if (albums.isNotEmpty()) {
            repairedAlbumEntries(albums, dao.originalEntries(), dao.allTracks(), dao.imported()).forEach { dao.put(it) }
        }
    }
    context.settings.edit { it[done] = true }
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
