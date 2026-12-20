// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.*
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException

class LargeImportTest {
    @Test fun paced1200WithManualPriority() = runBlocking {
        var time = 0L
        val policy = ImportRecovery({ time }) { time += it }
        var breaks = 0
        repeat(1200) { n ->
            val before = time
            policy.run({ null }, {}, large = { true }) { }
            val expected = when {
                n == 0 -> 0L
                n % 12 == 0 -> { breaks++; 30000L }
                else -> 2000L
            }
            assertEquals(expected, time - before)
            val done = time
            policy.run({ null }, {}, manual = true) { assertEquals(done, time) }
        }
        assertEquals(99, breaks)
    }

    @Test fun adaptsAndRecovers() {
        val pace = ImportPace()
        pace.slowDown()
        pace.slowDown()
        pace.finished(0, true)
        assertEquals(8000L, pace.waitFor(0)?.first)
        pace.finished(0, true)
        pace.finished(0, true)
        assertEquals(120000L, pace.waitFor(0)?.first)
        repeat(4) { pace.finished(0, true) }
        assertEquals(4000L, pace.waitFor(0)?.first)
        repeat(6) { pace.finished(0, true) }
        assertEquals(2000L, pace.waitFor(0)?.first)
    }

    @Test fun resumesBeyondThreeLimitsAndHonorsLongerDeadline() = runBlocking {
        var time = 0L
        val waits = mutableListOf<Long>()
        val policy = ImportRecovery({ time }) { time += it }
        var calls = 0
        policy.run({ null }, {}, large = { true }, saveCooldown = { waits += it }) {
            if (++calls <= 5) throw Failure(Problem.LIMIT, if (calls == 3) 240000L else 10000L)
        }
        assertEquals(listOf(10000L, 60000L, 240000L, 240000L, 480000L), waits)
        assertEquals(waits.sum(), time)
        assertEquals(6, calls)
        val after = time
        policy.defer(45000)
        policy.defer(1000)
        policy.run({ null }, {}, manual = true) { assertEquals(after + 45000, time) }
    }

    @Test fun temporaryFailuresTakeAnImportOnlyBreak() = runBlocking {
        for (paced in listOf(false, true)) {
            var time = 0L
            val policy = ImportRecovery({ time }) { time += it }
            for (problem in listOf(Problem.UNAVAILABLE, Problem.AUDIO_FORMAT)) {
                try {
                    policy.run({ null }, {}, large = { paced }) { throw Failure(problem) }
                    fail()
                } catch (e: Failure) { assertEquals(problem, e.problem) }
            }
            var attempts = 0
            var first = 0L
            var checkedManual = false
            policy.run({
                if (attempts == 1 && !checkedManual) {
                    assertTrue(policy.onImportBreak())
                    val before = time
                    policy.run({ null }, {}, manual = true) { assertEquals(before, time) }
                    checkedManual = true
                }
                null
            }, {}, large = { paced }) {
                if (++attempts == 1) {
                    first = time
                    throw Failure(Problem.REFUSED)
                }
            }
            assertTrue(checkedManual)
            assertEquals(2, attempts)
            assertEquals(120000L, time - first)
        }
    }

    @Test fun verificationStopsImmediately() = runBlocking {
        var calls = 0
        val policy = ImportRecovery({ 0L }) { fail("Unexpected wait") }
        try {
            policy.run({ null }, {}, large = { true }) {
                calls++
                during(Problem.EXTRACT) { throw SignInConfirmNotBotException("fixture") }
            }
            fail()
        } catch (e: Failure) { assertEquals(Problem.VERIFICATION, e.problem) }
        assertEquals(1, calls)
    }

    @Test fun wakeDoesNotWaitForBatch() = runBlocking {
        fun row(id: String, batch: String?) = Transfer(id = id, root = "tree", video = false,
            title = id, artist = "Fixture", youtube = id, batch = batch)
        val wake = Channel<Unit>(Channel.CONFLATED)
        val waiting = CompletableDeferred<Unit>()
        val manualDone = CompletableDeferred<Unit>()
        var pending: Transfer? = row("first", "csv")
        var manual: Transfer? = null
        withTimeout(3000) {
            launch {
                waiting.await()
                manual = row("manual", null)
                wake.send(Unit)
            }
            drainQueue({ 2 }, { busy ->
                if (busy.isEmpty() && pending != null) pending.also { pending = null }
                else manual.also { manual = null }
            }, wake) {
                if (it.batch == null) manualDone.complete(Unit)
                else { waiting.complete(Unit); manualDone.await() }
            }
        }
        assertTrue(manualDone.isCompleted)
    }
}
