// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.schabi.newpipe.extractor.*
import org.schabi.newpipe.extractor.downloader.*
import org.schabi.newpipe.extractor.stream.*
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.exceptions.*
import java.io.*
import java.net.*
import java.util.concurrent.TimeUnit

data class Hit(val id: String, val title: String, val artist: String, val seconds: Long, val image: String?)
data class Sources(val hit: Hit, val audio: List<String>, val combined: List<String>, val picture: List<String>)
enum class Problem(val label: String) {
    LINK("Use an HTTPS YouTube video link."), PRIVATE("This video is private."),
    AGE("This video has an age restriction."), REGION("This video is blocked in your region."),
    LIVE("Live streams are unavailable."), UNAVAILABLE("This video is unavailable."),
    EXTRACT("YouTube could not be read. The extractor may need an update."),
    LIMIT("YouTube is limiting requests. Wait before retrying."), NETWORK("Check your internet connection."),
    FORMAT("No compatible AAC / H.264 stream."), SPACE("Free up storage, then retry."),
    FOLDER("Reselect your library folder."), INTERRUPTED("Transfer stopped."), NO_RESULT("No video results.")
}
class Failure(val problem: Problem) : IOException(problem.name)
fun classify(error: Throwable): Problem {
    for (cause in generateSequence(error) { it.cause }.take(12)) {
        when (cause) {
            is Failure -> return cause.problem
            is ReCaptchaException -> return Problem.LIMIT
            is SecurityException -> return Problem.FOLDER
            is UnknownHostException, is SocketTimeoutException, is SocketException, is EOFException -> return Problem.NETWORK
        }
        when (cause.javaClass.simpleName) {
            "PrivateContentException" -> return Problem.PRIVATE
            "AgeRestrictedContentException" -> return Problem.AGE
            "GeographicRestrictionException" -> return Problem.REGION
            "ContentNotAvailableException", "PaidContentException" -> return Problem.UNAVAILABLE
        }
        if (cause.message?.contains("ENOSPC") == true) return Problem.SPACE
    }
    return Problem.EXTRACT
}

fun youtubeId(raw: String): String? = runCatching {
    val uri = URI(raw.trim())
    require(uri.scheme.equals("https", true) && uri.port in listOf(-1, 443) && uri.userInfo == null)
    val parts = uri.rawPath.trim('/').split('/')
    val id = when (uri.host.lowercase()) {
        "youtu.be" -> parts.single()
        "www.youtube.com", "youtube.com", "m.youtube.com", "music.youtube.com" -> when {
            parts == listOf("watch") -> uri.rawQuery.split("&").single { it.startsWith("v=") }.substring(2)
            parts.size == 2 && parts.first() in listOf("shorts", "embed", "live") -> parts[1]
            else -> null
        }
        else -> null
    }
    id?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
}.getOrNull()

fun permittedHost(host: String) = listOf("youtube.com", "googlevideo.com", "ytimg.com", "youtu.be",
    "youtube-nocookie.com").any { host == it || host.endsWith(".$it") } || host == "youtubei.googleapis.com"

fun publicIp(ip: InetAddress): Boolean {
    if (ip.isAnyLocalAddress || ip.isLoopbackAddress || ip.isSiteLocalAddress ||
        ip.isLinkLocalAddress || ip.isMulticastAddress) return false
    val bytes = ip.address.map { it.toInt() and 255 }
    if (bytes.size == 16) return bytes[0] in 32..63
    return bytes[0] in 1..223 && !(bytes[0] == 100 && bytes[1] in 64..127) &&
        !(bytes[0] == 198 && bytes[1] in 18..19)
}

internal fun exactRange(offset: Long, total: Long, length: Long, header: String?): Boolean =
    offset >= 0 && offset < total && length == total - offset && header == "bytes $offset-${total - 1}/$total"

