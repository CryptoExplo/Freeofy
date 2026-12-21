// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView

@Composable fun Control(icon: String, description: String = icon,
    color: Color = MaterialTheme.colorScheme.onSurface, side: Dp = 24.dp, action: () -> Unit) {
    IconButton(action, Modifier.size(48.dp).semantics { contentDescription = description }) {
        DrawIcon(icon, color, side)
    }
}

@Composable fun PlayButton(playing: Boolean, large: Boolean = false, click: () -> Unit) {
    val icon = if (playing) "Pause" else "Play"
    val colors = MaterialTheme.colorScheme
    FilledIconButton(click, Modifier.size(if (large) 68.dp else 52.dp).semantics { contentDescription = icon },
        shape = CircleShape, colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (large) colors.onSurface else Accent,
            contentColor = if (large) Ink else colors.onPrimary)) {
        DrawIcon(icon, LocalContentColor.current, if (large) 38.dp else 30.dp)
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun NowPlaying(t: Track, player: Player, playing: Boolean, elapsed: Long, tracks: Map<String,Track>,
    favorite: Boolean, close: () -> Unit, toggle: () -> Unit, star: () -> Unit, more: () -> Unit) {
    val a = LocalLook.current
    val text = MaterialTheme.colorScheme.onSurface
    var expanded by rememberSaveable(a.on(Setting.Queue)) { mutableStateOf(a.on(Setting.Queue)) }
    var full by rememberSaveable { mutableStateOf(false) }
    var dragging by remember(t.id) { mutableStateOf<Float?>(null) }
    var revision by remember(player) { mutableIntStateOf(0) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { revision++ }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val duration = player.duration.coerceAtLeast(1L)
    val position = dragging ?: elapsed.toFloat().coerceIn(0f, duration.toFloat())
    @Composable fun screen(modifier: Modifier) {
        AndroidView({ ctx -> PlayerView(ctx) }, modifier, update = { it.player = player },
            onRelease = { it.player = null })
    }
    BackHandler(full || expanded) { if (full) full = false else expanded = false }
    if (full && t.video) {
        Column {
            screen(Modifier.fillMaxWidth().weight(1f))
            TextButton({ full = false }) { Text("Exit full screen") }
        }
        return
    }
    if (expanded) {
        val queue = remember(player, revision) {
            List(player.mediaItemCount) { tracks[player.getMediaItemAt(it).mediaId] }
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Control("Arrow","Back to player") { expanded = false }
                Heading("Queue", Modifier.weight(1f))
                Text("${queue.size}", color = Muted)
            }
            LazyColumn {
                itemsIndexed(queue) { i, queued ->
                    if (queued != null) {
                        Row(Modifier.fillMaxWidth().clickable { player.seekToDefaultPosition(i) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Cover(queued, 44)
                            CompositionLocalProvider(LocalContentColor provides
                                if (i == player.currentMediaItemIndex) Accent else text) {
                                Labels(queued.name, queued.by, Modifier.weight(1f))
                            }
                            Box {
                                var menu by remember(queued.id) { mutableStateOf(false) }
                                Control("More","Queue options for ${queued.name}") { menu = true }
                                DropdownMenu(menu, { menu = false }) {
                                    if (i > 0) DropdownMenuItem({ Text("Move up") }, {
                                        menu = false
                                        player.moveMediaItem(i,i-1)
                                    })
                                    if (i < queue.lastIndex) DropdownMenuItem({ Text("Move down") }, {
                                        menu = false
                                        player.moveMediaItem(i,i+1)
                                    })
                                    DropdownMenuItem({ Text("Remove from queue") }, {
                                        menu = false
                                        player.removeMediaItem(i)
                                        if (player.mediaItemCount == 0) close()
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cover = minOf(maxWidth, (maxHeight - 318.dp).coerceAtLeast(168.dp),
            listOf(160,240,480)[a[Setting.PlayerArt]].dp)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
            .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Control("Back","Close player",action = close)
                Text(t.album.ifBlank { "Now playing" }, Modifier.weight(1f), fontSize = 14.sp,
                    textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Control("More",action = more)
            }
            if (t.video) {
                screen(Modifier.fillMaxWidth().aspectRatio(16/9f))
                TextButton({ full = true }) { Text("Full screen") }
            } else Cover(t, cover.value.toInt(), player = true)
            Column(Modifier.padding(top = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.name, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(t.by.ifBlank { "Unknown artist" }, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Control(if (favorite) "Saved" else "Add", if (favorite) "Remove favorite" else "Add to Favorites",
                        if (favorite) Accent else text, 29.dp, star)
                }
                Box(contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.fillMaxWidth().height(4.dp).background(text.copy(.27f), CircleShape)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((position / duration).coerceIn(0f,1f)).background(text,CircleShape))
                    }
                    Slider(position, { dragging = it }, Modifier.fillMaxWidth().semantics { contentDescription = "Seek" },
                        thumb = { Box(Modifier.size(if (dragging == null) 12.dp else 16.dp).background(text, CircleShape)) },
                        track = { Spacer(Modifier.fillMaxWidth().height(4.dp)) },
                        valueRange = 0f..duration.toFloat(),
                        onValueChangeFinished = { dragging?.let { player.seekTo(it.toLong()) }; dragging = null })
                }
                Row(Modifier.fillMaxWidth().offset(y = (-10).dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (position < 1000) "0:00" else time(position.toLong()), fontSize = 12.sp, color = Muted)
                    Text(time(duration), fontSize = 12.sp, color = Muted)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    val shuffle = remember(revision) { player.shuffleModeEnabled }
                    val repeat = remember(revision) { player.repeatMode }
                    Control("Shuffle", if (shuffle) "Shuffle on" else "Shuffle off", if (shuffle) Accent else text) {
                        player.shuffleModeEnabled = !shuffle
                    }
                    Control("Previous",side = 34.dp) { player.seekToPreviousMediaItem() }
                    PlayButton(playing, true, toggle)
                    Control("Next",side = 34.dp) { player.seekToNextMediaItem() }
                    Control(if (repeat == Player.REPEAT_MODE_ONE) "Repeat one" else "Repeat",
                        "Repeat " + listOf("off","one","all")[repeat], if (repeat != Player.REPEAT_MODE_OFF) Accent else text) {
                        player.repeatMode = when (repeat) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                            else -> Player.REPEAT_MODE_OFF
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp).clickable { expanded = true }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Queue · ${player.mediaItemCount}", Modifier.weight(1f), color = Muted, fontSize = 14.sp)
                    DrawIcon("Queue", text)
                }
            }
        }
    }
}
