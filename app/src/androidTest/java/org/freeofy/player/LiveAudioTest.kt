// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import android.content.Intent
import androidx.datastore.preferences.core.edit
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import java.io.ByteArrayOutputStream
import java.io.File

// Opt-in only. Run in an empty disposable profile with a writable test folder.
class LiveAudioTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val db = Store.get(ctx)
    private val dao = db.catalog()
    private fun report(s: String) = inst.sendStatus(0, Bundle().apply { putString("stream", "\n$s\n") })
    private fun root() = runBlocking { requireNotNull(ctx.settings.data.first()[folderKey]) }

    @Test fun coverDecode() {
        val library = Library(ctx)
        for (width in listOf(320, 1600)) {
            val image = Bitmap.createBitmap(width, 200, Bitmap.Config.ARGB_8888)
            val bytes = ByteArrayOutputStream().also {
                check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }.toByteArray()
            image.recycle()
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            report("Cover width=$width, Android bounds sample=${opts.inSampleSize}")
            val name = requireNotNull(library.art(bytes.inputStream()))
            val file = File(ctx.filesDir, name)
            try {
                BitmapFactory.decodeFile(file.path, opts)
                Assert.assertTrue(opts.outWidth in 1..768 && opts.outHeight > 0)
                report("Saved JPEG ${opts.outWidth} x ${opts.outHeight}")
            } finally { file.delete() }
        }
        Assert.assertNull(library.art(byteArrayOf(1,2,3).inputStream()))
    }

    @Test fun lookup() {
        val id = args.getString("videoId")
        Assume.assumeTrue(id != null)
        try {
            val sources = Youtube.resolveAudio(id!!)
            report("Android player returned ${sources.audio.size} AAC, duration ${sources.hit.seconds} s")
            Assert.assertTrue(sources.audio.isNotEmpty())
        } catch (e: Exception) {
            // Never emit the raw exception, response, title, request or media URL.
            val trace = generateSequence<Throwable>(e) { it.cause }.take(5).joinToString(" / ") {
                "${it.javaClass.simpleName} ${it.stackTrace.firstOrNull()?.methodName}:${it.stackTrace.firstOrNull()?.lineNumber}"
            }
            Assert.fail("Lookup ${classify(e)} $trace")
        }
    }

    private fun save(job: Transfer) {
        check(DownloadService.testProvider == null || DownloadService.testProvider === Youtube)
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        inst.waitForIdleSync()
        val start = SystemClock.elapsedRealtime()
        ctx.startTransfers()
        while (SystemClock.elapsedRealtime() - start < 180000) {
            val result = requireNotNull(dao.job(job.id))
            if (result.state !in listOf("Queued", "Running")) {
                Assert.assertEquals(result.reason, "Completed", result.state)
                val track = requireNotNull(dao.track(result.target!!))
                report("Cover present: ${track.art?.let { File(ctx.filesDir, it).length() > 0 } == true}")
                val asset = requireNotNull(dao.asset(track.asset!!))
                val uri = Uri.parse(asset.uri)
                Containers.validate(ctx, uri, false)
                Assert.assertEquals(asset.hash, requireNotNull(ctx.contentResolver.openInputStream(uri)).digest())
                Assert.assertTrue(asset.duration > 1000)
                if (job.batch != null) {
                    Assert.assertEquals(job.title, track.title)
                    Assert.assertTrue(dao.pending(track.id).isEmpty())
                }
                report("Verified ${if (job.batch == null) "manual" else "CSV"} ${asset.format}, ${asset.size} bytes, ${asset.duration} ms, elapsed ${SystemClock.elapsedRealtime() - start} ms")
                return
            }
            Thread.sleep(400)
        }
        Assert.fail("Timed out")
    }

    @Test fun manual() {
        val id = args.getString("videoId")
        Assume.assumeTrue(id != null)
        val old = runBlocking { dao.jobs().first() }.firstOrNull {
            it.youtube == id && it.title == "Live sample" && it.state in listOf("Failed", "Paused")
        }
        val job = old ?: Transfer(root = root(), video = false, youtube = id, title = "Live sample", artist = "Fixture")
        if (old == null) dao.put(job) else {
            dao.status(old.id, "Queued")
            report("Retrying the existing ${old.state} manual save")
        }
        save(job)
    }

    @Test fun csv() {
        Assume.assumeTrue(args.getString("liveCsv") == "sample")
        val title = args.getString("songTitle") ?: "Monkeys Spinning Monkeys"
        val artist = args.getString("artist") ?: "Kevin MacLeod"
        val csv = "title,artist\n$title,$artist"
        val data = Imports.read(listOf("fixture.csv" to csv.toByteArray()))
        Imports.start(db, root(), data)
        val old = runBlocking { dao.jobs().first() }.firstOrNull {
            it.batch != null && it.title == title && it.state in listOf("Paused", "Failed")
        }
        if (old != null) {
            val batch = requireNotNull(old.batch)
            if (old.state == "Paused") dao.resumeBatch(batch, root()) else dao.retryFailed(batch, root())
            report("Retrying the existing ${old.state} CSV save")
        }
        val job = requireNotNull(dao.next())
        check(job.batch != null && job.title == title)
        if (old == null) check(job.youtube == null) else check(old.id == job.id)
        // Some software guests route traffic without reporting an active
        // Android network. Exercise the real provider and selected folder.
        val routed = args.getString("routedNetwork") == "true"
        val previous = runBlocking { ctx.settings.data.first()[alternativeKey] }
        try {
            if (routed) {
                DownloadService.testProvider = Youtube
                runBlocking { ctx.settings.edit { it[alternativeKey] = true } }
                report("Routed test guest, live YouTube provider, alternative matches allowed.")
            }
            save(job)
        } finally {
            if (routed) {
                DownloadService.testProvider = null
                runBlocking { ctx.settings.edit {
                    if (previous == null) it.remove(alternativeKey) else it[alternativeKey] = previous
                } }
            }
        }
    }
}
