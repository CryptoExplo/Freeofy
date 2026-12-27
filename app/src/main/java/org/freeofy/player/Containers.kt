// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer

object Containers {
    // A provider or retriever can label an audio container as video. Only
    // override that label when the extractor identifies the actual streams.
    internal fun videoFromTracks(types: List<String?>): Boolean? = when {
        types.any { it?.startsWith("video/") == true } -> true
        types.any { it.isNullOrBlank() } -> null
        types.any { it?.startsWith("audio/") == true } -> false
        else -> null
    }

    fun hasVideo(context: Context, uri: Uri): Boolean? {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(context, uri, null)
            videoFromTracks(List(ex.trackCount) { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) })
        } catch (_: java.io.IOException) { null }
          catch (_: RuntimeException) { null }
        finally { ex.release() }
    }

    private fun format(ex: MediaExtractor, mime: String) = (0 until ex.trackCount)
        .firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == mime }
        ?: throw Failure(Problem.FORMAT)

    private fun audioTrack(ex: MediaExtractor, video: Boolean, webm: Boolean? = null): Int {
        val formats = when {
            video || webm == false -> setOf(MediaFormat.MIMETYPE_AUDIO_AAC)
            webm == true -> setOf(MediaFormat.MIMETYPE_AUDIO_OPUS, MediaFormat.MIMETYPE_AUDIO_VORBIS)
            else -> setOf(MediaFormat.MIMETYPE_AUDIO_AAC, MediaFormat.MIMETYPE_AUDIO_OPUS, MediaFormat.MIMETYPE_AUDIO_VORBIS)
        }
        return (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) in formats }
            ?: throw Failure(Problem.FORMAT)
    }

    fun validate(context: Context, uri: Uri, video: Boolean) {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            audioTrack(ex, video)
            if (video) format(ex, MediaFormat.MIMETYPE_VIDEO_AVC)
            else require((0 until ex.trackCount).none {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            })
        } finally { ex.release() }
    }

    // Read the actual tracks before copying. Document providers can support a
    // sequential read for hashing without supporting media metadata or seeking.
    fun inspect(file: File, video: Boolean, webm: Boolean = false): Long {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.path)
            if (webm) {
                require(!video && java.io.DataInputStream(file.inputStream()).use { it.readInt() } == 0x1a45dfa3)
                require(ex.trackCount == 1)
            }
            val audio = audioTrack(ex, video, webm)
            val tracks = if (video) listOf(audio, format(ex, MediaFormat.MIMETYPE_VIDEO_AVC))
                else listOf(audio).also {
                    require((0 until ex.trackCount).none { index ->
                        ex.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                    })
                }
            var durationUs = 0L
            for (track in tracks) {
                val info = ex.getTrackFormat(track)
                ex.selectTrack(track)
                ex.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                require(ex.sampleTrackIndex == track && (ex.sampleTime >= 0 || webm && ex.sampleTime >= -100_000) &&
                    ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0)
                if (webm) require(ex.readSampleData(ByteBuffer.allocate(128 * 1024), 0) > 0)
                val length = if (info.containsKey(MediaFormat.KEY_DURATION)) info.getLong(MediaFormat.KEY_DURATION) else 0L
                if (length > 0) durationUs = maxOf(durationUs, length)
                else {
                    // Fragmented streams can omit the container duration. Use
                    // real sample timestamps, never the search result duration.
                    while (ex.advance()) durationUs = maxOf(durationUs, ex.sampleTime)
                }
                ex.unselectTrack(track)
            }
            return durationUs / 1000
        } finally { ex.release() }
    }

    // A MIME label alone cannot distinguish ADTS, a combined stream or a truncated MP4.
    // Probe both ends and require an actual seekable AAC track in an ISO media container.
    fun canCopyAudio(file: File): Boolean {
        val ex = MediaExtractor()
        return try {
            val magic = java.io.DataInputStream(file.inputStream()).use { it.readLong() }
            if (magic.toInt() != 0x66747970) return false // ftyp
            ex.setDataSource(file.path)
            if (ex.trackCount != 1) return false
            val f = ex.getTrackFormat(0)
            if (f.getString(MediaFormat.KEY_MIME) != MediaFormat.MIMETYPE_AUDIO_AAC ||
                f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) <= 0 || f.getInteger(MediaFormat.KEY_SAMPLE_RATE) <= 0 ||
                !f.containsKey("csd-0")) return false
            val duration = f.getLong(MediaFormat.KEY_DURATION)
            if (duration <= 0 || duration > Long.MAX_VALUE / 2) return false
            ex.selectTrack(0)
            val sample = ByteBuffer.allocate(128 * 1024)
            fun readable() = ex.sampleTime >= 0 && ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0 &&
                ex.readSampleData(sample, 0) > 0
            if (!readable() || ex.sampleTime > 500_000L) return false
            val target = (duration - minOf(500_000L, duration / 10)).coerceAtLeast(0)
            ex.seekTo(target, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            sample.clear()
            readable() && ex.sampleTime in (target - 500_000L)..duration &&
                (duration < 1_000_000 || ex.sampleTime > 0)
        } catch (_: Exception) { false } finally { ex.release() }
    }

    // Remux original AAC and AVC samples. Never transcode or rename video as audio.
    fun mux(audio: File, video: File?, out: File, check: (Int) -> Unit) {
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
            val pts = LongArray(sources.size) { sources[it].sampleTime }
            val duration = sources.maxOf { ex ->
                val track = ex.sampleTrackIndex
                if (track < 0) throw Failure(Problem.FORMAT)
                val f = ex.getTrackFormat(track)
                if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) else 0L
            }
            var samples = 0
            while (true) {
                // Cache the head timestamp of each stream. Only the consumed stream advances.
                val index = when {
                    pts.size == 1 || pts[1] < 0 -> 0
                    pts[0] < 0 || pts[1] < pts[0] -> 1
                    else -> 0
                }
                val time = pts[index]
                if (time < 0) break
                val ex = sources[index]
                if (samples++ % 32 == 0) check(if (duration > 0) (time * 100 / duration).toInt().coerceIn(0, 100) else 0)
                buf.clear()
                val size = ex.readSampleData(buf, 0)
                val sampleFlags = ex.sampleFlags
                require(size > 0 && sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0)
                val flags = if (sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0, size, time, flags)
                muxer.writeSampleData(tracks[index], buf, info)
                pts[index] = if (ex.advance()) ex.sampleTime else -1L
            }
            muxer.stop()
        } finally {
            sources.forEach { it.release() }
            muxer.release()
        }
    }
}

fun finishRows(dao: Catalog, track: String, favorite: Boolean = true) {
    val rows = dao.pending(track)
    if (favorite && rows.isNotEmpty()) dao.put(Favorite(track))
    for (row in rows) {
        row.playlist?.let { dao.put(Entry(row.id, it, track, row.position)) }
        dao.put(row.copy(done = true))
    }
}
