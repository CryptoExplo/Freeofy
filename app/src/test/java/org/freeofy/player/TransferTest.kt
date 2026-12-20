// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import okhttp3.*
import okio.Buffer
import org.junit.*
import org.junit.Assert.*
import java.io.File

class TransferTest {
    private val file = File.createTempFile("freeofy-test-", ".tmp")
    @After fun removeTemp() { file.delete() }

    private fun reply(data: String, size: Long, tag: String? = "\"original\"", range: String? = null): Response {
        val body = object : ResponseBody() {
            private val bytes = Buffer().writeUtf8(data)
            override fun contentType(): MediaType? = null
            override fun contentLength() = size
            override fun source() = bytes
        }
        return Response.Builder().request(Request.Builder().url("https://example.invalid/fixture").build())
            .protocol(Protocol.HTTP_1_1).code(if (range == null) 200 else 206).message("Test")
            .apply { tag?.let { header("ETag",it) }; range?.let { header("Content-Range", it) } }
            .body(body).build()
    }
    @Test fun conditionalResume() {
        var count = 0
        Youtube.copyStream(file, {}) { headers ->
            if (++count == 1) reply("abc", 6)
            else {
                assertEquals(listOf("bytes=3-"), headers["Range"])
                assertEquals(listOf("\"original\""), headers["If-Range"])
                reply("def", 3, range = "bytes 3-5/6")
            }
        }
        assertEquals("abcdef", file.readText())
        assertEquals(2, count)
    }
    @Test fun completeFallbackOverwritesPrefix() {
        Youtube.copyStream(file, {}) { headers ->
            if (headers.isEmpty()) reply("abc", 6) else reply("new-data", 8, "\"new\"")
        }
        assertEquals("new-data", file.readText())
    }
    @Test fun refuseChangedOrPartialBodies() {
        for (answer in listOf(reply("def", 3, "\"new\"", "bytes 3-5/6"),
            reply("def", 3, range = "bytes 2-4/6"), reply("def", 3, range = "bytes 3-5/7"))) {
            assertThrows(Failure::class.java) {
                Youtube.copyStream(file, {}) { if (it.isEmpty()) reply("abc", 6) else answer }
            }
            assertEquals("abc", file.readText())
        }
        var calls = 0
        assertThrows(Failure::class.java) {
            Youtube.copyStream(file, {}) { calls++; reply("abc", 6, "W/\"weak\"") }
        }
        assertEquals(1, calls)
    }
    @Test fun cancellationDoesNotRestart() {
        var calls = 0
        val failure = assertThrows(Failure::class.java) {
            Youtube.copyStream(file, { throw Failure(Problem.INTERRUPTED) }) { calls++; reply("abc", 6) }
        }
        assertEquals(Problem.INTERRUPTED, failure.problem)
        assertEquals(1, calls)
    }
}
