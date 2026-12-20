// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

private fun words(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC)
    .lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

private val presentation = Regex(""" (?:official (?:music )?(?:audio|video)|official visualizer|visualizer)$""")
private val remaster = Regex(""" (?:\d{4} )?remaster(?:ed)?(?: \d{4})?$""")

// Match the channel as well as the whole title. Don't accept a cover or a
// performance just because it mentions the original artist in the title.
internal fun alternativeFor(track: Track, rejected: String, hits: List<Hit>, seconds: Long): Hit? {
    val artist = words(track.artist)
    val title = words(track.title)
    if (artist.isBlank() || title.isBlank()) return null
    val length = seconds.takeIf { it > 0 } ?: hits.firstOrNull { it.id == rejected }?.seconds ?: 0
    return hits.asSequence().filter { hit ->
        hit.id != rejected && hit.seconds > 0 && words(hit.artist).removeSuffix(" topic") == artist &&
            (length <= 0 || abs(hit.seconds - length) <= maxOf(8L, length / 20))
    }.mapNotNull { hit ->
        val name = words(hit.title).replace(presentation, "").removePrefix("$artist ")
        when {
            name == title -> 0 to hit
            name.replace(remaster, "") == title.replace(remaster, "") -> 1 to hit
            else -> null
        }
    }.minByOrNull { it.first }?.second
}

internal fun canTryAnother(problem: Problem) =
    problem in setOf(Problem.UNAVAILABLE, Problem.REFUSED, Problem.FORMAT, Problem.AUDIO_FORMAT, Problem.PREPARE)

internal enum class AudioKind { AAC, WEBM, COMBINED }
internal data class AudioChoice(val url: String, val kind: AudioKind)

internal fun Sources.audioChoices(): List<AudioChoice> = buildList {
    audio.distinct().take(2).forEach { add(AudioChoice(it, AudioKind.AAC)) }
    webm.distinct().take(1).forEach { add(AudioChoice(it, AudioKind.WEBM)) }
    combined.firstOrNull()?.let { add(AudioChoice(it, AudioKind.COMBINED)) }
}
