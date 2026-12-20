// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import okhttp3.HttpUrl
import okhttp3.Response
import java.io.*
import java.net.SocketTimeoutException

// A bounded GET is also the first data request. No HEAD, preallocation or parallel
// connections per song. A 200 always replaces the file, including after If-Range.
internal const val MEDIA_BLOCK = 512 * 1024L

// Only explicit HTTP throttling is eligible for automatic cooldown. An
// extractor challenge has no retry interval and still requires user action.
internal fun Response.throttleFailure(now: Long = System.currentTimeMillis()): Failure {
    val seconds = header("Retry-After")?.trim()?.toLongOrNull()
    val delay = seconds?.takeIf { it >= 0 }?.coerceAtMost(Long.MAX_VALUE / 1000)?.times(1000)
        ?: headers.getDate("Retry-After")?.let { it.time - (headers.getDate("Date")?.time ?: now) }
        ?: 60_000L
    return Failure(if (code == 429) Problem.LIMIT else Problem.SERVER, delay.coerceAtLeast(1000L))
}

private fun Response.validator(): String? =
    header("ETag")?.takeIf { it.length > 2 && it.startsWith('"') && it.endsWith('"') }
        ?: header("Last-Modified")?.takeIf {
            val modified = headers.getDate("Last-Modified")?.time
            val date = headers.getDate("Date")?.time
            modified != null && date != null && date - modified >= 60_000L
        }

private fun IOException.canRetryRead() =
    this !is Failure && (this !is InterruptedIOException || this is SocketTimeoutException)

internal fun copyMedia(dest: File, report: (Int) -> Unit, blockSize: Long = MEDIA_BLOCK,
                       fetch: (Map<String, List<String>>) -> Response) {
    var size = -1L
    var offset = 0L
    var identity: String? = null
    var resolved: HttpUrl? = null
    var bounded = blockSize > 0
    var retries = 0
    val buf = ByteArray(128 * 1024)
    fun progress() = report(if (size > 0) (offset * 100 / size).toInt() else 0)
    fun retry() {
        if (++retries > 2) throw Failure(Problem.NETWORK)
        progress() // also checks cancellation and Wi-Fi before the next request
    }
    while (true) {
        val end = if (bounded) minOf(offset + blockSize, if (size > 0) size else Long.MAX_VALUE) - 1 else null
        val headers = buildMap {
            if (bounded || offset > 0) put("Range", listOf("bytes=$offset-${end ?: ""}"))
            if (offset > 0) put("If-Range", listOf(requireNotNull(identity)))
        }
        val response = try { fetch(headers) } catch (e: IOException) {
            if (!e.canRetryRead()) throw e
            retry()
            continue
        }
        response.use {
            val length = it.body.contentLength()
            when (it.code) {
                403 -> throw Failure(Problem.REFUSED)
                429 -> throw it.throttleFailure()
                408, 500, 502, 503, 504 -> {
                    if (it.header("Retry-After") != null) throw it.throttleFailure()
                    if (retries >= 2) throw Failure(Problem.SERVER)
                    retry()
                    return@use
                }
                416 -> {
                    if (!bounded) throw Failure(Problem.NETWORK)
                    bounded = false
                    offset = 0
                    return@use
                }
                200 -> {
                    bounded = false
                    offset = 0
                    size = length
                    identity = it.validator()
                    resolved = it.request.url
                }
                206 -> {
                    val range = it.header("Content-Range")
                    val total = range?.substringAfterLast('/')?.toLongOrNull() ?: throw Failure(Problem.NETWORK)
                    val expectedEnd = minOf(end ?: (total - 1), total - 1)
                    if (total <= offset || expectedEnd < offset || length != expectedEnd - offset + 1 ||
                        range != "bytes $offset-$expectedEnd/$total") throw Failure(Problem.NETWORK)
                    if (offset == 0L) {
                        size = total
                        identity = it.validator()
                        resolved = it.request.url
                        if (length < size && identity == null) {
                            // Cannot safely join this server's pieces. Request a whole file once.
                            bounded = false
                            return@use
                        }
                    } else if (size != total || identity != it.validator() || resolved != it.request.url) {
                        throw Failure(Problem.NETWORK)
                    }
                }
                else -> throw Failure(Problem.UNAVAILABLE)
            }
            if (it.body.contentType()?.type in setOf("text", "image") ||
                it.body.contentType()?.subtype == "json") throw Failure(Problem.UNAVAILABLE)
            if (size > 0 && size > (dest.parentFile!!.usableSpace + offset - 8388608L) / 2)
                throw Failure(Problem.SPACE)
            if (offset > 0 && dest.length() != offset) throw Failure(Problem.INTERRUPTED)
            val input = it.body.byteStream()
            val start = offset
            var interrupted = false
            FileOutputStream(dest, offset > 0).buffered(buf.size).use { output ->
                while (true) {
                    val n = try { input.read(buf) } catch (e: IOException) {
                        if (!e.canRetryRead()) throw e
                        interrupted = true
                        break
                    }
                    if (n == -1) break
                    if (length >= 0 && n > length - (offset - start)) throw Failure(Problem.NETWORK)
                    if (size < 0 && offset % 8388608 < n && dest.parentFile!!.usableSpace < 16777216)
                        throw Failure(Problem.SPACE)
                    output.write(buf, 0, n)
                    offset += n
                    progress()
                }
            }
            if (interrupted || (length >= 0 && offset - start != length)) {
                if (offset > 0 && (identity == null || size < 0 || offset >= size)) throw Failure(Problem.NETWORK)
                retry()
            } else if (offset == 0L) throw Failure(Problem.NETWORK)
            else if (size < 0 || offset == size) return
        }
    }
}
