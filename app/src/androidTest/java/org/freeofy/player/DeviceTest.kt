// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.datastore.preferences.core.edit
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class DeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val db = Store.get(ctx)
    private val dao = db.catalog()
    private val args = InstrumentationRegistry.getArguments()
    private fun report(message: String) {
        inst.sendStatus(0, Bundle().apply { putString("stream", "\n$message\n") })
    }
    private fun root(): String = runBlocking { requireNotNull(ctx.settings.data.first()[folderKey]) }
    private fun waitFor(seconds: Int, test: () -> Boolean) {
        val until = android.os.SystemClock.elapsedRealtime() + seconds * 1000L
        while (!test()) {
            if (android.os.SystemClock.elapsedRealtime() >= until) Assert.fail("Condition timed out")
            Thread.sleep(500)
        }
    }

    @Test fun roomOccurrences() {
        val memory = Room.inMemoryDatabaseBuilder(ctx, Store::class.java).build()
        try {
            val input = "title,artist,playlist,position\nSun,Sea,A,0\nSun,Sea,A,1\nSun,Sea,B,0"
            val preview = Imports.read(listOf("set.csv" to input.toByteArray()))
            Imports.start(memory, "tree", preview)
            val d = memory.catalog()
            val t = d.allTracks().single()
            val id = d.next()!!.id
            memory.runInTransaction {
                d.put(t.copy(asset = "old"))
                finishRows(d, t.id)
                d.status(id, "Completed")
            }
            Imports.start(memory, "tree", preview)
            runCatching { memory.runInTransaction {
                d.put(t.copy(asset = "broken"))
                throw IllegalStateException()
            } }
            Assert.assertEquals("old", d.track(t.id)?.asset)
            d.put(t.copy(asset = "replacement"))
            runBlocking {
                Assert.assertEquals(1, d.jobs().first().size)
                Assert.assertEquals(listOf(t.id), d.favorites().first())
                Assert.assertEquals(listOf(t.id,t.id,t.id), d.entries().first().map { it.track })
                Assert.assertEquals("replacement", d.track(t.id)?.asset)
            }
        } finally { memory.close() }
    }

    @Test fun csvAlbumChoices() {
        val db = Room.inMemoryDatabaseBuilder(ctx, Store::class.java).build()
        try {
            val d = db.catalog()
            val header = "Title,Artist,Album,Album Artist,Disc Number,Track Number\n"
            val csv = header + "Last,Guest,Sun,Band,2,1\nSecond,Band,Sun,Band,1,2\n" +
                "First,Band,Sun,Band,1,1\nFirst,Band,Sun,Band,1,1\nOther,Other,Sun,Other,1,1\n" +
                "Saved,Band,Live,Band,1,1\nUntagged,Band,,Band,1,2"
            val docs = listOf(Document("Albums.csv") { csv.byteInputStream() },
                Document("Songs.csv") { (header + "Unselected,Band,Sun,Band,1,3\nFirst,Band,Leak,Band,1,1").byteInputStream() })
            val reviews = Imports.review(docs)
            val c = requireNotNull(reviews[0].columns)
            fun start(mode: CsvAlbums) {
                val mapped = Imports.review(docs, mapOf(0 to c.copy(filename = true, albums = mode)))
                Imports.start(db, "tree", Imports.combine(mapped))
            }
            val key = reviews[0].preview.rows.single { it.title == "Saved" }.identity
            val saved = Track(video = false, title = "Saved", artist = "Band", source = key,
                asset = "original", editTitle = "User edit", editArtist = "Other credit", editArt = "cover")
            d.put(saved)
            val manual = CustomAlbum(title = "My own", artist = "")
            d.put(manual)
            d.put(AlbumEntry(manual.id, saved.id, 0))
            fun albums() = runBlocking { libraryAlbums(d.allTracks(), d.customAlbums().first(), d.albumEntries().first()) }
            start(CsvAlbums.NEW)
            Assert.assertEquals(listOf(manual.id), albums().map { it.id })
            val jobs = runBlocking { d.jobs().first() }
            Assert.assertEquals(6, jobs.size)
            jobs.reversed().forEach { job ->
                val track = requireNotNull(d.track(requireNotNull(job.target)))
                d.put(track.copy(asset = "audio"))
                finishRows(d, track.id)
                d.status(job.id, "Completed")
            }
            val result = albums()
            Assert.assertEquals(3, result.size)
            Assert.assertEquals(listOf("First","Second","Last"), result.single { it.artist == "Band" }.tracks.map { it.title })
            Assert.assertEquals(1, result.single { it.artist == "Other" }.tracks.size)
            Assert.assertEquals(listOf(saved), result.single { it.id == manual.id }.tracks)
            Assert.assertEquals(7, runBlocking { d.entries().first() }.size)
            Assert.assertFalse(saved.id in runBlocking { d.favorites().first() })
            val before = d.allTracks()
            val playlists = runBlocking { d.entries().first() }
            start(CsvAlbums.NONE)
            start(CsvAlbums.NEW)
            Assert.assertEquals(result, albums())
            repeat(2) { start(CsvAlbums.INCLUDE_SAVED) }
            Assert.assertEquals(4, albums().size)
            Assert.assertEquals(listOf(saved),albums().single { it.title == "Live" }.tracks)
            Assert.assertEquals(before, d.allTracks())
            Assert.assertEquals(playlists, runBlocking { d.entries().first() })
            Assert.assertEquals(jobs.size, runBlocking { d.jobs().first() }.size)
            Assert.assertNull(d.next())
            report("Per-file selection, saved-song exclusion, optional links, disc order and repeat import verified.")
        } finally { db.close() }
    }

    @Test fun albumBackup() {
        val memory = Room.inMemoryDatabaseBuilder(ctx, Store::class.java).build()
        val json = File.createTempFile("albums", ".json", ctx.cacheDir)
        try {
            val song = Track(video = false, title = "Opening", artist = "Guest", album = "Live",
                albumArtist = "Band", trackNumber = 2, asset = "tone", source = YT_ALBUM + "test")
            val audio = Asset("tone", "tree", "uri", "Audio/tone.m4a", "a".repeat(64), 3, 3000, format = "m4a")
            val bonus = Track(video = false, title = "Encore", artist = "Band")
            val custom = CustomAlbum(title = "My mix", artist = "Band")
            val auto = libraryAlbums(listOf(song),emptyList(),emptyList()).single()
            val d = memory.catalog()
            d.put(custom)
            memory.appendSongs(custom.id, listOf(bonus.id,song.id))
            memory.appendSongs(custom.id, listOf(song.id))
            memory.appendSongs(auto.id, listOf(bonus.id))
            val members = runBlocking { d.albumEntries().first() }
            Assert.assertEquals(3, members.size)
            Backup.write(ctx,Uri.fromFile(json),listOf(song,bonus),mapOf(audio.id to audio),emptyList(),emptyList(),
                emptyList(),listOf(custom),members)
            d.clearAlbum(auto.id)
            d.clearAlbum(custom.id)
            d.deleteAlbum(custom.id)
            repeat(2) { Backup.restore(ctx,Uri.fromFile(json),memory) }
            val albums = runBlocking { libraryAlbums(d.allTracks(), d.customAlbums().first(),d.albumEntries().first()) }
            Assert.assertEquals(listOf(bonus.id,song.id), albums.single { it.custom }.tracks.map { it.id })
            Assert.assertEquals(listOf(song.id,bonus.id), albums.single { it.id == auto.id }.tracks.map { it.id })
            Assert.assertEquals(2, d.track(song.id)?.trackNumber)
        } finally { memory.close(); json.delete() }
    }

    @Test fun portableBackup() {
        Assume.assumeTrue(args.getString("offline") == "true")
        val tree = root()
        val tone = dao.allTracks().first { it.title == "Freeofy Loop" }
        val old = dao.asset(tone.asset!!)!!
        val track = tone.copy(id = uuid(), video = true, editTitle = "My loop", editArtist = "Local edit")
        val list = Playlist(title = "Offline")
        val occurrences = (0..1).map { Entry(playlist = list.id, track = track.id, position = it) }
        val memory = Room.inMemoryDatabaseBuilder(ctx, Store::class.java).build()
        val json = File.createTempFile("test", ".json", ctx.cacheDir)
        val playlist = File.createTempFile("test", ".m3u8", ctx.cacheDir)
        try {
            Backup.write(ctx, Uri.fromFile(json), listOf(track), mapOf(old.id to old), listOf(track.id),
                listOf(list), occurrences)
            Backup.m3u(ctx, Uri.fromFile(playlist), listOf(old, old))
            Assert.assertEquals(listOf("#EXTM3U", "./" + old.path, "./" + old.path), playlist.readLines())
            val d = memory.catalog()
            Backup.restore(ctx, Uri.fromFile(json), memory)
            val missing = d.asset(d.track(track.id)!!.asset!!)!!
            Assert.assertFalse(missing.present)
            Assert.assertEquals("", missing.uri)
            Library(ctx, memory).scan(tree)
            Assert.assertFalse(d.track(track.id)!!.video)
            d.put(d.track(track.id)!!.copy(video = true))
            Library(ctx, memory).scan(tree)
            Backup.restore(ctx, Uri.fromFile(json), memory)
            val linked = d.track(track.id)!!
            Assert.assertFalse(linked.video)
            Assert.assertEquals("My loop", linked.name)
            Assert.assertEquals("Local edit", linked.by)
            val asset = d.asset(linked.asset!!)!!
            Assert.assertTrue(asset.present && asset.duration > 0)
            Assert.assertEquals(old.uri, asset.uri)
            Assert.assertEquals(old.hash, asset.hash)
            runBlocking {
                Assert.assertEquals(occurrences, d.entries().first())
                Assert.assertEquals(listOf(track.id), d.favorites().first())
            }
            val valid = json.readText()
            json.writeText(valid.replace(old.path, "../outside"))
            Assert.assertTrue(runCatching { Backup.restore(ctx, Uri.fromFile(json), memory) }.isFailure)
            report("JSON restored twice, relinked by hash after scan, edits and duplicate entries retained. M3U8 relative paths and traversal rejection verified.")
        } finally { json.delete(); playlist.delete(); memory.close() }
    }

    @Test fun offlineSession() {
        val stage = args.getString("session")
        Assume.assumeTrue(stage == "save" || stage == "restore")
        val tone = dao.allTracks().first { it.title == "Freeofy Loop" }
        val file = dao.asset(tone.asset!!)!!
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val future = inst.runOnMainSyncResult { MediaController.Builder(ctx, ctx.token()).buildAsync() }
        val controller = future.get(120, TimeUnit.SECONDS)
        try {
            if (stage == "save") {
                inst.runOnMainSync {
                    controller.setMediaItems(listOf(tone.media(file), tone.media(file)), 1, 0L)
                    controller.repeatMode = Player.REPEAT_MODE_ONE
                    controller.shuffleModeEnabled = true
                    controller.prepare()
                    controller.play()
                }
                waitFor(90) { inst.runOnMainSyncResult { controller.isPlaying } }
                inst.runOnMainSync { controller.pause(); controller.seekTo(1600L) }
                waitFor(30) { dao.playback()?.let {
                    it.queue == tone.id + "," + tone.id && it.current == 1 && it.position in 1500L..1700L &&
                        it.repeat == Player.REPEAT_MODE_ONE && it.shuffle
                } == true }
                report("MediaSession played offline and saved two occurrences, index, playhead, shuffle and repeat.")
            } else {
                waitFor(90) { inst.runOnMainSyncResult { controller.playbackState == Player.STATE_READY } }
                inst.runOnMainSync {
                    Assert.assertEquals(2, controller.mediaItemCount)
                    Assert.assertEquals(1, controller.currentMediaItemIndex)
                    Assert.assertEquals(tone.id, controller.currentMediaItem?.mediaId)
                    Assert.assertTrue(controller.currentPosition in 1500L..1700L)
                    Assert.assertEquals(Player.REPEAT_MODE_ONE, controller.repeatMode)
                    Assert.assertTrue(controller.shuffleModeEnabled)
                    Assert.assertFalse(controller.playWhenReady)
                }
                report("MediaSession restored queue and playhead without autoplay in a fresh process.")
            }
        } finally { inst.runOnMainSync { MediaController.releaseFuture(future) } }
    }

    private fun <T> android.app.Instrumentation.runOnMainSyncResult(block: () -> T): T {
        val result = AtomicReference<Result<T>>()
        runOnMainSync { result.set(runCatching(block)) }
        return result.get().getOrThrow()
    }

    @Test fun openPicker() {
        Assume.assumeTrue(args.getString("picker") == "true")
        val device = UiDevice.getInstance(inst)
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val configured = runBlocking { ctx.settings.data.first()[folderKey] != null }
        val choose = device.wait(Until.findObject(if (configured) By.desc("Folder") else By.text("Choose library folder")), 120000L)
        requireNotNull(choose).click()
        waitFor(90) { device.currentPackageName?.contains("documentsui") == true }
        report("DocumentsUI opened")
        // The tester chooses the prepared folder. Do not grant storage permission via adb.
        waitFor(240) { device.currentPackageName == ctx.packageName && runBlocking { ctx.settings.data.first()[folderKey] != null } }
        report("Folder selection returned")
    }

    @Test fun persistedFolderAndLoop() {
        Assume.assumeTrue(args.getString("offline") == "true")
        val tree = root()
        Assert.assertTrue(ctx.contentResolver.persistedUriPermissions.any {
            it.uri.toString() == tree && it.isReadPermission && it.isWritePermission
        })
        Library(ctx).scan(tree)
        val track = dao.allTracks().first { it.title == "Freeofy Loop" }
        val asset = dao.asset(track.asset!!)!!
        Assert.assertTrue(asset.present)
        Assert.assertEquals("Test Signal", track.artist)
        Assert.assertEquals(inst.context.assets.open("tone.m4a").digest(), asset.hash)
        report("Persisted SAF read/write grant, fixture SHA-256 and tags verified")
        play(Uri.parse(asset.uri), true)
    }

    private fun play(uri: Uri, loop: Boolean) {
        val done = CountDownLatch(1)
        val error = AtomicReference<String>()
        lateinit var player: ExoPlayer
        inst.runOnMainSync {
            player = ExoPlayer.Builder(ctx).build()
            player.addListener(object : Player.Listener {
                override fun onPlayerError(e: PlaybackException) { error.set(e.errorCodeName); done.countDown() }
                override fun onIsPlayingChanged(playing: Boolean) { if (playing && !loop) done.countDown() }
                override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) done.countDown()
                }
            })
            player.setMediaItem(MediaItem.fromUri(uri))
            if (loop) player.repeatMode = Player.REPEAT_MODE_ONE
            player.prepare()
            player.play()
        }
        try {
            Assert.assertTrue("Player timed out", done.await(120, TimeUnit.SECONDS))
            Assert.assertNull(error.get())
            report(if (loop) "Media3 repeat transition observed" else "Media3 started playback")
        } finally { inst.runOnMainSync { player.release() } }
    }

    // Optional deterministic source for exercising real process death on an offline guest.
    private fun useTone(hold: Boolean) {
        if (args.getString("fixture") != "synthetic") return
        DownloadService.testProvider = object : Provider {
            override fun search(phrase: String): List<Hit> = error("No search expected")
            override fun resolve(id: String) = Sources(Hit(id,"Recovery tone","Test Signal",4,null),
                listOf("tone"), emptyList(), emptyList())
            override fun transfer(url: String, dest: File, report: (Int) -> Unit) {
                inst.context.assets.open("tone.m4a").use { input -> dest.outputStream().use { output ->
                    output.write(input.read())
                    while (hold) { report(1); Thread.sleep(100) }
                    input.copyTo(output)
                    report(100)
                } }
            }
        }
    }

    // Run against an isolated fixture tree only. Stop the process from adb once staging starts.
    @Test fun beginInterruptedReplacement() {
        val id = args.getString("recoveryId")
        Assume.assumeTrue(id != null)
        useTone(true)
        val tree = root()
        val tone = dao.allTracks().first { it.title == "Freeofy Loop" }
        val old = dao.asset(tone.asset!!)!!
        val target = tone.copy(id = stable("test-song"), title = "Replacement fixture",
            query = "Monkeys Spinning Monkeys Kevin MacLeod", source = "test")
        val job = Transfer(id = stable("test-transfer"), root = tree, video = false,
            youtube = id, title = target.title, artist = "Test", target = target.id)
        db.runInTransaction {
            dao.put(target)
            dao.put(Favorite(target.id))
            listOf("A", "B").forEach { dao.put(Playlist(stable(it), it)) }
            listOf("A", "A", "B").forEachIndexed { i, name ->
                dao.put(Entry(stable("entry" + i), stable(name), target.id, i))
            }
            dao.put(job)
        }
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        ctx.startTransfers()
        waitFor(120) { File(ctx.cacheDir, job.id + "/a.mp4").length() > 0 }
        Assert.assertEquals(old.id, dao.track(target.id)!!.asset)
        report("STAGING_STARTED")
        Thread.sleep(60000)
        Assert.fail("Stop the fixture process during staging")
    }

    @Test fun resumeInterruptedReplacement() {
        Assume.assumeTrue(args.getString("resume") == "true")
        useTone(false)
        val id = stable("test-song")
        val job = requireNotNull(dao.job(stable("test-transfer")))
        Assert.assertEquals("Paused", job.state)
        val old = dao.allTracks().first { it.title == "Freeofy Loop" }.asset!!
        fun membership() = runBlocking {
            Assert.assertEquals(1, dao.favorites().first().count { it == id })
            Assert.assertEquals(listOf(stable("A"), stable("A"), stable("B")),
                dao.entries().first().filter { it.track == id }.map { it.playlist })
        }
        membership()
        Assert.assertEquals(old, dao.track(id)!!.asset)
        report("Interrupted job paused after process restart. Original, one favorite and three entries intact.")
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        dao.status(job.id, "Queued")
        ctx.startTransfers()
        waitFor(480) { dao.job(job.id)!!.state !in setOf("Queued","Running") }
        val completed = dao.job(job.id)!!
        Assert.assertEquals(completed.reason, "Completed", completed.state)
        val saved = requireNotNull(dao.track(id)?.asset)
        Assert.assertNotEquals(old, saved)
        membership()
        Assert.assertEquals(inst.context.assets.open("tone.m4a").digest(),
            ctx.contentResolver.openInputStream(Uri.parse(dao.asset(old)!!.uri))!!.digest())
        Containers.validate(ctx, Uri.parse(dao.asset(saved)!!.uri), false)
        DownloadService.testProvider = null
        report("Retry committed replacement. Shared original unchanged, favorite and all three entries retained.")
    }

    @Test fun live() {
        val id = args.getString("videoId")
        Assume.assumeTrue(id != null)
        val root = root()
        try {
            val hits = Youtube.search("Monkeys Spinning Monkeys Kevin MacLeod")
            Assert.assertTrue(hits.isNotEmpty())
            report("Search returned ${hits.size} videos")
            val sources = Youtube.resolve(requireNotNull(youtubeId("https://youtu.be/$id")))
            report("Resolved AAC ${sources.audio.size}, combined ${sources.combined.size}, AVC ${sources.picture.size}")
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            for (video in listOf(false, true)) {
                val job = Transfer(root = root, video = video, youtube = id, title = sources.hit.title, artist = sources.hit.artist)
                dao.put(job)
                ctx.startTransfers()
                waitFor(600) { dao.job(job.id)!!.state !in setOf("Queued","Running") }
                val result = dao.job(job.id)!!
                Assert.assertEquals(result.reason, "Completed", result.state)
                val asset = dao.asset(dao.track(result.target!!)!!.asset!!)!!
                val uri = Uri.parse(asset.uri)
                Containers.validate(ctx, uri, video)
                report("${asset.format} verified · ${asset.size} bytes · ${asset.duration} ms")
                play(uri, false)
            }
        } catch (e: Exception) { Assert.fail("Live Android failure: ${classify(e)} / ${e.javaClass.simpleName}") }
    }
}
