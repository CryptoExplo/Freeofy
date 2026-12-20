// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import org.junit.Assert.*
import org.junit.Test

class ImportMatchesTest {
    private val song = Track(video = false, title = "Stairway to Heaven - Remaster", artist = "Led Zeppelin")
    private val original = Hit("first", "Stairway to Heaven (Remaster)", song.artist, 486, null)
    private val alt = Hit("second", "Led Zeppelin - Stairway To Heaven (Official Audio)", song.artist, 483, null)

    @Test fun sameArtistAndFullTitle() {
        val results = listOf(original, alt.copy(artist = "Covers"), alt.copy(seconds = 649),
            alt.copy(title = "Stairway To Heaven (Live)"), alt.copy(seconds = 0),
            alt.copy(title = "Stairway To Heaven (Remix)"))
        assertNull(alternativeFor(song, original.id, results, 0))
        assertEquals(alt, alternativeFor(song, original.id, results + alt, 0))
        assertNull(alternativeFor(song.copy(artist = ""), original.id, results + alt, 0))
        val exact = original.copy(id = "third", artist = "Led Zeppelin - Topic")
        assertEquals(exact, alternativeFor(song, original.id, results + alt + exact, 486))
    }

    @Test fun noSubstitutionsForRateLimitsOrStorage() {
        assertEquals(setOf(Problem.UNAVAILABLE, Problem.REFUSED, Problem.FORMAT, Problem.AUDIO_FORMAT, Problem.PREPARE),
            Problem.entries.filter(::canTryAnother).toSet())
    }

    @Test fun preferAudioOnlyAndLimitAttempts() {
        val sources = Sources(original, listOf("a", "a", "b", "c"), listOf("video"), emptyList(), listOf("opus","vorbis"))
        assertEquals(listOf("a", "b", "opus", "video"), sources.audioChoices().map { it.url })
        assertEquals(AudioKind.WEBM, sources.copy(audio = emptyList(), combined = emptyList()).audioChoices().single().kind)
    }
}
