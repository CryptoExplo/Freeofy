// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import org.junit.*
import java.io.File

// Opt-in, with synthetic input only. Never print provider exception messages or request URLs.
class LiveTest {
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
            val sources = Youtube.resolve(id!!)
            println("AAC: ${sources.audio.size}, MP4: ${sources.combined.size}, AVC: ${sources.picture.size}")
            val dir = File("build/smoke").apply { mkdirs() }
            val audio = sources.audio.firstOrNull() ?: throw Failure(Problem.FORMAT)
            val video = (sources.combined + sources.picture).firstOrNull() ?: throw Failure(Problem.FORMAT)
            Youtube.transfer(audio, File(dir, "audio.m4a")) {}
            Youtube.transfer(video, File(dir, "video.mp4")) {}
        } catch (e: Exception) { Assert.fail("Resolve/transfer: ${classify(e)} (${e.javaClass.simpleName})") }
    }
}
