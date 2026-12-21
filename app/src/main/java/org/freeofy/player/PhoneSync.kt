// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.net.toUri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.net.*
import java.security.*
import java.security.cert.X509Certificate
import javax.net.ssl.*

internal val syncRoot = stringPreferencesKey("desktopRoot")
internal val syncPeers = stringSetPreferencesKey("desktopPeers")
internal const val MAX_DESKTOPS = 2
private const val PORT = 39521
private const val KEY = "FreeofySyncTLS"
private val formats = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "mp4", "webm", "m4v")
private const val MAX_SYNC_FILE = 16L * 1024 * 1024 * 1024
private const val MAX_SYNC_COVER = 2 * 1024 * 1024
private val coverName = Regex("(?:[a-f0-9]{64}|[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})[.]jpg")

// Library.art assigns a fresh UUID to each download or edit, and the media hash
// to extracted artwork. These names let us detect edits without reading every JPEG.
internal fun syncCovers(tracks: List<Track>, hashes: Map<String, String>): Map<String, String> {
    val covers = mutableMapOf<String, String>()
    for (track in tracks) {
        val hash = hashes[track.asset] ?: continue
        val name = track.editArt ?: track.art ?: continue
        if (coverName.matches(name) && (track.editArt != null || hash !in covers)) covers[hash] = name
    }
    return covers
}

internal fun readSyncCover(directory: File, name: String?): ByteArray? {
    if (name == null || !coverName.matches(name)) return null
    return try {
        val file = File(directory, name)
        if (file.length() !in 1L..MAX_SYNC_COVER.toLong()) return null
        file.inputStream().use { it.readNBytesCompat(MAX_SYNC_COVER) }
    } catch (_: IOException) { null }
    catch (_: IllegalArgumentException) { null }
}

// Keep invitations in memory. Known desktops can reconnect without consuming a new code.
internal class PairCode(val code: String, private val issued: Long, val qr: DesktopQr? = null) {
    private var remaining = 5
    @Synchronized fun active(now: Long) = remaining > 0 && now - issued in 0 until 300000L
    @Synchronized fun claim(candidate: String, now: Long): Boolean {
        if (!active(now)) return false
        remaining--
        if (candidate != code) return false
        remaining = 0
        return true
    }
}

internal fun newPairCode() = PairCode((10000000 + SecureRandom().nextInt(90000000)).toString(),
    SystemClock.elapsedRealtime())

private fun identity(): Pair<SSLContext, String> {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    if (!store.containsAlias(KEY)) {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        generator.initialize(KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            // Conscrypt passes an already hashed handshake to Android Keystore.
            .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256,
                KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
            .build())
        generator.generateKeyPair()
    }
    val certificate = store.getCertificate(KEY) as X509Certificate
    val manager = object : X509ExtendedKeyManager() {
        override fun chooseServerAlias(type: String, issuers: Array<out Principal>?, socket: Socket?) =
            KEY.takeIf { type == "EC" }
        override fun getCertificateChain(alias: String) = arrayOf(certificate)
        override fun getPrivateKey(alias: String) = store.getKey(KEY, null) as PrivateKey
        override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = null
        override fun getClientAliases(type: String?, issuers: Array<out Principal>?) = null
        override fun getServerAliases(type: String?, issuers: Array<out Principal>?) = arrayOf(KEY)
    }
    val tls = SSLContext.getInstance("TLS").apply { init(arrayOf(manager), null, null) }
    val fingerprint = certificate.encoded.inputStream().digest().uppercase()
    return tls to fingerprint
}

private fun localAddress(ctx: Context): Inet4Address? {
    val manager = ctx.getSystemService(android.net.ConnectivityManager::class.java)
    val network = manager.activeNetwork ?: return null
    val caps = manager.getNetworkCapabilities(network) ?: return null
    if (!caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) &&
        !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)) return null
    return manager.getLinkProperties(network)?.linkAddresses?.map { it.address }
        ?.filterIsInstance<Inet4Address>()?.firstOrNull { it.isSiteLocalAddress }
}

