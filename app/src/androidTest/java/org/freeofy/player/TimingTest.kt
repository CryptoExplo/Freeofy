// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import java.io.File

// Run only on a disposable guest with the generated fixtures and a real SAF grant.
class TimingTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private fun report(s: String) = inst.sendStatus(0, Bundle().apply { putString("stream", "\n$s\n") })

    @Test fun compare() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(args.getString("bench") == "synthetic")
        val root = runBlocking { requireNotNull(ctx.settings.data.first()[folderKey]) }
        val db = Room.inMemoryDatabaseBuilder(ctx, Store::class.java).build()
        val dao = db.catalog()
        val old = BaselineLibrary(ctx, db)
        val current = Library(ctx, db)
        val tmp = File(ctx.cacheDir, uuid()).apply { mkdir() }
        val audio = File(tmp, "a.m4a")
        val picture = File(tmp, "v.mp4")
        val out = File(tmp, "out.mp4")
        fun stamp() = SystemClock.elapsedRealtime()
        try {
            for ((kind, name) in listOf("short" to "loop.m4a", "long" to "long011.m4a", "video" to "sound011.m4a")) {
                if (args.getString("case")?.let { it != kind } == true) continue
                val video = kind == "video"
                val source = File("/data/local/tmp", name)
                val silent = File("/data/local/tmp/picture011.mp4")
                val expected = when (kind) { "video" -> 300000L; "long" -> 600000L; else -> 4000L }
                for (n in 1..3) for (before in listOf(n % 2 == 1, n % 2 == 0)) {
                    val version = if (before) "before" else "after"
                    val track = Track(video = video, title = "Fixture $kind $n $version", artist = "Test Signal")
                    val job = Transfer(root = root, video = video, title = track.title, artist = track.artist,
                        youtube = "TEST", state = "Running")
                    dao.put(job)
                    val ext = if (video) "mp4" else "m4a"
                    val mime = if (video) "video/mp4" else "audio/mp4"
                    var last = 0L
                    fun check(force: Boolean) {
                        val now = stamp()
                        if (!force && now - last < 300L) return
                        last = now
                        require(dao.job(job.id)?.state == "Running")
                    }
                    val start = stamp()
                    source.copyTo(audio, true, 131072)
                    if (video) silent.copyTo(picture, true, 131072)
                    val staged = stamp()
                    val prepared = when {
                        before -> out.also { BaselineMux.mux(audio, picture.takeIf { video }, out) { check(false) } }
                        video -> out.also { Containers.mux(audio, picture, out) { check(false) } }
                        else -> audio.also { Assert.assertTrue("Unusable AAC fixture", Containers.canCopyAudio(it)) }
                    }
                    val muxed = stamp()
                    runBlocking {
                        if (before) old.publish(root, prepared, track, ext, mime, job) { check(true) }
                        else current.publish(root, prepared, track, ext, mime, job, check = ::check)
                    }
                    val done = stamp()
                    val asset = requireNotNull(dao.asset(dao.track(track.id)!!.asset!!))
                    Assert.assertEquals("Completed", dao.job(job.id)?.state)
                    Assert.assertTrue("Duration ${asset.duration}", kotlin.math.abs(asset.duration - expected) < 500)
                    if (!before && !video) Assert.assertEquals(source.inputStream().digest(), asset.hash)
                    val uri = Uri.parse(asset.uri)
                    val ex = MediaExtractor()
                    try {
                        ex.setDataSource(ctx, uri, null)
                        Assert.assertEquals(if (video) 2 else 1, ex.trackCount)
                        for (i in 0 until ex.trackCount) {
                            ex.selectTrack(i)
                            val duration = ex.getTrackFormat(i).getLong(MediaFormat.KEY_DURATION)
                            Assert.assertTrue(kotlin.math.abs(duration / 1000 - expected) < 500)
                            ex.seekTo(duration - 500000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                            Assert.assertTrue(ex.sampleTime in (duration - 3000000)..duration)
                            ex.unselectTrack(i)
                        }
                    } finally { ex.release() }
                    val bytes = audio.length() + if (video) picture.length() else 0
                    report("BENCH $kind $version $n $bytes ${staged-start} ${muxed-staged} ${done-muxed} ${done-start} ${asset.size} ${asset.duration}")
                    if (before || n < 3) androidx.documentfile.provider.DocumentFile.fromSingleUri(ctx, uri)!!.delete()
                    out.delete()
                }
            }
        } finally { db.close(); audio.delete(); picture.delete(); out.delete(); tmp.delete() }
    }
}
