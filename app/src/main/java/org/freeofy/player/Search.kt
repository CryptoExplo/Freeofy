// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.*
import java.io.File

@Composable fun Search(query: String, change: (String) -> Unit, target: Track?, clear: () -> Unit,
                        saved: List<Track>, play: (List<Track>,Int) -> Unit, options: (String) -> Unit,
                        albumSearch: Boolean, setAlbumSearch: (Boolean) -> Unit,
                        hasFolder: Boolean, choose: () -> Unit, saveAlbum: (YoutubeAlbum,String,String) -> Unit,
                        save: (Hit, Boolean) -> Unit) {
    val playlistId = remember(query) { youtubePlaylistId(query) }
    val videoId = remember(query) { youtubeId(query) }
    val albumMode = target == null && (if (playlistId != null && videoId == null) true else albumSearch)
    var results by remember(query,albumMode) { mutableStateOf(listOf<Hit>()) }
    var playlists by remember(query,albumMode) { mutableStateOf(listOf<PlaylistResult>()) }
    var preview by remember(query,albumMode) { mutableStateOf<YoutubeAlbum?>(null) }
    var selected by remember { mutableStateOf<Hit?>(null) }
    var busy by remember(query) { mutableStateOf(false) }
    var problem by remember(query) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var request by remember { mutableStateOf<Job?>(null) }
    fun submit(fromResults: String? = null) {
        if (busy) return
        val text = query.trim()
        val list = fromResults ?: playlistId.takeIf { albumMode }
        val id = videoId.takeUnless { albumMode }
        if (list == null && id == null && (text.contains("://") || text.startsWith("www.") || text.contains("youtu.be/"))) {
            problem = if (albumMode) "Paste a YouTube playlist link. Radio mixes and single videos aren’t albums." else Problem.LINK.label
            return
        }
        busy = true
        problem = ""
        results = emptyList()
        if (fromResults == null) playlists = emptyList()
        request = scope.launch {
            try {
                if (list != null) preview = withContext(Dispatchers.IO) { mediaProvider().album(list) }
                else if (albumMode) {
                    playlists = withContext(Dispatchers.IO) { mediaProvider().playlists(text) }
                    if (playlists.isEmpty()) problem = "No playlists found. Try pasting a YouTube playlist link."
                }
                else if (id != null) selected = withContext(Dispatchers.IO) { mediaProvider().resolve(id).hit }
                else {
                    results = withContext(Dispatchers.IO) { mediaProvider().search(text) }
                    if (results.isEmpty()) problem = Problem.NO_RESULT.label
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { problem = classify(e, if (albumMode) Problem.PLAYLIST else Problem.EXTRACT).label }
            finally { busy = false }
        }
    }
    val local = remember(query,saved,target,albumMode) {
        if (query.isBlank() || target != null || albumMode) emptyList() else saved.filter {
            listOf(it.name,it.by,it.album).any { text -> text.contains(query.trim(),true) }
        }
    }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun update(value: String) { request?.cancel(); change(value) }
    fun search() {
        focus.clearFocus()
        keyboard?.hide()
        if (!busy && query.isNotBlank()) submit()
    }
    preview?.let { album ->
        BackHandler { preview = null }
        AlbumPreview(album, hasFolder, choose, { preview = null }) { name, credit ->
            preview = null
            saveAlbum(album, name, credit)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().imePadding(),contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            Heading("Search")
            if (target != null) TextButton(clear) { Text("Replacing ${target.name} · Cancel") }
            else if (playlistId == null || videoId != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Songs & videos", !albumMode) { if (!busy) { problem = ""; setAlbumSearch(false) } }
                Pill("Albums", albumMode) { if (!busy) { problem = ""; setAlbumSearch(true) } }
            }
            val transparent = Color.Transparent
            TextField(query, ::update, Modifier.fillMaxWidth(),
                placeholder = { Text(if (albumMode) "Album or YouTube playlist link" else "What do you want to listen to?",fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,maxLines = 1,overflow = TextOverflow.Ellipsis) },
                leadingIcon = { DrawIcon("Search",Color.Black) },
                trailingIcon = if (query.isEmpty()) null else {{
                    IconButton({ update("") },Modifier.semantics { contentDescription = "Clear search" }) {
                        Text("×",fontSize = 24.sp,color = Color.Black)
                    }
                }},
                singleLine = true, shape = RoundedCornerShape(5.dp),
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.White,unfocusedContainerColor = Color.White,
                    focusedTextColor = Color.Black,unfocusedTextColor = Color.Black,focusedIndicatorColor = transparent,
                    unfocusedIndicatorColor = transparent,focusedPlaceholderColor = Color.DarkGray,
                    unfocusedPlaceholderColor = Color.DarkGray,cursorColor = Color(0xff0061cb)),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { search() }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search))
            if (query.isBlank() && albumMode) {
                Text("Search YouTube playlists by artist and album, or paste a playlist link to review the songs in order.",
                    Modifier.padding(vertical = 16.dp),color = Muted)
            } else if (query.isBlank()) {
                SectionTitle("Browse all")
                Browse { update(it) }
            } else {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),verticalAlignment = Alignment.CenterVertically) {
                    Text(when {
                        playlistId != null && albumMode -> "YouTube playlist"
                        playlistId != null && target == null -> "Choose Albums for the full playlist"
                        albumMode -> "Search YouTube playlists"
                        else -> "Search YouTube or paste a link"
                    },Modifier.weight(1f),color = Muted,style = MaterialTheme.typography.bodySmall)
                    Button(::search,Modifier.semantics { if (!albumMode) contentDescription = "Search YouTube" },
                        enabled = !busy) { Text(if (albumMode && playlistId != null) "Review album" else "Search") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (problem.isNotBlank()) Text(problem,color = MaterialTheme.colorScheme.error)
                if (local.isNotEmpty()) SectionTitle("In your library")
            }
        }
        itemsIndexed(local) { index,track ->
            Row(Modifier.fillMaxWidth().clickable { play(local,index) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Cover(track,48)
                Labels(track.name,track.by,Modifier.weight(1f))
                IconKey("More","Options for ${track.name}") { options(track.id) }
            }
        }
        items(playlists) { list ->
            Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { submit(list.id) }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Sleeve(list.title.hashCode(), Modifier.size(52.dp))
                Labels(list.title, list.uploader + if (list.count > 0) " · ${list.count} videos" else "", Modifier.weight(1f))
            }
        }
        if (results.isNotEmpty()) item { SectionTitle("YouTube") }
        items(results) { hit ->
            Row(Modifier.fillMaxWidth().clickable { selected = hit }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (LocalLook.current.on(Setting.Results)) Thumb(hit)
                Labels(hit.title, hit.artist, Modifier.weight(1f))
                if (LocalLook.current.on(Setting.Results)) Text(time(hit.seconds * 1000), color = Muted, fontSize = 12.sp)
            }
        }
    }
    selected?.let { hit ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(hit.title, maxLines = 3) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Thumb(hit, true)
                Text(hit.artist, Modifier.padding(vertical = 8.dp))
                Text("Save only media you’re authorized to download.", color = Muted)
            }
        }, confirmButton = { Button({ selected = null; save(hit, false) }) { Text("Save audio") } },
            dismissButton = { if (target == null) OutlinedButton({ selected = null; save(hit, true) }) { Text("Save video") } })
    }
}

