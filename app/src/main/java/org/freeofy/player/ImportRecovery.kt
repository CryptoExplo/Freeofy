// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.atomic.AtomicLong

internal val importWaits = MutableStateFlow<Map<String, String>>(emptyMap())

// One cooldown for all import workers. Ordinary connection retries belong to
// the affected song, so other slots can keep saving unrelated songs.
internal class ImportRecovery(
    private val now: () -> Long,
    private val sleep: suspend (Long) -> Unit = { delay(it) }
) {
    private val cooldown = AtomicLong()

    suspend fun run(
        networkWait: suspend () -> String?,
        waiting: (String?) -> Unit,
        attempt: suspend () -> Unit
    ) {
        var retries = 0
        var throttles = 0
        var retryAt = 0L
        while (true) {
            // The callback also checks pause and cancellation during every wait.
            val offline = networkWait()
            val time = now()
            val remaining = cooldown.get() - time
            when {
                offline != null -> {
                    waiting(offline)
                    sleep(2000)
                }
                remaining > 0 -> {
                    val seconds = (remaining - 1) / 1000 + 1
                    waiting("Server cooldown · continuing automatically in ${seconds}s")
                    sleep(minOf(remaining, 1000))
                }
                retryAt > time -> {
                    waiting("Connection interrupted · retrying automatically ($retries/2)")
                    sleep(minOf(retryAt - time, 1000))
                }
                else -> {
                    waiting(null)
                    try {
                        attempt()
                        return
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val problem = classify(e, Problem.INTERNAL)
                        val interval = generateSequence<Throwable>(e) { it.cause }.take(12)
                            .firstNotNullOfOrNull { (it as? Failure)?.retryAfterMs }
                        if (interval != null && problem in setOf(Problem.LIMIT, Problem.SERVER)) {
                            val timeNow = now()
                            val until = timeNow + minOf(interval, Long.MAX_VALUE - timeNow)
                            cooldown.updateAndGet { maxOf(it, until) }
                            if (++throttles > 3) throw Failure(Problem.LIMIT)
                        } else {
                            if (problem != Problem.NETWORK && problem != Problem.SERVER) throw e
                            if (networkWait() != null) continue
                            if (retries >= 2) throw e
                            retryAt = now() + if (retries++ == 0) 2000 else 8000
                        }
                    }
                }
            }
        }
    }
}