// One listener per visible activity. Closing both sockets interrupts blocking I/O on stop or unlink.
internal class PhoneSync(private val ctx: Context, private val root: String,
                         private val invitation: () -> PairCode?, private val status: (String) -> Unit) {
    private val db = Store.get(ctx)
    private val dao = db.catalog()
    private val library = Library(ctx)
    @Volatile private var server: SSLServerSocket? = null
    @Volatile private var client: SSLSocket? = null

    fun close() {
        runCatching { server?.close() }
        runCatching { client?.close() }
    }

    suspend fun run() {
        val (tls, fingerprint) = identity()
        fun currentCode() = invitation()?.takeIf { it.active(SystemClock.elapsedRealtime()) }
        while (currentCoroutineContext().isActive) {
            val address = localAddress(ctx)
            if (address == null) {
                status("Connect to a private Wi-Fi network to sync.")
                delay(3000)
                continue
            }
            val host = address.hostAddress
            var message = "Automatic sync on · $host"
            (tls.serverSocketFactory.createServerSocket() as SSLServerSocket).use { listener ->
                server = listener
                listener.reuseAddress = true
                listener.enabledProtocols = listener.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
                listener.bind(InetSocketAddress(address, PORT), 2)
                listener.soTimeout = 2000
                while (currentCoroutineContext().isActive && address == localAddress(ctx)) {
                    // Keep the listener open while a code is issued or consumed. A second
                    // computer may already be queued when the first exchange finishes.
                    val prefs = ctx.settings.data.first()
                    val peers = if (prefs[syncRoot] == root) prefs[syncPeers].orEmpty() else emptySet()
                    val invite = currentCode()
                    if (peers.isEmpty() && invite == null) {
                        status("Pairing expired. Stop pairing and start again.")
                        return
                    }
                    val qr = invite?.qr
                    if (qr != null) {
                        status("Waiting for desktop… Check Phone sync on the computer.")
                        qr.announce(address, fingerprint)
                    } else {
                        val short = fingerprint.take(16).chunked(4).joinToString(" ")
                        status(if (invite == null) message else
                            "Enter $host and code ${invite.code} on your computer within 5 minutes.\nConfirm this fingerprint on the computer\n$short")
                    }
                    val socket = try { listener.accept() as SSLSocket } catch (_: SocketTimeoutException) { continue }
                    client = socket
                    socket.use session@{
                        if (!it.inetAddress.isSiteLocalAddress) return@session
                        try {
                            currentCoroutineContext().ensureActive()
                            it.soTimeout = 10000
                            it.startHandshake()
                            val input = DataInputStream(it.inputStream.buffered())
                            val output = DataOutputStream(it.outputStream.buffered())
                            if (invite != null) it.soTimeout = 60000
                            val hello = input.message()
                            require(hello.getInt("version") == 1)
                            val token = hello.getString("token")
                            require(token.matches(Regex("[0-9a-f]{64}")))
                            val hash = token.byteInputStream().digest()
                            if (peers.none { known -> MessageDigest.isEqual(hash.toByteArray(), known.toByteArray()) }) {
                                require(invite != null && invite === currentCode() && peers.size < MAX_DESKTOPS)
                                require(invite.claim(hello.getString("code"), SystemClock.elapsedRealtime()))
                                currentCoroutineContext().ensureActive()
                                ctx.settings.edit { stored ->
                                    check(stored[folderKey] == root && invitation() === invite)
                                    stored[syncRoot] = root
                                    stored[syncPeers] = peers + hash
                                }
                                message = "Paired · $host"
                            }
                            it.soTimeout = 120000
                            status("Checking libraries…")
                            exchange(input, output, hash)
                            message = "Up to date · $host"
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) {
                            if (currentCode() == null) message = "Waiting for desktop · $host · Check storage and Wi-Fi if sync stalls."
                        }
                    }
                }
            }
        }
    }

    private suspend fun exchange(input: DataInputStream, output: DataOutputStream, peer: String) {
        val tracks = dao.allTracks()
        val songs = tracks.associateBy { it.asset }
        val eligible = dao.allAssets().filter { it.present && it.root == root && it.id in songs &&
            it.size in 1..MAX_SYNC_FILE && it.format.lowercase() in formats }
        val assets = eligible.associateBy { it.hash }
        val hashes = eligible.associate { it.id to it.hash }
        val covers by lazy { syncCovers(tracks, hashes) }
        val ids = assets.mapValues { songs.getValue(it.value.id).id }.toMutableMap()
        val stars = dao.favorites().first().toSet()
        val items = JSONArray()
        for ((hash, a) in assets) {
            val song = songs.getValue(a.id)
            items.put(JSONObject().put("hash", hash).put("size", a.size).put("ext", a.format.lowercase())
                .put("title", song.name.take(256)).put("artist", song.by.take(256))
                .put("video", song.video).put("favorite", song.id in stars))
        }
        output.send(JSONObject().put("items", items).put("collections", true).put("covers", true))
        while (true) {
            val request = input.message()
            currentCoroutineContext().ensureActive()
            val prefs = ctx.settings.data.first()
            check(prefs[folderKey] == root && prefs[syncRoot] == root && peer in prefs[syncPeers].orEmpty())
            val hash = request.optString("hash")
            when (request.getString("op")) {
                "ping" -> continue
                "get" -> {
                    status("Sending media to desktop…")
                    val asset = assets.getValue(hash)
                    requireNotNull(ctx.contentResolver.openInputStream(asset.uri.toUri())).use {
                        it.transferExactly(output, asset.size)
                    }
                    output.flush()
                    continue
                }
                "put" -> {
                    status("Receiving media from desktop…")
                    require(hash !in ids && hash.matches(Regex("[a-f0-9]{64}")))
                    val ext = request.getString("ext")
                    require(ext in formats)
                    val size = request.getLong("size")
                    require(size in 1..MAX_SYNC_FILE && size < ctx.cacheDir.usableSpace)
                    val stage = File.createTempFile("sync-", ".$ext", ctx.cacheDir)
                    try {
                        stage.outputStream().use { input.transferExactly(it, size) }
                        require(stage.inputStream().digest() == hash)
                        val track = library.importSynced(root, stage, request.getString("title").take(256),
                            request.getString("artist").take(256))
                        ids[hash] = track.id
                    } finally { stage.delete() }
                }
                "covers" -> {
                    val revisions = JSONObject()
                    for ((media, name) in covers) revisions.put(media, name.removeSuffix(".jpg"))
                    output.send(revisions)
                    continue
                }
                "cover" -> {
                    // The desktop can only request a library item by media hash.
                    val bytes = readSyncCover(ctx.filesDir, covers[hash])
                    output.send(JSONObject().put("size", bytes?.size ?: 0))
                    if (bytes != null) {
                        output.write(bytes)
                        output.flush()
                    }
                    continue
                }
                "collections" -> {
                    // Several logical songs can use the same physical asset.
                    val byTrack = tracks.mapNotNull { t -> hashes[t.asset]?.let { t.id to it } }.toMap()
                    val available = tracks.filter { it.id in byTrack }
                    val shared = byTrack.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
                    val memberships = dao.entries().first().groupBy { it.playlist }
                    val lists = JSONArray()
                    val albums = JSONArray()
                    fun append(target: JSONArray, id: String, name: String, members: List<String>, album: Album? = null) {
                        val matched = members.mapNotNull { byTrack[it] }
                        if (matched.isEmpty()) return
                        val group = JSONObject().put("id", id).put("name", name.take(2048)).put("tracks", JSONArray(matched))
                        if (album != null && matched.any { it in shared }) {
                            val labels = JSONObject()
                            album.tracks.forEachIndexed { i, song ->
                                if (matched[i] in shared) labels.put(i.toString(), JSONObject()
                                    .put("title", song.name.take(256)).put("artist", song.by.take(256)))
                            }
                            group.put("labels", labels)
                        }
                        target.put(group)
                    }
                    for (list in dao.lists().first()) {
                        append(lists, list.id, list.title, memberships[list.id].orEmpty().map { it.track })
                    }
                    for (album in libraryAlbums(available, dao.customAlbums().first(), dao.albumEntries().first())) {
                        val name = listOf(album.title, album.artist).filter { it.isNotBlank() }.joinToString(" · ")
                        append(albums, album.id, name, album.tracks.map { it.id }, album)
                    }
                    output.send(JSONObject().put("playlists", lists).put("albums", albums))
                    continue
                }
                "favorites" -> {
                    val add = request.getJSONArray("add")
                    val remove = request.getJSONArray("remove")
                    db.runInTransaction {
                        for (i in 0 until add.length()) dao.put(Favorite(ids.getValue(add.getString(i))))
                        for (i in 0 until remove.length()) dao.unfavorite(ids.getValue(remove.getString(i)))
                    }
                }
                "done" -> { output.send(JSONObject().put("ok", true)); return }
                else -> error("Unsupported sync request")
            }
            output.send(JSONObject().put("ok", true))
        }
    }
}

internal fun InputStream.transferExactly(out: OutputStream, size: Long) {
    val buffer = ByteArray(131072)
    var remaining = size
    while (remaining > 0) {
        val count = read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (count < 0) throw EOFException()
        out.write(buffer, 0, count)
        remaining -= count
    }
}

internal fun DataInputStream.message(): JSONObject {
    val length = readInt()
    require(length in 1..8388608)
    return JSONObject(String(ByteArray(length).also { readFully(it) }, Charsets.UTF_8))
}

private fun DataOutputStream.send(value: JSONObject) {
    val bytes = value.toString().toByteArray()
    require(bytes.size <= 33554432)
    writeInt(bytes.size)
    write(bytes)
    flush()
}