@Composable private fun AlbumPreview(album: YoutubeAlbum, hasFolder: Boolean, choose: () -> Unit,
                                    back: () -> Unit, save: (String,String) -> Unit) {
    var title by rememberSaveable { mutableStateOf(album.title.removePrefix("Album - ")) }
    var artist by rememberSaveable { mutableStateOf(album.artist) }
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconKey("Arrow","Back to search",back)
                Heading("Review album")
            }
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Album name") })
            OutlinedTextField(artist, { artist = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Album artist") })
            Text("${album.songs.size} songs · Audio only · Playlist order", Modifier.padding(top = 14.dp))
            if (album.incomplete) Text("Some entries may be unavailable. Check the song list below.", color = Accent)
            Text("Save only media you’re authorized to download.", Modifier.padding(vertical = 8.dp), color = Muted)
            if (!hasFolder) Button(choose) { Text("Choose library folder") }
            else Button({ save(title.trim(),artist.trim()) }, enabled = title.isNotBlank() && artist.isNotBlank()) {
                Text("Download album")
            }
        }
        itemsIndexed(album.songs) { index, hit ->
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp),verticalAlignment = Alignment.CenterVertically) {
                Text((index + 1).toString(), color = Muted)
                Labels(hit.title,hit.artist,Modifier.weight(1f))
                if (hit.seconds > 0) Text(time(hit.seconds * 1000),color = Muted)
            }
        }
    }
}

