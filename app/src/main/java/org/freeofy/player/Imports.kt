// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import com.grack.nanojson.*
import org.w3c.dom.Element
import java.io.*
import java.nio.charset.CharacterCodingException
import java.text.Normalizer
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class SongRow(val provider: String, val title: String, val artist: String, val external: String?,
                   val list: String?, val position: Int, val origin: String, val album: String = "",
                   val albumArtist: String? = null, val discNumber: Int? = null, val trackNumber: Int? = null,
                   val albums: CsvAlbums = CsvAlbums.NONE) {
    val identity get() = stable((if (provider == "CSV" && spotifyUri(external) != null) "Spotify" else provider) + "/" + (external?.takeIf { it.isNotBlank() }
        ?: listOf(title, artist).joinToString("\u001f") {
            Normalizer.normalize(it, Normalizer.Form.NFKC).lowercase().trim().replace(Regex("\\s+"), " ")
        }))
    val legacy get() = copy(provider = "CSV", external = null).identity
    val query get() = "$title $artist"
}

data class Preview(val rows: List<SongRow>, val skipped: Int) {
    val counts by lazy {
        val songs = rows.distinctBy { it.identity }.size
        val playlists = rows.mapNotNull { it.list }.distinct().size
        "$songs distinct " + (if (songs == 1) "song" else "songs") +
            " · $playlists " + (if (playlists == 1) "playlist" else "playlists") + " · $skipped skipped"
    }
    fun summary(): String {
        return "$counts.\n\n" +
            (if (rows.any { it.list == null }) "New songs without playlists go to Favorites.\n\n" else "") +
            "Each new title and artist goes to YouTube. The first video result is saved as audio. This uses network data and space in your library folder."
    }
}

data class ImportOutcome(val queued: Int, val albums: Int)

object Imports {
    private const val LIMIT = 16 * 1024 * 1024

    fun read(files: List<Pair<String, ByteArray>>): Preview {
        require(files.size <= 64 && files.sumOf { it.second.size.toLong() } <= MAX_SELECTION)
        return combine(files.map { (name, data) ->
            require(data.size <= MAX_FILE)
            parse(name, data.inputStream(), null, name.lowercase())
        })
    }

    fun combine(files: List<Review>): Preview {
        val rows = files.flatMap { it.preview.rows }
        val skipped = files.sumOf { it.preview.skipped }
        require(rows.size + skipped <= MAX_ROWS)
        // An ID-less row can share a verified match only when there is no ambiguity.
        val matches = rows.filter { it.provider == "CSV" && it.external != null }.groupBy { it.legacy }
            .mapValues { (_, group) -> group.map { it.external }.distinct().singleOrNull() }
        return Preview(rows.map { row ->
            if (row.provider == "CSV" && row.external == null) row.copy(external = matches[row.legacy]) else row
        }, skipped)
    }

    fun review(files: List<Document>, mappings: Map<Int, Columns> = emptyMap()): List<Review> {
        if (files.size > 64) return listOf(Review("Selection", issue = "Choose at most 64 files."))
        var remaining = MAX_SELECTION
        var rows = MAX_ROWS
        val names = mutableMapOf<String, Int>()
        return files.mapIndexed { index, doc ->
            val file = doc.name.substringAfterLast('/').lowercase()
            val occurrence = names.getOrDefault(file, 0)
            names[file] = occurrence + 1
            fun error(message: String) = Review(doc.name, issue = message)
            try {
                val result = doc.open().use { stream ->
                    val bounded = object : FilterInputStream(stream) {
                        var size = 0
                        fun charge(n: Int) {
                            if (n <= 0) return
                            size += n
                            remaining -= n
                            if (size > MAX_FILE) throw ImportProblem("File exceeds 16 MiB.")
                            if (remaining < 0) throw ImportProblem("Selection exceeds 32 MiB.")
                        }
                        override fun read() = super.read().also { if (it >= 0) charge(1) }
                        override fun read(b: ByteArray, off: Int, len: Int) =
                            super.read(b, off, len).also { charge(it) }
                    }
                    parse(doc.name, bounded, mappings[index], if (occurrence == 0) file else "$file#$occurrence")
                }
                val count = result.preview.rows.size + result.preview.skipped
                if (count > rows) error("Selection exceeds 50,000 rows.")
                else result.also { rows -= count; it.preview.counts }
            } catch (e: ImportProblem) { error(requireNotNull(e.message)) }
            catch (_: CharacterCodingException) { error("Unsupported encoding or invalid text. Use UTF-8 or BOM-marked UTF-16.") }
            catch (_: java.util.zip.ZipException) { error("Malformed ZIP archive.") }
            catch (_: IOException) { error("Unreadable file. Check access and try again.") }
            catch (_: SecurityException) { error("Permission denied. Select this file again.") }
            catch (_: Exception) { error("Malformed export. Check the file format.") }
        }
    }

