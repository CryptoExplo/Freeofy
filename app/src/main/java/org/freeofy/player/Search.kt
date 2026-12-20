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

@Composable fun Downloads(jobs: List<Transfer>, change: (Transfer,String) -> Unit, manual: (Transfer) -> Unit) {
    Heading("Downloads")
    if (jobs.isEmpty()) Text("Saved audio and video will appear here.", color = Muted)
    else Text("${jobs.count { it.state == "Completed" }} of ${jobs.size} complete · ${jobs.count { it.state == "Failed" }} failed", color = Muted)
    LazyColumn {
        items(jobs, key = { it.id }) { job ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(Rounded).background(Panel).padding(14.dp)) {
                Text(job.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text((if (job.video) "Video" else "Audio") + " · " +
                    (if (job.state == "Running") "${phase(job.progress)} · ${job.progress}%" else job.state), color = Lilac)
                if (job.state == "Running") {
                    if (job.progress <= 1) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator({ job.progress / 100f }, Modifier.fillMaxWidth())
                }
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
