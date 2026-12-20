// SPDX-License-Identifier: GPL-3.0-or-later
// Frozen 0.1.0 benchmark paths only. Never packaged in the app.
package org.freeofy.player

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.DocumentsContract
import androidx.datastore.preferences.core.edit
import androidx.documentfile.provider.DocumentFile
import java.io.*
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.text.Normalizer
import kotlinx.coroutines.flow.first

class BaselineLibrary(private val ctx: Context, private val db: Store = Store.get(ctx)) {
    private val dao = db.catalog()
    private val resolver = ctx.contentResolver
    private fun folder(root: String) = requireNotNull(DocumentFile.fromTreeUri(ctx, Uri.parse(root)))
        .also { if (!it.canRead() || !it.canWrite()) throw SecurityException() }

    fun art(input: InputStream, id: String = uuid()): String? = input.use {
        val data = it.readNBytesCompat(8 * 1024 * 1024)
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, opts)
        if (opts.outWidth !in 1..16000 || opts.outHeight !in 1..16000) return null
        opts.inJustDecodeBounds = false
        while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 768) opts.inSampleSize *= 2
        val image = BitmapFactory.decodeByteArray(data, 0, data.size, opts) ?: return null
        File(ctx.filesDir, "$id.jpg").outputStream().use { out -> image.compress(Bitmap.CompressFormat.JPEG, 88, out) }
        "$id.jpg"
    }

    private fun read(uri: Uri, path: String, root: String, hash: String, size: Long): Pair<Track, Asset> {
        val meta = MediaMetadataRetriever()
        try {
            meta.setDataSource(ctx, uri)
            fun tag(key: Int) = meta.extractMetadata(key).orEmpty().trim()
            val video = tag(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            require(video || tag(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
            val title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE).ifEmpty {
                path.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ')
            }
            val cover = runCatching { meta.embeddedPicture?.let { art(it.inputStream(), hash) } }.getOrNull()
            val asset = Asset(root = root, uri = uri.toString(), path = path, hash = hash, size = size,
                duration = tag(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: 0,
                format = path.substringAfterLast('.').lowercase())
            return Track(video = video, title = title, artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM), art = cover, asset = asset.id) to asset
        } finally { meta.release() }
    }

    suspend fun publish(root: String, stage: File, track: Track, extension: String, mime: String,
                        job: Transfer? = null, check: () -> Unit = {}) {
        require(ctx.settings.data.first()[folderKey] == root)
        val hash = stage.inputStream().digest()
        synchronized(scanLock) {
            val tree = folder(root)
            // Some document providers cannot report capacity. A failed write still rolls back.
            val capacity = runCatching {
                resolver.openFileDescriptor(tree.uri, "r")?.use { fd ->
                    val fs = android.system.Os.fstatvfs(fd.fileDescriptor)
                    fs.f_bavail * fs.f_frsize
                }
            }.getOrNull()
            if (capacity != null && capacity > 0 && capacity < stage.length()) throw Failure(Problem.SPACE)
            val parts = if (track.video) listOf("Video", segment(track.artist))
                else listOf("Audio", segment(track.artist), segment(track.album.ifBlank { "Unknown Album" }))
            val dir = parts.fold(tree) { parent, part ->
                requireNotNull(parent.findFile(part) ?: parent.createDirectory(part)).also { require(it.isDirectory) }
            }
            val ext = segment(extension).lowercase()
            val base = segment(track.title)
            var name = "$base.$ext"
            var suffix = 0
            while (dir.findFile(name) != null) name = "$base -" + hash.take(8) + "-" + (++suffix) + ".$ext"
            val dest = dir.createFile(mime, name) ?: throw IOException()
            var committed = false
            try {
                job?.let { dao.journal(it.id, dest.uri.toString()) }
                requireNotNull(resolver.openOutputStream(dest.uri, "w")).use { out ->
                    stage.inputStream().use { input ->
                        val buffer = ByteArray(131072)
                        while (true) {
                            check()
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                        }
                    }
                }
                check()
                require(hash == requireNotNull(resolver.openInputStream(dest.uri)).digest())
                val path = (parts + requireNotNull(dest.name)).joinToString("/")
                val (detected, media) = read(dest.uri, path, root, hash, stage.length())
                require(detected.video == track.video && media.duration > 0)
                if (job != null) Containers.validate(ctx, dest.uri, track.video)
                db.runInTransaction {
                    check()
                    dao.put(media.copy(owned = true, youtube = job?.youtube))
                    val previous = dao.track(track.id)
                    dao.put(track.copy(asset = media.id, editTitle = previous?.editTitle,
                        editArtist = previous?.editArtist, editArt = previous?.editArt))
                    job?.let {
                        dao.put(it.copy(state = "Completed", progress = 100, provisional = null, target = track.id))
                        finishRows(dao, track.id)
                    }
                }
                committed = true
            } finally {
                if (!committed && dest.delete()) job?.let { dao.journal(it.id, null) }
            }
        }
    }

    companion object { private val scanLock = Any() }
}

object BaselineMux {
    private fun format(ex: MediaExtractor, mime: String) = (0 until ex.trackCount)
        .firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == mime }
        ?: throw Failure(Problem.FORMAT)

    // Remux original AAC and AVC samples. Never transcode or rename video as audio.
    fun mux(audio: File, video: File?, out: File, check: () -> Unit) {
        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val sources = mutableListOf<MediaExtractor>()
        try {
            fun add(file: File, mime: String): Int {
                val ex = MediaExtractor()
                sources += ex
                ex.setDataSource(file.path)
                val track = format(ex, mime)
                ex.selectTrack(track)
                return muxer.addTrack(ex.getTrackFormat(track))
            }
            val tracks = mutableListOf(add(audio, MediaFormat.MIMETYPE_AUDIO_AAC))
            video?.let { tracks += add(it, MediaFormat.MIMETYPE_VIDEO_AVC) }
            muxer.start()
            val buf = ByteBuffer.allocateDirect(4 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            while (true) {
                check()
                val index = sources.indices.filter { sources[it].sampleTime >= 0 }
                    .minByOrNull { sources[it].sampleTime } ?: break
                val ex = sources[index]
                buf.clear()
                val size = ex.readSampleData(buf, 0)
                require(size > 0 && ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0)
                val flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0, size, ex.sampleTime, flags)
                muxer.writeSampleData(tracks[index], buf, info)
                ex.advance()
            }
            muxer.stop()
        } finally {
            sources.forEach { it.release() }
            muxer.release()
        }
    }
}

