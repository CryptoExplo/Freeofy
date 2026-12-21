// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.datastore.preferences.core.*
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class UpdateTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val db = Store.get(ctx)
    private val dao = db.catalog()
    private val args = InstrumentationRegistry.getArguments()
    private val device by lazy { UiDevice.getInstance(inst) }
    private val input by lazy { Imports.read(listOf("Drive.csv" to inst.context.assets.open("Drive.csv").use { it.readBytes() })) }
    private fun report(s: String) = inst.sendStatus(0, Bundle().apply { putString("stream", "\n$s\n") })
    private fun waitFor(seconds: Int = 100, test: () -> Boolean) {
        val limit = SystemClock.elapsedRealtime() + seconds * 1000
        while (!test()) {
            if (SystemClock.elapsedRealtime() > limit) Assert.fail("Timed out waiting for fixture")
            Thread.sleep(500)
        }
    }
    private fun open() {
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        // Start user actions after the first screen is ready, even on software emulation.
        node(By.text("Downloads"))
    }
    private fun node(selector: BySelector) = requireNotNull(device.wait(Until.findObject(selector), 100000L)) { "Missing $selector" }
    private fun click(text: String) {
        val selector = By.text(text)
        if (text in setOf("Resume import", "Resume and retry failed", "Pause import") &&
            !device.wait(Until.hasObject(selector), 5000)) {
            val x = device.displayWidth / 2
            device.swipe(x, device.displayHeight * 3 / 4, x, device.displayHeight / 3, 30)
        }
        node(selector).click()
    }
    private fun root() = runBlocking { requireNotNull(ctx.settings.data.first()[folderKey]) }
    private fun fixture() = Assume.assumeTrue(args.getString("fixture") == "synthetic")
    @Test fun albumDownload() {
        fixture()
        val folder = root()
        val playlist = "PL" + uuid().replace("-", "")
        val local = Local()
        val songs = listOf("Opening", "Interlude", "Finale").mapIndexed { i, name ->
            Hit(playlist.takeLast(10) + i, name, "Fixture artist $i", 3, null)
        }
        val release = YoutubeAlbum(playlist, "Fixture record", songs)
        DownloadService.testProvider = object : Provider by local {
            override fun album(id: String): YoutubeAlbum {
                check(id == playlist)
                return release
            }
        }
        try {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/playlist?list=$playlist")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            click("Review album")
            node(By.text("Opening"))
            click("Download album")
            val targets = release.targets(release.title, release.artist).map { it.second.id }
            waitFor { targets.all { dao.track(it)?.asset != null } }
            val audio = targets.map { requireNotNull(dao.track(it)) }
            Assert.assertTrue(audio.all { dao.asset(requireNotNull(it.asset))?.present == true })
            Assert.assertEquals(songs.map { it.id }.sorted(), local.downloads.sorted())
            Assert.assertTrue(local.queries.isEmpty())
            Assert.assertEquals(targets, libraryAlbums(audio.reversed(),emptyList(),emptyList()).single().tracks.map { it.id })
            Assert.assertEquals(0,db.queueAlbum(folder,release,release.title,release.artist))
            report("Shared playlist preview and Download album saved three exact videos in order. No searches or repeat jobs.")
        } finally { DownloadService.testProvider = null }
    }

    private inner class Local(parallel: Int = 1) : Provider {
        private val searches = CountDownLatch(parallel)
        private val lookups = CountDownLatch(parallel)
        val queries = CopyOnWriteArrayList<String>()
        val downloads = CopyOnWriteArrayList<String>()
        @Volatile var block = false
        override fun search(phrase: String): List<Hit> {
            queries += phrase
            searches.countDown()
            check(searches.await(30, TimeUnit.SECONDS))
            return listOf(Hit("first", "Midnight", "Ana, Jo", 4, null), Hit("second", "New match", "Ana, Jo", 4, null))
        }
        override fun resolveAudio(id: String): Sources {
            lookups.countDown()
            check(lookups.await(30, TimeUnit.SECONDS))
            return resolve(id)
        }
        override fun resolve(id: String) = Sources(Hit(id, if (id == "first") "Midnight" else "New match",
            "Ana, Jo", 4, null), listOf(id), emptyList(), emptyList())
        override fun transfer(url: String, dest: File, report: (Int) -> Unit) {
            downloads += url
            inst.context.assets.open("tone.m4a").use { src -> dest.outputStream().use { out ->
                val bytes = ByteArray(1024)
                while (true) {
                    val n = src.read(bytes)
                    if (n < 0) break
                    out.write(bytes, 0, n)
                    while (block) { report(5); Thread.sleep(80) }
                }
            } }
            report(100)
        }
    }

    @Test fun batchQueue() {
        val memory = Room.inMemoryDatabaseBuilder(ctx, Store::class.java).build()
        try {
            val d = memory.catalog()
            memory.runInTransaction {
                repeat(801) { i ->
                    val state = when (i) {
                        0, 1 -> "Completed"
                        2 -> "Paused"
                        else -> "Queued"
                    }
                    d.put(Track(id = "t$i", video = false, title = "$i", artist = "Test",
                        asset = if (i < 2) "saved$i" else null))
                    d.put(Transfer(id = "j$i", root = "tree", video = false, title = "$i",
                        artist = "Test", youtube = null, batch = "a", target = "t$i", state = state, created = 1L))
                }
            }
            Assert.assertEquals(0, d.resumeBatch("a", "wrong folder"))
            Assert.assertEquals(1, d.resumeBatch("a", "tree"))
            Assert.assertEquals("j2", d.next()!!.id)
            d.status("j2", "Running")
            d.resolved("j2", "first")
            Assert.assertEquals("j3", d.nextSong("a", listOf("j2"))!!.id)
            Assert.assertNull(d.nextSong("b", listOf("j2")))
            d.status("j3", "Running")
            d.status("j4", "Canceled")
            d.status("j5", "Failed")
            d.pauseBatch("a")
            Assert.assertNull(d.next())
            d.put(d.track("t6")!!.copy(asset = "correction"))
            Assert.assertEquals(796, d.resumeBatch("a", "tree"))
            Assert.assertEquals(0, d.resumeBatch("a", "tree"))
            Assert.assertEquals("first", d.next()!!.youtube)
            val counts = runBlocking { d.jobs().first() }.groupingBy { it.state }.eachCount()
            Assert.assertEquals(mapOf("Completed" to 2, "Queued" to 796, "Canceled" to 1,
                "Failed" to 1, "Paused" to 1), counts)
            Assert.assertEquals(0, d.retryFailed("a", "wrong folder"))
            Assert.assertEquals(1, d.retryFailed("a", "tree"))
            Assert.assertEquals(0, d.retryFailed("a", "tree"))
            Assert.assertEquals("Queued", d.job("j5")!!.state)
            Assert.assertEquals("Paused", d.job("j6")!!.state)
            Assert.assertEquals("Canceled", d.job("j4")!!.state)
            Assert.assertEquals("Completed", d.job("j1")!!.state)
            report("801 jobs verified. Resume preserves completed tracks, canceled jobs, failures and corrections.")
        } finally { memory.close() }
    }

    // Run these two tests in separate instrumentation processes to force a cold start.
    @Test fun seedFailed() {
        fixture()
        val track = Track(id = "retry-fixture", video = false, title = "Backwards", artist = "Test", query = "Test")
        val batch = "retry-test"
        check(dao.next() == null && dao.track(track.id) == null)
        dao.put(track)
        dao.put(ImportRow("retry-row", batch, track.id, "retry-list", 5))
        dao.put(Playlist("retry-list", "Test list"))
        dao.put(Transfer(id = "retry-import", root = "old-folder", video = false, youtube = "first",
            title = track.title, artist = track.artist, state = "Failed", target = track.id, batch = batch))
        dao.put(Transfer(id = "retry-manual", root = root(), video = false, youtube = "second",
            title = "Second", artist = "Test", state = "Failed"))
    }

    @Test fun retryAfterRestart() {
        fixture()
        val local = Local()
        DownloadService.testProvider = local
        try {
            open()
            click("Downloads")
            click("Retry all failed (2)")
            waitFor { listOf("retry-import", "retry-manual").all { dao.job(it)?.state == "Completed" } }
            Assert.assertEquals(2, local.downloads.size)
            Assert.assertEquals(root(), dao.job("retry-import")?.root)
            Assert.assertEquals("retry-fixture", runBlocking { dao.entries().first() }.single { it.id == "retry-row" }.track)
            Assert.assertTrue(dao.pending("retry-fixture").isEmpty())
            report("After restarting the process the Retry all failed button saved both files and restored the playlist entry.")
        } finally { DownloadService.testProvider = null }
    }

    @Test fun restoreFailedQueue() {
        val memory = Room.inMemoryDatabaseBuilder(ctx, Store::class.java).build()
        try {
            val d = memory.catalog()
            memory.runInTransaction {
                repeat(1261) { i ->
                    val saved = i < 980
                    d.put(Track(id = "t$i", video = false, title = "Song $i", artist = "Test",
                        asset = if (saved) "asset$i" else null))
                    d.put(Transfer(id = "j$i", root = "old", video = false, youtube = "match$i",
                        title = "Song $i", artist = "Test", target = "t$i", batch = "import",
                        state = if (saved) "Completed" else "Failed"))
                }
                d.put(Transfer(id = "manual", root = "old", video = false, youtube = "manual",
                    title = "Let Down", artist = "Test", state = "Failed"))
            }
            Assert.assertEquals(0, d.retryFailed("import", "current"))
            Assert.assertEquals(282, d.retryAllFailed("current"))
            Assert.assertEquals(0, d.retryAllFailed("current"))
            val jobs = runBlocking { d.jobs().first() }
            Assert.assertEquals(980, jobs.count { it.state == "Completed" && it.root == "old" })
            Assert.assertEquals(282, jobs.count { it.state == "Queued" && it.root == "current" })
            d.status("j981", "Failed")
            Assert.assertEquals(1, d.retryWithMatch("t981", "corrected", "current"))
            Assert.assertEquals("corrected", d.job("j981")?.youtube)
            Assert.assertEquals("import", d.job("j981")?.batch)
            Assert.assertEquals(0, d.retryWithMatch("t981", "duplicate", "current"))
            d.status("j982", "Failed")
            Assert.assertEquals(1, d.retryOne("j982", "current"))
            Assert.assertEquals(0, d.retryOne("j982", "current"))
            d.status("j983", "Canceled")
            d.status("j984", "Paused")
            d.status("j985", "Failed")
            d.put(d.track("t985")!!.copy(asset = "already_saved"))
            Assert.assertEquals(0, d.retryAllFailed("current"))
            Assert.assertEquals(0, d.retryOne("j985","current"))
            report("1262 rows. Retried 281 imports and one manual download in the selected folder. Kept 980 completed rows. Preserved manual correction and avoided duplicates.")
        } finally { memory.close() }
    }

    @Test fun alternateAudio() {
        fixture()
        val local = Local()
        val job = Transfer(root = root(), video = false, youtube = "same", title = "Test", artist = "Fixture")
        var first = 0
        DownloadService.testProvider = object : Provider by local {
            override fun resolveAudio(id: String) = local.resolve(id).copy(audio = listOf("broken", "good"))
            override fun transfer(url: String, dest: File, report: (Int) -> Unit) {
                if (url == "broken") {
                    first++
                    dest.writeText("invalid media")
                    report(100)
                } else local.transfer(url, dest, report)
            }
        }
        try {
            open()
            dao.put(job)
            ctx.startTransfers()
            waitFor { dao.job(job.id)?.state !in listOf("Running", "Queued") }
            val result = requireNotNull(dao.job(job.id))
            Assert.assertEquals(result.reason, "Completed", result.state)
            Assert.assertEquals(1, first)
            Assert.assertEquals(listOf("good"), local.downloads.toList())
            val asset = requireNotNull(dao.asset(dao.track(result.target!!)!!.asset!!))
            Assert.assertEquals("same", asset.youtube)
            Assert.assertEquals(inst.context.assets.open("tone.m4a").digest(), asset.hash)
            report("Unusable first stream recovered using another AAC stream for the same match. Verified the published digest.")
        } finally { DownloadService.testProvider = null }
    }

    // Run this before largeRestart in a fresh disposable profile.
    @Test fun largeMode() {
        fixture()
        val folder = root()
        val batch = uuid()
        val local = Local()
        val provider = object : Provider by local {
            override fun search(phrase: String): List<Hit> {
                local.queries += phrase
                return listOf(Hit(phrase, phrase, "Fixture", 4, null))
            }
        }
        val jobs = List(14) { i ->
            val query = if (i == 1) "Large 0" else "Large $i"
            val track = Track(video = false, title = "Track $i", artist = "Fixture", query = query)
            dao.put(track)
            dao.put(ImportRow(uuid(), batch, track.id, null, i))
            Transfer(root = folder, video = false, title = track.title, artist = track.artist,
                youtube = null, target = track.id, batch = batch, created = i.toLong(),
                state = if (i == 13) "Failed" else "Paused").also { dao.put(it) }
        }
        DownloadService.testProvider = provider
        try {
            open()
            click("Downloads")
            if (runBlocking { ctx.settings.data.first()[largeImportKey] } != true) click("Large import mode")
            waitFor { runBlocking { ctx.settings.data.first()[largeImportKey] } == true }
            click("Resume and retry failed")
            waitFor(220) { importWaits.value[jobs[12].id]?.startsWith("Batch break") == true }
            Assert.assertEquals(12, jobs.count { dao.job(it.id)?.state == "Completed" })
            Assert.assertEquals(11, local.queries.size)
            Assert.assertEquals(11, local.downloads.size)
            val first = requireNotNull(dao.track(jobs[0].target!!)!!.asset)
            Assert.assertEquals(first, dao.track(jobs[1].target!!)!!.asset)
            Assert.assertTrue(dao.pending(jobs[1].target!!).isEmpty())
            val manual = Transfer(root = folder, video = false, youtube = "Manual", title = "Manual", artist = "Test")
            val t = SystemClock.elapsedRealtime()
            dao.put(manual)
            ctx.startTransfers()
            waitFor(25) { dao.job(manual.id)?.state == "Completed" }
            Assert.assertFalse("Manual save waited for the batch", "Large 12" in local.downloads)
            report("Manual save finished during the batch break in ${SystemClock.elapsedRealtime() - t} ms.")
            waitFor(100) { jobs.all { dao.job(it.id)?.state == "Completed" } }
            Assert.assertEquals(13, local.queries.size)
            Assert.assertEquals(14, local.downloads.size)
            report("14 imported rows finished after one tap. Repeated match reused a verified file. One additional manual save.")
        } finally {
            dao.pauseBatch(batch)
            DownloadService.testProvider = null
        }
    }

    // Optional setup for repeating the cold-start test in an existing fixture profile.
    @Test fun enableLargeForRestart() {
        fixture()
        runBlocking { ctx.settings.edit { it[largeImportKey] = true } }
    }

    @Test fun largeRestart() {
        fixture()
        Assert.assertTrue(runBlocking { ctx.settings.data.first()[largeImportKey] } == true)
        val folder = root()
        val batch = uuid()
        val local = Local()
        fun pending(id: String, reason: String): Transfer {
            val track = Track(video = false, title = id, artist = "Test", query = id)
            dao.put(track)
            return Transfer(root = folder, video = false, youtube = id, title = id, artist = "Test",
                target = track.id, batch = batch, state = "Paused", reason = reason).also { dao.put(it) }
        }
        // A previous run may already have saved the synthetic audio. Use a
        // new match so the test also checks exactly one provider transfer.
        val interruptedMatch = "Restart-" + uuid()
        val stopped = pending(interruptedMatch, "Interrupted. Retry to restart.")
        val deliberate = pending("Paused", "Paused by you")
        val verify = pending("Verify", Problem.VERIFICATION.label)
        DownloadService.testProvider = local
        try {
            open()
            waitFor { dao.job(stopped.id)?.state == "Completed" }
            Assert.assertEquals("Paused", dao.job(deliberate.id)?.state)
            Assert.assertEquals("Paused", dao.job(verify.id)?.state)
            Assert.assertEquals(listOf(interruptedMatch), local.downloads.toList())
            report("Large mode survived restart and restored only an interrupted row. User pause and verification remained paused.")
        } finally {
            dao.pauseBatch(batch)
            dao.status(deliberate.id, "Canceled")
            dao.status(verify.id, "Canceled")
            runBlocking { ctx.settings.edit { it.remove(largeImportKey) } }
            DownloadService.testProvider = null
        }
    }

    @Test fun linkVerifiedLocalSong() {
        fixture()
        val memory = Room.inMemoryDatabaseBuilder(ctx, Store::class.java).build()
        val audio = File(ctx.cacheDir, uuid() + ".m4a")
        val previous = runBlocking { ctx.settings.data.first()[folderKey] }
        val folder = previous ?: "fixture"
        try {
            if (previous == null) runBlocking { ctx.settings.edit { it[folderKey] = folder } }
            val d = memory.catalog()
            val library = Library(ctx, memory)
            inst.context.assets.open("tone.m4a").use { input -> audio.outputStream().use { input.copyTo(it) } }
            val asset = Asset(root = folder, uri = android.net.Uri.fromFile(audio).toString(), path = audio.name,
                hash = audio.inputStream().digest(), size = audio.length(), duration = 3000, format = "m4a")
            val track = Track(title = "Tone", artist = "Test", video = false)
            val job = Transfer(root = folder, title = track.title, artist = track.artist, batch = "import", video = false,
                target = track.id, youtube = "match", state = "Paused", reason = Problem.VERIFICATION.label)
            val match = LocalMatch(job, asset)
            d.put(asset)
            d.put(track)
            d.put(job)
            d.put(ImportRow("first", "import", track.id, "list", 7))
            d.put(ImportRow("repeat", "import", track.id, "list", 19))
            d.status(job.id, "Canceled")
            Assert.assertFalse(runBlocking { library.linkLocal(match) })
            d.put(job)
            val bytes = audio.readBytes()
            audio.appendText("changed")
            Assert.assertFalse(runBlocking { library.linkLocal(match) })
            Assert.assertEquals(job, d.job(job.id))
            audio.writeBytes(bytes)
            Assert.assertTrue(runBlocking { library.linkLocal(match) })
            Assert.assertFalse(runBlocking { library.linkLocal(match) })
            Assert.assertEquals(asset.id, d.track(track.id)?.asset)
            Assert.assertEquals("Completed", d.job(job.id)?.state)
            Assert.assertEquals(listOf(7, 19), runBlocking { d.entries().first() }.map { it.position })
            Assert.assertTrue(d.pending(track.id).isEmpty())
        } finally {
            if (previous == null) runBlocking { ctx.settings.edit { it.remove(folderKey) } }
            memory.close()
            audio.delete()
        }
    }

    @Test fun recoverVerification() {
        val memory = Room.inMemoryDatabaseBuilder(ctx, Store::class.java).build()
        try {
            val d = memory.catalog()
            memory.runInTransaction {
                repeat(1181) { i ->
                    val done = i < 1076
                    val song = Track(video = false, title = "Track $i", artist = "Test",
                        asset = if (done) "file$i" else null)
                    d.put(song)
                    d.put(Transfer(root = "old", video = false, title = song.title, artist = song.artist,
                        youtube = "match$i", target = song.id, batch = "spotify",
                        state = if (done) "Completed" else "Paused",
                        reason = if (done) "" else "YouTube requires sign-in or human verification. Automatic retries have stopped."))
                }
                for (state in listOf("Failed", "Canceled", "Paused")) {
                    val song = Track(video = false, title = state, artist = "Test")
                    d.put(song)
                    d.put(Transfer(root = "old", video = false, title = state, artist = song.artist,
                        youtube = null, target = song.id, batch = "spotify", state = state, reason = "Other"))
                }
            }
            val before = runBlocking { d.jobs().first() }
            Assert.assertEquals(105, d.recoverBatch("spotify", "current", Problem.VERIFICATION.label))
            Assert.assertEquals(0, d.recoverBatch("spotify", "current", Problem.VERIFICATION.label))
            val after = runBlocking { d.jobs().first() }
            Assert.assertEquals(before.map {
                if (it.needsVerification) it.copy(root = "current", state = "Queued", reason = "") else it
            }.toSet(), after.toSet())
            val first = requireNotNull(d.next())
            d.status(first.id, "Running")
            d.pauseAll(Problem.VERIFICATION.label)
            d.pauseForVerification(Problem.VERIFICATION.label)
            Assert.assertNull(d.next())
            Assert.assertEquals(105, runBlocking { d.jobs().first() }.count { it.needsVerification })
        } finally { memory.close() }
    }

    @Test fun recoverMixedFolders() {
        val memory = Room.inMemoryDatabaseBuilder(ctx, Store::class.java).build()
        try {
            val d = memory.catalog()
            memory.runInTransaction {
                repeat(1261) { i ->
                    val state = when {
                        i < 980 -> "Completed"
                        i < 994 -> "Failed"
                        else -> "Paused"
                    }
                    val track = Track(video = false, title = "$i", artist = "Test",
                        asset = if (i < 980) "asset$i" else null)
                    d.put(track)
                    d.put(Transfer(root = if (i < 982) "old" else "current", video = false,
                        youtube = "$i", target = track.id, batch = "import", title = "$i", artist = "Test",
                        reason = if (i < 980) "" else "previous failure", state = state))
                }
            }
            val before = runBlocking { d.jobs().first() }.filter { it.state == "Completed" }
            Assert.assertEquals(980, before.size)
            Assert.assertEquals(281, d.recoverBatch("import", "current"))
            val after = runBlocking { d.jobs().first() }
            Assert.assertEquals(before.toSet(), after.filter { it.state == "Completed" }.toSet())
            Assert.assertEquals(281, after.count { it.state == "Queued" && it.root == "current" && it.reason.isEmpty() })
            val queued = after.first { it.state == "Queued" }
            d.put(queued.copy(id = uuid(), state = "Failed", root = "old"))
            d.recoverBatch("import", "current")
            Assert.assertEquals(281, runBlocking { d.jobs().first() }.count { it.state == "Queued" })
            report("1,261 rows across two folders. Preserved 980 completed and queued 14 failed plus 267 paused.")
        } finally { memory.close() }
    }

    @Test fun recoverAudio() {
        fixture()
        val folder = root()
        val prefs = runBlocking { ctx.settings.data.first() }
        val batch = uuid()
        val local = Local()
        val tone = File("/data/local/tmp/tone0110.webm")
        val playlist = Playlist(title = "Recovery")
        dao.put(playlist)
        val jobs = listOf("dead", "webm", "chosen").mapIndexed { i, id ->
            val track = Track(video = false, title = "Midnight", artist = "Ana, Jo", query = "Midnight Ana")
            dao.put(track)
            dao.put(ImportRow(uuid(), batch, track.id, playlist.id, i))
            Transfer(root = "old", video = false, youtube = id, target = track.id, batch = batch,
                title = track.title, artist = track.artist, state = if (i == 0) "Paused" else "Failed").also { dao.put(it) }
        }
        DownloadService.testProvider = object : Provider by local {
            override fun resolveAudio(id: String) = when (id) {
                "dead", "chosen" -> throw Failure(Problem.UNAVAILABLE)
                "webm" -> local.resolve(id).copy(audio = emptyList(), webm = listOf("opus"))
                else -> local.resolve(id)
            }
            override fun transfer(url: String, dest: File, report: (Int) -> Unit) {
                if (url == "opus") {
                    tone.copyTo(dest, overwrite = true)
                    report(100)
                } else local.transfer(url, dest, report)
            }
        }
        try {
            runBlocking { ctx.settings.edit {
                it[largeImportKey] = false
                it[alternativeKey] = true
                it[manualMatchKey] = setOf(requireNotNull(jobs.last().target))
            } }
            open()
            Assert.assertEquals(3, dao.recoverBatch(batch, folder))
            ctx.startTransfers()
            waitFor(160) { jobs.all { dao.job(it.id)?.state in setOf("Completed", "Failed") } }
            jobs.take(2).forEachIndexed { i, job ->
                val result = requireNotNull(dao.job(job.id))
                Assert.assertEquals(result.reason, "Completed", result.state)
                val asset = requireNotNull(dao.asset(requireNotNull(dao.track(job.target!!)!!.asset)))
                Assert.assertEquals(if (i == 0) "first" else "webm", asset.youtube)
                Assert.assertEquals(if (i == 0) "m4a" else "webm", asset.format)
                if (i == 1) Assert.assertEquals(tone.inputStream().digest(), asset.hash)
                Containers.validate(ctx, android.net.Uri.parse(asset.uri), false)
                Assert.assertTrue(dao.pending(requireNotNull(job.target)).isEmpty())
            }
            Assert.assertEquals(2, runBlocking { dao.entries().first() }.count { it.playlist == playlist.id })
            Assert.assertEquals("Failed", dao.job(jobs.last().id)?.state)
            Assert.assertEquals(1, local.queries.size)
            report("Recovered unavailable match and Opus-only song into playlist. Kept manual selection pinned.")
        } finally {
            jobs.forEach { dao.status(it.id, "Canceled") }
            runBlocking { ctx.settings.edit {
                it[largeImportKey] = prefs[largeImportKey] ?: false
                it[alternativeKey] = prefs[alternativeKey] ?: false
                it[manualMatchKey] = prefs[manualMatchKey].orEmpty()
            } }
            DownloadService.testProvider = null
        }
    }

    @Test fun continuousImport() {
        fixture()
        val root = root()
        val oldSlots = runBlocking { ctx.settings.data.first()[slotsKey] }
        val batch = uuid()
        val local = Local()
        val items = List(24) { i ->
            val track = Track(video = false, title = "Test song ${i+1}", artist = "Fixture", query = "Song ${i+1}")
            dao.put(track)
            Transfer(root = root, video = false, title = track.title, artist = track.artist,
                youtube = null, target = track.id, batch = batch, state = "Paused").also { dao.put(it) }
        }
        val attempts = mutableMapOf<String,Int>()
        val matches = mutableListOf<String>()
        DownloadService.testProvider = object : Provider by local {
            override fun search(phrase: String): List<Hit> {
                matches += phrase
                return listOf(Hit(phrase, phrase, "Fixture", 4, null))
            }
            override fun resolveAudio(id: String): Sources {
                val count = (attempts[id] ?: 0) + 1
                attempts[id] = count
                if (id == "Song 11" && count == 1 || id == "Song 16") throw Failure(Problem.NETWORK)
                if (id == "Song 21" && count == 1) throw Failure(Problem.LIMIT, 1500)
                return local.resolve(id)
            }
        }
        try {
            runBlocking { ctx.settings.edit { it[slotsKey] = 1 } }
            open()
            Assert.assertEquals(24, dao.resumeBatch(batch, root))
            ctx.startTransfers()
            waitFor(240) { dao.job(items.last().id)?.state == "Completed" }
            val results = items.map { requireNotNull(dao.job(it.id)) }
            Assert.assertEquals(23, results.count { it.state == "Completed" })
            Assert.assertEquals("Failed", results[15].state)
            Assert.assertTrue(results.all { it.provisional == null })
            Assert.assertEquals(24, matches.size)
            Assert.assertEquals(2, attempts["Song 11"])
            Assert.assertEquals(3, attempts["Song 16"])
            Assert.assertEquals(2, attempts["Song 21"])
            Assert.assertEquals(23, local.downloads.size)
            report("One resume. 24 matches, 23 saves. Song 11 recovered after a network error. Song 16 failed alone. Song 21 recovered after a cooldown. Song 24 completed.")
        } finally {
            dao.pauseBatch(batch)
            DownloadService.testProvider = null
            runBlocking { ctx.settings.edit { if (oldSlots == null) it.remove(slotsKey) else it[slotsKey] = oldSlots } }
        }
    }

    @Test fun parallelImport() {
        fixture()
        val folder = root()
        val batch = uuid()
        val provider = Local(3).apply { block = true }
        val items = List(6) { i ->
            val track = Track(video = false, title = "Same title", artist = "Fixture $i", query = "Batch $i",
                album = "Album ${i % 2}")
            dao.put(track)
            Transfer(root = folder, video = false, title = track.title, artist = track.artist,
                youtube = null, target = track.id, batch = batch).also { dao.put(it) }
        }
        val before = dao.allAssets().size
        DownloadService.testProvider = provider
        try {
            open()
            ctx.startTransfers()
            waitFor { provider.downloads.size >= 3 }
            Assert.assertEquals(3, provider.downloads.size)
            Assert.assertEquals(3, items.count { dao.job(it.id)?.state == "Running" })
            click("Downloads")
            click("Pause import")
            waitFor { items.all { !File(ctx.cacheDir, it.id).exists() } }
            Assert.assertEquals(before, dao.allAssets().size)
            Assert.assertTrue(items.all { dao.job(it.id)?.state == "Paused" })
            provider.block = false
            click("Resume import")
            waitFor(180) { items.all { dao.job(it.id)?.state == "Completed" } }
            Assert.assertEquals(6, provider.queries.size)
            Assert.assertEquals(6, provider.queries.toSet().size)
            Assert.assertEquals(before + 6, dao.allAssets().size)
            val saved = items.mapIndexed { i, item ->
                val track = requireNotNull(dao.track(item.target!!))
                Assert.assertEquals("Same title", track.title)
                Assert.assertEquals("Fixture $i", track.artist)
                Assert.assertEquals("Album ${i % 2}", track.album)
                requireNotNull(dao.asset(track.asset!!))
            }
            Assert.assertEquals(6, saved.map { it.uri }.toSet().size)
            Assert.assertEquals(6, saved.map { it.path }.toSet().size)
            Assert.assertTrue(saved.all { it.path.substringBeforeLast('/') == "Audio" })
            Assert.assertTrue(items.all { dao.job(it.id)?.provisional == null })
            report("Three concurrent searches, lookups and transfers. Six same-title songs saved in Audio with distinct names and original artists and albums.")
        } finally {
            provider.block = false
            dao.pauseBatch(batch)
            DownloadService.testProvider = null
        }
    }

    @Test fun legacyReimport() {
        val memory = Room.inMemoryDatabaseBuilder(ctx, Store::class.java).build()
        try {
            val d = memory.catalog()
            val noId = Preview(input.rows.map { it.copy(external = null, album = "") }, 0)
            Imports.start(memory, "tree", noId)
            val old = d.allTracks().single().copy(asset = "manual", editTitle = "Keep me")
            d.put(old)
            finishRows(d, old.id)
            d.status(d.next()!!.id, "Completed")
            Imports.start(memory, "tree", input)
            Imports.start(memory, "tree", Preview(input.rows.map { it.copy(title = "Different title") }, 0))
            Imports.start(memory, "tree", noId)
            Assert.assertEquals(old, d.allTracks().single())
            Assert.assertEquals(old.id, d.links().single().track)
            Assert.assertEquals(3, d.imported().size)
            Assert.assertNull(d.next())
            val separate = input.rows.first().copy(external = "spotify:track:1234567890123456789013")
            Imports.start(memory, "tree", Preview(listOf(separate), 0))
            Assert.assertEquals(2, d.allTracks().size)
            Assert.assertNotEquals(old.id, d.next()!!.target)
        } finally { memory.close() }
    }

    @Test fun upgrade() {
        fixture()
        runBlocking {
            val a = Appearance(ctx.settings.data.first())
            Setting.entries.forEach { Assert.assertEquals(it.default, a[it]) }
            val tone = dao.allTracks().first { it.title == "Freeofy Loop" }
            val before = dao.lists().first().single { it.title == "Before" }
            Assert.assertTrue(tone.id in dao.favorites().first())
            Assert.assertEquals(tone.id, dao.entries().first().single { it.playlist == before.id }.track)
            Assert.assertEquals(root(), dao.asset(tone.asset!!)!!.root)
            report("0.1.0 favorite, playlist membership, asset, folder and default appearance verified.")
        }
    }

    @Test fun pickerImport() {
        fixture()
        val provider = Local()
        DownloadService.testProvider = provider
        try {
            val first = input.rows.first()
            val initial = dao.allAssets().size
            val existing = dao.allTracks().firstOrNull { it.source == first.identity && it.asset != null }
            open()
            click("Settings")
            click("Migrate a music library")
            report("Select Drive.csv in DocumentsUI if it is outside the current folder.")
            click("Drive.csv")
            node(By.textContains("1 distinct song · 2 playlists"))
            Assert.assertTrue(provider.queries.isEmpty())
            click("Start import")
            waitFor { dao.allTracks().any { it.source == first.identity && it.asset != null } }
            val t = dao.allTracks().single { it.source == first.identity }
            val saved = requireNotNull(t.asset)
            if (existing == null) {
                Assert.assertEquals(listOf(first.query), provider.queries.toList())
                Assert.assertEquals(listOf("first"), provider.downloads.toList())
                Assert.assertEquals(initial + 1, dao.allAssets().size)
                report("Initial import used one original query, first result and one audio asset.")
            } else {
                Assert.assertTrue(provider.queries.isEmpty() && provider.downloads.isEmpty())
                Assert.assertEquals(existing.asset, saved)
                Assert.assertEquals(initial, dao.allAssets().size)
            }
            fun verify(asset: String) = runBlocking {
                Assert.assertEquals(1, dao.favorites().first().count { it == t.id })
                val lists = dao.lists().first().associate { it.id to it.title }
                val entries = dao.entries().first().filter { it.track == t.id }
                Assert.assertEquals(listOf(1,2), entries.filter { lists[it.playlist] == "Drive" }.map { it.position })
                Assert.assertEquals(1, entries.single { lists[it.playlist] == "Evening" }.position)
                Assert.assertEquals(3, entries.size)
                entries.forEach { Assert.assertEquals(asset, dao.track(it.track)?.asset) }
            }
            verify(saved)
            Imports.start(db, root(), input)
            Assert.assertNull(dao.next())
            verify(saved)
            report("UI preview, one favorite, three ordered entries and idempotent reimport verified.")
            click("Library")
            node(By.desc("Options for ${t.name}")).click()
            click("Replace match")
            node(By.desc("Search YouTube")).click()
            click("New match")
            click("Save audio")
            waitFor { dao.track(t.id)?.asset != saved }
            val updated = requireNotNull(dao.track(t.id)?.asset)
            Assert.assertEquals("second", dao.asset(updated)?.youtube)
            Imports.start(db, root(), input)
            verify(updated)
            Assert.assertNull(dao.next())
            report("Replace match committed a new asset to all three occurrences and survived another import.")
        } finally { DownloadService.testProvider = null }
    }

    // Offline exercise of the foreground service, HTTP block assembly and SAF commit.
    // The first source goes away after two blocks, as in the live regression.
    @Test fun refreshMidSong() {
        fixture()
        val source = File("/data/local/tmp/long011.m4a")
        val bytes = source.readBytes()
        require(bytes.size > 2 * MEDIA_BLOCK)
        val initial = dao.allAssets().size
        val job = Transfer(root = root(), video = false, youtube = "fixture", title = "Refresh", artist = "Synthetic")
        var resolutions = 0
        var blocks = 0
        DownloadService.testProvider = object : Provider {
            override fun search(phrase: String): List<Hit> = error("Already matched")
            override fun resolve(id: String) = Sources(Hit(id, "Refresh", "Synthetic", 600, null),
                listOf("source${++resolutions}"), emptyList(), emptyList())
            override fun transfer(url: String, dest: File, report: (Int) -> Unit) {
                copyMedia(dest, report) { headers ->
                    val range = headers.getValue("Range").single().removePrefix("bytes=")
                    val first = range.substringBefore('-').toInt()
                    val last = range.substringAfter('-').toInt()
                    if (first > 0) check(headers["If-Range"] == listOf("\"$url\""))
                    val response = Response.Builder().protocol(Protocol.HTTP_1_1).message("Fixture")
                        .request(Request.Builder().url("https://example.invalid/$url").build())
                    if (url == "source1" && first == 2 * MEDIA_BLOCK.toInt()) {
                        response.code(410).body(ByteArray(0).toResponseBody()).build()
                    } else {
                        blocks++
                        response.code(206).header("Content-Range", "bytes $range/${bytes.size}")
                            .header("ETag", "\"$url\"")
                            .body(bytes.copyOfRange(first, last + 1).toResponseBody()).build()
                    }
                }
            }
        }
        try {
            open()
            dao.put(job)
            val start = SystemClock.elapsedRealtime()
            ctx.startTransfers()
            waitFor(180) { dao.job(job.id)?.state !in listOf("Queued", "Running") }
            val done = requireNotNull(dao.job(job.id))
            Assert.assertEquals(done.reason, "Completed", done.state)
            Assert.assertEquals(2, resolutions)
            Assert.assertEquals(initial + 1, dao.allAssets().size)
            val asset = requireNotNull(dao.asset(requireNotNull(dao.track(done.target!!)!!.asset)))
            Assert.assertEquals(source.inputStream().digest(), asset.hash)
            Assert.assertTrue(kotlin.math.abs(asset.duration - 600000L) < 500)
            Assert.assertNull(done.provisional)
            report("Recovered after two blocks. $blocks blocks read, ${asset.size} bytes, ${asset.duration} ms, one verified file. Offline elapsed ${SystemClock.elapsedRealtime() - start} ms.")
        } finally { DownloadService.testProvider = null }
    }

    @Test fun interruption() {
        fixture()
        val p = Local().apply { block = true }
        DownloadService.testProvider = p
        val initial = dao.allAssets().size
        val job = Transfer(root = root(), video = false, youtube = "first", title = "Pause test", artist = "Synthetic")
        try {
            dao.put(job)
            open()
            ctx.startTransfers()
            waitFor { File(ctx.cacheDir, job.id + "/a.mp4").length() > 0 }
            dao.status(job.id, "Paused")
            waitFor { !File(ctx.cacheDir, job.id).exists() }
            Assert.assertEquals(initial, dao.allAssets().size)
            Assert.assertNull(dao.job(job.id)?.provisional)
            dao.status(job.id, "Queued")
            ctx.startTransfers()
            waitFor { File(ctx.cacheDir, job.id + "/a.mp4").length() > 0 }
            dao.status(job.id, "Canceled")
            waitFor { !File(ctx.cacheDir, job.id).exists() }
            Assert.assertEquals(initial, dao.allAssets().size)
            p.block = false
            dao.status(job.id,"Queued")
            ctx.startTransfers()
            waitFor { dao.job(job.id)?.state == "Completed" }
            Assert.assertEquals(initial + 1, dao.allAssets().size)
            Assert.assertNull(dao.job(job.id)?.provisional)
            report("Paused and canceled in-flight transfers cleaned up. Retry published one verified asset.")
        } finally { p.block = false; DownloadService.testProvider = null }
    }

    @Test fun stylePersistence() {
        fixture()
        val stage = args.getString("style")
        Assume.assumeTrue(stage in listOf("save","restore","reset"))
        val original = root()
        runBlocking {
            val storage = ctx.settings
            if (stage == "save") storage.edit { p ->
                Setting.entries.forEach { p[it.pref] = (it.default + 1) % it.values.size }
                p[stringPreferencesKey("appearance.tabs")] = "3102"
                p[stringPreferencesKey("appearance.accent")] = "00AABB"
            }
            if (stage == "reset") storage.edit { clearAppearance(it) }
            val a = Appearance(storage.data.first())
            Setting.entries.forEach { s ->
                Assert.assertEquals(if (stage == "reset") s.default else (s.default+1) % s.values.size, a[s])
            }
            Assert.assertEquals(if (stage == "reset") "429CFF" else "00AABB", a.accent)
            Assert.assertEquals(if (stage == "reset") listOf(4,1,0,2,3) else listOf(4,3,1,0,2), a.tabs)
            Assert.assertEquals(original, root())
            report("Appearance $stage · all ${Setting.entries.size} controls, accent, tab order and folder verified.")
        }
    }
}
