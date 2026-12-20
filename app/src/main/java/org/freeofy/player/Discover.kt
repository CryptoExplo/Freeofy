// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable fun Pill(label: String, active: Boolean, click: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).selectable(active,role = Role.Tab,onClick = click),
        contentAlignment = Alignment.Center) {
        Text(label, Modifier.background(if (active) Accent else Panel, CircleShape)
            .padding(horizontal = 13.dp,vertical = 8.dp), fontSize = 13.sp, lineHeight = 18.sp,
            fontWeight = FontWeight.Medium, color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable fun SectionTitle(label: String) {
    Text(label, Modifier.padding(top = 22.dp, bottom = 12.dp), fontWeight = FontWeight.Bold,
        fontSize = 23.sp, lineHeight = 27.sp, letterSpacing = (-.5).sp)
}

@Composable fun FavoriteArt(side: Int) {
    Box(Modifier.size(side.dp).background(Brush.linearGradient(listOf(Color(0xff2034dd),
        Color(0xff529eff),Color(0xffc3eaff)))), contentAlignment = Alignment.Center) {
        DrawIcon("Heart",Color.White,(side*.48f).dp)
    }
}

private class Shortcut(val name: String, val seed: Int, val action: () -> Unit)

@Composable private fun ShortcutGrid(items: List<Shortcut>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { item ->
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(5.dp)).background(Panel)
                        .clickable(onClick = item.action), verticalAlignment = Alignment.CenterVertically) {
                        if (item.seed < 0) FavoriteArt(56) else Sleeve(item.seed, Modifier.size(56.dp))
                        Text(item.name, Modifier.padding(horizontal = 9.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable fun Welcome(hasFolder: Boolean, choose: () -> Unit, importFiles: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(Rounded).background(Brush.linearGradient(
        listOf(Color(0xff143975), Color(0xff1a54b4), Color(0xff569bfa))))
        .padding(start = 18.dp, top = 18.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Your music, offline", color = Color.White, fontWeight = FontWeight.Bold,
                fontSize = 21.sp, lineHeight = 24.sp)
            Spacer(Modifier.height(12.dp))
            Button(if (hasFolder) importFiles else choose,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) {
                Text(if (hasFolder) "Import music" else "Choose library folder", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
        Box(Modifier.width(106.dp).height(112.dp)) {
            Sleeve(5, Modifier.requiredSize(102.dp).rotate(-10f).shadow(6.dp))
            Sleeve(0, Modifier.offset(x = 16.dp,y = 8.dp).requiredSize(110.dp).rotate(12f).shadow(8.dp))
        }
    }
}

@Composable fun Browse(open: (String) -> Unit) {
    val categories = listOf("Pop" to 0xffa91850, "Hip-Hop" to 0xffba430c, "Rock" to 0xffa22c35,
        "Electronic" to 0xff2257ba, "Indie" to 0xff6133a7, "Chill" to 0xff286488,
        "Jazz" to 0xff943668, "Classical" to 0xff465692)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        categories.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEachIndexed { col, (label, color) ->
                    Box(Modifier.weight(1f).height(104.dp).clip(Rounded).background(Color(color))
                        .clickable { open(label) }) {
                        Sleeve(row*2+col, Modifier.align(Alignment.BottomEnd).offset(10.dp,10.dp)
                            .size(76.dp).rotate(23f).shadow(6.dp))
                        Text(label, Modifier.padding(12.dp), color = Color.White, fontSize = 18.sp,
                            lineHeight = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2,overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable fun PlaylistRows(lists: List<Playlist>, entries: List<Entry>, songs: Map<String,Track>,
    create: () -> Unit, open: (String) -> Unit) {
    val groups = remember(entries) { entries.groupBy { it.playlist } }
    Row(Modifier.fillMaxWidth().clickable(onClick = create).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).background(Panel), contentAlignment = Alignment.Center) { DrawIcon("Create") }
        Labels("New playlist","",Modifier.weight(1f))
    }
    lists.forEach { list ->
        val members = groups[list.id].orEmpty()
        Row(Modifier.fillMaxWidth().clickable { open(list.id) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Cover(songs[members.firstOrNull()?.track],56)
            Labels(list.title, "Playlist · ${members.size} tracks", Modifier.weight(1f))
        }
    }
}

@Composable private fun Shelf(items: List<Track>, play: (List<Track>,Int) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(items.take(20),key = { _, t -> t.id }) { i, track ->
            Column(Modifier.width(148.dp).clickable { play(items,i) }) {
                Cover(track,148)
                Text(track.name, Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.by.ifBlank { "Unknown artist" }, color = Muted, fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable fun Discover(saved: List<Track>, favorites: Set<String>, lists: List<Playlist>,
    entries: List<Entry>, songs: Map<String,Track>, hasFolder: Boolean, choose: () -> Unit, importFiles: () -> Unit,
    create: () -> Unit, open: (String,Boolean) -> Unit, search: (String) -> Unit, settings: () -> Unit,
    play: (List<Track>,Int) -> Unit, options: (String) -> Unit) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val recent = remember(saved,filter) {
        saved.asReversed().filter { filter == 0 || it.video == (filter == 2) }
    }
    val liked = remember(recent,favorites) { recent.filter { it.id in favorites } }
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(44.dp).clickable(onClick = settings), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.mark), "Freeofy settings", Modifier.size(34.dp).clip(CircleShape))
        }
        listOf("All","Music","Videos","Playlists").forEachIndexed { i,label ->
            Pill(label,i == filter) { filter = i }
        }
        Pill("Albums",false) { open("albums",false) }
    }
    key(filter) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (filter == 3) {
                item {
                    SectionTitle("Your playlists")
                    PlaylistRows(lists,entries,songs,create) { open(it,false) }
                }
            } else {
                if (filter == 0) item {
                    ShortcutGrid(listOf(
                        Shortcut("Favorites",-1) { open("favorites",false) },
                        Shortcut("Playlists",5) { filter = 3 },
                        Shortcut("Music",2) { open("",false) },
                        Shortcut("Videos",3) { open("",true) },
                        Shortcut("Import music",0,importFiles),
                        Shortcut("New playlist",1,create)))
                }
                if (recent.isEmpty()) {
                    item {
                        SectionTitle(if (filter == 2) "Add videos" else "Get started")
                        Welcome(hasFolder,choose,importFiles)
                        SectionTitle("Browse by genre")
                        Browse(search)
                    }
                } else {
                    item {
                        SectionTitle("Recently added")
                        Shelf(recent,play)
                    }
                    if (liked.isNotEmpty()) item {
                        SectionTitle("Your favorites")
                        Shelf(liked,play)
                    }
                    item { SectionTitle(if (filter == 2) "Your videos" else "From your library") }
                    itemsIndexed(recent.take(10)) { i,t ->
                        Row(Modifier.fillMaxWidth().clickable { play(recent,i) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Cover(t,52)
                            Labels(t.name,t.by,Modifier.weight(1f))
                            IconKey("More","Options for ${t.name}") { options(t.id) }
                        }
                    }
                }
            }
        }
    }
}