interface Provider {
    fun search(phrase: String): List<Hit>
    fun resolve(id: String): Sources
    fun resolveAudio(id: String): Sources = resolve(id)
    fun transfer(url: String, dest: File, report: (Int) -> Unit)
}

object Youtube : Downloader(), Provider {
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                Dns.SYSTEM.lookup(hostname).filter(::publicIp).ifEmpty { throw UnknownHostException() }
        }).build()

    init { NewPipe.init(this) }

    // NewPipe caches this value globally. Initialize it once before concurrent
    // searches and player requests, each of which uses its own extractor.
    private val webVersion by lazy { YoutubeParsingHelper.getClientVersion() }
    private val playerLock = Any()
    private val artworkClient = client.newBuilder().callTimeout(5, TimeUnit.SECONDS).build()

    private fun request(url: String, method: String = "GET", data: ByteArray? = null,
                        headers: Map<String, List<String>> = emptyMap(),
                        http: OkHttpClient = client): okhttp3.Response {
        var target = url.toHttpUrl()
        repeat(6) {
            if (!target.isHttps || !permittedHost(target.host) || target.port != 443 ||
                target.username.isNotEmpty() || target.password.isNotEmpty()) throw Failure(Problem.LINK)
            val builder = okhttp3.Request.Builder().url(target)
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0")
            headers.forEach { (key, values) ->
                if (key.lowercase() !in listOf("host", "connection", "accept-encoding", "content-length")) {
                    builder.removeHeader(key)
                    values.forEach { value -> builder.addHeader(key, value) }
                }
            }
            val response = http.newCall(builder.method(method, data?.toRequestBody()).build()).execute()
            if (response.code == 429) {
                response.close()
                throw Failure(Problem.LIMIT)
            }
            if (!response.isRedirect) return response
            response.close()
            val next = response.header("Location")?.let(target::resolve) ?: throw Failure(Problem.LINK)
            if (target.host != next.host && (data != null || headers.keys.any { key ->
                    key.equals("Cookie", true) || key.equals("Authorization", true)
                })) throw Failure(Problem.LINK)
            target = next
        }
        throw Failure(Problem.LINK)
    }

    override fun execute(request: Request): Response =
        request(request.url(), request.httpMethod(), request.dataToSend(), request.headers()).use {
            val body = it.body.byteStream().readNBytesCompat(16 * 1024 * 1024).toString(Charsets.UTF_8)
            Response(it.code, it.message, it.headers.toMultimap(), body, it.request.url.toString())
        }

    fun image(url: String) = request(url, http = artworkClient).use {
        require(it.isSuccessful)
        it.body.byteStream().readNBytesCompat(3 * 1024 * 1024)
    }

    override fun search(phrase: String): List<Hit> {
        webVersion
        val search = ServiceList.YouTube.getSearchExtractor(phrase)
        search.fetchPage()
        return search.initialPage.items.filterIsInstance<StreamInfoItem>().mapNotNull { item ->
            val id = youtubeId(item.url) ?: return@mapNotNull null
            Hit(id, item.name, item.uploaderName.orEmpty(), item.duration, item.thumbnails.lastOrNull()?.url)
        }
    }

    override fun resolve(id: String) = resolve(id, audioOnly = false)
    override fun resolveAudio(id: String) = resolve(id, audioOnly = true)

    private fun resolve(id: String, audioOnly: Boolean): Sources {
        require(id.matches(Regex("[A-Za-z0-9_-]{11}")))
        webVersion
        val stream = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$id")
        stream.fetchPage()
        if (stream.streamType != StreamType.VIDEO_STREAM) throw Failure(Problem.LIVE)
        val hit = Hit(id, stream.name, stream.uploaderName, stream.length, stream.thumbnails.lastOrNull()?.url)
        fun Stream.direct() = isUrl && deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        fun video(list: List<VideoStream>) = list.filter { it.direct() && it.format == MediaFormat.MPEG_4 &&
            (it.codec.isNullOrEmpty() || it.codec.startsWith("avc") || it.itag in listOf(18, 22, 134, 135, 136, 137)) }
            .sortedByDescending { it.height.coerceAtMost(1080) }.map { it.content }
        // Only stream URL extraction uses NewPipe's shared player cache. Avoid
        // preparing video URLs for songs unless combined media is the only option.
        return synchronized(playerLock) {
            val audio = stream.audioStreams.filter { it.direct() && it.format == MediaFormat.M4A }
                .sortedByDescending { it.averageBitrate }.map { it.content }
            val combined = if (!audioOnly || audio.isEmpty()) video(stream.videoStreams) else emptyList()
            Sources(hit, audio, combined, if (audioOnly) emptyList() else video(stream.videoOnlyStreams))
        }
    }

    // Resume only an interrupted read, never a pause, cancellation, 429 or failed write.
    // The same resource must be returned with a strong validator and an exact byte range.
    override fun transfer(url: String, dest: File, report: (Int) -> Unit) {
        timed("network", dest) { copyStream(dest, report) { headers -> request(url, headers = headers) } }
    }

    internal fun copyStream(dest: File, report: (Int) -> Unit,
                            fetch: (Map<String,List<String>>) -> okhttp3.Response) {
        var size = -1L
        var offset = 0L
        var identity: String? = null
        var resolved: okhttp3.HttpUrl? = null
        var restarts = 0
        val buf = ByteArray(128 * 1024)
        while (true) {
            val headers = if (offset == 0L) emptyMap() else mapOf(
                "Range" to listOf("bytes=$offset-"), "If-Range" to listOf(requireNotNull(identity)))
            fetch(headers).use { response ->
                if (response.code != 200 && response.code != 206) throw Failure(Problem.UNAVAILABLE)
                val length = response.body.contentLength()
                val validator = response.header("ETag")?.takeIf { it.length > 2 && it.startsWith('"') && it.endsWith('"') }
                    ?: response.header("Last-Modified")?.takeIf {
                        val modified = response.headers.getDate("Last-Modified")?.time
                        val date = response.headers.getDate("Date")?.time
                        modified != null && date != null && date - modified >= 60000L
                    }
                if (offset > 0 && response.code == 206) {
                    if (resolved != response.request.url || identity != validator ||
                        !exactRange(offset, size, length, response.header("Content-Range")))
                        throw Failure(Problem.NETWORK)
                } else {
                    // A server ignoring If-Range returns a complete 200. Discard the old prefix.
                    if (response.code == 206 && !exactRange(0, length, length, response.header("Content-Range")))
                        throw Failure(Problem.NETWORK)
                    offset = 0
                    size = length
                    identity = validator
                    resolved = response.request.url
                }
                if (size > 0 && size > (dest.parentFile!!.usableSpace + offset - 8388608L) / 2)
                    throw Failure(Problem.SPACE)
                if (offset > 0 && dest.length() != offset) throw Failure(Problem.INTERRUPTED)
                val input = response.body.byteStream()
                FileOutputStream(dest, offset > 0).buffered().use { output ->
                    while (true) {
                        val n = try { input.read(buf) } catch (e: IOException) {
                            if (e is java.io.InterruptedIOException && e !is SocketTimeoutException) throw e
                            if (offset !in 1 until size) throw Failure(Problem.NETWORK)
                            break
                        }
                        if (n == -1) break
                        if (size >= 0 && n > size - offset) throw Failure(Problem.NETWORK)
                        if (size < 0 && offset % 8388608 < n && dest.parentFile!!.usableSpace < 16777216)
                            throw Failure(Problem.SPACE)
                        output.write(buf, 0, n)
                        offset += n
                        report(if (size > 0) (offset * 100 / size).toInt() else 0)
                    }
                }
            }
            if (offset > 0 && (size < 0 || offset == size)) break
            if (offset == 0L || identity == null || ++restarts > 2) throw Failure(Problem.NETWORK)
            report((offset * 100 / size).toInt())
        }
    }
}
