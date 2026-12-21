// SPDX-License-Identifier: AGPL-3.0-only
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
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.datastore.preferences.core.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)
    private var handle: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val shared = if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null
        setContent {
            val prefs by settings.data.collectAsStateWithLifecycle<Preferences?>(null)
            prefs?.let { settings ->
                FreeofyTheme(this, settings) { Home(this, controller, shared, settings) }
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
fun Home(ctx: MainActivity, player: Player?, shared: String?, prefs: Preferences) {
    val db = remember { Store.get(ctx) }
    val dao = remember { db.catalog() }
    LaunchedEffect(db) { withContext(Dispatchers.IO) { db.repairCsvAlbums(ctx.applicationContext) } }
    val library = remember { Library(ctx) }
    val scope = rememberCoroutineScope()
    val look = LocalLook.current
    val root = prefs[folderKey]
    val desktopCount = if (prefs[syncRoot] == root) prefs[syncPeers].orEmpty().size else 0
    var invitation by remember(root) { mutableStateOf<PairCode?>(null) }
    var syncStatus by remember(root) { mutableStateOf("") }
    val syncOn = root != null && (desktopCount > 0 || invitation != null)
    LaunchedEffect(desktopCount) {
        // Wait for DataStore to acknowledge the pairing before clearing the invitation.
        if (desktopCount > 0) invitation = null
    }
    LaunchedEffect(invitation) {
        val code = invitation ?: return@LaunchedEffect
        delay(300000)
        if (invitation === code) invitation = null
    }
    LaunchedEffect(syncOn, root) {
        if (!syncOn) return@LaunchedEffect
        ctx.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val sync = PhoneSync(ctx.applicationContext, root, { invitation }) { syncStatus = it }
            val worker = launch(Dispatchers.IO) {
                try { sync.run() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { syncStatus = "Sync unavailable. Check local network permission and restart pairing." }
            }
            try { worker.join() } finally { worker.cancel(); sync.close() }
        }
    }
    val largeImport = prefs[largeImportKey] == true
    LaunchedEffect(largeImport, root) {
        // On return after Android reclaimed the process, pick up interrupted
        // imports only. User pauses, verification and storage errors stay paused.
        if (!largeImport || root == null) return@LaunchedEffect
        // Let Compose draw the first screen and apply the initial library
        // snapshot before starting Android's service delivery deadline.
        repeat(2) { withFrameNanos { } }
        if (withContext(Dispatchers.IO) {
                dao.restoreInterrupted(root)
                dao.hasQueuedImport(root)
            }) ctx.startTransfers()
    }
    val tracks by remember { dao.tracks() }.collectAsStateWithLifecycle(emptyList())
    val assets by remember { dao.assets() }.collectAsStateWithLifecycle(emptyList())
    val lists by remember { dao.lists() }.collectAsStateWithLifecycle(emptyList())
    val favorites by remember { dao.favorites() }.collectAsStateWithLifecycle(emptyList())
    val entries by remember { dao.entries() }.collectAsStateWithLifecycle(emptyList())
    val customAlbums by remember { dao.customAlbums() }.collectAsStateWithLifecycle(emptyList())
    val albumEntries by remember { dao.albumEntries() }.collectAsStateWithLifecycle(emptyList())
    val files = remember(assets) { assets.associateBy { it.id } }
    val songs = remember(tracks) { tracks.associateBy { it.id } }
    var page by rememberSaveable { mutableIntStateOf(if (shared == null) 4 else 1) }
    val updates = rememberAppUpdates(ctx, prefs)
    var video by rememberSaveable(look[Setting.Start]) { mutableStateOf(look.on(Setting.Start)) }
    var group by rememberSaveable { mutableStateOf("") }
    var albumSong by rememberSaveable { mutableStateOf<String?>(null) }
    var albumSearch by rememberSaveable { mutableStateOf(false) }
    var albumFilter by rememberSaveable { mutableStateOf("") }
    val albumScroll = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var filter by rememberSaveable { mutableStateOf("") }
    val sorted = look[Setting.Sort]
    var now by rememberSaveable { mutableStateOf(false) }
    var action by rememberSaveable { mutableStateOf<String?>(null) }
    var dialog by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf(shared.orEmpty()) }
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var documents by rememberSaveable { mutableStateOf<List<Uri>>(arrayListOf()) }
    var current by remember { mutableStateOf<String?>(null) }
    var queueSource by rememberSaveable { mutableStateOf<String?>(null) }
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
    val albumDetail = group.startsWith("album/")
    val albums = if (albumDetail || group == "albums" || dialog == "Add to album") {
        val index by produceState(emptyList<Album>(), tracks, customAlbums, albumEntries) {
            value = withContext(Dispatchers.Default) { libraryAlbums(tracks, customAlbums, albumEntries) }
        }
        index
    } else emptyList()
    val album = if (albumDetail) albums.find { it.id == group.removePrefix("album/") } else null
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
    var scanning by remember(root) { mutableStateOf(false) }
    var scanRequested by remember(root) { mutableStateOf(false) }
    val cameraPermission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) scanning = true else message("Camera access is needed to scan. You can still use Pair desktop.")
    }
    if (scanning) ScanDesktop(ctx, { scanning = false }) { qr ->
        scanning = false
        syncStatus = "Connecting to desktop…"
        invitation = PairCode(qr.key, android.os.SystemClock.elapsedRealtime(), qr)
    }
    fun enableSync() {
        if (scanRequested) {
            cameraPermission.launch(android.Manifest.permission.CAMERA)
            return
        }
        if (root != null && desktopCount < MAX_DESKTOPS) {
            syncStatus = "Starting pairing…"
            invitation = newPairCode()
        }
    }
    val localNetwork = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) enableSync() else message("Local network access is needed for desktop sync.")
    }
    fun startPairing(scan: Boolean) {
        scanRequested = scan
        if (android.os.Build.VERSION.SDK_INT >= 37)
            localNetwork.launch(android.Manifest.permission.ACCESS_LOCAL_NETWORK)
        else enableSync()
    }
    fun enqueue(data: String, folder: String) {
        if (android.os.Build.VERSION.SDK_INT >= 33) notification.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        work {
            val obj = JSONObject(data)
            val id = obj.getString("id")
            val mode = obj.getBoolean("video")
            val to = obj.optString("target").ifBlank { null }
            val existing = dao.allAssets().firstOrNull {
                it.root == folder && it.present && it.youtube == id &&
                    (if (mode) it.format == "mp4" else it.format in setOf("m4a", "webm"))
            }
            if (existing != null && to == null) {
                withContext(Dispatchers.Main) { message("Already saved in Library") }
            } else {
                if (to != null && !mode) ctx.settings.edit {
                    it[manualMatchKey] = it[manualMatchKey].orEmpty() + to
                }
                val queued = db.runInTransaction<Boolean> {
                    if (to != null && dao.active(to) > 0) return@runInTransaction false
                    if (to == null || mode || dao.retryWithMatch(to, id, folder) == 0) {
                        dao.put(Transfer(root = folder, video = mode, youtube = id, title = obj.getString("title"),
                            artist = obj.getString("artist"), target = to))
                    }
                    true
                }
                if (queued) ctx.startTransfers()
                else withContext(Dispatchers.Main) { message("This song is already in the queue.") }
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
        if (uris.size > 64) problem = "Choose up to 64 files at a time."
        else documents = ArrayList(uris)
    }
    val export = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) work { Backup.write(ctx, uri, tracks, files, favorites, lists, entries, customAlbums, albumEntries) }
    }
    val m3u = rememberLauncherForActivityResult(CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) work { Backup.m3u(ctx, uri, entries.filter { it.playlist == group }.mapNotNull { files[songs[it.track]?.asset] }) }
    }
    val restore = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) work { Backup.restore(ctx, uri, db) }
    }
    val starred = remember(favorites) { favorites.toSet() }
    val ordered = remember(entries, group, songs) { entries.filter { it.playlist == group && it.track in songs } }
    val visible = remember(tracks, ordered, starred, filter, video, sorted, group, look[Setting.Order], album) {
        val pool = if (albumDetail) album?.tracks.orEmpty()
        else if (group.isNotEmpty() && group != "favorites") ordered.mapNotNull { songs[it.track] }
        else {
            val filtered = tracks.filter { (it.asset != null || it.source == null) && it.video == video &&
                (group.isBlank() || it.id in starred) }
            val sortedTracks = when (sorted) {
                1 -> filtered.sortedBy { it.by.lowercase() }
                2 -> filtered // Room queries by insertion rowid, including pre-upgrade tracks.
                3 -> filtered.sortedWith(compareBy({ it.album.isBlank() }, { it.album.lowercase() },
                    { it.by.lowercase() }, { it.name.lowercase() }))
                else -> filtered.sortedBy { it.name.lowercase() }
            }
            if (look.on(Setting.Order)) sortedTracks.asReversed() else sortedTracks
        }
        pool.filter { filter.isBlank() || it.album.contains(filter, true) || (it.name + " " + it.by).contains(filter, true) }
    }
    val saved = remember(tracks,files) { tracks.filter { files[it.asset]?.present == true } }
    val librarySource = "$group/$video/$sorted/$filter/${look[Setting.Order]}"
    fun playFrom(pool: List<Track>, index: Int, shuffle: Boolean? = null) {
        val track = pool[index]
        if (files[track.asset]?.present != true) { choose(); return }
        val queue = pool.mapIndexedNotNull { i, t -> files[t.asset]?.takeIf { it.present }?.let { i to t.media(it) } }
        if (player == null) { message("Player is starting"); return }
        queueSource = if (pool === visible) librarySource else null
        if (shuffle != null || albumDetail) player.shuffleModeEnabled = shuffle == true
        player.setMediaItems(queue.map { it.second }, queue.indexOfFirst { it.first == index }, 0)
        player.prepare()
        player.play()
        now = track.video
    }
    fun openLibrary(id: String, videos: Boolean) {
        group = id
        filter = ""
        video = videos
        page = 0
    }
    fun importFiles() {
        if (root == null) { pendingImport = true; choose() }
        else pickFiles.launch(arrayOf("audio/*","video/*"))
    }
    fun replace(track: Track) {
        albumSearch = false
        target = track.id
        query = track.query.orEmpty()
        action = null
        now = false
        page = 1
    }
    fun back() {
        when {
            now -> now = false
            page == 5 -> page = 3
            page == 0 && albumDetail -> openLibrary("albums",false)
            page == 0 && group.isNotEmpty() -> openLibrary(if (playlist != null) "playlists" else "", video)
            else -> page = 4
        }
    }
    BackHandler(now || page != 4) { back() }
    val playerOpen = now && active != null && player != null
    val background = when {
        playerOpen -> lerp(Ink, Accent, .44f)
        page == 0 && group.isNotEmpty() && group != "playlists" && group != "albums" -> lerp(Ink, Accent, .35f)
        page == 4 -> lerp(Ink, Accent, .14f)
        else -> Ink
    }
    Scaffold(modifier = Modifier.background(Brush.verticalGradient(0f to background, .6f to Ink)),
        containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface, bottomBar = {
        Column(Modifier.background(if (playerOpen) Color.Transparent else Ink).navigationBarsPadding()) {
            if (active != null && !playerOpen) {
                Box(Modifier.padding(horizontal = 8.dp)) {
                    MiniPlayer(active, playing, elapsed.toFloat() /
                        (player?.duration?.takeIf { it > 0 } ?: files[active.asset]?.duration ?: 1L).coerceAtLeast(1L),
                        { now = true }, ::toggle, { player?.seekToPreviousMediaItem() }, { player?.seekToNextMediaItem() })
                }
            }
            if (!playerOpen) Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                look.tabs.forEach { i ->
                    val label = tabNames[i]
                    val currentPage = page == i || (page == 5 && i == 3)
                    val color = if (currentPage) MaterialTheme.colorScheme.onSurface else Muted
                    Column(Modifier.weight(1f).heightIn(min = 48.dp)
                        .selectable(currentPage, role = Role.Tab) {
                            if (i == 0 && page == 0) openLibrary("",video) else page = i
                        }
                        .semantics { if (!look.on(Setting.Labels)) contentDescription = label }
                        .padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        DrawIcon(label, color, 26.dp, filled = currentPage)
                        if (look.on(Setting.Labels)) Text(label, fontSize = 10.sp, lineHeight = 16.sp, color = color,
                            fontWeight = if (currentPage) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }) { inset ->
        Column(Modifier.fillMaxSize().padding(inset).padding(horizontal = 16.dp)) {
            problem?.let { message -> TextButton({ problem = null }) { Text(message, color = MaterialTheme.colorScheme.error) } }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (page != 3 || now) updates?.Banner()
            if (now && active != null && player != null) {
                NowPlaying(active, player, playing, elapsed, songs, active.id in favorites,
                    { now = false }, { toggle() }, { favorite(active) }, { action = active.id })
            } else when (page) {
                4 -> Discover(saved,starred,lists,entries,songs,root != null,::choose,::importFiles,
                    { dialog = "New playlist" },::openLibrary,
                    { query = it; target = null; albumSearch = false; page = 1 }, { page = 3 },
                    { pool, index -> playFrom(pool,index) }, { action = it })
                0 -> key(group,video) {
                    var editing by rememberSaveable { mutableStateOf(false) }
                    val browsingAlbums = group == "albums"
                    var finding by rememberSaveable { mutableStateOf(if (browsingAlbums) albumFilter.isNotEmpty() else filter.isNotEmpty()) }
                    val detail = group.isNotEmpty() && group != "playlists" && !browsingAlbums
                    @Composable fun libraryHeader() {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Heading("Your Library", Modifier.weight(1f))
                            IconKey("Folder",::choose)
                            if (group != "playlists") IconKey("Search","Find in library") {
                                finding = !finding
                                if (!finding) { filter = ""; if (browsingAlbums) albumFilter = "" }
                            }
                            val create = if (browsingAlbums) "New album" else "New playlist"
                            IconKey("Create",create) { dialog = create }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Pill("Audio", !video && group.isEmpty()) { openLibrary("",false) }
                            Pill("Video", video && group.isEmpty()) { openLibrary("",true) }
                            Pill("Playlists", group == "playlists") { openLibrary("playlists",video) }
                            Pill("Albums", browsingAlbums) { openLibrary("albums",false) }
                            Pill("Favorites", false) { openLibrary("favorites",video) }
                        }
                    }
                    if (browsingAlbums) {
                        AlbumBrowser(albums, albumFilter, albumScroll, header = {
                            libraryHeader()
                            if (finding) OutlinedTextField(albumFilter, { albumFilter = it }, Modifier.fillMaxWidth(),
                                singleLine = true, placeholder = { Text("Album or artist") }, shape = Rounded)
                        }, create = { dialog = "New album" }, youtube = {
                            query = ""; target = null; albumSearch = true; page = 1
                        }, open = { openLibrary("album/${it.id}",false) })
                    } else if (group == "playlists") {
                        LazyColumn {
                            item {
                                libraryHeader()
                                PlaylistRows(lists,entries,songs,{ dialog = "New playlist" }) { openLibrary(it,video) }
                            }
                        }
                    } else if (albumDetail && album == null) {
                        IconKey("Arrow","Back to albums",::back)
                        Text("Loading album…", color = Muted)
                    } else LibraryContent(visible, files, starred, current, { playFrom(visible,it) }, { action = it }, header = {
                        Column {
                            if (!detail) libraryHeader()
                            else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconKey("Arrow","Back to library",::back)
                                    Spacer(Modifier.weight(1f))
                                    IconKey("Search",if (albumDetail) "Find in album" else "Find in playlist") { finding = !finding; if (!finding) filter = "" }
                                    if (playlist != null || album != null) IconKey("Create","Add tracks") { dialog = "Add tracks" }
                                    if (playlist != null || album?.custom == true || (album != null && album.tracks.size > album.originalCount))
                                        TextButton({ editing = !editing }) { Text(if (editing) "Done" else "Edit") }
                                }
                                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp),contentAlignment = Alignment.Center) {
                                    if (album != null) Cover(album.cover,170)
                                    else if (playlist == null) FavoriteArt(170) else Cover(songs[ordered.firstOrNull()?.track],170)
                                }
                                Text(album?.title ?: playlist?.title ?: "Favorites", fontSize = 26.sp, lineHeight = 30.sp,
                                    fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 10.dp))
                                if (album != null) {
                                    Text(album.credit, color = Muted)
                                    if (editing && album.custom) Row(Modifier.horizontalScroll(rememberScrollState())) {
                                        TextButton({ dialog = "Edit album" }) { Text("Edit details") }
                                        TextButton({ dialog = "Delete album" }) { Text("Delete album") }
                                    }
                                } else if (playlist == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Pill("Audio", !video) { openLibrary("favorites",false) }
                                    Pill("Video", video) { openLibrary("favorites",true) }
                                }
                                if (playlist != null && editing) {
                                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                                        TextButton({ dialog = "Rename playlist" }) { Text("Rename") }
                                        TextButton({ m3u.launch(segment(playlist.title) + ".m3u8") }) { Text("M3U8") }
                                        TextButton({ dialog = "Delete playlist?" }) { Text("Delete") }
                                    }
                                }
                            }
                            if (finding) OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true,
                                placeholder = { Text("Find in library") }, shape = Rounded)
                            if (visible.isNotEmpty()) {
                                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (playlist == null && album == null) TextButton({
                                        scope.launch { ctx.settings.edit { it[Setting.Sort.pref] = (sorted + 1) % Setting.Sort.values.size } }
                                    }) { Text(if (sorted == 2) "Added" else Setting.Sort.values[sorted]) }
                                    Text("${visible.size} tracks",color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    Control("Shuffle","Shuffle play") {
                                        val start = visible.indices.filter { files[visible[it].asset]?.present == true }.randomOrNull()
                                        if (start != null) playFrom(visible,start,true) else choose()
                                    }
                                    val thisQueue = queueSource == librarySource && visible.any { it.id == current }
                                    PlayButton(thisQueue && playing) {
                                        if (thisQueue) toggle()
                                        else playFrom(visible, visible.indexOfFirst { files[it.asset]?.present == true }.coerceAtLeast(0),false)
                                    }
                                }
                            }
                        }
                    }, empty = {
                        if (detail || filter.isNotEmpty()) {
                            Text(when {
                                filter.isNotEmpty() -> "No matching items"
                                album != null -> "Tap + above to add songs to this album."
                                playlist == null -> "Tap + in the player to save a favorite."
                                else -> "Tap + above to add tracks to this playlist."
                            }, Modifier.padding(vertical = 20.dp),color = Muted)
                        } else {
                            Spacer(Modifier.height(20.dp))
                            Welcome(root != null,::choose,::importFiles)
                        }
                }, order = { i ->
                    if (editing && album != null && filter.isEmpty() && i >= album.originalCount && i in album.tracks.indices) {
                        val extra = album.tracks.drop(album.originalCount)
                        OrderButtons(i - album.originalCount, extra.size, { to ->
                            val order = extra.toMutableList().apply { add(to, removeAt(i - album.originalCount)) }
                            work { db.runInTransaction {
                                order.forEachIndexed { n, track -> dao.put(AlbumEntry(album.id, track.id, n)) }
                            } }
                        }, { work { dao.removeSong(album.id, album.tracks[i].id) } })
                    }
                    if (editing && playlist != null && filter.isEmpty() && i in ordered.indices) {
                        OrderButtons(i, ordered.size, { to -> work {
                            val order = ordered.toMutableList().apply { add(to, removeAt(i)) }
                            db.runInTransaction { order.forEachIndexed { n, e -> dao.put(e.copy(position = n)) } }
                        } }, { work { dao.remove(ordered[i].id) } })
                    }
                })
                }
                1 -> Search(query, { query = it }, songs[target], { target = null }, saved,
                    { pool,index -> playFrom(pool,index) }, { action = it },
                    albumSearch, { albumSearch = it }, root != null, ::choose, { release, title, artist ->
                        if (root != null) {
                            if (android.os.Build.VERSION.SDK_INT >= 33) notification.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            work {
                                val count = db.queueAlbum(root, release, title, artist)
                                if (count > 0) ctx.startTransfers()
                                withContext(Dispatchers.Main) {
                                    message(if (count == 0) "Already added. Check Albums or Downloads for retries."
                                        else "Queued $count for $title. Saved songs will appear in Albums.")
                                }
                            }
                            page = 2
                        }
                    }) { hit, mode ->
                    val data = JSONObject().put("id", hit.id).put("title", hit.title).put("artist", hit.artist)
                        .put("video", mode).put("target", target).toString()
                    if (root != null) enqueue(data, root) else work {
                        ctx.settings.edit { it[pendingKey] = data }
                        withContext(Dispatchers.Main) { choose() }
                    }
                }
                2 -> Downloads(dao, root, songLimit(prefs[slotsKey] ?: MAX_SONGS, true),
                    largeImport = largeImport,
                    alternatives = prefs[alternativeKey] == true,
                    setAlternatives = { enabled -> work { ctx.settings.edit { it[alternativeKey] = enabled } } },
                    setLargeImport = { enabled -> work { ctx.settings.edit { it[largeImportKey] = enabled } } },
                    setSlots = { n -> work { ctx.settings.edit { it[slotsKey] = n } } },
                    control = { batch, resume, verification -> work {
                        if (resume && root != null) {
                            // Set pacing before making any work visible to the service.
                            if (verification) ctx.settings.edit { it[largeImportKey] = true }
                            val reason = if (verification) Problem.VERIFICATION.label else null
                            if (dao.recoverBatch(batch, root, reason) > 0) ctx.startTransfers()
                            else withContext(Dispatchers.Main) { message("These songs are already saved or active.") }
                        } else if (!resume) dao.pauseBatch(batch)
                    } },
                    saved = saved, files = files,
                    linkLocal = { matches -> work {
                        busy = true
                        try {
                            val linked = matches.count { library.linkLocal(it) }
                            withContext(Dispatchers.Main) { message("Linked $linked of ${matches.size} songs. Other songs stay paused.") }
                        } finally { busy = false }
                    } },
                retryFailed = { batch -> work {
                    if (root != null) {
                        val count = if (batch == null) dao.retryAllFailed(root) else dao.recoverBatch(batch, root)
                        if (count > 0) ctx.startTransfers()
                        else withContext(Dispatchers.Main) { message("These songs are already saved or queued.") }
                    }
                } },
                change = { job, state -> work {
                    if (state != "Queued") dao.status(job.id, state)
                    else if (root != null && dao.retryOne(job.id, root) > 0) ctx.startTransfers()
                    else withContext(Dispatchers.Main) { message("Check the library folder and active downloads.") }
                } }, manual = { job -> songs[job.target]?.let { replace(it) } })
                5 -> AppearanceScreen { page = 3 }
                else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    Heading("Settings")
                    TextButton({ page = 5 }) { Text("Appearance & layout") }
                    Text("Library folder", color = Accent)
                    Text(root?.let { it.toUri().lastPathSegment } ?: "No folder chosen", color = Muted)
                    TextButton({ choose() }) { Text("Choose library folder") }
                    if (root != null) {
                        TextButton({ work {
                            busy = true
                            try { val count = library.scan(root); withContext(Dispatchers.Main) { message("Scan finished · $count skipped") } }
                            finally { busy = false }
                        } }) { Text("Rescan folder") }
                        TextButton({ migrations.launch(arrayOf("*/*")) }) { Text("Migrate a music library") }
                        TextButton({ export.launch("Freeofy.json") }) { Text("Back up albums, playlists and favorites") }
                        TextButton({ restore.launch(arrayOf("*/*")) }) { Text("Restore JSON backup") }
                        Text("Desktop sync", color = Accent)
                        Text("Automatically copy media and sync favorites both ways while Freeofy is open on this Wi-Fi. Desktop also imports your playlists and albums. Files are never deleted.", color = Muted)
                        if (syncOn) {
                            Text(syncStatus)
                            if (desktopCount > 0) Text("Paired computers · $desktopCount", color = Muted)
                        }
                        if (invitation != null) {
                            TextButton({ invitation = null }) { Text("Stop pairing") }
                        } else {
                            if (desktopCount < MAX_DESKTOPS) {
                                TextButton({ startPairing(true) }) { Text("Scan desktop QR code") }
                                TextButton({ startPairing(false) }) {
                                    Text(if (desktopCount == 0) "Pair desktop" else "Pair another desktop")
                                }
                            }
                            if (desktopCount > 0) TextButton({
                                work { ctx.settings.edit { it.remove(syncPeers); it.remove(syncRoot) } }
                            }) {
                                Text(if (desktopCount == 1) "Unlink desktop" else "Unlink both desktops")
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Wi-Fi only for downloads", Modifier.weight(1f))
                        Switch(prefs[wifiKey] == true, { on -> work { ctx.settings.edit { it[wifiKey] = on } } })
                    }
                    updates?.Settings(prefs)
                    Heading("About Freeofy")
                    Text("${BuildConfig.VERSION_NAME}  ·  GNU AGPLv3 only", color = Muted)
                    TextButton({ dialog = "License" }) { Text("Read the license") }
                    TextButton({
                        val source = "https://github.com/CryptoExplo/Freeofy/tree/v${BuildConfig.VERSION_NAME}"
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, source.toUri()))
                        } catch (_: android.content.ActivityNotFoundException) {
                            message(source)
                        }
                    }) { Text("Source code on GitHub") }
                    Text("A new installation starts empty. Optional desktop sync shares media and favorites with your paired computer on the local network. Search and saving send queries and video requests to YouTube and its media hosts. No account, ads or analytics. Use only authorized media.\n\nRemoving a playlist leaves your files intact. Clearing app data removes local edits and queues. Your selected folder and exported backups remain.", color = Muted)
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
        } }, onAlbum = { albumSong = selected.id; dialog = "Add to album" }, onQueue = { next ->
            files[selected.asset]?.takeIf { it.present }?.let { file ->
                if (player != null) player.addMediaItem(if (next) (player.currentMediaItemIndex + 1).coerceAtMost(player.mediaItemCount)
                    else player.mediaItemCount, selected.media(file))
            }
        })
    fun closeAlbumDialog() { albumSong = null; dialog = "" }
    if (dialog == "License") {
        val license = remember { ctx.assets.open("LICENSE").bufferedReader().use { it.readText() } }
        AlertDialog(onDismissRequest = { dialog = "" }, title = { Text("GNU AGPLv3") },
            text = { Text(license, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton({ dialog = "" }) { Text("Close") } })
    } else if (dialog == "Add to album") {
        songs[albumSong]?.let { track ->
            AlbumPicker(albums,track,::closeAlbumDialog,{ dialog = "New album" }) { choice ->
                work { db.appendSongs(choice.id, listOf(track.id)) }
                closeAlbumDialog()
            }
        }
    } else if (dialog == "New album" || dialog == "Edit album") {
        AlbumEditor(album.takeIf { dialog == "Edit album" }, ::closeAlbumDialog) { value ->
            val song = albumSong
            work {
                db.runInTransaction {
                    dao.put(value)
                    if (song != null) dao.put(AlbumEntry(value.id, song, 0))
                }
            }
            if (song == null) openLibrary("album/${value.id}", false)
            closeAlbumDialog()
        }
    } else if (dialog == "Delete album" && album != null && album.custom) {
        AlertDialog(onDismissRequest = ::closeAlbumDialog, title = { Text("Delete album?") },
            text = { Text("Remove “${album.title}” from Albums? Your songs and playlists will stay in the library.") },
            dismissButton = { TextButton(::closeAlbumDialog) { Text("Cancel") } },
            confirmButton = { TextButton({
                work { db.runInTransaction { dao.clearAlbum(album.id); dao.deleteAlbum(album.id) } }
                closeAlbumDialog()
                openLibrary("albums", false)
            }) { Text("Delete") } })
    } else if (dialog == "Add tracks") {
        if (album != null) {
            val choices = remember(saved, album) {
                val present = album.tracks.mapTo(mutableSetOf()) { it.id }
                saved.filter { !it.video && it.id !in present }
            }
            AddTracks(choices, { dialog = "" }, "All available songs are already in this album or your library has no audio.") { ids ->
                work { db.appendSongs(album.id, ids) }
                filter = ""
                dialog = ""
            }
        } else if (playlist != null) AddTracks(saved, { dialog = "" }) { ids ->
            val start = (ordered.maxOfOrNull { it.position } ?: -1) + 1
            work {
                db.runInTransaction {
                    ids.forEachIndexed { index, id ->
                        dao.put(Entry(playlist = playlist.id, track = id, position = start + index))
                    }
                }
            }
            filter = ""
            dialog = ""
        }
    } else if (dialog.isNotEmpty()) ListDialog(dialog, lists, playlist.takeUnless { dialog == "New playlist" }, { dialog = "" },
        { group = it; filter = ""; dialog = "" }, { list ->
            work { dao.put(list) }
            if (dialog == "New playlist") openLibrary(list.id,false)
            dialog = ""
        },
        { id -> work { db.runInTransaction { dao.clear(id); dao.deleteList(id) } }; dialog = ""; group = "" })
    if (documents.isNotEmpty()) MigrationReview(documents, { documents = arrayListOf() }) { data ->
        documents = arrayListOf()
        work {
            val outcome = Imports.start(db, requireNotNull(root), data)
            if (outcome.queued > 0) {
                if (outcome.queued >= LARGE_IMPORT_SIZE) ctx.settings.edit {
                    it[largeImportKey] = defaultLargeMode(it[largeImportKey], outcome.queued)
                }
                ctx.startTransfers()
            }
            else if (data.rows.any { it.albums != CsvAlbums.NONE }) withContext(Dispatchers.Main) {
                if (outcome.albums > 0) {
                    if (page == 2) { albumFilter = ""; openLibrary("albums", false) }
                    message("Album links saved. No new downloads.")
                } else message("No new songs with album names. Saved songs were skipped.")
            }
        }
        page = 2
    }

}
