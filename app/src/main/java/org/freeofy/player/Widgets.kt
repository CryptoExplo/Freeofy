// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.*
import java.io.File

fun time(ms: Long) = if (ms <= 0) "–:–" else "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable fun Labels(name: String, by: String, modifier: Modifier) {
    Column(modifier.padding(horizontal = 12.dp)) {
        Text(name, fontWeight = LocalLook.current.weight, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (by.isNotEmpty()) Text(by, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable fun DrawIcon(label: String, tint: Color = Lilac) {
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24
        fun line(x: Int, y: Int, a: Int, b: Int) = drawLine(tint, Offset(x*u, y*u), Offset(a*u, b*u), 2*u, StrokeCap.Round)
        fun triangle(flip: Boolean) = drawPath(Path().apply {
            moveTo((if (flip) 18 else 6)*u, 4*u)
            lineTo((if (flip) 6 else 18)*u, 12*u)
            lineTo((if (flip) 18 else 6)*u, 20*u)
            close()
        }, tint)
        when (label) {
            "Library" -> { line(4,4,4,20); line(9,4,9,20); line(14,5,20,19) }
            "Search" -> { drawCircle(tint,7*u, Offset(10*u,10*u),style=Stroke(2*u)); line(15,15,21,21) }
            "Downloads" -> { line(12,3,12,16); line(6,10,12,16); line(18,10,12,16); line(4,21,20,21) }
            "Settings" -> { line(3,7,21,7); line(3,17,21,17); line(8,4,8,10); line(16,14,16,20) }
            "Folder" -> { line(2,5,9,5);line(9,5,12,8);line(12,8,22,8);line(22,8,22,20);line(22,20,2,20);line(2,20,2,5) }
            "More" -> for (i in 0..2) drawCircle(tint, 1.6f*u, Offset(12*u,(5+7*i)*u))
            "Previous" -> { triangle(true); line(4,5,4,19) }
            "Next" -> { triangle(false); line(20,5,20,19) }
            "Pause" -> { line(8,4,8,20); line(16,4,16,20) }
            "Play" -> triangle(false)
            "Back" -> { line(4,9,12,17); line(12,17,20,9) }
            "Up" -> { line(4,16,12,8); line(12,8,20,16) }
            "Down" -> { line(4,8,12,16); line(12,16,20,8) }
        }
    }
}

@Composable fun IconKey(label: String, onClick: () -> Unit) = IconKey(label, label, onClick)

@Composable fun IconKey(label: String, description: String, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp).semantics { contentDescription = description }) { DrawIcon(label) }
}

@Composable fun Cover(track: Track?, dp: Int, player: Boolean = false) {
    val a = LocalLook.current
    val dir = LocalContext.current.filesDir
    val name = track?.editArt ?: track?.art
    val image by produceState<ImageBitmap?>(null, name) {
        value = name?.let { withContext(Dispatchers.IO) { BitmapFactory.decodeFile(File(dir, it).path)?.asImageBitmap() } }
    }
    val palettes = listOf(listOf(Color(0xff8871ff),Color(0xff392978)),listOf(Color(0xff369f97),Color(0xff233556)),
        listOf(Color(0xffe5896d),Color(0xff673454)))
    val colors = palettes[(track?.id?.hashCode() ?: 0).mod(3)]
    val shape = when {
        player && a.on(Setting.RoundPlayer) -> androidx.compose.foundation.shape.CircleShape
        player && a.on(Setting.Corners) -> RectangleShape
        !player && a[Setting.Shape] == 2 -> androidx.compose.foundation.shape.CircleShape
        !player && (a[Setting.Shape] == 1 || a.on(Setting.Corners)) -> RectangleShape
        else -> RoundedCornerShape((dp / 5).coerceAtMost(26).dp)
    }
    Box(Modifier.size(dp.dp).aspectRatio(1f).clip(shape).background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Canvas(Modifier.fillMaxSize()) {
            val u = size.minDimension / 100
            listOf(17, 37, 55, 26, 40, 18).forEachIndexed { i, h ->
                val x = (23 + 11*i)*u
                drawLine(Color.White.copy(alpha = .87f), Offset(x,(50-h/2)*u),Offset(x,(50+h/2)*u),5*u, StrokeCap.Round)
            }
        }
    }
}

