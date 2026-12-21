// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import org.junit.Assert.*
import org.junit.Test

class AlbumTest {
    @Test fun albumUsesItsOwnPositionsEvenWhenSongsFirstAppearInOtherPlaylists() {
        val csv = "Title,Artist,Album,Playlist,Position\n" +
            "Third,Band,Record,Mix,1\nSecond,Band,Record,Full,2\nFirst,Band,Record,Full,1\nThird,Band,Record,Full,3"
        val songs = csvReview("songs.csv", csv.byteInputStream()).preview.rows
            .groupBy { it.title }.values.flatten().map { it.title to it }
        assertEquals(listOf("First", "Second", "Third"), csvAlbumOrder(songs))
        val numbered = songs.map { (id, row) -> id to row.copy(trackNumber = if (id == "Third") 1 else null) }
        assertEquals(listOf("Third", "First", "Second"), csvAlbumOrder(numbered))
    }

    @Test fun repairUsesStoredImportPositionsAndSkipsManualMovesAndAmbiguousLists() {
        val album = CustomAlbum(albumId("csv-album", "Record", "Band"), "Record", "Band")
        val original = listOf("c", "a", "b").mapIndexed { i, id -> AlbumEntry(album.id, id, i) }
        val rows = original.map { ImportRow(uuid(), "batch", it.track, "list", "abc".indexOf(it.track)) }
        fun repair(entries: List<AlbumEntry>, imports: List<ImportRow> = rows) =
            repairedAlbumEntries(listOf(album), entries, emptyList(), imports)
        val fixed = repair(original)
        assertEquals(listOf("a", "b", "c"), fixed.map { it.track })
        assertTrue(repair(original.map { it.copy(position = 2 - it.position) }).isEmpty())
        assertTrue(repair(original, rows.dropLast(1)).isEmpty())
        assertTrue(repair(original, rows + rows.map { it.copy(playlist = "other", position = 2 - it.position) }).isEmpty())
        assertTrue(repair(fixed).isEmpty())
    }

    private val first = Track(video = false, title = "Z", artist = "TOOL", album = "Lateralus", asset = "tone")
    private val second = first.copy(id = uuid(), title = "A", artist = "Tool; Guest", album = " lateralus ")
    private val other = second.copy(id = uuid(), artist = "Other")

    @Test fun taggedSongsDoNotCreateAlbums() {
        val rows = listOf(first, second, other, first.copy(id = uuid(), album = " "),
            first.copy(id = uuid(), video = true), first.copy(id = uuid(), asset = null, source = "pending"))
        assertTrue(libraryAlbums(rows, emptyList(), emptyList()).isEmpty())
        val yt = first.copy(id = uuid(), source = YT_ALBUM + "one")
        assertEquals(listOf(yt),libraryAlbums(rows + yt,emptyList(),emptyList()).single().tracks)
    }

    @Test fun albumsAreOptInForEachFileAndIndependentOfPlaylist() {
        val input = "Title,Artist,Album Name\nOpening,Band,Live"
        val docs = listOf("one.csv", "two.csv", "three.csv").map { Document(it) { input.byteInputStream() } }
        val defaults = Imports.review(docs)
        assertTrue(defaults.all { it.columns!!.albums == CsvAlbums.NONE })
        val c = defaults.first().columns!!
        val data = Imports.combine(Imports.review(docs,mapOf(
            0 to c.copy(albums = CsvAlbums.NEW),
            1 to c.copy(filename = true, albums = CsvAlbums.INCLUDE_SAVED),
            2 to c.copy(filename = true))))
        assertEquals(listOf(CsvAlbums.NEW, CsvAlbums.INCLUDE_SAVED, CsvAlbums.NONE), data.rows.map { it.albums })
        assertEquals(listOf(null,"two","three"),data.rows.map { it.list })
        assertTrue(data.rows.all { it.album == "Live" })
        assertEquals(1, data.rows.distinctBy { it.identity }.size)
        assertFalse(c.copy(album = c.artist).valid)
    }

    @Test fun albumArtistAndDiscMetadata() {
        val input = "Track Name,Artist Name(s),Album Name,Album Artist(s),Disc Number,Track Number\n" +
            "Last,Someone,Release,Various Artists,2,1\nMiddle,Guest,Release,Various Artists,1,2/5\n" +
            "First,Other,Release,Various Artists,1,1"
        val tracks = csvReview("Music.csv", input.byteInputStream()).preview.rows.map {
            Track(video = false, title = it.title, artist = it.artist, album = it.album, albumArtist = it.albumArtist,
                trackNumber = it.trackNumber, discNumber = it.discNumber)
        }
        assertTrue(tracks.all { it.releaseArtist() == "Various Artists" })
        assertEquals(listOf(2,1,1), tracks.map { it.discNumber })
        assertEquals(listOf(1,2,1), tracks.map { it.trackNumber })
        assertTrue(libraryAlbums(tracks,emptyList(),emptyList()).isEmpty())
    }

    @Test fun manualAlbumsAndAdditionsKeepTags() {
        val custom = CustomAlbum(title = "Collection", artist = "")
        val first = first.copy(source = YT_ALBUM + "one")
        val base = libraryAlbums(listOf(first),emptyList(),emptyList()).single()
        val entries = listOf(AlbumEntry(custom.id,first.id,1), AlbumEntry(custom.id,other.id,0),
            AlbumEntry(base.id,other.id,0), AlbumEntry(base.id,first.id,1))
        val albums = libraryAlbums(listOf(first,other),listOf(custom),entries)
        assertEquals(listOf(other,first),albums.single { it.custom }.tracks)
        assertEquals(listOf(first,other),albums.single { it.id == base.id }.tracks)
        assertEquals(2,albums.size)
    }

    @Test fun playlistLinksAreExplicitAndFinite() {
        val id = "OLAK5uy_Aab-cdef0123"
        for (url in listOf("https://music.youtube.com/playlist?list=$id&si=test",
            "https://youtu.be/abcdefghijk?list=$id","https://www.youtube.com/watch?v=abcdefghijk&list=$id"))
            assertEquals(id,youtubePlaylistId(url))
        for (url in listOf("http://youtube.com/playlist?list=$id", "https://youtube.com.example.org/playlist?list=$id",
            "https://youtube.com/playlist?list=RDabcdefghijk", "https://youtube.com/playlist?list=$id&list=$id",
            "https://www.youtube.com:444/playlist?list=$id","https://youtube.com/playlist?list=bad"))
            assertNull(youtubePlaylistId(url))
        assertEquals("abcdefghijk",youtubeId("https://www.youtube.com/watch?v=abcdefghijk&list=$id"))
    }

    @Test fun youtubeOrderSurvivesOutOfOrderCompletion() {
        val songs = listOf("abcdefghijk","12345678901","abcdefghijk").map { Hit(it,it,it,30,null) }
        val album = YoutubeAlbum("PL0123456789","Record",songs)
        val targets = album.targets("Record",album.artist)
        assertEquals(targets,album.targets("Record",album.artist))
        assertEquals(3,targets.distinctBy { it.second.id }.size)
        assertTrue(targets.all { it.second.query == null && it.second.asset == null })
        val complete = targets.reversed().map { it.second.copy(asset = "audio") }
        assertEquals(songs.map { it.title },libraryAlbums(complete,emptyList(),emptyList()).single().tracks.map { it.title })
    }
}
