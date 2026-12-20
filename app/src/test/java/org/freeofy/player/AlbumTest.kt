// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import org.junit.Assert.*
import org.junit.Test

class AlbumTest {
    private val first = Track(video = false, title = "Z", artist = "TOOL", album = "Lateralus", asset = "tone")
    private val second = first.copy(id = uuid(), title = "A", artist = "Tool; Guest", album = " lateralus ")
    private val other = second.copy(id = uuid(), artist = "Other")

    @Test fun oldImportsGroupInOrderWithoutPlaylists() {
        val rows = listOf(first, second, other, first.copy(id = uuid(), album = " "),
            first.copy(id = uuid(), video = true), first.copy(id = uuid(), asset = null, source = "pending"))
        val albums = libraryAlbums(rows, emptyList(), emptyList())
        assertEquals(2, albums.size)
        val album = albums.single { it.artist == "TOOL" }
        assertEquals(listOf(first,second),album.tracks)
        assertTrue(album.matches("lAtEr"))
        assertEquals(album.id,libraryAlbums(listOf(second), emptyList(), emptyList()).single().id)
    }

    @Test fun albumArtistAndDiscOrder() {
        val input = "Track Name,Artist Name(s),Album Name,Album Artist(s),Disc Number,Track Number\n" +
            "Last,Someone,Release,Various Artists,2,1\nMiddle,Guest,Release,Various Artists,1,2/5\n" +
            "First,Other,Release,Various Artists,1,1"
        val tracks = csvReview("Music.csv", input.byteInputStream()).preview.rows.map {
            Track(video = false, title = it.title, artist = it.artist, album = it.album, albumArtist = it.albumArtist,
                trackNumber = it.trackNumber, discNumber = it.discNumber)
        }
        val album = libraryAlbums(tracks,emptyList(),emptyList()).single()
        assertEquals("Various Artists", album.artist)
        assertEquals(listOf("First","Middle","Last"), album.tracks.map { it.name })
    }

    @Test fun manualAlbumsAndAdditionsKeepTags() {
        val custom = CustomAlbum(title = "Collection", artist = "")
        val base = libraryAlbums(listOf(first),emptyList(),emptyList()).single()
        val entries = listOf(AlbumEntry(custom.id,first.id,1), AlbumEntry(custom.id,other.id,0),
            AlbumEntry(base.id,other.id,0), AlbumEntry(base.id,first.id,1))
        val albums = libraryAlbums(listOf(first,other),listOf(custom),entries)
        assertEquals(listOf(other,first),albums.single { it.custom }.tracks)
        assertEquals(listOf(first,other),albums.single { it.id == base.id }.tracks)
        assertEquals(3,albums.size)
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
