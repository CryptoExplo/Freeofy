// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable private fun AlbumRow(album: Album, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Cover(album.cover, 58)
        Labels(album.title, album.subtitle, Modifier.weight(1f))
    }
}

@Composable fun AlbumBrowser(albums: List<Album>, filter: String, state: LazyGridState, header: @Composable () -> Unit,
                            create: () -> Unit, youtube: () -> Unit, open: (Album) -> Unit) {
    val look = LocalLook.current
    val matches = remember(albums, filter) { albums.filter { it.matches(filter.trim()) } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val min = 142f * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
        val columns = if (look.on(Setting.Layout)) (maxWidth.value / min).toInt().coerceIn(1, 2 + look[Setting.Columns]) else 1
        LazyVerticalGrid(GridCells.Fixed(columns), state = state, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    header()
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(create) { Text("New album") }
                        OutlinedButton(youtube) { Text("From YouTube") }
                    }
                    Text(when {
                        albums.isEmpty() -> "Songs with album names appear here automatically. You can also create an album and add songs from your library."
                        matches.isEmpty() -> "No matching albums"
                        matches.size == 1 -> "1 album"
                        else -> "${matches.size} albums"
                    }, color = Muted, modifier = Modifier.padding(vertical = 8.dp))
                }
            }
            items(matches, key = { it.id }) { album ->
                if (columns == 1) AlbumRow(album) { open(album) }
                else Column(Modifier.clickable { open(album) }.padding(bottom = 16.dp)) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) { Cover(album.cover, maxWidth.value.toInt()) }
                    Text(album.title, Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(album.subtitle, color = Muted, style = MaterialTheme.typography.bodySmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable fun AlbumEditor(album: Album?, close: () -> Unit, save: (CustomAlbum) -> Unit) {
    var title by rememberSaveable { mutableStateOf(album?.title.orEmpty()) }
    var artist by rememberSaveable { mutableStateOf(album?.artist.orEmpty()) }
    AlertDialog(onDismissRequest = close, title = { Text(if (album == null) "New album" else "Edit album") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it }, singleLine = true, label = { Text("Album name") })
                OutlinedTextField(artist, { artist = it }, singleLine = true, label = { Text("Artist (optional)") })
            }
        }, dismissButton = { TextButton(close) { Text("Cancel") } },
        confirmButton = {
            Button({ save(CustomAlbum(album?.id ?: uuid(), title.trim(), artist.trim())) }, enabled = title.isNotBlank()) {
                Text(if (album == null) "Create" else "Save")
            }
        })
}

@Composable fun AlbumPicker(albums: List<Album>, track: Track, close: () -> Unit,
                            create: () -> Unit, add: (Album) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val choices = remember(albums, track, query) {
        albums.filter { it.matches(query.trim()) && it.tracks.none { t -> t.id == track.id } }
    }
    AlertDialog(onDismissRequest = close, title = { Text("Add to album") }, text = {
        Column {
            OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Album or artist") })
            LazyVerticalGrid(GridCells.Fixed(1), Modifier.heightIn(max = 360.dp)) {
                items(choices, key = { it.id }) { album -> AlbumRow(album) { add(album) } }
                if (choices.isEmpty()) item { Text("No other matching albums", Modifier.padding(vertical = 12.dp)) }
            }
        }
    }, dismissButton = { TextButton(close) { Text("Cancel") } },
        confirmButton = { Button(create) { Text("New album") } })
}
