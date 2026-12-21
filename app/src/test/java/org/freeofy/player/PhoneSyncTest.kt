// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import org.junit.Assert.*
import org.junit.Test
import java.io.*

class PhoneSyncTest {
    @Test fun customArtworkWinsForSharedMediaAndOnlyEligibleSongsAreExposed() {
        val hash = "a".repeat(64)
        val track = Track(video = false, title = "Song", artist = "", asset = "file", art = "$hash.jpg")
        val edit = track.copy(editArt = "${uuid()}.jpg")
        val hashes = mapOf("file" to hash, "duplicate" to hash)
        assertEquals(track.art, syncCovers(listOf(track), hashes)[hash])
        assertEquals(mapOf(hash to edit.editArt), syncCovers(listOf(edit, track.copy(asset = "duplicate")), hashes))
        assertTrue(syncCovers(listOf(edit.copy(asset = "other"), track.copy(art = "../$hash.jpg")), hashes).isEmpty())
    }

    @Test fun onlyBoundedLocalArtworkIsRead() {
        val dir = java.nio.file.Files.createTempDirectory("covers").toFile()
        val file = File(dir, "${uuid()}.jpg")
        try {
            assertNull(readSyncCover(dir, file.name))
            file.writeBytes(byteArrayOf(1, 2, 3))
            assertArrayEquals(file.readBytes(), readSyncCover(dir, file.name))
            assertNull(readSyncCover(dir, "./${file.name}"))
            RandomAccessFile(file, "rw").use { it.setLength(2097153L) }
            assertNull(readSyncCover(dir, file.name))
        } finally { file.delete(); dir.delete() }
    }

    @Test fun desktopQrIsPrivateAndMatchesDesktopProof() {
        val key = "b".repeat(64)
        val pin = "A".repeat(64)
        val qr = parseDesktopQr("Freeofy1|192.168.1.5,10.0.2.2|$key")!!
        assertEquals(2, qr.addresses.size)
        assertEquals("$pin.d31f672d0c8655cdeb73510dd349a0e88d1f73dc0952186539c7ccb179b583ba", qr.response(pin))
        for (host in listOf("my.host", "127.0.0.1", "10.256.2.3", "172.32.1.1", "10.0.0.01", "8.8.8.8"))
            assertNull(parseDesktopQr("Freeofy1|$host|$key"))
        assertNull(parseDesktopQr("Freeofy1|10.0.2.3|1234"))
    }

    @Test fun separatePairingCodesExpireAndCannotBeReused() {
        val first = PairCode("12345678", 1000)
        assertTrue(first.claim("12345678", 1001))
        assertFalse(first.claim("12345678", 1002))
        val second = PairCode("87654321", 2000)
        assertFalse(second.claim("12345678", 2001))
        assertTrue(second.claim("87654321", 301999))
        assertFalse(PairCode("12345678", 0).claim("12345678", 300000))
        val limited = PairCode("12345678", 0)
        repeat(5) { assertFalse(limited.claim("00000000", 1)) }
        assertFalse(limited.claim("12345678", 2))
    }

    @Test fun mediaStopsExactlyBeforeNextFrame() {
        val audio = ByteArray(270001) { it.toByte() }
        val input = (audio + byteArrayOf(42)).inputStream()
        val output = ByteArrayOutputStream()
        input.transferExactly(output, audio.size.toLong())
        assertArrayEquals(audio, output.toByteArray())
        assertEquals(42, input.read())
    }

    @Test fun interruptedMediaAndOversizedCommandsAreRejected() {
        assertThrows(EOFException::class.java) {
            byteArrayOf(1).inputStream().transferExactly(ByteArrayOutputStream(), 2)
        }
        for (size in listOf(-1, 0, 8388609)) {
            val out = ByteArrayOutputStream()
            DataOutputStream(out).writeInt(size)
            assertThrows(IllegalArgumentException::class.java) {
                DataInputStream(out.toByteArray().inputStream()).message()
            }
        }
    }
}