@Composable fun Thumb(hit: Hit, large: Boolean = false) {
    val bitmap by produceState<ImageBitmap?>(null, hit.image) {
        value = withContext(Dispatchers.IO) {
            runCatching { hit.image?.let { url ->
                val bytes = Youtube.image(url)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } }.getOrNull()
        }
    }
    val width = if (large) Modifier.fillMaxWidth() else Modifier.width(94.dp)
    Box(width.aspectRatio(16/9f).clip(Rounded).background(Panel)) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable fun Downloads(dao: Catalog, root: String?, slots: Int, setSlots: (Int) -> Unit,
                          largeImport: Boolean, setLargeImport: (Boolean) -> Unit,
                          alternatives: Boolean, setAlternatives: (Boolean) -> Unit,
                          control: (String, Boolean, Boolean) -> Unit,
                          saved: List<Track>, files: Map<String, Asset>, linkLocal: (List<LocalMatch>) -> Unit,
                          retryFailed: (String?) -> Unit, change: (Transfer,String) -> Unit,
                          manual: (Transfer) -> Unit) {
    val context = LocalContext.current
    var review by remember(root) { mutableStateOf<List<LocalMatch>?>(null) }
    review?.let { matches ->
        var selected by remember(matches) { mutableStateOf(matches.toSet()) }
        AlertDialog(onDismissRequest = { review = null }, title = { Text("Review local songs") },
            text = {
                Column {
                    Text("Check each recording. Freeofy will use the existing file for each selected song and keep its playlist entries.")
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(matches, key = { it.job.id }) { match ->
                            Row(Modifier.fillMaxWidth().toggleable(match in selected, role = Role.Checkbox) {
                                selected = if (it) selected + match else selected - match
                            }.padding(vertical = 8.dp)) {
                                Checkbox(match in selected, null)
                                Column(Modifier.padding(start = 8.dp)) {
                                    Text("${match.job.title} · ${match.job.artist}")
                                    Text(match.asset.path, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ review = null; linkLocal(selected.toList()) }, enabled = selected.isNotEmpty()) {
                Text("Link selected (${selected.size})")
            } },
            dismissButton = { TextButton({ review = null }) { Text("Cancel") } })
    }
    val jobs by remember(dao) { dao.jobs() }.collectAsStateWithLifecycle(emptyList())
    val ordered = remember(jobs) {
        jobs.sortedBy { when (it.state) {
            "Running" -> 0
            "Failed" -> 1
            "Paused" -> 2
            "Queued" -> 3
            else -> 4
        } }
    }
    val failedCount = jobs.count { it.state == "Failed" }
    val batches = remember(jobs) {
        jobs.filter { it.batch != null }.groupBy { requireNotNull(it.batch) }
            .filterValues { batch -> batch.any { it.state in setOf("Queued", "Running", "Paused", "Failed") } }
    }
    LazyColumn {
        item("summary") {
            Heading("Downloads")
            if (jobs.isEmpty()) Text("Saved audio and video will appear here.", color = Muted)
            else Text("${jobs.count { it.state == "Completed" }} of ${jobs.size} complete · ${jobs.count { it.state == "Failed" }} failed", color = Muted)
            if (batches.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().toggleable(value = alternatives, role = Role.Switch,
                    onValueChange = setAlternatives), verticalAlignment = Alignment.CenterVertically) {
                    Text("Try another match", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Switch(alternatives, null)
                }
                Text("If an import has no playable audio, try one more result with the same title and artist.", color = Muted)
            }
            if (failedCount > 0) {
                if (root == null) Text("Choose a library folder in Settings to retry.", color = Muted)
                else {
                    if (jobs.any { it.state == "Failed" && it.root != root }) {
                        Text("Retries will save to your current library folder. Existing files stay in place.", color = Muted)
                    }
                    Button({ retryFailed(null) }) { Text("Retry all failed ($failedCount)") }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).toggleable(
                value = largeImport, role = Role.Switch, onValueChange = setLargeImport
            ), verticalAlignment = Alignment.CenterVertically) {
                Text("Large import mode", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Switch(largeImport, null)
            }
            if (largeImport) {
                Text("One song at a time with automatic breaks and retries. Manual saves get priority.", color = Muted)
            } else if (batches.isNotEmpty()) {
                Text("Songs at once on unmetered Wi-Fi", Modifier.padding(top = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (n in 1..MAX_SONGS) FilterChip(slots == n, { setSlots(n) }, { Text(n.toString()) })
                }
                Text("Other connections use one at a time. Changes apply as songs finish.", color = Muted)
            }
        }
        items(batches.keys.toList(), key = { "batch-$it" }) { id ->
            val batch = batches.getValue(id)
            val waits by importWaits.collectAsStateWithLifecycle()
            val active = batch.count { it.state == "Running" }
            val paused = batch.count { it.state == "Paused" }
            val failed = batch.count { it.state == "Failed" }
            val verification = batch.any { it.needsVerification }
            Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text("Import · ${batch.count { it.state == "Completed" }} of ${batch.size} saved · $active active", color = Accent)
                val wait = batch.firstNotNullOfOrNull { waits[it.id] }
                val reason = batch.firstOrNull { it.state == "Paused" && it.reason.isNotBlank() }?.reason
                if (wait != null) Text(wait, color = Accent)
                else if (verification) {
                    Text("YouTube requested verification. Your saved songs are safe. Freeofy can’t use your YouTube sign-in, and there’s no fixed wait time.", color = Muted)
                    Text("Choose Resume slowly to turn on Large import mode. It tries one song at a time and stops if YouTube asks again.", color = Muted)
                    TextButton({
                        try {
                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                "https://www.youtube.com/".toUri()))
                        } catch (_: android.content.ActivityNotFoundException) {
                            android.widget.Toast.makeText(context, "Open youtube.com in your browser.", android.widget.Toast.LENGTH_LONG).show()
                        }
                    }) { Text("Open YouTube") }
                    if (root != null) {
                        val matches = remember(batch, saved, files, root) { localMatches(batch, saved, files, root) }
                        if (matches.isNotEmpty()) OutlinedButton({ review = matches }) {
                            Text("Review local songs (${matches.size})")
                        } else Text("Have the audio files? Add them to your library folder and rescan to match by title and artist.", color = Muted)
                    }
                } else if (active == 0 && reason != null) Text(reason, color = Muted)
                val moved = batch.any { it.state in setOf("Paused", "Failed", "Queued") && it.root != root }
                if (root == null) Text("Choose a library folder in Settings to continue.", color = Muted)
                else if (moved) Text("Unfinished songs will use your current library folder.", color = Muted)
                if (!verification) Text(batch.last().title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Muted)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val resumable = paused > 0 || (active == 0 && batch.any { it.state == "Queued" })
                    if (root != null && resumable) Button({ control(id, true, verification) }) {
                        Text(if (verification) "Resume slowly" else if (failed > 0) "Resume and retry failed" else "Resume import")
                    }
                    if (root != null && !resumable && failed > 0 && batches.size > 1)
                        Button({ retryFailed(id) }) { Text("Retry failed ($failed)") }
                    if (active > 0 || batch.any { it.state == "Queued" })
                        OutlinedButton({ control(id, false, false) }) { Text("Pause import") }
                }
            }
        }
        items(ordered, key = { it.id }) { job ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(Rounded).background(Panel).padding(14.dp)) {
                Text(job.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val kind = if (job.video) "Video" else "Audio"
                if (job.state == "Running") {
                    val progress by transferProgress.collectAsStateWithLifecycle()
                    val value = progress[job.id] ?: job.progress
                    val waits by importWaits.collectAsStateWithLifecycle()
                    Text(waits[job.id] ?: "$kind · ${phase(value)} · $value%", color = Accent)
                    if (value <= 1) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator({ value / 100f }, Modifier.fillMaxWidth())
                } else Text("$kind · ${job.state}", color = Accent)
                if (job.needsVerification && job.batch != null) Text("Waiting for YouTube verification", color = Muted)
                else if (job.reason.isNotEmpty()) {
                    val reason = when (job.reason) {
                        "Could not save or verify the file. Check your library folder and free space." ->
                            "An earlier version could not save this file. Retry to check the cause."
                        Problem.FORMAT.label if !job.video -> "Earlier attempt found no AAC audio. Retry to check other formats."
                        else -> job.reason
                    }
                    Text(reason, color = Muted)
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    if (job.state in listOf("Queued","Running")) TextButton({ change(job, "Paused") }) { Text("Pause") }
                    if (job.state in listOf("Paused","Failed","Canceled")) TextButton({ change(job, "Queued") }) { Text("Retry") }
                    if (job.state !in listOf("Canceled","Completed")) TextButton({ change(job, "Canceled") }) { Text("Cancel") }
                    if (job.batch != null && job.state == "Failed") TextButton({ manual(job) }) { Text("Find manually") }
                }
            }
        }
    }
}
