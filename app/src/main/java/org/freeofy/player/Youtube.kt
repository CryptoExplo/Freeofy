// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.schabi.newpipe.extractor.*
import org.schabi.newpipe.extractor.downloader.*
import org.schabi.newpipe.extractor.stream.*
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor
import org.schabi.newpipe.extractor.exceptions.*
import java.io.*
import java.net.*
import java.util.concurrent.TimeUnit

data class Hit(val id: String, val title: String, val artist: String, val seconds: Long, val image: String?)
data class Sources(val hit: Hit, val audio: List<String>, val combined: List<String>, val picture: List<String>,
                   val webm: List<String> = emptyList())
enum class Problem(val label: String) {
    LINK("Use an HTTPS YouTube video or playlist link."), PRIVATE("This video is private."),
    PLAYLIST("Couldn’t read this playlist. Try a public YouTube playlist or album link."),
    TOO_LONG("This playlist is too large. Choose an album with up to 500 songs."),
    AGE("This video has an age restriction."), REGION("This video is blocked in your region."),
    LIVE("Live streams are unavailable."), UNAVAILABLE("This video is unavailable."),
    REFUSED("YouTube declined the media request (403). Try again later."),
    EXTRACT("Could not read the video details from YouTube. Retry or choose another result."),
    SEARCH("Could not read the search results. Retry or find the song manually."),
    INTERNAL("Freeofy could not finish processing this download. Retry the item."),
    SERVER("The media server is temporarily unavailable. Retry later."),
    PREPARE("Could not prepare the media file. Retry or choose another result."),
    CREATE("The library folder could not create a new file. Check folder access."),
    WRITE("Writing the audio or video file failed. Check the selected storage location."),
    VERIFY("The saved file could not be read back or its contents changed. Retry the download."),
    INDEX("The file could not be added to the library database. Retry the download."),
    SAVE("Could not finish saving this file. Retry the download."),
    VERIFICATION("YouTube requires sign-in or human verification. Automatic retries have stopped."),
    LIMIT("YouTube is temporarily limiting requests. Wait before retrying."), NETWORK("Check your internet connection."),
    AUDIO_FORMAT("This result has no playable AAC or WebM audio. Choose another match."),
    FORMAT("No compatible AAC / H.264 stream."), SPACE("Free up storage, then retry."),
    FOLDER("Reselect your library folder."), INTERRUPTED("Transfer stopped."), NO_RESULT("No video results.")
}
class Failure(val problem: Problem, val retryAfterMs: Long? = null) : IOException(problem.name)
fun classify(error: Throwable, fallback: Problem = Problem.EXTRACT): Problem {
    for (cause in generateSequence(error) { it.cause }.take(12)) {
        when (cause) {
            is Failure -> return cause.problem
            is ReCaptchaException, is SignInConfirmNotBotException -> return Problem.VERIFICATION
            is SecurityException -> return Problem.FOLDER
            is UnknownHostException, is InterruptedIOException, is SocketException, is EOFException, is javax.net.ssl.SSLException, is ProtocolException -> return Problem.NETWORK
        }
        when (cause.javaClass.simpleName) {
            "PrivateContentException" -> return Problem.PRIVATE
            "AgeRestrictedContentException" -> return Problem.AGE
            "GeographicRestrictionException" -> return Problem.REGION
            "ContentNotAvailableException", "PaidContentException" -> return Problem.UNAVAILABLE
        }
        if (cause.message?.contains("ENOSPC") == true) return Problem.SPACE
    }
    return fallback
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

interface Provider {
    fun playlists(phrase: String): List<PlaylistResult> = emptyList()
    fun album(id: String): YoutubeAlbum = throw Failure(Problem.PLAYLIST)
    fun search(phrase: String): List<Hit>
    fun resolve(id: String): Sources
    fun resolveAudio(id: String): Sources = resolve(id)
    fun transfer(url: String, dest: File, report: (Int) -> Unit)
}

object Youtube : Downloader(), Provider {
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(8, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                Dns.SYSTEM.lookup(hostname).filter(::publicIp).ifEmpty { throw UnknownHostException() }
        }).build()

    init { NewPipe.init(this) }

    // Searches share NewPipe's web client version. Player-only resolution skips it.
    private val webVersion by lazy { YoutubeParsingHelper.getClientVersion() }
    private val playerLock = Any()
    private val lookupClient = client.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()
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
            if (response.code == 429 || (response.code in 500..599 && response.header("Retry-After") != null))
                response.use { throw it.throttleFailure() }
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

    override fun execute(request: Request): Response = try {
        request(request.url(), request.httpMethod(), request.dataToSend(), request.headers(), lookupClient).use {
            if (it.code in 500..599) throw Failure(Problem.SERVER)
            val body = it.body.byteStream().readNBytesCompat(16 * 1024 * 1024).toString(Charsets.UTF_8)
            Response(it.code, it.message, it.headers.toMultimap(), body, it.request.url.toString())
        }
    } catch (e: Failure) {
        throw e
    } catch (e: IOException) {
        throw Failure(Problem.NETWORK).apply { initCause(e) }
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

    override fun playlists(phrase: String): List<PlaylistResult> {
        webVersion
        val search = ServiceList.YouTube.getSearchExtractor(phrase, listOf("playlists"), "")
        search.fetchPage()
        return search.initialPage.items.filterIsInstance<PlaylistInfoItem>().mapNotNull { item ->
            val id = youtubePlaylistId(item.url) ?: return@mapNotNull null
            PlaylistResult(id, item.name, item.uploaderName.orEmpty(), item.streamCount)
        }
    }

    override fun album(id: String): YoutubeAlbum {
        val url = "https://www.youtube.com/playlist?list=$id"
        require(youtubePlaylistId(url) == id)
        webVersion
        val list = ServiceList.YouTube.getPlaylistExtractor(url)
        list.fetchPage()
        val total = runCatching { list.streamCount }.getOrDefault(-1)
        if (total > MAX_ALBUM_SONGS) throw Failure(Problem.TOO_LONG)
        val songs = mutableListOf<Hit>()
        var page = list.initialPage
        var pages = 0
        var incomplete = false
        while (true) {
            if (++pages > 20 || songs.size + page.items.size > MAX_ALBUM_SONGS) throw Failure(Problem.TOO_LONG)
            if (page.errors.isNotEmpty()) incomplete = true
            for (item in page.items) {
                val video = youtubeId(item.url)
                if (video == null || item.streamType != StreamType.VIDEO_STREAM ||
                    item.name in listOf("[Private video]", "[Deleted video]", "Private video", "Deleted video")) {
                    incomplete = true
                } else songs += Hit(video, item.name, item.uploaderName.orEmpty().removeSuffix(" - Topic"),
                    item.duration, item.thumbnails.lastOrNull()?.url)
            }
            if (!page.hasNextPage()) break
            page = list.getPage(page.nextPage)
        }
        if (songs.isEmpty()) throw Failure(Problem.PLAYLIST)
        return YoutubeAlbum(id, list.name, songs, incomplete || total > songs.size)
    }

    override fun resolve(id: String) = resolve(id, audioOnly = false)
    override fun resolveAudio(id: String) = resolve(id, audioOnly = true)

    private fun resolve(id: String, audioOnly: Boolean): Sources {
        require(id.matches(Regex("[A-Za-z0-9_-]{11}")))
        val stream = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$id") as YoutubeStreamExtractor
        stream.usePlayerOnly()
        stream.fetchPage()
        if (stream.streamType != StreamType.VIDEO_STREAM) throw Failure(Problem.LIVE)
        val image = try { stream.thumbnails.lastOrNull()?.url } catch (_: ParsingException) { null }
        val hit = Hit(id, stream.name, stream.uploaderName, stream.length, image)
        fun Stream.direct() = isUrl && deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        fun video(list: List<VideoStream>) = list.filter { it.direct() && it.format == MediaFormat.MPEG_4 &&
            (it.codec.isNullOrEmpty() || it.codec.startsWith("avc") || it.itag in listOf(18, 22, 134, 135, 136, 137)) }
            .sortedByDescending { it.height.coerceAtMost(1080) }.map { it.content }
        // Only stream URL extraction uses NewPipe's shared player cache. Avoid
        // preparing video URLs for songs unless combined media is the only option.
        return synchronized(playerLock) {
            val streams = stream.audioStreams.filter { it.direct() }.sortedByDescending { it.averageBitrate }
            val audio = streams.filter { it.format == MediaFormat.M4A }.map { it.content }
            val webm = if (audioOnly) streams.filter {
                it.format == MediaFormat.WEBMA_OPUS || it.format == MediaFormat.WEBMA
            }.map { it.content } else emptyList()
            val combined = if (!audioOnly || (audio.isEmpty() && webm.isEmpty())) video(stream.videoStreams) else emptyList()
            Sources(hit, audio, combined, if (audioOnly) emptyList() else video(stream.videoOnlyStreams), webm)
        }
    }

    override fun transfer(url: String, dest: File, report: (Int) -> Unit) {
        timed("network", dest) {
            copyMedia(dest, report) { headers -> request(url, headers = headers) }
        }
    }
}
