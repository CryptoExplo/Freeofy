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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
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

@Composable fun DrawIcon(label: String, tint: Color = Accent, side: Dp = 24.dp, filled: Boolean = false) {
    Canvas(Modifier.size(side)) {
        val u = size.width / 24
        fun line(x: Int, y: Int, a: Int, b: Int) = drawLine(tint, Offset(x*u, y*u), Offset(a*u, b*u), 2*u, StrokeCap.Round)
        fun triangle(flip: Boolean) = drawPath(Path().apply {
            moveTo((if (flip) 18 else 6)*u, 4*u)
            lineTo((if (flip) 6 else 18)*u, 12*u)
            lineTo((if (flip) 18 else 6)*u, 20*u)
            close()
        }, tint)
        when (label) {
            "Home" -> {
                val house = Path().apply {
                    moveTo(3*u,10*u); lineTo(12*u,2.5f*u); lineTo(21*u,10*u); lineTo(21*u,21*u)
                    lineTo(15*u,21*u); lineTo(15*u,14*u); lineTo(9*u,14*u); lineTo(9*u,21*u)
                    lineTo(3*u,21*u); close()
                }
                drawPath(house, tint, style = if (filled) androidx.compose.ui.graphics.drawscope.Fill
                    else Stroke(2*u, join = StrokeJoin.Round))
            }
            "Create" -> { line(3,12,21,12); line(12,3,12,21) }
            "Add", "Saved" -> {
                if (label == "Saved") {
                    drawCircle(tint,10*u)
                    drawPath(Path().apply { moveTo(7*u,12*u); lineTo(11*u,16*u); lineTo(17*u,8*u) },
                        if (tint.luminance() > .3f) Color.Black else Color.White, style = Stroke(2*u))
                } else { drawCircle(tint,10*u,style=Stroke(2*u)); line(7,12,17,12); line(12,7,12,17) }
            }
            "Heart" -> drawPath(Path().apply {
                moveTo(12*u,21*u); cubicTo(-10*u,6*u,7*u,-2*u,12*u,7*u)
                cubicTo(17*u,-2*u,34*u,6*u,12*u,21*u)
            }, tint)
            "Shuffle" -> {
                line(2,6,6,6); line(6,6,15,18); line(15,18,22,18)
                line(2,18,6,18); line(6,18,9,14); line(12,10,15,6); line(15,6,22,6)
                for (y in listOf(6,18)) { line(19,y-3,22,y); line(19,y+3,22,y) }
            }
            "Repeat", "Repeat one" -> {
                line(3,12,3,6); line(3,6,19,6); line(16,3,19,6); line(16,9,19,6)
                line(21,12,21,18); line(21,18,5,18); line(8,15,5,18); line(8,21,5,18)
                if (label == "Repeat one") { line(12,10,12,14); line(10,11,12,10) }
            }
            "Queue" -> { line(3,5,21,5); line(3,12,15,12); line(3,19,15,19); line(20,12,20,19) }
            "Arrow" -> { line(3,12,21,12); line(3,12,11,4); line(3,12,11,20) }
            "Library" -> { line(4,4,4,20); line(9,4,9,20); line(14,5,20,19) }
            "Search" -> { drawCircle(tint,7*u, Offset(10*u,10*u),style=Stroke(2*u)); line(15,15,21,21) }
            "Downloads" -> { line(12,3,12,16); line(6,10,12,16); line(18,10,12,16); line(4,21,20,21) }
            "Settings" -> { line(3,7,21,7); line(3,17,21,17); line(8,4,8,10); line(16,14,16,20) }
            "Folder" -> { line(2,5,9,5);line(9,5,12,8);line(12,8,22,8);line(22,8,22,20);line(22,20,2,20);line(2,20,2,5) }
            "More" -> for (i in 0..2) drawCircle(tint, 1.6f*u, Offset(12*u,(5+7*i)*u))
            "Previous" -> { triangle(true); line(4,5,4,19) }
            "Next" -> { triangle(false); line(20,5,20,19) }
            "Pause" -> { drawRect(tint,Offset(5*u,4*u),Size(5*u,16*u)); drawRect(tint,Offset(14*u,4*u),Size(5*u,16*u)) }
            "Play" -> triangle(false)
            "Back" -> { line(4,9,12,17); line(12,17,20,9) }
            "Up" -> { line(4,16,12,8); line(12,8,20,16) }
            "Down" -> { line(4,8,12,16); line(12,16,20,8) }
        }
    }
}

@Composable fun IconKey(label: String, onClick: () -> Unit) = IconKey(label, label, onClick)

@Composable fun IconKey(label: String, description: String, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp).semantics { contentDescription = description }) { DrawIcon(label, MaterialTheme.colorScheme.onSurface) }
}

@Composable fun Cover(track: Track?, dp: Int, player: Boolean = false) {
    val a = LocalLook.current
    val dir = LocalContext.current.filesDir
    val name = track?.editArt ?: track?.art
    val image by produceState<ImageBitmap?>(null, name) {
        value = null
        value = name?.let { withContext(Dispatchers.IO) { BitmapFactory.decodeFile(File(dir, it).path)?.asImageBitmap() } }
    }
    val shape = when {
        player && a.on(Setting.RoundPlayer) -> androidx.compose.foundation.shape.CircleShape
        player && a.on(Setting.Corners) -> RectangleShape
        !player && a[Setting.Shape] == 2 -> androidx.compose.foundation.shape.CircleShape
        !player && (a[Setting.Shape] == 1 || a.on(Setting.Corners)) -> RectangleShape
        else -> RoundedCornerShape(if (player) 6.dp else 3.dp)
    }
    Box(Modifier.size(dp.dp).aspectRatio(1f).clip(shape),
        contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Sleeve(track?.let { it.album.ifBlank { it.name }.hashCode() } ?: 0, Modifier.fillMaxSize())
    }
}

@Composable fun OrderButtons(index: Int, size: Int, move: (Int) -> Unit, remove: () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        if (index > 0) IconKey("Up") { move(index - 1) }
        if (index + 1 < size) IconKey("Down") { move(index + 1) }
        TextButton(remove) { Text("Remove") }
    }
}

@Composable fun TrackActions(track: Track, favorite: Boolean, lists: List<Playlist>, onClose: () -> Unit,
    onFavorite: () -> Unit, onArt: () -> Unit, onEdit: (Track) -> Unit, onReplace: () -> Unit,
    onAdd: (Playlist) -> Unit, onAlbum: () -> Unit, onQueue: (Boolean) -> Unit) {
    var title by remember { mutableStateOf(track.name) }
    var artist by remember { mutableStateOf(track.by) }
    var name by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onClose, title = { Text("Track options") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            TextButton({ onFavorite(); onClose() }) { Text(if (favorite) "Remove favorite" else "Add to Favorites") }
            TextButton({ onQueue(true); onClose() }) { Text("Play next") }
            TextButton({ onQueue(false); onClose() }) { Text("Add to queue") }
            if (!track.video) TextButton({ onAlbum(); onClose() }) { Text("Add to album") }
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
