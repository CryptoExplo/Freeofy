// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import java.io.File

fun phase(n: Int) = when (n) {
    0 -> "Resolving"
    in 1..74 -> "Downloading"
    in 75..94 -> "Preparing"
    else -> "Verifying"
}

// Only fixed stage labels and numeric measurements go to local debug logcat.
inline fun <T> timed(stage: String, file: File? = null, block: () -> T): T {
    if (!BuildConfig.DEBUG) return block()
    val start = System.nanoTime()
    val result = block()
    val nanos = (System.nanoTime() - start).coerceAtLeast(1)
    val size = file?.length() ?: 0L
    val line = "$stage ms=${nanos / 1_000_000} bytes=$size KiBps=${(size * 976562.5 / nanos).toLong()}"
    if (android.os.Build.VERSION.SDK_INT > 0) android.util.Log.d("FreeofyTiming", line)
    else println(line)
    return result
}
