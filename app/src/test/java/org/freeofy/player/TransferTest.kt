// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import okhttp3.*
import okio.Buffer
import org.junit.*
import org.junit.Assert.*
import java.io.File

class TransferTest {
    @Test fun delayedSaveVerification() {
        val pauses = mutableListOf<Long>()
        var reads = 0
        verifySaved("whole", {}, { pauses += it }) {
            when (++reads) {
                1 -> throw java.io.FileNotFoundException()
                2 -> "prefix"
                else -> "whole"
            }
        }
        assertEquals(listOf(150L, 500L), pauses)
        assertEquals(Problem.VERIFY, assertThrows(Failure::class.java) {
            verifySaved("whole", {}, {}) { "wrong" }
        }.problem)
        assertThrows(SecurityException::class.java) {
            verifySaved("whole", {}, { fail() }) { throw SecurityException() }
        }
        assertEquals(Problem.INTERRUPTED, assertThrows(Failure::class.java) {
            verifySaved("whole", {}, { fail() }) { throw Failure(Problem.INTERRUPTED) }
        }.problem)
    }

    @Test fun artworkSamplingNeverStartsAtZero() {
        assertEquals(1, artworkSampleSize(320, 200))
        assertEquals(1, artworkSampleSize(768, 768))
        assertEquals(2, artworkSampleSize(769, 400))
        assertEquals(4, artworkSampleSize(960, 1600))
        assertEquals(32, artworkSampleSize(16000, 100))
    }

