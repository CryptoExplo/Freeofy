// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object Backup {
    fun write(context: Context, uri: Uri, tracks: List<Track>, files: Map<String, Asset>, stars: List<String>,
              lists: List<Playlist>, entries: List<Entry>, albums: List<CustomAlbum> = emptyList(),
              albumEntries: List<AlbumEntry> = emptyList()) {
        // A queued CSV row has no audio yet. Do not restore it as a local song.
        val pending = tracks.filter { it.asset == null && it.source != null }.mapTo(mutableSetOf()) { it.id }
        val savedEntries = albumEntries.filterNot { it.track in pending }
        val pendingOnly = albumEntries.map { it.album }.toSet() - savedEntries.map { it.album }.toSet()
        val included = stars.toSet() + entries.map { it.track } + savedEntries.map { it.track }
        val json = JSONObject().put("version", 1).put("favorites", JSONArray(stars))
        json.put("tracks", JSONArray(tracks.filter {
            it.id in included || (!it.video && it.album.isNotBlank() && (it.asset != null || it.source == null))
        }.map { t ->
            val asset = files[t.asset]
            JSONObject().put("id", t.id).put("video", t.video).put("title", t.name).put("artist", t.by)
                .put("album", t.album).put("path", asset?.path).put("sha256", asset?.hash)
                .put("youtubeAlbum", t.source?.startsWith(YT_ALBUM) == true)
                .put("albumArtist", t.releaseArtist()).put("discNumber", t.discNumber).put("trackNumber", t.trackNumber)
                .put("editTitle", t.editTitle).put("editArtist", t.editArtist)
        }))
        json.put("playlists", JSONArray(lists.map { JSONObject().put("id", it.id).put("title", it.title) }))
        json.put("entries", JSONArray(entries.map { JSONObject().put("id", it.id).put("playlist", it.playlist)
            .put("track", it.track).put("position", it.position) }))
        json.put("albums", JSONArray(albums.filterNot { it.id in pendingOnly }.map {
            JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist) }))
        json.put("albumEntries", JSONArray(savedEntries.map { JSONObject().put("album", it.album)
            .put("track", it.track).put("position", it.position) }))
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(json.toString()) }
    }

    fun m3u(context: Context, uri: Uri, files: List<Asset>) {
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { out ->
            out.appendLine("#EXTM3U")
            files.forEach { if (safePath(it.path)) out.appendLine("./" + it.path) }
        }
    }

    fun safePath(path: String) = path.isNotBlank() && path.none { it.isISOControl() || it == ':' || it == '\\' } &&
        path.split('/').none { it.isEmpty() || it == "." || it == ".." }

    fun restore(context: Context, uri: Uri, db: Store) {
        val json = JSONObject(requireNotNull(context.contentResolver.openInputStream(uri)).use {
            it.readNBytesCompat(16 * 1024 * 1024).decodeToString(throwOnInvalidSequence = true)
        })
        require(json.getInt("version") == 1)
        fun records(key: String): List<JSONObject> {
            val array = json.getJSONArray(key)
            require(array.length() <= 50000)
            return (0 until array.length()).map(array::getJSONObject)
        }
        fun JSONObject.id(key: String = "id") = UUID.fromString(getString(key)).toString()
        val dao = db.catalog()
        db.runInTransaction {
            val assets = dao.allAssets()
            val available = assets.filter { it.present }.groupBy { it.hash }
            val missing = assets.filter { !it.present && it.uri.isEmpty() }.associateBy { it.hash }.toMutableMap()
            val indexed = dao.allTracks().filter { it.asset != null }.groupBy { it.asset }
            val mapped = mutableMapOf<String,String>()
            val used = mutableSetOf<String>()
            val rows = records("tracks")
            val reserved = rows.map { it.id() }.toSet()
            require(reserved.size == rows.size)
            for (row in rows) {
                val id = row.id()
                val hash = row.optString("sha256").lowercase()
                val path = row.optString("path")
                require(path.isEmpty() || safePath(path))
                require(hash.isEmpty() || hash.matches(Regex("[0-9a-f]{64}")))
                val candidates = available[hash].orEmpty()
                val asset = candidates.firstOrNull { it.path == path } ?: candidates.firstOrNull()
                val existing = dao.track(id)
                val match = existing ?: asset?.let { a -> indexed[a.id]?.firstOrNull {
                    it.id !in used && it.id !in reserved && it.source == null
                } }
                // Retain a fingerprint when restoring before the folder is copied. The empty
                // URI grants no access. A later tree scan can relink only by matching bytes.
                val fileId = match?.asset ?: asset?.id ?: hash.takeIf { it.isNotEmpty() }?.let {
                    missing.getOrPut(it) {
                        Asset(root = "", uri = "", path = path, hash = it, size = 0, duration = 0,
                            format = path.substringAfterLast('.', ""), present = false).also { a -> dao.put(a) }
                    }.id
                }
                val base = match ?: Track(id, row.getBoolean("video"), row.getString("title"),
                    row.getString("artist"), row.optString("album"))
                val track = base.copy(asset = fileId,
                    video = indexed[fileId]?.firstOrNull()?.video ?: base.video,
                    source = base.source ?: if (row.optBoolean("youtubeAlbum") && fileId != null) "${YT_ALBUM}restored/$id" else null,
                    album = base.album.ifBlank { row.optString("album") },
                    albumArtist = base.albumArtist ?: row.optString("albumArtist").ifBlank { null },
                    discNumber = base.discNumber ?: albumNumber(row.optString("discNumber")),
                    trackNumber = base.trackNumber ?: albumNumber(row.optString("trackNumber")),
                    editTitle = base.editTitle ?: row.optString("editTitle").ifBlank { null },
                    editArtist = base.editArtist ?: row.optString("editArtist").ifBlank { null })
                if (track != match) dao.put(track)
                mapped[id] = track.id
                used += track.id
            }
            val playlists = records("playlists").associate { it.id() to it.getString("title") }
            playlists.forEach { (id, title) -> dao.insertList(Playlist(id, title)) }
            for (e in records("entries")) {
                val list = e.id("playlist")
                require(list in playlists)
                dao.put(Entry(e.id(), list, mapped.getValue(e.id("track")), e.getInt("position")))
            }
            if (json.has("albums")) for (a in records("albums")) {
                dao.put(CustomAlbum(a.id(), a.getString("title"), a.optString("artist")))
            }
            if (json.has("albumEntries")) for (e in records("albumEntries")) {
                dao.put(AlbumEntry(e.id("album"), mapped.getValue(e.id("track")), e.getInt("position")))
            }
            val stars = json.getJSONArray("favorites")
            for (i in 0 until stars.length()) dao.put(Favorite(mapped.getValue(stars.getString(i))))
        }
    }
}
