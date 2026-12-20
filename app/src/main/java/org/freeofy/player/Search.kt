// SPDX-License-Identifier: GPL-3.0-or-later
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.*
import java.io.File

@Composable fun Search(query: String, change: (String) -> Unit, target: Track?, clear: () -> Unit,
                        save: (Hit, Boolean) -> Unit) {
    var results by remember { mutableStateOf(listOf<Hit>()) }
    var selected by remember { mutableStateOf<Hit?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun submit() {
        val text = query.trim()
        val id = youtubeId(text)
        if (id == null && (text.contains("://") || text.startsWith("www.") || text.contains("youtu.be/"))) {
            problem = Problem.LINK.label
            return
        }
        busy = true
        problem = ""
        results = emptyList()
        scope.launch {
            try {
                if (id != null) selected = withContext(Dispatchers.IO) { mediaProvider().resolve(id).hit }
                else {
                    results = withContext(Dispatchers.IO) { mediaProvider().search(text) }
                    if (results.isEmpty()) problem = Problem.NO_RESULT.label
                }
            } catch (e: Exception) { problem = classify(e).label }
            finally { busy = false }
        }
    }
    Heading("Search")
    if (target != null) TextButton(clear) { Text("Replacing ${target.name} · Cancel") }
    OutlinedTextField(query, change, Modifier.fillMaxWidth(), label = { Text("Search YouTube or paste a link") },
        singleLine = true, shape = Rounded, keyboardActions = androidx.compose.foundation.text.KeyboardActions(
            onSearch = { if (!busy && query.isNotBlank()) submit() }),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search))
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Sends your search to YouTube", Modifier.weight(1f), color = Muted, style = MaterialTheme.typography.bodySmall)
        Button({ submit() }, Modifier.semantics { contentDescription = "Search YouTube" }, enabled = !busy && query.isNotBlank()) { Text("Search") }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (problem.isNotBlank()) Text(problem, color = MaterialTheme.colorScheme.error)
    LazyColumn {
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
                          control: (String, Boolean) -> Unit, retryFailed: (String?) -> Unit, change: (Transfer,String) -> Unit,
                          manual: (Transfer) -> Unit) {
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
    val batches = remember(jobs, root) {
        jobs.filter { it.batch != null && it.root == root }.groupBy { requireNotNull(it.batch) }
            .filterValues { batch -> batch.any { it.state in setOf("Queued", "Running", "Paused", "Failed") } }
    }
    LazyColumn {
        item("summary") {
            Heading("Downloads")
            if (jobs.isEmpty()) Text("Saved audio and video will appear here.", color = Muted)
            else Text("${jobs.count { it.state == "Completed" }} of ${jobs.size} complete · ${jobs.count { it.state == "Failed" }} failed", color = Muted)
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
            Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text("Import · ${batch.count { it.state == "Completed" }} of ${batch.size} saved · $active active", color = Lilac)
                val wait = batch.firstNotNullOfOrNull { waits[it.id] }
                val reason = batch.firstOrNull { it.state == "Paused" && it.reason.isNotBlank() }?.reason
                if (wait != null) Text(wait, color = Lilac)
                else if (active == 0 && reason != null) Text(reason, color = Muted)
                Text(batch.last().title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Muted)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val resumable = paused > 0 || (active == 0 && batch.any { it.state == "Queued" })
                    if (resumable) Button({ control(id, true) }) {
                        Text(if (largeImport && failed > 0) "Resume and retry failed" else "Resume import")
                    }
                    if (failed > 0 && batches.size > 1 && !(largeImport && resumable))
                        Button({ retryFailed(id) }) { Text("Retry failed ($failed)") }
                    if (active > 0 || batch.any { it.state == "Queued" })
                        OutlinedButton({ control(id, false) }) { Text("Pause import") }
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
                    Text(waits[job.id] ?: "$kind · ${phase(value)} · $value%", color = Lilac)
                    if (value <= 1) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator({ value / 100f }, Modifier.fillMaxWidth())
                } else Text("$kind · ${job.state}", color = Lilac)
                if (job.reason.isNotEmpty()) Text(job.reason, color = Muted)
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