    @Test fun optionalCoverCannotFailTheSong() {
        assertNull(optionalArtwork<String> { throw ArithmeticException("sample size") })
        assertNull(optionalArtwork<String> { throw java.io.IOException() })
        assertEquals("ok", optionalArtwork { "ok" })
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            optionalArtwork<String> { throw java.util.concurrent.CancellationException() }
        }
        assertEquals(Problem.LIMIT, assertThrows(Failure::class.java) {
            optionalArtwork<String> { throw Failure(Problem.LIMIT) }
        }.problem)
    }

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
        copyMedia(file, {}, 0) { headers ->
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
    @Test fun boundedRequestsUseExactOffsetsAndShortFinalBlock() {
        val bytes = "abcdefghijk"
        val requests = mutableListOf<String>()
        val progress = mutableListOf<Int>()
        copyMedia(file, { progress += it }, 3) { h ->
            val start = 3 * requests.size
            val end = minOf(start + 2, bytes.lastIndex)
            requests += h.getValue("Range").single()
            if (start == 0) assertNull(h["If-Range"]) else assertEquals(listOf("\"original\""), h["If-Range"])
            reply(bytes.substring(start, end + 1), (end + 1 - start).toLong(), range = "bytes $start-$end/11")
        }
        assertEquals(listOf("bytes=0-2","bytes=3-5","bytes=6-8","bytes=9-10"), requests)
        assertEquals(bytes, file.readText())
        assertEquals(listOf(27,54,81,100), progress)
    }
    @Test fun retryKeepsOnlyVerifiedPrefix() {
        var calls = 0
        copyMedia(file, {}, 4) { h ->
            when (++calls) {
                1 -> reply("ab", 4, range = "bytes 0-3/6")
                2 -> throw java.net.SocketTimeoutException()
                else -> {
                    assertEquals(listOf("bytes=2-5"), h["Range"])
                    reply("cdef", 4, range = "bytes 2-5/6")
                }
            }
        }
        assertEquals(3, calls)
        assertEquals("abcdef", file.readText())
    }
    @Test fun unsupportedRangesAndWeakValidatorsFallBackToSingleBody() {
        for (first in listOf(reply("abc", 3, "W/\"weak\"", "bytes 0-2/6"),
            reply("", 0).newBuilder().code(416).build())) {
            var calls = 0
            copyMedia(file, {}, 3) { h ->
                if (++calls == 1) first else {
                    assertTrue(h.isEmpty())
                    reply("uvwxyz", 6)
                }
            }
            assertEquals(2, calls)
            assertEquals("uvwxyz", file.readText())
        }
    }
    @Test fun invalidRangeOrResourceCannotBeAppended() {
        val second = reply("def", 3, range = "bytes 3-5/6")
        val other = Request.Builder().url("https://example.invalid/other").build()
        for (bad in listOf(second.newBuilder().request(other).build(),
            reply("def", 3, range = "bytes 3-5/7"),
            reply("def", 3, range = "bytes 2-4/6"),
            reply("def", 3, "\"changed\"", "bytes 3-5/6"),
            reply("de", 2, range = "bytes 3-4/6"))) {
            var calls = 0
            assertThrows(Failure::class.java) {
                copyMedia(file, {}, 3) {
                    if (++calls == 1) reply("abc", 3, range = "bytes 0-2/6") else bad
                }
            }
            assertEquals("abc", file.readText())
        }
    }
    @Test fun rangeIgnoredMidTransferReplacesPrefix() {
        var calls = 0
        copyMedia(file, {}, 3) {
            if (++calls == 1) reply("abc", 3, range = "bytes 0-2/6") else reply("new file", 8)
        }
        assertEquals("new file", file.readText())
    }
    @Test fun httpCooldown() {
        fun wait(value: String): Long? = reply("", 0).newBuilder().code(429)
            .header("Date", "Wed, 21 Oct 2015 07:28:00 GMT")
            .header("Retry-After", value).build().use { it.throttleFailure().retryAfterMs }
        assertEquals(45000L, wait("45"))
        assertEquals(120000L, wait("Wed, 21 Oct 2015 07:30:00 GMT"))
        assertEquals(60000L, wait("unknown"))
    }
    @Test fun retryBudgetAndRateLimit() {
        for ((status, count) in listOf(429 to 1, 503 to 3, 403 to 1)) {
            var calls = 0
            val error = assertThrows(Failure::class.java) {
                copyMedia(file, {}) { calls++; reply("", 0).newBuilder().code(status).build() }
            }
            assertEquals(count, calls)
            assertEquals(when (status) {
                429 -> Problem.LIMIT
                503 -> Problem.SERVER
                else -> Problem.UNAVAILABLE
            }, error.problem)
        }
    }
    @Test fun errorsKeepSpecificCausesAndStages() {
        assertEquals(Problem.SAVE, classify(IllegalArgumentException(), Problem.SAVE))
        assertEquals(Problem.SPACE, classify(java.io.IOException("ENOSPC"), Problem.SAVE))
        assertEquals(Problem.LIMIT, classify(Failure(Problem.LIMIT), Problem.NETWORK))
        assertEquals(Problem.NETWORK, classify(java.io.InterruptedIOException()))
        assertEquals(Problem.PREPARE, classify(IllegalStateException(), Problem.PREPARE))
    }
    @Test fun completeFallbackOverwritesPrefix() {
        copyMedia(file, {}, 0) { headers ->
            if (headers.isEmpty()) reply("abc", 6) else reply("new-data", 8, "\"new\"")
        }
        assertEquals("new-data", file.readText())
    }
    @Test fun refuseChangedOrPartialBodies() {
        for (answer in listOf(reply("def", 3, "\"new\"", "bytes 3-5/6"),
            reply("def", 3, range = "bytes 2-4/6"), reply("def", 3, range = "bytes 3-5/7"))) {
            assertThrows(Failure::class.java) {
                copyMedia(file, {}, 0) { if (it.isEmpty()) reply("abc", 6) else answer }
            }
            assertEquals("abc", file.readText())
        }
        var calls = 0
        assertThrows(Failure::class.java) {
            copyMedia(file, {}, 0) { calls++; reply("abc", 6, "W/\"weak\"") }
        }
        assertEquals(1, calls)
    }
    @Test fun cancellationDoesNotRestart() {
        var calls = 0
        val failure = assertThrows(Failure::class.java) {
            copyMedia(file, { throw Failure(Problem.INTERRUPTED) }) { calls++; reply("abc", 6) }
        }
        assertEquals(Problem.INTERRUPTED, failure.problem)
        assertEquals(1, calls)
    }
}

