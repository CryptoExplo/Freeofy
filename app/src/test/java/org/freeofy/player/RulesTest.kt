// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RulesTest {
    @Test fun distinguishAudioFromVideoStreams() {
        assertEquals(false, Containers.videoFromTracks(listOf("audio/opus", "image/jpeg")))
        assertEquals(false, Containers.videoFromTracks(listOf("audio/mp4a-latm")))
        assertEquals(true, Containers.videoFromTracks(listOf("audio/opus", "video/x-vnd.on2.vp9")))
        assertEquals(true, Containers.videoFromTracks(listOf("video/avc")))
        assertNull(Containers.videoFromTracks(listOf("audio/opus", null)))
        assertNull(Containers.videoFromTracks(emptyList()))
    }

    @Test fun updateRules() {
        assertTrue(newerRelease("0.1.10", "0.1.9"))
        assertFalse(newerRelease("0.1.16", "0.1.16"))
        assertFalse(newerRelease("0.1.99", "0.2.0"))
        for (tag in listOf("desktop-v1.0.0", "0.2.0-beta", "0.2.0/other", "1000000.0.0")) {
            assertTrue(runCatching { newerRelease(tag, "0.1.16") }.isFailure)
        }
        assertFalse(updateDue(100, 86_400_099))
        assertTrue(updateDue(100, 86_400_100))
        assertTrue(updateDue(101, 100))
    }

    private val id = "NPdgPZ0u3zQ"
    @Test fun videoLinks() {
        listOf("https://www.youtube.com/watch?v=$id&list=abc","https://m.youtube.com/shorts/$id",
            "https://youtu.be/$id?t=1","https://youtube.com/embed/$id").forEach { assertEquals(id, youtubeId(it)) }
        listOf("http://youtu.be/$id","https://youtube.com.bad/watch?v=$id","file://youtu.be/$id",
            "https://host@youtu.be/$id","https://youtu.be:8443/$id","https://youtu.be/a",
            "https://www.youtube.com/playlist?list=x").forEach { assertNull(youtubeId(it)) }
    }
    @Test fun networkPolicy() {
        assertTrue(permittedHost("rr1.googlevideo.com"))
        assertFalse(permittedHost("fakegooglevideo.com"))
        listOf("127.0.0.1","10.0.0.1","192.168.1.1","::1","fd00::1","169.254.169.254","100.64.0.1").forEach {
            assertFalse(publicIp(InetAddress.getByName(it)))
        }
    }
    @Test fun socketFailure() {
        assertEquals(Problem.NETWORK, classify(java.net.SocketException()))
    }
    @Test fun storage() {
        assertEquals("_CON.mp3", segment("CON.mp3. "))
        assertEquals("A_B_C", segment("A/B\\C"))
        assertTrue(segment("t".repeat(200)).length <= 72)
        assertEquals("é", segment("e\u0301"))
        listOf("/file", "../x","a/../b","a\\b","C:/tmp","audio\nx").forEach { assertFalse(Backup.safePath(it)) }
        assertTrue(Backup.safePath("Audio/Tést/title.mp3"))
    }
    private fun read(name: String, txt: String) = Imports.read(listOf(name to txt.toByteArray()))
    @Test fun albumsAreMetadataOnly() {
        val csv = read("music.csv", "Title,Artist,Album Name\nSong,Band,   Live / Vol. 2  ").rows.single()
        assertEquals("Live / Vol. 2", csv.album)
        assertEquals(csv.identity, csv.copy(album = "").identity)
        assertEquals("Song Band", csv.query)
        val library = read("YourLibrary.json", """{"tracks":[{"track":"Song","artist":"Band","album":"Studio"}]}""")
        assertEquals("Studio", library.rows.single().album)
        val playlist = read("Playlist.json", """{"playlists":[{"name":"P","items":[{"track":{"trackName":"Song","artistName":"Band","albumName":"Live"}}]}]}""")
        assertEquals("Live", playlist.rows.single().album)
        val xml = """<plist><dict><key>Tracks</key><dict><key>1</key><dict><key>Name</key><string>S</string><key>Artist</key><string>A</string><key>Album</key><string>Mix</string></dict></dict></dict></plist>"""
        assertEquals("Mix", read("music.xml", xml).rows.single().album)
        assertEquals("", read("music.csv", "Title,Album Artist\nSong,Band").rows.single().album)
    }
    private fun zip(name: String, bytes: ByteArray): ByteArray {
        val data = ByteArrayOutputStream()
        ZipOutputStream(data).use { it.putNextEntry(ZipEntry(name)); it.write(bytes); it.closeEntry() }
        return data.toByteArray()
    }
    @Test fun spotify() {
        val song = """{"track":{"trackName":"Sun","artistName":"Sea","trackUri":"spotify:track:abc"}}"""
        val json = """{"playlists":[{"name":"A","items":[$song,$song,{"episode":{}}]},{"name":"B","items":[$song]}]}"""
        val p = Imports.read(listOf("Export.zip" to zip("Spotify Account Data/Playlist1.json", json.toByteArray())))
        assertEquals(3, p.rows.size)
        assertEquals(1, p.rows.distinctBy { it.identity }.size)
        assertEquals(listOf(0,1,0), p.rows.map { it.position })
        assertEquals("Sun Sea", p.rows.first().query)
        assertEquals(1, p.skipped)
        assertTrue(read("StreamingHistory0.json", json).rows.isEmpty())
    }
    @Test fun appleReferences() {
        val xml = """<plist><dict><key>Tracks</key><dict><key>1</key><dict><key>Name</key><string>T</string><key>Artist</key><string>A</string></dict></dict><key>Playlists</key><array><dict><key>Name</key><string>P</string><key>Playlist Items</key><array><dict><key>Track ID</key><integer>1</integer></dict></array></dict></array></dict></plist>"""
        val song = read("Library.xml", xml).rows.single()
        assertEquals("P", song.list)
        assertEquals("T A", song.query)
        val dtd = """<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">"""
        val prolog = """<?xml version="1.0" encoding="UTF-8"?>"""
        assertEquals(song, read("Library.xml", "$prolog\n$dtd\n$xml").rows.single())
        assertThrows(IllegalArgumentException::class.java) { read("Library.xml", "$dtd$dtd$xml") }
        assertThrows(IllegalArgumentException::class.java) { read("Library.xml", dtd.dropLast(1) + " [<!ENTITY x 'x'>]>$xml") }
        assertThrows(IllegalArgumentException::class.java) { read("Library.xml", "<!DOCTYPE plist SYSTEM 'file:///tmp/x'>$xml") }
    }
    @Test fun bounds() {
        assertThrows(IllegalArgumentException::class.java) { Imports.read(listOf("x.zip" to zip("../Playlist.json", byteArrayOf()))) }
        assertThrows(IllegalArgumentException::class.java) { Imports.read(listOf("x.zip" to zip("Playlist.json", ByteArray(16777217)))) }
        assertThrows(IllegalArgumentException::class.java) { read("x.csv", "title,artist\n\"oops,x") }
    }
    @Test fun csv() {
        val rows = read("x.csv", "title,artist,playlist,position\r\n\"A, B\",C,Set,3\r\n\"A, B\",C,Set,4\r\nA Live,C,,").rows
        assertEquals(2, rows.distinctBy { it.identity }.size)
        assertEquals("A, B C", rows.first().query)
        assertEquals(3, rows.first().position)
        assertNull(rows.last().list)
    }
    @Test fun spotifyCsv() {
        val data = java.io.File("src/androidTest/assets/Drive.csv").readBytes()
        val p = Imports.read(listOf("Drive.csv" to data))
        assertEquals("1 distinct song · 2 playlists · 0 skipped", p.counts)
        assertEquals(listOf("Drive","Drive","Evening"), p.rows.map { it.list })
        assertEquals(listOf(1,2,1), p.rows.map { it.position })
        assertEquals("Night, Again Ana, Jo", p.rows.first().query)
        val track = p.rows.first()
        val json = read("YourLibrary.json", """{"tracks":[{"track":"X","artist":"Y","uri":"${track.external}"}]}""")
        assertEquals(track.identity, json.rows.single().identity)
        val url = "https://open.spotify.com/track/1234567890123456789012?si=q"
        assertEquals(track.external, spotifyUri(url))
        assertNull(spotifyUri(url.replace("spotify.com","spotify.com.invalid")))
        assertNull(spotifyUri("spotify:track:short"))
        val two = read("x.csv", "Spotify Track URL,Name,Artist\n$url,A,B\nspotify:track:1234567890123456789013,A,B")
        assertEquals(2, two.rows.distinctBy { it.identity }.size)
    }
    @Test fun excelFormats() {
        for (sep in listOf(",", ";", "\t")) for (charset in listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE)) {
            val data = "\uFEFF\r\nsep=$sep\r\n Album Artist" + sep + "TRACK_title" + sep + " ARTIST(S) " + sep + "Playlist\r\n" +
                "No" + sep + "\"Café" + sep + "\"\"Live\"\"\r\nMix\"" + sep + "\"Ana, Jo\"" + sep + "Road\r\n\r\n"
            val r = Imports.read(listOf("A.csv" to data.toByteArray(charset))).rows.single()
            assertEquals("Café" + sep + "\"Live\"\r\nMix", r.title)
            assertEquals("Ana, Jo", r.artist)
            assertEquals("Road", r.list)
        }
        for (name in listOf("Track Name", "Song Name", "Title", "Name"))
            for (artist in listOf("Artist Name(s)", "Artist Name", "Artist(s)", "Artists", "Artist"))
                for (sep in listOf(";", "\t")) assertEquals("À Live J", read("mix.csv",
                    name + sep + artist + "\r\nÀ Live" + sep + "J").rows.single().query)
    }
    @Test fun reviewAndRemap() {
        fun file(name: String, s: String) = Document(name) { s.byteInputStream() }
        val files = listOf(file("Drive.csv","Singer,Recording,Order\nB,A,4"),
            file("empty.csv","\n"), file("bad.csv","Title,Artist\n\"open,x"), file("x.pdf","content"),
            Document("lost.csv") { throw java.io.IOException() },
            file("list.csv","Title,Artist\nA,B\nbad\nNo,\n,X\nE,F\nab\"c,x"))
        val reviews = Imports.review(files)
        assertFalse(reviews.first().columns!!.valid)
        assertEquals("Singer", reviews.first().headers.first())
        assertEquals(4, reviews.last().preview.skipped)
        assertEquals(4, reviews.last().reasons.size)
        listOf("Empty","Malformed","Unsupported","Unreadable").forEachIndexed { i, message ->
            assertTrue(reviews[i+1].issue!!.startsWith(message))
        }
        val result = Imports.review(files, mapOf(0 to Columns(1,0,-1,2,true)))
        val item = result.first().preview.rows.single()
        assertEquals("Drive", item.list)
        assertEquals(4, item.position)
        assertEquals("A B", item.query)
        assertEquals(3, Imports.combine(result).rows.size)
        assertTrue(Imports.review(listOf(file("test.csv", "title,artist\n" + "x".repeat(4097) + ",y"))).single().issue!!.contains("4,096"))
        assertTrue(Imports.review(listOf(file("test.csv","title,artist\n" + "x,y\n".repeat(50001)))).single().issue!!.contains("50,000"))
    }
    @Test fun bulk() {
        val data = (1..5000).joinToString("\n") { "Song $it,Artist,Set,$it" }
        val rows = read("library.csv", "title,artist,playlist,position\n$data").rows
        assertEquals(5000, rows.map { it.identity }.distinct().size)
        assertEquals(5000, rows.last().position)
    }
}

