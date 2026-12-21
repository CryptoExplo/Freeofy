// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.atomic.AtomicLong

internal val importWaits = MutableStateFlow<Map<String, String>>(emptyMap())

internal const val LARGE_IMPORT_SIZE = 100

// The reason is persisted by older versions too. Keep it stable across upgrades.
internal val Transfer.needsVerification: Boolean
    get() = state == "Paused" && reason == Problem.VERIFICATION.label

internal fun defaultLargeMode(preference: Boolean?, queued: Int) =
    preference ?: (queued >= LARGE_IMPORT_SIZE)

// Only large imports use this pacing. It spaces song starts without slowing
// the media transfer itself. A run of successful saves gradually restores speed.
internal class ImportPace {
    private var pressure = 0
    private var successes = 0
    private var count = 0
    private var nextAt = 0L
    private var batchBreak = false

    @Synchronized fun slowDown() {
        pressure = minOf(3, pressure + 1)
        successes = 0
    }

    @Synchronized fun finished(now: Long, success: Boolean) {
        if (success && ++successes >= 6) {
            pressure = maxOf(0, pressure - 1)
            successes = 0
        } else if (!success) successes = 0
        batchBreak = ++count >= maxOf(3, 12 shr pressure)
        if (batchBreak) count = 0
        nextAt = now + ((if (batchBreak) 30_000L else 2_000L) shl pressure)
    }

    @Synchronized fun waitFor(now: Long): Pair<Long, String>? {
        val left = nextAt - now
        if (left <= 0) return null
        val label = if (batchBreak) "Batch break" else "Next song"
        return left to "$label · continuing automatically in ${(left - 1) / 1000 + 1}s"
    }
}

internal class ImportRecovery(
    private val now: () -> Long,
    private val sleep: suspend (Long) -> Unit = { delay(it) }
) {
    private val cooldown = AtomicLong()
    private val pace = ImportPace()
    private var misses = 0
    private var breaks = 0
    @Volatile private var resumeImportsAt = 0L

    // Several different matches failing in succession can be temporary even
    // without a Retry-After header. Keep this local wait separate from server
    // deadlines so it never holds up a manual save.
    @Synchronized private fun recordImport(problem: Problem?): Boolean {
        if (problem == null) {
            misses = 0
            breaks = 0
            resumeImportsAt = 0L
            return false
        }
        if (problem !in setOf(Problem.UNAVAILABLE, Problem.REFUSED, Problem.AUDIO_FORMAT, Problem.FORMAT)) {
            misses = 0
            return false
        }
        if (resumeImportsAt > now() || ++misses < 3) return false
        misses = 0
        resumeImportsAt = now() + (120_000L shl breaks)
        breaks = minOf(2, breaks + 1)
        return true
    }

    fun defer(interval: Long) {
        val current = now()
        val until = current + interval.coerceIn(0L, Long.MAX_VALUE - current)
        cooldown.updateAndGet { maxOf(it, until) }
    }

    fun onImportBreak() = resumeImportsAt > now()

    fun remaining() = (cooldown.get() - now()).coerceAtLeast(0)

    suspend fun run(
        networkWait: suspend () -> String?,
        waiting: (String?) -> Unit,
        large: () -> Boolean = { false },
        manual: Boolean = false,
        saveCooldown: suspend (Long) -> Unit = {},
        attempt: suspend () -> Unit
    ) {
        var retries = 0
        var throttles = 0
        var retriedAfterBreak = false
        var retryAt = 0L
        while (true) {
            val offline = networkWait()
            val time = now()
            val remaining = remaining()
            val paced = !manual && large()
            val importWait = if (manual) 0L else resumeImportsAt - time
            val gap = if (paced) pace.waitFor(time) else null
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
                importWait > 0 -> {
                    waiting("Several songs unavailable · retrying automatically in ${(importWait - 1) / 1000 + 1}s")
                    sleep(minOf(importWait, 1000))
                }
                gap != null -> {
                    waiting(gap.second)
                    sleep(minOf(gap.first, 1000))
                }
                retryAt > time -> {
                    waiting("Connection interrupted · retrying automatically ($retries/2)")
                    sleep(minOf(retryAt - time, 1000))
                }
                else -> {
                    waiting(null)
                    try {
                        attempt()
                        if (!manual) recordImport(null)
                        if (paced) pace.finished(now(), true)
                        return
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val problem = classify(e, Problem.INTERNAL)
                        val interval = generateSequence<Throwable>(e) { it.cause }.take(12)
                            .firstNotNullOfOrNull { (it as? Failure)?.retryAfterMs }
                        if (interval != null && problem in setOf(Problem.LIMIT, Problem.SERVER)) {
                            // A provider deadline takes precedence over any local schedule.
                            // In large mode continue with increasingly sparse attempts.
                            val backoff = if (paced && throttles > 0)
                                minOf(1_800_000L, 60_000L shl minOf(5, throttles - 1)) else 0L
                            defer(maxOf(interval, backoff))
                            saveCooldown(remaining())
                            if (paced) pace.slowDown()
                            throttles++
                            if (!paced && throttles > 3) throw Failure(Problem.LIMIT)
                        } else {
                            if (!manual && !retriedAfterBreak && recordImport(problem)) {
                                retriedAfterBreak = true
                                continue
                            }
                            if (manual || problem !in setOf(Problem.NETWORK, Problem.SERVER)) {
                                if (paced && problem != Problem.INTERRUPTED) pace.finished(now(), false)
                                throw e
                            }
                            if (networkWait() != null) continue
                            if (paced) pace.slowDown()
                            if (retries >= 2) {
                                if (paced) pace.finished(now(), false)
                                throw e
                            }
                            retryAt = now() + if (retries++ == 0) 2000 else 8000
                        }
                    }
                }
            }
        }
    }
}
