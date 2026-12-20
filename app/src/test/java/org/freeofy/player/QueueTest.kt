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

    @Test fun meteredMobileAndWifiLimits() {
        for (slots in -1..5) {
            assertEquals(1, songLimit(slots, false))
            assertEquals(if (slots in 1..3) slots else 3, songLimit(slots, true))
        }
    }
}
