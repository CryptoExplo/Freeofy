// SPDX-License-Identifier: GPL-3.0-or-later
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
    private fun format(ex: MediaExtractor, mime: String) = (0 until ex.trackCount)
        .firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == mime }
        ?: throw Failure(Problem.FORMAT)

    fun validate(context: Context, uri: Uri, video: Boolean) {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            format(ex, MediaFormat.MIMETYPE_AUDIO_AAC)
            if (video) format(ex, MediaFormat.MIMETYPE_VIDEO_AVC)
            else require((0 until ex.trackCount).none {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            })
        } finally { ex.release() }
    }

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

fun finishRows(dao: Catalog, track: String) {
    val rows = dao.pending(track)
    if (rows.isNotEmpty()) dao.put(Favorite(track))
    for (row in rows) {
        row.playlist?.let { dao.put(Entry(row.id, it, track, row.position)) }
        dao.put(row.copy(done = true))
    }
}
