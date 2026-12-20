// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.system.measureTimeMillis

class QueueTest {
    private fun song(i: Int, batch: String? = "csv", video: Boolean = false) =
        Transfer(id = "$i", root = "tree", video = video, youtube = null, title = "$i",
            artist = "fixture", batch = batch, target = "target-$i")

    @Test fun boundedImport801() = runBlocking {
        for (slots in listOf(1, 3)) {
            val source = ArrayDeque((1..801).map { song(it) })
            var running = 0
            var peak = 0
            val completed = mutableSetOf<String>()
            val ms = measureTimeMillis {
                drainQueue({ slots }, { source.removeFirstOrNull() }) { job ->
                    peak = maxOf(peak, ++running)
                    delay(6)
                    assertTrue(completed.add(job.id))
                    running--
                }
            }
            assertEquals(801, completed.size)
            assertEquals(slots, peak)
            assertEquals(0, running)
            println("801 simulated songs, delay=6ms each, slots=$slots, peak=$peak, elapsed=${ms}ms")
        }
    }

    @Test fun refillBeforeSlowJobAndKeepStandaloneExclusive() = runBlocking {
        val source = ArrayDeque(listOf(song(0, null), song(1, "video", true)) + (2..5).map { song(it) })
        val slow = CompletableDeferred<Unit>()
        val completed = mutableListOf<String>()
        withTimeout(5000) {
            drainQueue({ 3 }, { busy ->
                assertTrue(busy.none { it.batch == null || it.video })
                source.removeFirstOrNull()
            }) { job ->
                if (job.id == "2") slow.await()
                completed += job.id
                if (job.id == "5") slow.complete(Unit)
            }
        }
        assertEquals(listOf("0","1"), completed.take(2))
        assertEquals("2", completed.last())
        assertEquals(6, completed.size)
    }

    @Test fun continuousImport1200() = runBlocking {
        for (slots in listOf(1, 3)) {
            val pending = ArrayDeque((1..1200).map { song(it) })
            var clock = 0L
            val recovery = ImportRecovery({ clock }) { clock += it; yield() }
            val completed = mutableSetOf<Int>()
            val failed = mutableListOf<Int>()
            var offline = 3
            var retries = 0
            drainQueue({ slots }, { pending.removeFirstOrNull() }) { row ->
                val n = row.id.toInt()
                var count = 0
                try {
                    recovery.run({ if (n == 101 && offline-- > 0) "Wi-Fi" else null }, {}) {
                        yield()
                        count++
                        if (n == 611 || (n % 10 == 0 && count == 1)) throw Failure(Problem.NETWORK)
                        if (n % 97 == 0 && count == 1) throw Failure(Problem.LIMIT, 60_000)
                        assertTrue(completed.add(n))
                    }
                } catch (e: Failure) {
                    assertEquals(Problem.NETWORK, e.problem)
                    failed += n
                }
                retries += count - 1
            }
            assertEquals(listOf(611), failed)
            assertEquals(1199, completed.size)
            assertTrue(1200 in completed)
            assertTrue(offline < 0)
            assertEquals(120 + 12 - 1 + 2, retries)
        }
    }

    @Test fun cooldownSharedAndPauseHonored() = runBlocking {
        var clock = 0L
        val recovery = ImportRecovery({ clock }) { clock += it }
        var calls = 0
        try {
            recovery.run({ if (clock >= 1000) throw Failure(Problem.INTERRUPTED) else null }, {}) {
                calls++
                during(Problem.SEARCH) { throw java.io.IOException(Failure(Problem.LIMIT, 5000)) }
            }
            fail("Paused while waiting")
        } catch (e: Failure) { assertEquals(Problem.INTERRUPTED, e.problem) }
        assertEquals(1, calls)
        recovery.run({ null }, {}) { assertEquals(5000L, clock) }
        for (problem in listOf(Problem.FOLDER, Problem.SPACE, Problem.LIMIT, Problem.PRIVATE, Problem.SAVE)) {
            var attempts = 0
            try {
                recovery.run({ null }, {}) { attempts++; throw Failure(problem) }
                fail()
            } catch (e: Failure) { assertEquals(problem, e.problem) }
            assertEquals(1, attempts)
        }
    }

    @Test fun meteredMobileAndWifiLimits() {
        for (slots in -1..5) {
            assertEquals(1, songLimit(slots, false))
            assertEquals(if (slots in 1..3) slots else 3, songLimit(slots, true))
        }
    }
}
