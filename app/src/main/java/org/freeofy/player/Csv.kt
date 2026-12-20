// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import java.io.*
import java.nio.charset.CodingErrorAction

const val MAX_FILE = 16 * 1024 * 1024
const val MAX_SELECTION = 2 * MAX_FILE
const val MAX_ROWS = 50_000
class ImportProblem(message: String) : IllegalArgumentException(message)

enum class CsvAlbums { NONE, NEW, INCLUDE_SAVED }

data class Columns(val title: Int = -1, val artist: Int = -1, val playlist: Int = -1, val position: Int = -1,
                   val filename: Boolean = false, val album: Int = -1, val albums: CsvAlbums = CsvAlbums.NONE) {
    val valid get() = title >= 0 && artist >= 0 &&
        listOf(title, artist, playlist, position, album).filter { it >= 0 }.let { it.distinct().size == it.size }
}

data class Review(val name: String, val preview: Preview = Preview(emptyList(), 0),
                  val headers: List<String> = emptyList(), val columns: Columns? = null,
                  val samples: List<List<String>> = emptyList(), val reasons: List<String> = emptyList(),
                  val issue: String? = null)
class Document(val name: String, val open: () -> InputStream)

private val uriPattern = Regex("""spotify:track:([A-Za-z0-9]{22})""")
private val urlPattern = Regex("""https://open\.spotify\.com/(?:intl-[a-zA-Z-]+/)?track/([A-Za-z0-9]{22})/?(?:[?#].*)?""")
fun spotifyUri(value: String?): String? {
    val text = value?.trim() ?: return null
    val id = (uriPattern.matchEntire(text) ?: urlPattern.matchEntire(text))?.groupValues?.get(1)
    return id?.let { "spotify:track:$it" }
}

private fun InputStream.csvReader(): BufferedReader {
    val bytes = PushbackInputStream(buffered(), 3)
    val first = bytes.read()
    val second = bytes.read()
    val charset = when {
        first == 255 && second == 254 -> Charsets.UTF_16LE
        first == 254 && second == 255 -> Charsets.UTF_16BE
        else -> {
            if (second >= 0) bytes.unread(second)
            if (first >= 0) bytes.unread(first)
            Charsets.UTF_8
        }
    }
    val reader = InputStreamReader(bytes, charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)).buffered()
    reader.mark(1)
    if (reader.read() != 0xfeff) reader.reset()
    return reader
}

// Sniff only the first logical header. Quoted punctuation is data, even across lines.
private fun delimiter(reader: BufferedReader, tab: Boolean): Char {
    val choices = if (tab) listOf('\t', ',', ';') else listOf(',', ';', '\t')
    val counts = choices.associateWith { 0 }.toMutableMap()
    val header = StringBuilder()
    reader.mark(262_150)
    var quoted = false
    while (true) {
        val next = reader.read()
        if (next < 0) break
        val c = next.toChar()
        if (c == '"') quoted = !quoted
        if (!quoted && (c == '\r' || c == '\n')) {
            if (header.isBlank()) {
                header.clear()
                reader.mark(262_150)
                continue
            }
            break
        }
        if (!quoted && c in choices) counts[c] = counts.getValue(c) + 1
        header.append(c)
        if (header.length > 262_144) throw ImportProblem("Header exceeds 256 KiB of text.")
    }
    val line = header.toString().trimStart().removeSurrounding("\"")
    if (line.startsWith("sep=", true)) {
        return line.drop(4).singleOrNull()?.takeIf { it in choices }
            ?: throw ImportProblem("Unsupported separator. Choose comma, semicolon or tab.")
    }
    reader.reset()
    return choices.maxBy { counts.getValue(it) }
}

