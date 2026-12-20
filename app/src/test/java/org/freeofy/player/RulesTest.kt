// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RulesTest {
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
    @Test fun storage() {
        assertEquals("_CON.mp3", segment("CON.mp3. "))
        assertEquals("A_B_C", segment("A/B\\C"))
        assertTrue(segment("t".repeat(200)).length <= 72)
        assertEquals("é", segment("e\u0301"))
        listOf("/file", "../x","a/../b","a\\b","C:/tmp","audio\nx").forEach { assertFalse(Backup.safePath(it)) }
        assertTrue(Backup.safePath("Audio/Tést/title.mp3"))
    }
    private fun read(name: String, txt: String) = Imports.read(listOf(name to txt.toByteArray()))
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
    @Test fun bulk() {
        val data = (1..5000).joinToString("\n") { "Song $it,Artist,Set,$it" }
        val rows = read("library.csv", "title,artist,playlist,position\n$data").rows
        assertEquals(5000, rows.map { it.identity }.distinct().size)
        assertEquals(5000, rows.last().position)
    }
}
