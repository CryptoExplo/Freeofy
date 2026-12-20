// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import com.grack.nanojson.*
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.text.Normalizer
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class SongRow(val provider: String, val title: String, val artist: String, val external: String?,
                   val list: String?, val position: Int, val origin: String) {
    val identity get() = stable(provider + "/" + (external?.takeIf { it.isNotBlank() }
        ?: listOf(title, artist).joinToString("\u001f") {
            Normalizer.normalize(it, Normalizer.Form.NFKC).lowercase().trim().replace(Regex("\\s+"), " ")
        }))
    val query get() = "$title $artist"
}

data class Preview(val rows: List<SongRow>, val skipped: Int) {
    fun summary(): String {
        val songs = rows.distinctBy { it.identity }.size
        val playlists = rows.mapNotNull { it.list }.distinct().size
        return "$songs distinct songs · $playlists playlists · $skipped skipped.\n\n" +
            (if (rows.any { it.list == null }) "Songs without playlists go to Favorites.\n\n" else "") +
            "Each new title and artist goes to YouTube. The first video result is saved as audio. This uses network data and space in your library folder."
    }
}

object Imports {
    private const val LIMIT = 16 * 1024 * 1024

    fun read(files: List<Pair<String, ByteArray>>): Preview {
        val rows = mutableListOf<SongRow>()
        var skipped = 0
        var bytes = 0
        var count = 0
        fun add(row: SongRow) {
            require(rows.size + skipped < 50000 && row.title.length <= 1024 && row.artist.length <= 1024)
            if (row.title.isBlank() || row.artist.isBlank()) skipped++ else rows += row
        }
        fun parse(name: String, data: ByteArray) {
            val file = name.substringAfterLast('/').lowercase()
            val text = data.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
            when {
                file.endsWith(".csv") -> {
                    val records = csv(text)
                    val header = records.first().map { it.trim().lowercase() }
                    require("title" in header && "artist" in header)
                    records.drop(1).forEachIndexed { i, fields ->
                        fun get(key: String) = fields.getOrNull(header.indexOf(key))?.trim().orEmpty()
                        add(SongRow("CSV", get("title"), get("artist"), null, get("playlist").ifBlank { null },
                            get("position").toIntOrNull() ?: i, "$file/$i"))
                    }
                }
                file.endsWith(".xml") -> apple(text, file, ::add)
                file.endsWith(".json") && !file.contains("history") -> {
                    val json = JsonParser.`object`().from(text)
                    fun song(obj: JsonObject, list: String?, i: Int, origin: String) {
                        val title = obj.getString("trackName") ?: obj.getString("track") ?: ""
                        val by = obj.getString("artistName") ?: obj.getString("artist") ?: ""
                        val id = obj.getString("trackUri") ?: obj.getString("uri")
                        if (id != null && !id.startsWith("spotify:track:")) { skipped++; return }
                        add(SongRow("Spotify", title, by, id, list, i, origin))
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
                    require(++count <= 256 && !entry.name.startsWith("/") &&
                        entry.name.split('/').none { it == ".." } && '\\' !in entry.name && ':' !in entry.name)
                    val content = zip.readNBytesCompat(LIMIT - bytes)
                    bytes += content.size
                    if (!entry.isDirectory && entry.name.substringAfterLast('/').lowercase()
                            .matches(Regex("""(yourlibrary|playlist[s]?)[_0-9]*\.json"""))) parse(entry.name, content)
                }
            }
        }
        return Preview(rows, skipped)
    }



    private fun csv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        fun end() { require(row.size < 64); row += field.toString(); field.clear() }
        while (i < text.length) {
            val c = text[i++]
            when {
                c == '"' && quoted && text.getOrNull(i) == '"' -> { field.append('"'); i++ }
                c == '"' -> quoted = !quoted
                quoted -> field.append(c)
                c == ',' -> end()
                c == '\n' || c == '\r' -> {
                    end()
                    if (row.any { it.isNotBlank() }) rows += row
                    row = mutableListOf()
                }
                else -> field.append(c)
            }
            require(field.length < 4096 && rows.size <= 50001)
        }
        require(!quoted)
        if (field.isNotEmpty() || row.isNotEmpty()) { end(); rows += row }
        return rows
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
                d["Persistent ID"]?.textContent ?: "$file/$key", null, tracks.size, "$file/$key")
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

    fun start(db: Store, root: String, data: Preview) {
        val dao = db.catalog()
        val batch = ImportBatch(count = data.rows.size)
        db.runInTransaction {
            dao.put(batch)
            val existing = dao.allTracks().associateBy { it.source }
            val known = mutableSetOf<String>()
            for ((key, occurrences) in data.rows.groupBy { it.identity }) {
                val row = occurrences.first()
                val track = existing[key] ?: Track(video = false, title = row.title, artist = row.artist,
                    source = key, query = row.query).also { dao.put(it) }
                var added = false
                for (item in occurrences) {
                    val list = item.list?.let { title ->
                        val id = stable(item.provider + "/playlist/" + title)
                        if (known.add(id)) dao.insertList(Playlist(id, title, id))
                        id
                    }
                    val id = stable(key + "/" + item.origin + "/" + list)
                    if (dao.row(id) != null) continue
                    dao.put(ImportRow(id, batch.id, track.id, list, item.position))
                    added = true
                }
                if (track.asset != null) finishRows(dao, track.id)
                else if (added && dao.active(track.id) == 0) dao.put(Transfer(root = root, video = false,
                    youtube = null, title = row.title, artist = row.artist, target = track.id, batch = batch.id))
            }
        }
    }
}
