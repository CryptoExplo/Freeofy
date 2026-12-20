// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import org.junit.Assert.*
import org.junit.Test
import java.io.*

class PhoneSyncTest {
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
