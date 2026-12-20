// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable fun LibraryTile(track: Track, present: Boolean, duration: Long, favorite: Boolean,
                            grid: Boolean, play: (() -> Unit)?, more: (() -> Unit)?) {
    val a = LocalLook.current
    val subtitle = when {
        !present -> "Missing · tap to repair"
        else -> listOfNotNull(
            track.by.ifBlank { "Unknown artist" }.takeIf { a.on(Setting.Artist) },
            track.album.takeIf { it.isNotBlank() }
        ).joinToString(" · ")
    }
    val pad = listOf(3,8,14)[a[Setting.Spacing]].dp
    val touch = if (play != null) Modifier.clickable(onClickLabel = if (present) "Play" else "Repair", onClick = play) else Modifier
    @Composable fun meta() {
        if (a.on(Setting.Stars) && favorite)
            Text("★", Modifier.semantics { contentDescription = "Favorite" }.padding(end = 4.dp), color = Accent)
        if (a.on(Setting.Duration)) Text(time(duration), color = Muted, fontSize = 12.sp, maxLines = 1)
        if (more != null) IconKey("More", "Options for ${track.name}", more)
    }
    if (grid) {
        Column(Modifier.fillMaxWidth().then(touch).padding(horizontal = 5.dp, vertical = pad)) {
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Cover(track, minOf(maxWidth.value.toInt(), listOf(100,160,240)[a[Setting.Artwork]]))
            }
            Text(track.name, Modifier.padding(top = 8.dp), fontWeight = a.weight, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { meta() }
        }
    } else {
        BoxWithConstraints(Modifier.fillMaxWidth().then(touch).heightIn(min = 48.dp).padding(vertical = pad)) {
            val narrow = maxWidth < (290 * LocalDensity.current.fontScale.coerceAtMost(1.6f)).dp
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(track, a.artSize)
                Column(Modifier.weight(1f)) {
                    Labels(track.name, subtitle, Modifier.fillMaxWidth())
                    if (narrow) Row(Modifier.padding(start = 12.dp)) {
                        if (a.on(Setting.Stars) && favorite) Text("★ ", color = Accent, modifier = Modifier.semantics { contentDescription = "Favorite" })
                        if (a.on(Setting.Duration)) Text(time(duration), color = Muted, fontSize = 12.sp)
                    }
                }
                if (!narrow) meta() else if (more != null) IconKey("More", "Options for ${track.name}", more)
            }
        }
    }
}

@Composable fun LibraryContent(visible: List<Track>, files: Map<String,Asset>, favorites: Set<String>, current: String?,
    play: (Int) -> Unit, options: (String) -> Unit, header: @Composable () -> Unit,
    empty: @Composable () -> Unit, order: @Composable (Int) -> Unit) {
    val a = LocalLook.current
    val grid = a.on(Setting.Layout)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val minimum = 136f * LocalDensity.current.fontScale.coerceIn(1f,1.6f)
        val cols = if (grid) (maxWidth.value / minimum).toInt().coerceIn(1, 2 + a[Setting.Columns]) else 1
        LazyVerticalGrid(GridCells.Fixed(cols), Modifier.fillMaxSize()) {
            item(span = { GridItemSpan(maxLineSpan) }) { header() }
            if (visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { empty() }
            itemsIndexed(visible) { index, track ->
                val asset = files[track.asset]
                Column {
                    val tint = if (track.id == current) Accent else MaterialTheme.colorScheme.onSurface
                    CompositionLocalProvider(LocalContentColor provides tint) {
                        LibraryTile(track, asset?.present == true, asset?.duration ?: 0, track.id in favorites,
                            grid, { play(index) }, { options(track.id) })
                    }
                    order(index)
                }
            }
        }
    }
}

@Composable fun MiniPlayer(track: Track, playing: Boolean, fraction: Float, open: (() -> Unit)?,
    toggle: (() -> Unit)?, previous: (() -> Unit)?, next: (() -> Unit)?) {
    val a = LocalLook.current
    val mini = MaterialTheme.colorScheme.secondaryContainer
    val touch = if (open == null) Modifier else Modifier.clickable(onClickLabel = "Now Playing", onClick = open)
    Surface(Modifier.fillMaxWidth().then(touch), color = mini, shape = Rounded) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSecondaryContainer) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val expanded = (a.on(Setting.Mini) && (maxHeight > 420.dp || maxWidth < 460.dp)) || maxWidth < 270.dp
                val tint = MaterialTheme.colorScheme.onSecondaryContainer
                @Composable fun controls() {
                    if (a.on(Setting.Previous)) MiniKey("Previous", previous, tint)
                    MiniKey(if (playing) "Pause" else "Play", toggle, tint)
                    if (a.on(Setting.Next)) MiniKey("Next", next, tint)
                }
                Column {
                    Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (a.on(Setting.MiniArt)) Cover(track, if (expanded) 58 else 42)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(track.name, fontWeight = a.weight, maxLines = if (expanded) 2 else 1, overflow = TextOverflow.Ellipsis)
                            Text(track.by, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = readableAccent(Muted, mini))
                        }
                        if (!expanded) controls()
                    }
                    if (expanded) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { controls() }
                    if (a.on(Setting.Progress)) Box(Modifier.padding(horizontal = 7.dp)
                        .fillMaxWidth().height(2.dp).background(tint.copy(.25f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(tint))
                    }
                }
            }
        }
    }
}

@Composable private fun MiniKey(label: String, action: (() -> Unit)?, tint: androidx.compose.ui.graphics.Color) {
    if (action == null) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { DrawIcon(label, tint) }
    else IconButton(action, Modifier.size(48.dp).semantics { contentDescription = label }) { DrawIcon(label, tint) }
}

@Composable fun AddTracks(saved: List<Track>, close: () -> Unit,
                          empty: String = "Save music to your library first.", add: (List<String>) -> Unit) {
    var selected by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(listOf<String>()) }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val matches = remember(saved,query) {
        saved.filter { it.name.contains(query,true) || it.by.contains(query,true) || it.album.contains(query,true) }
    }
    AlertDialog(onDismissRequest = close, title = { Text("Add tracks") }, text = {
        Column {
            if (saved.isEmpty()) Text(empty)
            else {
                OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Title, artist or album") })
                if (matches.isEmpty()) Text("No matching tracks", Modifier.padding(vertical = 14.dp))
                LazyVerticalGrid(GridCells.Fixed(1),Modifier.heightIn(max = 360.dp)) {
                    items(matches,key = { it.id }) { track ->
                        val checked = track.id in selected
                        Row(Modifier.fillMaxWidth().clickable {
                            selected = if (checked) selected - track.id else selected + track.id
                        }.padding(vertical = 6.dp),verticalAlignment = Alignment.CenterVertically) {
                            Cover(track,40)
                            Labels(track.name,listOf(track.by,track.album).filter { it.isNotBlank() }.joinToString(" · "),Modifier.weight(1f))
                            Checkbox(checked,null)
                        }
                    }
                }
            }
        }
    }, dismissButton = { TextButton(close) { Text("Cancel") } },
        confirmButton = { Button({ add(selected) },enabled = selected.isNotEmpty()) { Text("Add (${selected.size})") } })
}
