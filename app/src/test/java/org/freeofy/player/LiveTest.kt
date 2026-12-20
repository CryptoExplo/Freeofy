// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import org.junit.*
import java.io.File
import kotlinx.coroutines.*
import kotlin.system.measureTimeMillis

// Opt-in, with synthetic input only. Never print provider exception messages or request URLs.
class LiveTest {
    @Test fun albumMetadata() {
        Assume.assumeTrue(System.getenv("FREEOFY_ALBUM_LOOKUP") == "1")
        val choices = Youtube.playlists("Beethoven symphonies")
        Assert.assertTrue(choices.isNotEmpty())
        val result = choices.firstOrNull { it.count in 2..100 } ?: choices.first()
        val album = Youtube.album(result.id)
        Assert.assertTrue(album.songs.size > 1)
        println("Playlist results=${choices.size}, preview songs=${album.songs.size}")
    }

    @Test fun audioOnly() {
        val id = System.getenv("FREEOFY_VIDEO_ID")
        Assume.assumeTrue(!id.isNullOrEmpty())
        val file = File("build/smoke").apply { mkdirs() }.resolve("song.m4a")
        try {
            val sources = timed("resolve") { Youtube.resolveAudio(id!!) }
            Assert.assertTrue(sources.hit.title.isNotBlank())
            Assert.assertTrue(sources.picture.isEmpty())
            val audio = sources.audio.firstOrNull() ?: throw Failure(Problem.FORMAT)
            var progress = 0
            Youtube.transfer(audio, file) { progress = it }
            Assert.assertEquals(100, progress)
            Assert.assertEquals("ftyp", file.inputStream().use { String(it.readNBytes(8), 4, 4, Charsets.US_ASCII) })
            println("Completed audio bytes=${file.length()} durationSeconds=${sources.hit.seconds}")
        } catch (e: Exception) { Assert.fail("Audio: ${classify(e)} (${e.javaClass.simpleName})") }
    }

    @Test fun catalog() {
        val id = System.getenv("FREEOFY_VIDEO_ID")
        Assume.assumeTrue(!id.isNullOrEmpty())
        try {
            val hits = Youtube.search("Monkeys Spinning Monkeys Kevin MacLeod")
            println("Video results: ${hits.size}")
            Assert.assertTrue(hits.isNotEmpty())
        } catch (e: Exception) { Assert.fail("Search: ${classify(e)} (${e.javaClass.simpleName})") }
    }

    @Test fun media() {
        val id = System.getenv("FREEOFY_VIDEO_ID")
        Assume.assumeTrue(!id.isNullOrEmpty())
        try {
            val sources = timed("resolve") { Youtube.resolve(id!!) }
            println("AAC: ${sources.audio.size}, MP4: ${sources.combined.size}, AVC: ${sources.picture.size}")
            val dir = File("build/smoke").apply { mkdirs() }
            val audio = sources.audio.firstOrNull() ?: throw Failure(Problem.FORMAT)
            val video = (sources.combined + sources.picture).firstOrNull() ?: throw Failure(Problem.FORMAT)
            val a = File(dir, "audio.m4a")
            val v = File(dir, "video.mp4")
            val a2 = File(dir, "pair.m4a")
            val v2 = File(dir, "pair.mp4")
            val compare = sources.combined.isEmpty() && System.getenv("FREEOFY_COMPARE") == "1"
            if (compare) {
                val parallel = measureTimeMillis {
                    runBlocking {
                        val one = async(Dispatchers.IO) { Youtube.transfer(audio, a2) {} }
                        val two = async(Dispatchers.IO) { Youtube.transfer(video, v2) {} }
                        awaitAll(one, two)
                    }
                }
                println("Concurrent transfer ms=$parallel bytes=${a2.length() + v2.length()}")
            }
            val serial = measureTimeMillis {
                Youtube.transfer(audio, a) {}
                Youtube.transfer(video, v) {}
            }
            println("Serial transfer ms=$serial bytes=${a.length() + v.length()}")
            if (compare) {
                Assert.assertEquals(a.inputStream().digest(), a2.inputStream().digest())
                Assert.assertEquals(v.inputStream().digest(), v2.inputStream().digest())
                println("Both stream hashes identical")
            }
        } catch (e: Exception) { Assert.fail("Resolve/transfer: ${classify(e)} (${e.javaClass.simpleName})") }
    }
}
