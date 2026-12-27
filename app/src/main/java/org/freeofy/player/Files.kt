// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.net.toUri
import android.provider.DocumentsContract
import androidx.datastore.preferences.core.edit
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.flow.first
import java.io.*
import java.security.MessageDigest
import java.text.Normalizer

fun segment(raw: String): String {
    val safe = Normalizer.normalize(raw, Normalizer.Form.NFC)
        .replace(Regex("""[<>:"/\\|?*\p{Cc}\p{Cf}]"""), "_")
        .trim().trimEnd('.').take(72).dropLastWhile { it.isHighSurrogate() || it == '.' || it == ' ' }
        .ifBlank { "Unknown" }
    return if (safe.substringBefore('.').matches(Regex("(?i)con|prn|aux|nul|com[1-9]|lpt[1-9]"))) "_$safe" else safe
}
fun stable(value: String) = java.util.UUID.nameUUIDFromBytes(value.toByteArray()).toString()
fun InputStream.digest(progress: (Long) -> Unit = {}): String = use {
    val hash = MessageDigest.getInstance("SHA-256")
    val bytes = ByteArray(128 * 1024)
    var total = 0L
    while (true) {
        val count = read(bytes)
        if (count < 0) break
        hash.update(bytes, 0, count)
        total += count
        progress(total)
    }
    hash.digest().joinToString("") { b -> "%02x".format(b) }
}

class Library(private val ctx: Context, private val db: Store = Store.get(ctx)) {
    private val dao = db.catalog()
    private val resolver = ctx.contentResolver
    private fun folder(root: String) = requireNotNull(DocumentFile.fromTreeUri(ctx, root.toUri()))
        .also { if (!it.canRead() || !it.canWrite()) throw SecurityException() }

    suspend fun choose(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        resolver.takePersistableUriPermission(uri, flags)
        val root = uri.toString()
        folder(root)
        ctx.settings.edit { it[folderKey] = root }
        scan(root)
    }