    private fun parse(name: String, stream: InputStream, mapping: Columns?, origin: String): Review {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext == "csv" || ext == "tsv") return csvReview(name, stream, mapping, origin)
        if (ext !in listOf("xml", "json", "zip")) throw ImportProblem("Unsupported file. Choose CSV, TSV, Spotify JSON/ZIP or Apple XML.")
        val data = stream.readNBytesCompat(LIMIT)
        if (data.isEmpty()) throw ImportProblem("Empty file.")
        if (ext == "zip" && (data.size < 4 || data[0] != 80.toByte() || data[1] != 75.toByte()))
            throw ImportProblem("Malformed ZIP archive.")
        val preview = structured(listOf(name to data))
        return Review(name, preview, samples = preview.rows.take(3).map { listOf(it.title, it.artist, it.list.orEmpty()) },
            reasons = if (preview.skipped > 0) listOf("Missing title or artist, non-track or unsupported record") else emptyList(),
            issue = if (preview.rows.isEmpty()) "No supported music records in this export." else null)
    }

    private fun structured(files: List<Pair<String, ByteArray>>): Preview {
        val rows = mutableListOf<SongRow>()
        var skipped = 0
        var bytes = 0
        var count = 0
        fun add(row: SongRow) {
            if (rows.size + skipped >= MAX_ROWS) throw ImportProblem("More than 50,000 rows.")
            if (row.title.length > 1024 || row.artist.length > 1024) throw ImportProblem("Title or artist exceeds 1,024 characters.")
            if (row.title.isBlank() || row.artist.isBlank()) skipped++ else rows += row
        }
        fun parse(name: String, data: ByteArray) {
            val file = name.substringAfterLast('/').lowercase()
            val text = data.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
            when {
                file.endsWith(".xml") -> apple(text, file, ::add)
                file.endsWith(".json") && !file.contains("history") -> {
                    val json = JsonParser.`object`().from(text)
                    fun song(obj: JsonObject, list: String?, i: Int, origin: String) {
                        val title = obj.getString("trackName") ?: obj.getString("track") ?: ""
                        val by = obj.getString("artistName") ?: obj.getString("artist") ?: ""
                        val id = obj.getString("trackUri") ?: obj.getString("uri")
                        if (id != null && !id.startsWith("spotify:track:") && spotifyUri(id) == null) { skipped++; return }
                        val album = obj.getString("albumName") ?: obj.getString("album")
                        add(SongRow("Spotify", title, by, spotifyUri(id), list, i, origin, album.orEmpty().trim()))
                    }
                    json.getArray("tracks").filterIsInstance<JsonObject>().forEachIndexed { i, item ->
                        song(item, null, i, "$file/library/$i")
                    }
                    json.getArray("playlists").filterIsInstance<JsonObject>().forEachIndexed { p, item ->
                        val list = item.getString("name") ?: return@forEachIndexed
                        item.getArray("items").filterIsInstance<JsonObject>().forEachIndexed { i, occurrence ->
                            val track = occurrence["track"] as? JsonObject
                            if (track == null) skipped++ else song(track, list, i, "$file/$p/$i")
                        }
                    }
                }
                else -> skipped++
            }
        }
        require(files.size <= 64 && files.sumOf { it.second.size.toLong() } <= 32L * 1024 * 1024)
        for ((name, data) in files) {
            if (!name.endsWith(".zip", true)) { parse(name, data); continue }
            ZipInputStream(data.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++count > 256) throw ImportProblem("ZIP contains more than 256 entries.")
                    require(!entry.name.startsWith("/") &&
                        entry.name.split('/').none { it == ".." } && '\\' !in entry.name && ':' !in entry.name)
                    val content = try { zip.readNBytesCompat(LIMIT - bytes) }
                    catch (_: IllegalArgumentException) { throw ImportProblem("ZIP expands beyond 16 MiB.") }
                    bytes += content.size
                    if (!entry.isDirectory && entry.name.substringAfterLast('/').lowercase()
                            .matches(Regex("""(yourlibrary|playlist[s]?)[_0-9]*\.json"""))) parse(entry.name, content)
                }
            }
        }
        return Preview(rows, skipped)
    }



    private fun apple(text: String, file: String, add: (SongRow) -> Unit) {
        // A stock Music plist can declare Apple's public DTD. Never load it. Accept only
        // that exact declaration in the prolog and remove it before invoking the XML parser.
        val declaration = """<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">"""
        val xml = text.replaceFirst(declaration, "")
        if (text.contains(declaration)) {
            require(text.substringBefore(declaration).trim().let { prefix ->
                prefix.isEmpty() || prefix.matches(Regex("""<\?xml\s+[^<>?]*\?>"""))
            })
        }
        require("<!" !in xml && '\u0000' !in xml && text.length <= LIMIT)
        val builder = DocumentBuilderFactory.newInstance().apply {
            isExpandEntityReferences = false
            isValidating = false
        }.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> throw IllegalArgumentException("External XML entity") }
        val root = builder.parse(org.xml.sax.InputSource(xml.reader())).documentElement
        fun Element.elements() = (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
        fun Element.dict() = elements().chunked(2).associate { require(it[0].tagName == "key"); it[0].textContent to it[1] }
        require(root.tagName == "plist")
        val main = root.elements().single().dict()
        val tracks = mutableMapOf<String,SongRow>()
        main["Tracks"]?.dict()?.forEach { (key, node) ->
            val d = node.dict()
            if (d["Podcast"]?.tagName == "true" || d["Video Kind"] != null) return@forEach
            tracks[key] = SongRow("Apple", d["Name"]?.textContent.orEmpty(), d["Artist"]?.textContent.orEmpty(),
                d["Persistent ID"]?.textContent ?: "$file/$key", null, tracks.size, "$file/$key",
                d["Album"]?.textContent.orEmpty().trim(), d["Album Artist"]?.textContent?.trim(),
                albumNumber(d["Disc Number"]?.textContent), albumNumber(d["Track Number"]?.textContent))
        }
        val listed = mutableSetOf<String>()
        main["Playlists"]?.elements()?.forEachIndexed { p, node ->
            val list = node.dict()
            if ("Master" in list || "Distinguished Kind" in list) return@forEachIndexed
            list["Playlist Items"]?.elements()?.forEachIndexed { i, ref ->
                val key = ref.dict()["Track ID"]?.textContent
                tracks[key]?.let {
                    listed += requireNotNull(key)
                    add(it.copy(list = list["Name"]?.textContent, position = i, origin = "$file/list/$p/$i"))
                }
            }
        }
        tracks.filterKeys { it !in listed }.values.forEach(add)
    }

    fun start(db: Store, root: String, data: Preview): ImportOutcome {
        val dao = db.catalog()
        val batch = ImportBatch(count = data.rows.size)
        return db.runInTransaction<ImportOutcome> {
            val tracks = dao.allTracks()
            val existing = tracks.associateBy { it.source }
            val byId = tracks.associateBy { it.id }.toMutableMap()
            val links = dao.links()
            val linked = links.associateBy { it.identity }
            val claimed = links.mapTo(mutableSetOf()) { it.track }
            val aliases = links.groupBy { it.legacy }
            val known = mutableSetOf<String>()
            val albums = CsvAlbumSelection()
            val prior = dao.imported()
            // One snapshot inside this transaction avoids scanning the growing
            // queue for every row in a large export.
            val active = dao.activeTargets().toMutableSet()
            val pending = prior.filterNot { it.done }.mapTo(mutableSetOf()) { it.track }
            val priorIds = prior.mapTo(mutableSetOf()) { it.id }
            val positions = prior.groupingBy { Triple(it.track, it.playlist, it.position) }.eachCount().toMutableMap()
            var written = false
            var queued = 0
            for ((key, occurrences) in data.rows.groupBy { it.identity }) {
                val row = occurrences.first()
                val verified = row.provider != "Apple" && spotifyUri(row.external) != null
                val legacy = row.legacy
                val match = existing[key] ?: linked[key]?.let { byId[it.track] } ?: when {
                    verified -> existing[legacy]?.takeUnless { it.id in claimed }
                    row.provider == "CSV" -> aliases[legacy]?.singleOrNull()?.let { byId[it.track] }
                    else -> null
                }
                val release = occurrences.firstOrNull { it.album.isNotBlank() } ?: row
                val track = when {
                    match == null -> Track(video = false, title = row.title, artist = row.artist,
                        source = key, query = row.query, album = release.album, albumArtist = release.albumArtist,
                        discNumber = release.discNumber, trackNumber = release.trackNumber)
                    match.asset == null && match.album.isBlank() && release.album.isNotBlank() -> match.copy(album = release.album,
                        albumArtist = release.albumArtist, discNumber = release.discNumber, trackNumber = release.trackNumber)
                    else -> match
                }
                if (track != match) { dao.put(track); byId[track.id] = track }
                if (verified && key !in linked) {
                    claimed.add(track.id)
                    dao.put(SpotifyLink(key, track.id, legacy))
                }
                var added = false
                for (item in occurrences) {
                    albums.include(item, track)
                    val list = item.list?.let { title ->
                        val id = stable(item.provider + "/playlist/" + title)
                        if (known.add(id)) dao.insertList(Playlist(id, title, id))
                        id
                    }
                    val id = stable(track.source + "/" + item.origin + "/" + list)
                    val position = Triple(track.id, list, item.position)
                    val seen = positions.getOrDefault(position, 0)
                    if (id in priorIds || (item.provider == "CSV" && seen > 0)) {
                        if (seen > 0) positions[position] = seen - 1
                        continue
                    }
                    if (!written) { dao.put(batch); written = true }
                    dao.put(ImportRow(id, batch.id, track.id, list, item.position))
                    added = true
                }
                if (track.asset != null) {
                    if (added || track.id in pending) finishRows(dao, track.id, favorite = row.provider != "CSV")
                } else if (added && active.add(track.id)) {
                    dao.put(Transfer(root = root, video = false, youtube = null, title = row.title,
                        artist = row.artist, target = track.id, batch = batch.id))
                    queued++
                }
            }
            ImportOutcome(queued, albums.save(dao))
        }
    }
}
