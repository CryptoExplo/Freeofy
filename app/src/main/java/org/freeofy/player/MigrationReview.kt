// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.*
import java.io.FileNotFoundException

@Composable
fun MigrationReview(uris: List<Uri>, close: () -> Unit, start: (Preview) -> Unit) {
    val ctx = LocalContext.current
    var choices by rememberSaveable { mutableStateOf(IntArray(uris.size * 5) { -2 }) }
    var results by remember { mutableStateOf(emptyList<Review>()) }
    var combined by remember { mutableStateOf<Preview?>(null) }
    LaunchedEffect(choices) {
        combined = null
        val selections = choices
        val (reviews, data) = withContext(Dispatchers.IO) {
            val mappings = selections.toList().chunked(5).mapIndexedNotNull { i, c ->
                if (c[0] == -2) null else i to Columns(c[0], c[1], c[2], c[3], c[4] == 1)
            }.toMap()
            val files = uris.mapIndexed { i, uri ->
                val name = runCatching { DocumentFile.fromSingleUri(ctx, uri)?.name }.getOrNull()
                    ?: uri.lastPathSegment?.substringAfterLast('/') ?: "File ${i + 1}"
                Document(name) { ctx.contentResolver.openInputStream(uri) ?: throw FileNotFoundException() }
            }
            val reviewed = Imports.review(files, mappings)
            reviewed to Imports.combine(reviewed).also { it.counts }
        }
        results = reviews
        combined = data
    }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Ink) {
            Column(Modifier.systemBarsPadding().padding(horizontal = 16.dp)) {
                Heading("Review import")
                val preview = combined
                if (preview == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item {
                        Text(preview?.summary() ?: "Reading files locally…")
                        val failed = results.count { it.issue != null }
                        if (failed > 0) Text("$failed file(s) excluded until resolved. Ready files can still be imported.",
                            color = MaterialTheme.colorScheme.error)
                    }
                    itemsIndexed(results) { index, review ->
                        ReviewFile(review) { c ->
                            combined = null
                            choices = choices.copyOf().also {
                                intArrayOf(c.title, c.artist, c.playlist, c.position, if (c.filename) 1 else 0)
                                    .copyInto(it, index * 5)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(close) { Text("Cancel") }
                    Button({ preview?.let(start) }, enabled = preview?.rows?.isNotEmpty() == true) { Text("Start import") }
                }
            }
        }
    }
}

@Composable
private fun ReviewFile(file: Review, change: (Columns) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Panel, Rounded).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(file.name, style = MaterialTheme.typography.titleMedium)
        Text(file.preview.counts, color = Accent)
        file.issue?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        file.reasons.forEach { Text(it, color = Muted) }
        val c = file.columns
        val header = file.headers
        if (c != null && header.size > 1) {
            var expanded by rememberSaveable { mutableStateOf(!c.valid) }
            TextButton({ expanded = !expanded }) { Text(if (expanded) "Hide columns" else "Map columns") }
            if (expanded || !c.valid) {
                @Composable fun choose(label: String, value: Int, set: (Int) -> Unit) {
                    var open by remember { mutableStateOf(false) }
                    fun column(i: Int) = if (i < 0) "None" else "${i+1} · " + header.getOrNull(i).orEmpty().take(60)
                    Box {
                        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text("$label · ${column(value)}") }
                        DropdownMenu(open, { open = false }) {
                            for (i in -1..header.lastIndex) DropdownMenuItem({ Text(column(i)) },
                                { open = false; set(i) })
                        }
                    }
                }
                choose("Title", c.title) { change(c.copy(title = it)) }
                choose("Artist", c.artist) { change(c.copy(artist = it)) }
                choose("Playlist", c.playlist) { change(c.copy(playlist = it, filename = false)) }
                choose("Position", c.position) { change(c.copy(position = it)) }
            }
            if (c.playlist < 0) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { change(c.copy(filename = !c.filename)) },
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(c.filename, null)
                    Text("Also create playlist “${file.name.substringBeforeLast('.')}”", Modifier.padding(start = 8.dp))
                }
            }
        }
        if (file.samples.isNotEmpty()) {
            HorizontalDivider()
            Text("Sample rows", style = MaterialTheme.typography.labelLarge)
            if (c != null && !c.valid) {
                header.forEachIndexed { i, key ->
                    Text("${i+1} · ${key.take(60)}", color = Accent)
                    Text(file.samples.joinToString("  /  ") { it.getOrNull(i).orEmpty() }, maxLines = 3)
                }
            } else file.preview.rows.take(3).forEach { row ->
                Text(row.title + " · " + row.artist + (row.list?.let { "  /  $it · ${row.position}" } ?: "  /  Favorites"),
                    maxLines = 4)
            }
        }
    }
}