@Composable fun OrderButtons(index: Int, size: Int, move: (Int) -> Unit, remove: () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        if (index > 0) IconKey("Up") { move(index - 1) }
        if (index + 1 < size) IconKey("Down") { move(index + 1) }
        TextButton(remove) { Text("Remove") }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable fun NowPlaying(t: Track, player: Player, playing: Boolean, elapsed: Long, tracks: Map<String,Track>,
                           favorite: Boolean, close: () -> Unit, toggle: () -> Unit, star: () -> Unit, more: () -> Unit) {
    val a = LocalLook.current
    var expanded by rememberSaveable(a.on(Setting.Queue)) { mutableStateOf(a.on(Setting.Queue)) }
    var full by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = player.duration.coerceAtLeast(1L)
    @Composable fun screen(modifier: Modifier) {
        AndroidView({ ctx -> PlayerView(ctx).apply { this.player = player } }, modifier,
            update = { it.player = player })
    }
    BackHandler(full) { full = false }
    if (full && t.video) {
        screen(Modifier.fillMaxWidth().fillMaxHeight(.87f))
        TextButton({ full = false }) { Text("Exit full screen") }
        return
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconKey("Back", close)
            Text("Now playing", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            IconKey("More", more)
        }
        if (t.video) {
            screen(Modifier.fillMaxWidth().aspectRatio(16/9f))
            TextButton({ full = true }) { Text("Full screen") }
        } else Cover(t, listOf(148,230,340)[a[Setting.PlayerArt]], player = true)
        Text(t.name, style = MaterialTheme.typography.titleLarge, fontWeight = a.weight, modifier = Modifier.padding(top = 14.dp))
        Text(t.by, color = Muted)
        Slider(dragging ?: elapsed.toFloat().coerceIn(0f, duration.toFloat()), { dragging = it },
            Modifier.semantics { contentDescription = "Seek" }, valueRange = 0f..duration.toFloat(),
            onValueChangeFinished = { dragging?.let { player.seekTo(it.toLong()) }; dragging = null })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(time(elapsed)); Text(time(duration))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconKey("Previous") { player.seekToPrevious() }
            FilledIconButton(toggle, Modifier.size(60.dp).semantics { contentDescription = if (playing) "Pause" else "Play" }) {
                DrawIcon(if (playing) "Pause" else "Play", MaterialTheme.colorScheme.onPrimary)
            }
            IconKey("Next") { player.seekToNextMediaItem() }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(star) { Text(if (favorite) "Unfavorite" else "Favorite") }
            TextButton({ player.shuffleModeEnabled = !player.shuffleModeEnabled; refresh++ }) {
                Text(if (player.shuffleModeEnabled) "Shuffle on" else "Shuffle off")
            }
            TextButton({
                player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                refresh++
            }) {
                Text("Repeat " + listOf("off","one","all")[player.repeatMode])
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically) {
            Text("Queue · ${player.mediaItemCount}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Text(if (expanded) "Collapse" else "Expand", color = Lilac)
        }
        if (expanded) key(refresh, player.mediaItemCount) {
            for (i in 0 until player.mediaItemCount) {
                val queued = tracks[player.getMediaItemAt(i).mediaId] ?: continue
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(queued.name, Modifier.weight(1f).clickable { player.seekToDefaultPosition(i) }.padding(vertical = 14.dp),
                        color = if (i == player.currentMediaItemIndex) Lilac else MaterialTheme.colorScheme.onSurface, maxLines = 2)
                    OrderButtons(i, player.mediaItemCount, { player.moveMediaItem(i, it); refresh++ },
                        { player.removeMediaItem(i); refresh++; if (player.mediaItemCount == 0) close() })
                }
            }
        }
    }
}

@Composable fun TrackActions(track: Track, favorite: Boolean, lists: List<Playlist>, onClose: () -> Unit,
    onFavorite: () -> Unit, onArt: () -> Unit, onEdit: (Track) -> Unit, onReplace: () -> Unit,
    onAdd: (Playlist) -> Unit, onQueue: (Boolean) -> Unit) {
    var title by remember { mutableStateOf(track.name) }
    var artist by remember { mutableStateOf(track.by) }
    var name by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onClose, title = { Text("Track options") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            TextButton({ onFavorite(); onClose() }) { Text(if (favorite) "Remove favorite" else "Add to Favorites") }
            TextButton({ onQueue(true); onClose() }) { Text("Play next") }
            TextButton({ onQueue(false); onClose() }) { Text("Add to queue") }
            if (track.query != null) TextButton(onReplace) { Text("Replace match") }
            Text("Add to playlist", color = Muted)
            lists.forEach { list -> TextButton({ onAdd(list); onClose() }) { Text(list.title) } }
            OutlinedTextField(name, { name = it }, label = { Text("New playlist") })
            TextButton({ onAdd(Playlist(title = name.trim())); onClose() }, enabled = name.isNotBlank()) { Text("Create and add") }
            OutlinedTextField(title, { title = it }, label = { Text("Title") })
            OutlinedTextField(artist, { artist = it }, label = { Text("Artist") })
            TextButton(onArt) { Text("Choose artwork") }
        }
    }, dismissButton = { TextButton(onClose) { Text("Close") } }, confirmButton = {
        TextButton({ onEdit(track.copy(editTitle = title.trim(), editArtist = artist.trim())); onClose() },
            enabled = title.isNotBlank()) { Text("Save edits") }
    })
}

@Composable fun ListDialog(mode: String, lists: List<Playlist>, selected: Playlist?, close: () -> Unit,
    open: (String) -> Unit, save: (Playlist) -> Unit, remove: (String) -> Unit) {
    var name by remember { mutableStateOf(selected?.title.orEmpty()) }
    AlertDialog(onDismissRequest = close, title = { Text(mode) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (mode == "Playlists") lists.forEach { p -> TextButton({ open(p.id) }) { Text(p.title) } }
            if (mode.startsWith("Delete")) Text("Files will stay in your library.")
            else OutlinedTextField(name, { name = it }, label = { Text("Playlist name") })
        }
    }, dismissButton = { TextButton(close) { Text("Close") } }, confirmButton = {
        if (mode.startsWith("Delete")) TextButton({ remove(selected!!.id) }) { Text("Delete") }
        else TextButton({ save(selected?.copy(title = name.trim()) ?: Playlist(title = name.trim())) },
            enabled = name.isNotBlank()) { Text(if (selected == null) "Create" else "Save") }
    })
}
