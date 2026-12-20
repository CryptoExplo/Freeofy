// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject

val Ink = Color(0xff101116)
val Panel = Color(0xff1d1e28)
val Lilac = Color(0xffb3a9ff)
val Muted = Color(0xffaaa9bd)
val Rounded = RoundedCornerShape(16.dp)

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)
    private var handle: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val shared = if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Lilac, onPrimary = Color(0xff24185f),
                secondaryContainer = Color(0xff393460), onSecondaryContainer = Color.White,
                background = Ink, surface = Ink, surfaceContainer = Panel, surfaceVariant = Panel)) {
                Home(this, controller, shared)
            }
        }
    }
    override fun onStart() {
        super.onStart()
        val future = MediaController.Builder(this, token()).buildAsync()
        handle = future
        future.addListener({ if (handle === future) controller = runCatching { future.get() }.getOrNull() },
            ContextCompat.getMainExecutor(this))
    }
    override fun onStop() {
        if (!isChangingConfigurations && controller?.mediaMetadata?.mediaType ==
            androidx.media3.common.MediaMetadata.MEDIA_TYPE_VIDEO) controller?.pause()
        handle?.let { MediaController.releaseFuture(it) }
        handle = null
        controller = null
        super.onStop()
    }
}

@Composable
fun Home(ctx: MainActivity, player: Player?, shared: String?) {
    val db = remember { Store.get(ctx) }
    val dao = remember { db.catalog() }
    val library = remember { Library(ctx) }
    val scope = rememberCoroutineScope()
    val prefs by ctx.settings.data.collectAsStateWithLifecycle(emptyPreferences())
    val root = prefs[folderKey]
    val tracks by remember { dao.tracks() }.collectAsStateWithLifecycle(emptyList())
    val assets by remember { dao.assets() }.collectAsStateWithLifecycle(emptyList())
    val lists by remember { dao.lists() }.collectAsStateWithLifecycle(emptyList())
    val favorites by remember { dao.favorites() }.collectAsStateWithLifecycle(emptyList())
    val entries by remember { dao.entries() }.collectAsStateWithLifecycle(emptyList())
    val jobs by remember { dao.jobs() }.collectAsStateWithLifecycle(emptyList())
    val files = remember(assets) { assets.associateBy { it.id } }
    val songs = remember(tracks) { tracks.associateBy { it.id } }
    var page by rememberSaveable { mutableIntStateOf(if (shared == null) 0 else 1) }
    var video by rememberSaveable { mutableStateOf(false) }
    var group by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("") }
    var sorted by rememberSaveable { mutableStateOf(false) }
    var now by rememberSaveable { mutableStateOf(false) }
    var action by rememberSaveable { mutableStateOf<String?>(null) }
    var dialog by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf(shared.orEmpty()) }
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Preview?>(null) }
    var current by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var problem by remember { mutableStateOf<String?>(null) }
    var pendingImport by rememberSaveable { mutableStateOf(false) }
    fun message(value: String) { Toast.makeText(ctx, value, Toast.LENGTH_LONG).show() }
    fun work(block: suspend () -> Unit) {
        scope.launch {
            try { withContext(Dispatchers.IO) { block() } }
            catch (e: CancellationException) { throw e }
            catch (_: SecurityException) { problem = "Folder access lost. Choose your library folder again." }
            catch (_: Exception) { problem = "Couldn’t finish. Check your file, available storage and folder access." }
        }
    }
    LaunchedEffect(player) {
        while (isActive) {
            current = player?.currentMediaItem?.mediaId
            playing = player?.isPlaying == true
            elapsed = player?.currentPosition ?: 0
            player?.playerError?.let {
                problem = when (it.errorCode) {
                    androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ->
                        "Android couldn’t open an audio output. Check the connected audio device."
                    else -> "Can’t play this file. Check its format or reselect the folder."
                }
            }
            delay(400)
        }
    }
    val active = songs[current]
    val selected = songs[action]
    val playlist = lists.find { it.id == group }
    fun favorite(track: Track) = work {
        if (track.id in favorites) dao.unfavorite(track.id) else dao.put(Favorite(track.id))
    }
    fun toggle() {
        if (player == null) return
        if (player.isPlaying) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
            player.prepare()
            player.play()
        }
    }
    val notification = rememberLauncherForActivityResult(RequestPermission()) {}
    fun enqueue(data: String, folder: String) {
        if (android.os.Build.VERSION.SDK_INT >= 33) notification.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        work {
            val obj = JSONObject(data)
            val id = obj.getString("id")
            val mode = obj.getBoolean("video")
            val to = obj.optString("target").ifBlank { null }
            val ext = if (mode) "mp4" else "m4a"
            val existing = dao.allAssets().firstOrNull { it.root == folder && it.present && it.youtube == id && it.format == ext }
            if (existing != null && to == null) {
                withContext(Dispatchers.Main) { message("Already saved in Library") }
            } else {
                dao.put(Transfer(root = folder, video = mode, youtube = id, title = obj.getString("title"),
                    artist = obj.getString("artist"), target = to))
                ctx.startTransfers()
            }
            ctx.settings.edit { it.remove(pendingKey) }
            withContext(Dispatchers.Main) { page = 2; target = null }
        }
    }
    val pickFiles = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris ->
        root?.let { folder -> work {
            busy = true
            try { uris.forEach { library.copy(it, folder) } } finally { busy = false }
        } }
    }
    val pickTree = rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
        work {
            if (uri == null) {
                ctx.settings.edit { it.remove(pendingKey) }
                pendingImport = false
                return@work
            }
            busy = true
            try {
                library.choose(uri)
                val data = ctx.settings.data.first()[pendingKey]
                withContext(Dispatchers.Main) {
                    if (data != null) enqueue(data, uri.toString())
                    if (pendingImport) { pendingImport = false; pickFiles.launch(arrayOf("audio/*","video/*")) }
                }
            } finally { busy = false }
        }
    }
    fun choose() { pickTree.launch(root?.let(Uri::parse)) }
    val artPicker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null && selected != null) work {
            val cover = library.art(requireNotNull(ctx.contentResolver.openInputStream(uri)))
            dao.put(selected.copy(editArt = requireNotNull(cover)))
        }
    }
    val migrations = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) work {
            require(uris.size <= 64)
            var remaining = 32 * 1024 * 1024
            preview = Imports.read(uris.map { uri ->
                val name = androidx.documentfile.provider.DocumentFile.fromSingleUri(ctx, uri)?.name.orEmpty()
                val bytes = requireNotNull(ctx.contentResolver.openInputStream(uri)).use {
                    it.readNBytesCompat(minOf(remaining, 16 * 1024 * 1024))
                }
                remaining -= bytes.size
                name to bytes
            })
        }
    }
    val export = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) work { Backup.write(ctx, uri, tracks, files, favorites, lists, entries) }
    }
    val m3u = rememberLauncherForActivityResult(CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) work { Backup.m3u(ctx, uri, entries.filter { it.playlist == group }.mapNotNull { files[songs[it.track]?.asset] }) }
    }
    val restore = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) work { Backup.restore(ctx, uri, db) }
    }
    val visible = remember(tracks, entries, favorites, filter, video, sorted, group) {
        val pool = if (group.isNotEmpty() && group != "favorites")
            entries.filter { it.playlist == group }.mapNotNull { songs[it.track] }
        else tracks.filter { (it.asset != null || it.source == null) && it.video == video && (group.isBlank() || it.id in favorites) }
            .sortedBy { (if (sorted) it.by else it.name).lowercase() }
        pool.filter { (it.name + " " + it.by).contains(filter, true) }
    }
    fun play(index: Int) {
        val track = visible[index]
        if (files[track.asset]?.present != true) { choose(); return }
        val queue = visible.mapIndexedNotNull { i, t -> files[t.asset]?.takeIf { it.present }?.let { i to t.media(it) } }
        if (player == null) { message("Player is starting"); return }
        player.setMediaItems(queue.map { it.second }, queue.indexOfFirst { it.first == index }, 0)
        player.prepare()
        player.play()
        now = track.video
    }
    fun replace(track: Track) {
        target = track.id
        query = track.query.orEmpty()
        action = null
        now = false
        page = 1
    }
    BackHandler(now || page != 0 || group.isNotEmpty()) {
        when { now -> now = false; page != 0 -> page = 0; else -> group = "" }
    }

    Scaffold(bottomBar = {
        Column(Modifier.navigationBarsPadding().background(Ink)) {
            if (active != null && !now) {
                Surface(Modifier.padding(horizontal = 12.dp).fillMaxWidth().clickable { now = true },
                    color = Color(0xff302d4a), shape = Rounded) {
                    Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Cover(active, 46)
                        Labels(active.name, active.by, Modifier.weight(1f))
                        IconKey(if (playing) "Pause" else "Play") { toggle() }
                        IconKey("Next") { player?.seekToNextMediaItem() }
                    }
                }
            }
            if (!now) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                listOf("Library", "Search", "Downloads", "Settings").forEachIndexed { i, label ->
                    val color = if (page == i) Lilac else Muted
                    Column(Modifier.weight(1f).clickable { page = i }.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        DrawIcon(label, color)
                        Text(label, fontSize = 12.sp, color = color)
                    }
                }
            }
        }
    }) { inset ->
        Column(Modifier.fillMaxSize().padding(inset).padding(horizontal = 16.dp)) {
            problem?.let { message -> TextButton({ problem = null }) { Text(message, color = MaterialTheme.colorScheme.error) } }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (now && active != null && player != null) {
                NowPlaying(active, player, playing, elapsed, songs, active.id in favorites,
                    { now = false }, { toggle() }, { favorite(active) }, { action = active.id })
            } else when (page) {
                0 -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Heading(playlist?.title ?: if (group == "favorites") "Favorites" else "Library", Modifier.weight(1f))
                        if (group.isNotEmpty()) TextButton({ group = "" }) { Text("All") }
                        else IconKey("Folder") { choose() }
                    }
                    if (playlist == null) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(Rounded).background(Panel)) {
                        listOf("Audio","Video").forEachIndexed { i, label ->
                            val chosen = video == (i == 1)
                            Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(Rounded)
                                .background(if (chosen) Color(0xff5e50c3) else Panel)
                                .clickable { video = i == 1 }, contentAlignment = Alignment.Center) {
                                Text(label, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (playlist == null) {
                            FilterChip(group == "favorites", { group = if (group.isEmpty()) "favorites" else "" }, { Text("Favorites") })
                            AssistChip({ dialog = "Playlists" }, { Text("Playlists") })
                            if (root != null) AssistChip({ pickFiles.launch(arrayOf("audio/*","video/*")) }, { Text("Import music") })
                        } else {
                            TextButton({ dialog = "Rename playlist" }) { Text("Rename") }
                            TextButton({ m3u.launch(segment(playlist.title) + ".m3u8") }) { Text("M3U8") }
                            TextButton({ dialog = "Delete playlist?" }) { Text("Delete") }
                        }
                    }
                    if (tracks.isNotEmpty() || filter.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(filter, { filter = it }, Modifier.weight(1f), singleLine = true,
                            placeholder = { Text("Find in library") }, shape = Rounded)
                        if (playlist == null) TextButton({ sorted = !sorted }) { Text(if (sorted) "Artist" else "Title") }
                    }
                    if (visible.isEmpty()) {
                        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Cover(null, 112)
                            Text(if (group.isNotEmpty() || filter.isNotEmpty()) "No matching items" else
                                if (video) "Your video library" else "Your music, offline", style = MaterialTheme.typography.headlineSmall,
                                modifier = Modifier.padding(vertical = 14.dp))
                            if (group.isEmpty() && filter.isEmpty()) {
                                Text("Choose a subfolder for your files and saved media.", color = Muted)
                                Spacer(Modifier.height(16.dp))
                                Button({ choose() }) { Text("Choose library folder") }
                                OutlinedButton({
                                    if (root == null) { pendingImport = true; choose() }
                                    else pickFiles.launch(arrayOf("audio/*","video/*"))
                                }) { Text("Import music") }
                            }
                        }
                    } else LazyColumn(Modifier.weight(1f)) {
                        itemsIndexed(visible) { i, t ->
                            val asset = files[t.asset]
                            Row(Modifier.fillMaxWidth().clickable { play(i) }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Cover(t, 56)
                                Labels(t.name, if (asset?.present == true) t.by.ifBlank { "Unknown artist" }
                                    else "Missing · tap to repair", Modifier.weight(1f))
                                Text(time(asset?.duration ?: 0), color = Muted, fontSize = 12.sp)
                                IconKey("More") { action = t.id }
                            }
                            if (playlist != null && filter.isEmpty()) {
                                val ordered = entries.filter { it.playlist == group }
                                OrderButtons(i, ordered.size, { to -> work {
                                    val order = ordered.toMutableList().apply { add(to, removeAt(i)) }
                                    db.runInTransaction { order.forEachIndexed { n, e -> dao.put(e.copy(position = n)) } }
                                } }, { work { dao.remove(ordered[i].id) } })
                            }
                        }
                    }
                }
                1 -> Search(query, { query = it }, songs[target], { target = null }) { hit, mode ->
                    val data = JSONObject().put("id", hit.id).put("title", hit.title).put("artist", hit.artist)
                        .put("video", mode).put("target", target).toString()
                    if (root != null) enqueue(data, root) else work {
                        ctx.settings.edit { it[pendingKey] = data }
                        withContext(Dispatchers.Main) { choose() }
                    }
                }
                2 -> Downloads(jobs, { job, state -> work {
                    dao.status(job.id, state)
                    if (state == "Queued") ctx.startTransfers()
                } }, { job -> songs[job.target]?.let { replace(it) } })
                else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    Heading("Settings")
                    Text("Library folder", color = Lilac)
                    Text(root?.let { Uri.parse(it).lastPathSegment } ?: "No folder chosen", color = Muted)
                    TextButton({ choose() }) { Text("Choose library folder") }
                    if (root != null) {
                        TextButton({ work {
                            busy = true
                            try { val count = library.scan(root); withContext(Dispatchers.Main) { message("Scan finished · $count skipped") } }
                            finally { busy = false }
                        } }) { Text("Rescan folder") }
                        TextButton({ migrations.launch(arrayOf("*/*")) }) { Text("Migrate a music library") }
                        TextButton({ export.launch("Freeofy.json") }) { Text("Back up playlists and favorites") }
                        TextButton({ restore.launch(arrayOf("*/*")) }) { Text("Restore JSON backup") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Wi-Fi only for downloads", Modifier.weight(1f))
                        Switch(prefs[wifiKey] == true, { on -> work { ctx.settings.edit { it[wifiKey] = on } } })
                    }
                    Heading("About Freeofy")
                    Text("0.1.0  ·  GPL-3.0-or-later\n\nPlayback, playlists and imports stay on this device. Search and saving send queries and video requests to YouTube and its media hosts. No account, ads or analytics. Use only authorized media.\n\nRemoving a playlist leaves your files intact. Clearing app data removes local edits and queues. Your selected folder and exported backups remain.", color = Muted)
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (selected != null) TrackActions(selected, selected.id in favorites, lists,
        onClose = { action = null }, onFavorite = { favorite(selected) }, onArt = { artPicker.launch(arrayOf("image/*")) },
        onEdit = { work { dao.put(it) } }, onReplace = { replace(selected) },
        onAdd = { list -> work {
            dao.put(list)
            dao.put(Entry(playlist = list.id, track = selected.id,
                position = 1 + (entries.filter { it.playlist == list.id }.maxOfOrNull { it.position } ?: -1)))
        } }, onQueue = { next ->
            files[selected.asset]?.takeIf { it.present }?.let { file ->
                if (player != null) player.addMediaItem(if (next) (player.currentMediaItemIndex + 1).coerceAtMost(player.mediaItemCount)
                    else player.mediaItemCount, selected.media(file))
            }
        })
    if (dialog.isNotEmpty()) ListDialog(dialog, lists, playlist, { dialog = "" },
        { group = it; filter = ""; dialog = "" }, { list -> work { dao.put(list) }; dialog = "" },
        { id -> work { db.runInTransaction { dao.clear(id); dao.deleteList(id) } }; dialog = ""; group = "" })
    preview?.let { data ->
        AlertDialog(onDismissRequest = { preview = null }, title = { Text("Review import") },
            text = { Text(data.summary()) }, dismissButton = { TextButton({ preview = null }) { Text("Cancel") } },
            confirmButton = { Button({
                preview = null
                work { Imports.start(db, requireNotNull(root), data); ctx.startTransfers() }
                page = 2
            }, enabled = data.rows.isNotEmpty()) { Text("Start import") } })
    }
}