private fun records(input: BufferedReader, separator: Char, consume: (List<String>, String?) -> Unit) {
    var fields = mutableListOf<String>()
    val value = StringBuilder()
    var quoted = false
    var closed = false
    var invalid: String? = null
    var count = 0
    fun field() {
        if (fields.size >= 64) throw ImportProblem("More than 64 columns in a row.")
        fields += value.toString()
        value.clear()
        closed = false
    }
    fun record() {
        field()
        if (fields.size > 1 || fields.first().isNotBlank()) {
            if (++count > MAX_ROWS + 1) throw ImportProblem("More than 50,000 data rows.")
            consume(fields, invalid)
        }
        fields = mutableListOf()
        invalid = null
    }
    while (true) {
        val next = input.read()
        if (next < 0) break
        val c = next.toChar()
        when {
            c == '\u0000' -> throw ImportProblem("Unsupported encoding. Use UTF-8 or UTF-16 with a BOM.")
            quoted && c == '"' -> { quoted = false; closed = true }
            quoted -> value.append(c)
            c == separator -> field()
            c == '\n' || c == '\r' -> record()
            c == '"' && closed -> { quoted = true; closed = false; value.append('"') }
            c == '"' && value.isEmpty() -> quoted = true
            closed && c.isWhitespace() -> Unit
            closed || c == '"' -> invalid = "unexpected quote or text after closing quote"
            else -> value.append(c)
        }
        if (value.length > 4096) throw ImportProblem("A field exceeds 4,096 characters.")
    }
    if (quoted) throw ImportProblem("Malformed CSV · unclosed quote in record " + (count + 1) + ".")
    if (value.isNotEmpty() || fields.isNotEmpty() || closed) record()
}

fun csvReview(name: String, input: InputStream, mapping: Columns? = null, origin: String = name.lowercase()): Review {
    val reader = input.csvReader()
    val sep = delimiter(reader, name.endsWith(".tsv", true))
    var header = emptyList<String>()
    var columns = Columns()
    var albumArtist = -1
    var discNumber = -1
    var trackNumber = -1
    var ids = emptyList<Int>()
    val rows = mutableListOf<SongRow>()
    val samples = mutableListOf<List<String>>()
    val errors = linkedMapOf<String, Int>()
    var number = 0
    records(reader, sep) { fields, problem ->
        if (header.isEmpty()) {
            if (problem != null || fields.all(String::isBlank)) throw ImportProblem("Malformed column header.")
            header = fields.map { it.trim() }
            val keys = header.map { it.lowercase().filter(Char::isLetterOrDigit) }
            fun find(vararg choices: String) = choices.firstNotNullOfOrNull { key ->
                keys.indexOf(key).takeIf { it >= 0 }
            } ?: -1
            columns = mapping ?: Columns(find("trackname","tracktitle","songname","title","name"),
                find("trackartistnames","trackartistname","trackartists","trackartist",
                    "artistnames","artistname","artists","artist","albumartistnames","albumartistname","albumartists","albumartist"),
                find("playlistname","playlist"), find("position","playlistposition"),
                album = find("albumname","albumtitle","album"))
            albumArtist = find("albumartistnames","albumartistname","albumartists","albumartist")
            discNumber = find("discnumber","disknumber","discno","disc")
            trackNumber = find("tracknumber","trackno")
            ids = keys.indices.filter { keys[it] in setOf("trackuri","spotifytrackuri","trackurl","spotifytrackurl","spotifyurl","spotifyuri") }
            return@records
        }
        val index = number++
        if (samples.size < 3) samples += fields.map { it.take(120) }
        if (!columns.valid) return@records
        fun get(column: Int) = fields.getOrNull(column)?.trim().orEmpty()
        val title = get(columns.title)
        val artist = get(columns.artist)
        val reason = when {
            problem != null -> problem
            fields.size != header.size -> "wrong number of columns"
            title.isBlank() -> "missing title"
            artist.isBlank() -> "missing artist"
            title.length > 1024 || artist.length > 1024 -> "title or artist exceeds 1,024 characters"
            else -> null
        }
        if (reason != null) {
            errors[reason] = (errors[reason] ?: 0) + 1
        } else {
            val playlist = if (columns.playlist < 0 && columns.filename) name.substringBeforeLast('.').ifBlank { name }
                else get(columns.playlist).ifBlank { null }
            val pos = get(columns.position).toIntOrNull()?.takeIf { it >= 0 } ?: index
            rows += SongRow("CSV", title, artist, ids.firstNotNullOfOrNull { spotifyUri(get(it)) },
                playlist, pos, "$origin/$index", get(columns.album), get(albumArtist).ifBlank { null },
                albumNumber(get(discNumber)), albumNumber(get(trackNumber)), columns.albums)
        }
    }
    if (header.isEmpty() || number == 0) throw ImportProblem("Empty file · no data rows.")
    return Review(name, Preview(rows, errors.values.sum()), header, columns, samples,
        errors.map { (reason, count) -> "$count × $reason" },
        when {
            header.size < 2 -> "Missing columns. Expected comma, semicolon or tab-separated title and artist."
            !columns.valid -> "Choose separate title and artist columns below. Each column can be used once."
            rows.isEmpty() -> "No usable rows."
            else -> null
        })
}
