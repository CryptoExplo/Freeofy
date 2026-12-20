// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.selects.select

internal const val MAX_SONGS = 3
internal fun songLimit(preferred: Int, unmeteredWifi: Boolean): Int =
    if (unmeteredWifi) preferred.takeIf { it in 1..MAX_SONGS } ?: MAX_SONGS else 1

// Keep high-frequency percentages out of the persistent queue. Room records all state
// transitions and the publication journal. Restarted transfers begin at zero.
internal val transferProgress = MutableStateFlow<Map<String,Int>>(emptyMap())

// A coordinator owns the list of in-flight jobs, so a retry cannot reuse an open scratch
// directory. Refill each free slot immediately instead of waiting for the slowest song.
internal suspend fun drainQueue(
    limit: suspend () -> Int,
    claim: (List<Transfer>) -> Transfer?,
    wake: ReceiveChannel<Unit>? = null,
    work: suspend (Transfer) -> Unit
) = coroutineScope {
    val active = linkedMapOf<Transfer,Deferred<Unit>>()
    while (isActive) {
        val capacity = limit().coerceIn(1, MAX_SONGS)
        while (active.size < capacity) {
            val first = active.keys.firstOrNull()
            if (active.keys.any { it.batch == null || it.video }) break
            val next = claim(active.keys.toList()) ?: break
            check(first == null || next.batch == null || (next.batch == first.batch && !next.video))
            active[next] = async { work(next) }
        }
        if (active.isEmpty()) break
        // New manual requests can arrive during a long import break.
        select<Unit> {
            active.values.forEach { task -> task.onAwait { } }
            wake?.onReceive { }
        }
        active.entries.removeAll { it.value.isCompleted }
    }
}