    fun art(input: InputStream, id: String = uuid()): String? = input.use {
        val data = it.readNBytesCompat(8 * 1024 * 1024)
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, opts)
        if (opts.outWidth !in 1..16000 || opts.outHeight !in 1..16000) return null
        opts.inJustDecodeBounds = false
        // Android treats a default inSampleSize of zero as one when decoding,
        // but reading it directly after the bounds pass can still return zero.
        opts.inSampleSize = artworkSampleSize(opts.outWidth, opts.outHeight)
        val image = BitmapFactory.decodeByteArray(data, 0, data.size, opts) ?: return null
        val dest = File(ctx.filesDir, "$id.jpg")
        val saved = try {
            dest.outputStream().use { out -> image.compress(Bitmap.CompressFormat.JPEG, 88, out) }
        } finally { image.recycle() }
        if (!saved) {
            dest.delete()
            return null
        }
        "$id.jpg"
    }

    private fun read(uri: Uri, path: String, root: String, hash: String, size: Long,
                     extractArt: Boolean = true): Pair<Track, Asset> {
        val meta = MediaMetadataRetriever()
        try {
            meta.setDataSource(ctx, uri)
            fun tag(key: Int) = meta.extractMetadata(key).orEmpty().trim()
            val reportedVideo = tag(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            require(reportedVideo || tag(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
            val video = reportedVideo && Containers.hasVideo(ctx, uri) != false
            val title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE).ifEmpty {
                path.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ')
            }
            val cover = if (extractArt) runCatching {
                meta.embeddedPicture?.let { art(it.inputStream(), hash) }
            }.getOrNull() else null
            val asset = Asset(root = root, uri = uri.toString(), path = path, hash = hash, size = size,
                duration = tag(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: 0,
                format = path.substringAfterLast('.').lowercase())
            return Track(video = video, title = title, artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM), art = cover, asset = asset.id,
                albumArtist = tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST).ifBlank { null },
                discNumber = albumNumber(tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)),
                trackNumber = albumNumber(tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER))) to asset
        } finally { meta.release() }
    }

    fun scan(root: String): Int = synchronized(scanLock) {
        val tree = folder(root)
        val known = dao.allAssets()
        val byUri = known.associateBy { it.uri }
        val byHash = known.groupBy { it.hash }
        val videos = dao.videoAssets().toSet()
        val seen = mutableSetOf<String>()
        val excluded = dao.unfinished().mapNotNull { it.provisional }.toSet()
        var failed = 0
        val alternatives = mutableListOf<() -> Unit>()
        fun index(file: DocumentFile, path: String, hash: String) {
            val uri = file.uri.toString()
            try {
                val previous = byUri[uri]?.takeIf { it.hash == hash }
                    ?: byHash[hash]?.singleOrNull()?.takeIf { it.id !in seen && (it.root != root ||
                        DocumentFile.fromSingleUri(ctx, it.uri.toUri())?.exists() == false) }
                if (previous != null) {
                    // Repair stale flags in place, including multiple backup rows
                    // sharing one file. A failed probe must not hide a known file.
                    val restored = if (previous.uri.isEmpty())
                        read(file.uri, path, root, hash, file.length()) else null
                    val video = restored?.first?.video ?: if (previous.id in videos)
                        Containers.hasVideo(ctx, file.uri) else null
                    val verified = restored?.second?.copy(id = previous.id) ?: previous
                    db.runInTransaction {
                        dao.put(verified.copy(root = root, uri = uri, path = path, present = true,
                            owned = previous.owned && previous.uri == uri))
                        if (video != null && (restored != null || !video)) dao.correctMediaType(previous.id, video)
                    }
                    seen += previous.id
                } else {
                    val (track, asset) = read(file.uri, path, root, hash, file.length())
                    db.runInTransaction { dao.put(asset); dao.put(track) }
                    seen += asset.id
                }
            } catch (e: SecurityException) { throw e }
            catch (_: Exception) { failed++ }
        }
        fun walk(dir: DocumentFile, prefix: String, depth: Int) {
            require(depth <= 48)
            for (file in dir.listFiles()) {
                val name = file.name ?: continue
                val path = prefix + name
                if (file.isDirectory) {
                    walk(file, "$path/", depth + 1)
                    continue
                }
                val uri = file.uri.toString()
                if (uri in excluded || !Regex("(?i).+\\.(mp3|m4a|aac|flac|ogg|opus|wav|mp4|webm|mkv|3gp|m4v)").matches(name)) continue
                try {
                    val hash = requireNotNull(resolver.openInputStream(file.uri)).digest()
                    val missing = byHash[hash]?.singleOrNull()
                    if (missing != null && missing.uri.isEmpty() && missing.id !in seen && missing.path != path) {
                        // A later directory may contain the original file. Only use a
                        // byte-identical copy for recovery if that path was not found.
                        alternatives += { index(file, path, hash) }
                    } else index(file, path, hash)
                } catch (e: SecurityException) { throw e }
                catch (_: Exception) { failed++ }
            }
        }
        walk(tree, "", 0)
        alternatives.forEach { it() }
        folder(root)
        known.filter { it.id !in seen && it.present }.forEach { dao.put(it.copy(present = false)) }
        failed
    }

    internal suspend fun importSynced(root: String, stage: File, title: String, artist: String): Track {
        val (detected, _) = read(Uri.fromFile(stage), stage.name, root, uuid(), stage.length(), extractArt = false)
        val track = detected.copy(title = title.ifBlank { detected.title }, artist = artist.ifBlank { detected.artist })
        val mime = if (stage.extension == "webm" && !track.video) "audio/webm" else
            android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(stage.extension) ?: "application/octet-stream"
        val job = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]!!
        publish(root, stage, track, stage.extension, mime, check = { if (!job.isActive) throw kotlinx.coroutines.CancellationException() })
        return track
    }

    suspend fun copy(uri: Uri, root: String) {
        val file = requireNotNull(DocumentFile.fromSingleUri(ctx, uri))
        val name = file.name ?: error("Missing filename")
        val stage = File(ctx.cacheDir, uuid())
        try {
            if (file.length() > ctx.cacheDir.usableSpace) throw Failure(Problem.SPACE)
            requireNotNull(resolver.openInputStream(uri)).use { src -> stage.outputStream().use { src.copyTo(it, 131072) } }
            // The source may be remote. Read tags from the bytes already in our cache.
            val (track, _) = read(Uri.fromFile(stage), name, root, uuid(), stage.length())
            publish(root, stage, track, name.substringAfterLast('.'), file.type ?: "application/octet-stream")
        } finally { stage.delete() }
    }

    // Query names and document IDs together for providers supporting this projection.
    private fun childIds(parent: DocumentFile): Map<String, String>? {
        val id = DocumentsContract.Document.COLUMN_DOCUMENT_ID
        val name = DocumentsContract.Document.COLUMN_DISPLAY_NAME
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(parent.uri,
            DocumentsContract.getDocumentId(parent.uri))
        return try {
            resolver.query(uri, arrayOf(id, name), null, null, null)?.use { rows ->
                val idColumn = rows.getColumnIndexOrThrow(id)
                val nameColumn = rows.getColumnIndexOrThrow(name)
                val names = mutableMapOf<String, String>()
                while (rows.moveToNext()) {
                    val label = rows.getString(nameColumn) ?: return null
                    names[label] = rows.getString(idColumn) ?: return null
                }
                if (rows.extras.getBoolean(DocumentsContract.EXTRA_LOADING)) null else names
            }
        } catch (e: SecurityException) { throw e }
          catch (_: RuntimeException) { null } // Fall back for providers without this projection.
    }

    private fun subfolder(parent: DocumentFile, name: String): DocumentFile {
        val ids = childIds(parent)
        val existing = if (ids == null) parent.findFile(name) else ids[name]?.let { id ->
            parent.listFiles().firstOrNull { DocumentsContract.getDocumentId(it.uri) == id }
                ?: parent.findFile(name)
        }
        return requireNotNull(existing ?: parent.createDirectory(name)).also { require(it.isDirectory) }
    }

    // Only accessed under scanLock. Never enumerate the growing Audio directory per song.
    private var audioFolder: DocumentFile? = null
    private fun audioDirectory(tree: DocumentFile): DocumentFile {
        val cached = audioFolder
        if (cached?.parentFile?.uri == tree.uri && cached.name == "Audio" && cached.isDirectory) return cached
        return subfolder(tree, "Audio").also { audioFolder = it }
    }

    suspend fun publish(root: String, stage: File, track: Track, extension: String, mime: String,
                        job: Transfer? = null, progress: (Int) -> Unit = {}, check: (Boolean) -> Unit = {}) {
        if (ctx.settings.data.first()[folderKey] != root) throw Failure(Problem.FOLDER)
        val length = stage.length().also { require(it > 0) }
        check(true)
        // Validate the deterministic local file once, before touching the library.
        // Some providers cannot service MediaMetadataRetriever's random reads.
        val duration = if (job != null) during(Problem.PREPARE) {
            Containers.inspect(stage, track.video, extension == "webm")
        } else 0L
        val tags = if (job == null || track.album.isBlank() || duration <= 0) {
            try {
                read(Uri.fromFile(stage), stage.name, root, "", length, extractArt = false)
            } catch (e: Exception) {
                if (job == null || duration <= 0) throw Failure(Problem.PREPARE).apply { initCause(e) }
                null
            }
        } else null
        val durationMs = duration.takeIf { it > 0 } ?: tags?.second?.duration ?: 0L
        if (durationMs <= 0 || (job == null && tags?.first?.video != track.video)) throw Failure(Problem.PREPARE)
        synchronized(scanLock) {
            check(true)
            val tree = during(Problem.FOLDER) { folder(root) }
            // Unknown provider capacity is not proof that storage is full.
            val capacity = runCatching {
                resolver.openFileDescriptor(tree.uri, "r")?.use { fd ->
                    val fs = android.system.Os.fstatvfs(fd.fileDescriptor)
                    fs.f_bavail * fs.f_frsize
                }
            }.getOrNull()
            if (capacity != null && capacity > 0 && capacity < length) throw Failure(Problem.SPACE)
            val parts = if (track.video) listOf("Video", segment(track.artist)) else listOf("Audio")
            val ext = segment(extension).lowercase()
            val base = segment(track.title)
            val dest = during(Problem.CREATE) {
                val dir = if (track.video) parts.fold(tree, ::subfolder) else audioDirectory(tree)
                val name = if (!track.video) "$base - ${uuid().takeLast(12)}.$ext" else {
                    val names = childIds(dir)
                    var candidate = "$base.$ext"
                    var suffix = 0
                    while (names?.containsKey(candidate) ?: (dir.findFile(candidate) != null))
                        candidate = "$base -${++suffix}.$ext"
                    candidate
                }
                // A provider can reject a valid title because of its byte length
                // or reserved characters. Keep the original title in the catalog.
                dir.createFile(mime, name) ?: run {
                    audioFolder = null
                    val fresh = if (track.video) dir else audioDirectory(tree)
                    fresh.createFile(mime, "Freeofy-${uuid().take(12)}.$ext") ?: throw Failure(Problem.CREATE)
                }
            }
            var committed = false
            try {
                job?.let { during(Problem.INDEX) { dao.journal(it.id, dest.uri.toString()) } }
                val sha = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                during(Problem.WRITE) {
                    timed("publish", stage) {
                        requireNotNull(resolver.openOutputStream(dest.uri, "w")).use { out ->
                            stage.inputStream().use { input ->
                                val buffer = ByteArray(131072)
                                while (true) {
                                    check(false)
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    out.write(buffer, 0, n)
                                    sha.update(buffer, 0, n)
                                    copied += n
                                    progress(86 + (copied * 8 / length).toInt().coerceIn(0, 8))
                                }
                            }
                        }
                    }
                    require(copied == length)
                }
                val hash = sha.digest().joinToString("") { b -> "%02x".format(b) }
                check(true)
                progress(95)
                val name = during(Problem.VERIFY) {
                    timed("verify", stage) {
                        verifySaved(hash, { check(true) }) {
                            requireNotNull(resolver.openInputStream(dest.uri)).digest { bytes ->
                                check(false)
                                progress(95 + (bytes * 4 / length).toInt().coerceIn(0, 4))
                            }
                        }
                        requireNotNull(dest.name)
                    }
                }
                val media = Asset(root = root, uri = dest.uri.toString(), path = (parts + name).joinToString("/"),
                    hash = hash, size = length, duration = durationMs, format = name.substringAfterLast('.').lowercase(),
                    owned = true, youtube = job?.youtube)
                during(Problem.INDEX) {
                    db.runInTransaction {
                        check(true)
                        dao.put(media)
                        val previous = dao.track(track.id)
                        dao.put(track.copy(asset = media.id, album = previous?.album?.takeIf { it.isNotBlank() }
                            ?: track.album.ifBlank { tags?.first?.album.orEmpty() }, editTitle = previous?.editTitle,
                            editArtist = previous?.editArtist, editArt = previous?.editArt))
                        job?.let {
                            dao.put(it.copy(state = "Completed", progress = 100, provisional = null, target = track.id))
                            finishRows(dao, track.id)
                        }
                    }
                }
                committed = true
            } finally {
                if (!committed && dest.delete()) job?.let { dao.journal(it.id, null) }
            }
        }
    }

    // Separate imported tracks keep their metadata, edits and playlist rows.
    // Only share bytes previously published for this exact video in this tree.
    internal fun reuseAudio(job: Transfer, videoId: String, track: Track, check: (Boolean) -> Unit): Boolean {
        val asset = dao.cachedAudio(job.root, videoId) ?: return false
        return linkAsset(job.copy(youtube = videoId), track, asset, check)
    }

    internal suspend fun linkLocal(match: LocalMatch): Boolean {
        val (job, asset) = match
        if (ctx.settings.data.first()[folderKey] != asset.root) return false
        val track = job.target?.let(dao::track) ?: return false
        // Recheck the paused row in the commit transaction in case Resume or
        // Cancel ran while the document provider was reading the file.
        return linkAsset(job.copy(root = asset.root, youtube = null, reason = ""), track, asset,
            check = {}, eligible = { dao.job(job.id) == job && job.needsVerification && dao.active(track.id) == 1 })
    }

    private fun linkAsset(job: Transfer, track: Track, asset: Asset, check: (Boolean) -> Unit,
                          eligible: () -> Boolean = { true }): Boolean {
        val actual = try {
            resolver.openInputStream(asset.uri.toUri())?.digest { check(false) }
        } catch (e: Failure) { throw e }
          catch (_: IOException) { null }
          catch (_: SecurityException) { null }
        if (actual != asset.hash) return false
        return db.runInTransaction<Boolean> {
            check(true)
            val current = dao.track(track.id) ?: return@runInTransaction false
            if (current.asset != null || dao.asset(asset.id) != asset || !eligible()) return@runInTransaction false
            dao.put(current.copy(asset = asset.id, art = current.art ?: dao.savedArt(asset.id)))
            dao.put(job.copy(state = "Completed", progress = 100, provisional = null))
            finishRows(dao, current.id)
            true
        }
    }

    fun recover() = synchronized(scanLock) {
        val protected = dao.allAssets().map { it.uri }.toSet()
        dao.unfinished().forEach { job ->
            val uri = requireNotNull(job.provisional).toUri()
            if (uri.toString() !in protected && DocumentsContract.isDocumentUri(ctx, uri) &&
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false)) {
                dao.journal(job.id, null)
            }
        }
    }
    companion object { private val scanLock = Any() }
}

internal fun artworkSampleSize(width: Int, height: Int): Int {
    var sample = 1
    while (maxOf(width, height) > 768L * sample) sample *= 2
    return sample
}

fun InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val block = ByteArray(8192)
    while (true) {
        val n = read(block)
        if (n < 0) return out.toByteArray()
        require(n <= limit - out.size())
        out.write(block, 0, n)
    }
}


// A just-closed file may be temporarily unavailable or still expose a prefix.
// Reopen the same document, never overwrite it or accept a different digest.
internal fun verifySaved(expected: String, check: () -> Unit, sleep: (Long) -> Unit = Thread::sleep,
                         read: () -> String) {
    repeat(3) { attempt ->
        check()
        try {
            if (read() == expected) return
        } catch (e: Exception) {
            if (e is Failure || e is SecurityException || e is java.util.concurrent.CancellationException ||
                classify(e, Problem.VERIFY) == Problem.SPACE) throw e
            if (attempt == 2) throw Failure(Problem.VERIFY).apply { initCause(e) }
        }
        if (attempt < 2) sleep(if (attempt == 0) 150 else 500)
    }
    throw Failure(Problem.VERIFY)
}
