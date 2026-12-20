// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import org.junit.Assert.*
import org.junit.Test
import java.io.*

class PhoneSyncTest {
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
