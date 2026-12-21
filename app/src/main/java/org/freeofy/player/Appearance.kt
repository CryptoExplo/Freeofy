// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.launch

private const val PREFIX = "appearance."
val tabNames = listOf("Library","Search","Downloads","Settings","Home")
private val defaultTabs = listOf(4,1,0,2,3)
private const val BLUE = "429CFF"
private val swatches = linkedMapOf("Blue" to BLUE,"Indigo" to "B3A9FF","Ocean" to "6DBDFF","Mint" to "58DFC1",
    "Leaf" to "9EDC84","Amber" to "FFC367","Coral" to "FF917B","Rose" to "F69EC7","Orchid" to "D990FF")
enum class Setting(val label: String, val values: List<String> = listOf("Off","On"), val default: Int = 0) {
    Theme("Theme", listOf("System","Light","Dark","OLED"), 2),
    TextSize("Text size", listOf("90%","100%","115%","130%"), 1),
    Weight("Title weight", listOf("Regular","Semibold","Bold"), 1),
    Corners("Corners", listOf("Rounded","Square")),
    Layout("Library layout", listOf("List","Cover grid")),
    Columns("Maximum columns", listOf("2","3","4","5","6"), 1),
    Spacing("Row spacing", listOf("Compact","Standard","Spacious"), 1),
    Artwork("Artwork size", listOf("Small","Medium","Large"), 1),
    Shape("Artwork shape", listOf("Rounded","Square","Circle")),
    Artist("Show artist", default = 1), Duration("Show duration", default = 1), Stars("Favorite indicators"),
    Sort("Sort library by", listOf("Title","Artist","Recently added","Album")),
    Order("Order", listOf("Ascending","Descending")),
    Start("Initial library tab", listOf("Audio","Video")),
    Labels("Tab labels", default = 1),
    Mini("Mini-player", listOf("Compact","Expanded")),
    MiniArt("Mini-player artwork", default = 1), Previous("Previous button", default = 1),
    Next("Next button", default = 1), Progress("Progress bar", default = 1),
    PlayerArt("Cover size", listOf("Small","Medium","Large"), 2),
    RoundPlayer("Audio cover", listOf("Square","Circle")),
    Queue("Expand queue by default"),
    Results("Search results", listOf("Compact","Detailed"), 1);
    val pref get() = intPreferencesKey(PREFIX + name)
}
private val colorKey = stringPreferencesKey(PREFIX + "accent")
private val tabsKey = stringPreferencesKey(PREFIX + "tabs")
fun validHex(value: String) = value.matches(Regex("[A-Fa-f0-9]{6}"))
class Appearance(prefs: Preferences) {
    private val raw = prefs.asMap().entries.associate { it.key.name to it.value }
    val accent = (raw[colorKey.name] as? String)?.takeIf(::validHex) ?: BLUE
    val tabs = (raw[tabsKey.name] as? String)?.map { it - '0' }
        ?.let { order ->
            when (order.sorted()) {
                tabNames.indices.toList() -> order
                listOf(0,1,2,3) -> listOf(4) + order
                else -> defaultTabs
            }
        } ?: defaultTabs
    operator fun get(s: Setting) = (raw[s.pref.name] as? Int)?.takeIf { it in s.values.indices } ?: s.default
    fun on(s: Setting) = get(s) == 1
    val weight get() = listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold)[get(Setting.Weight)]
    val scale get() = listOf(.9f, 1f, 1.15f, 1.3f)[get(Setting.TextSize)]
    val artSize get() = listOf(40,56,76)[get(Setting.Artwork)]
}
fun clearAppearance(prefs: MutablePreferences) {
    prefs.asMap().keys.filter { it.name.startsWith(PREFIX) }.forEach { prefs.remove(it) }
}
val LocalLook = staticCompositionLocalOf { Appearance(emptyPreferences()) }
val Ink @Composable get() = MaterialTheme.colorScheme.surface
val Panel @Composable get() = MaterialTheme.colorScheme.surfaceContainer
val Accent @Composable get() = MaterialTheme.colorScheme.primary
val Muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val Rounded @Composable get() = MaterialTheme.shapes.large
private fun rgb(hex: String) = Color(hex.toLong(16) or 0xff000000L)
fun contrast(a: Color, b: Color): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (maxOf(x,y) + .05f) / (minOf(x,y) + .05f)
}
private fun foreground(c: Color) = if (contrast(c, Color.Black) >= contrast(c, Color.White)) Color.Black else Color.White
fun readableAccent(raw: Color, background: Color): Color {
    val end = foreground(background)
    for (i in 0..20) {
        val c = lerp(raw, end, i / 20f)
        if (contrast(c, background) >= 4.5f) return c
    }
    return end
}

@Composable fun FreeofyTheme(ctx: MainActivity, prefs: Preferences, content: @Composable () -> Unit) {
    val a = remember(prefs) { Appearance(prefs) }
    val dark = when (a[Setting.Theme]) { 0 -> isSystemInDarkTheme(); 1 -> false; else -> true }
    val colors = remember(a, dark) {
        val base = if (dark) darkColorScheme() else lightColorScheme()
        val surface = when { !dark -> Color(0xfffafafa); a[Setting.Theme] == 3 -> Color.Black; else -> Color(0xff121212) }
        val panel = when { !dark -> Color(0xffeaeaea); a[Setting.Theme] == 3 -> Color(0xff131316); else -> Color(0xff282828) }
        val accent = readableAccent(rgb(a.accent), panel)
        val original = dark && a.accent == "B3A9FF"
        val selected = if (original) Color(0xff393460) else lerp(surface, accent, .35f)
        val text = if (dark) Color(0xffffffff) else Color(0xff191923)
        val muted = if (dark) Color(0xffb3b3b3) else Color(0xff535362)
        base.copy(primary = accent, onPrimary = if (original) Color(0xff24185f) else foreground(accent),
            primaryContainer = if (original) Color(0xff5e50c3) else accent,
            onPrimaryContainer = if (original) Color.White else foreground(accent),
            secondary = accent, onSecondary = foreground(accent), secondaryContainer = selected,
            onSecondaryContainer = foreground(selected), background = surface, onBackground = text,
            surface = surface, onSurface = text, surfaceContainer = panel, surfaceVariant = panel,
            surfaceContainerHigh = panel, surfaceContainerHighest = panel, surfaceContainerLow = panel,
            surfaceContainerLowest = surface, onSurfaceVariant = muted, surfaceTint = accent)
    }
    SideEffect {
        WindowCompat.getInsetsController(ctx.window, ctx.window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val density = LocalDensity.current
    val flat = RoundedCornerShape(0.dp)
    val shapes = if (a.on(Setting.Corners)) Shapes(flat,flat,flat,flat,flat) else Shapes(large = RoundedCornerShape(8.dp))
    CompositionLocalProvider(LocalLook provides a, LocalDensity provides Density(density.density, density.fontScale * a.scale)) {
        MaterialTheme(colorScheme = colors, shapes = shapes, content = content)
    }
}

@Composable fun AppearanceScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val a = LocalLook.current
    var group by rememberSaveable { mutableIntStateOf(0) }
    var custom by rememberSaveable(a.accent) { mutableStateOf(a.accent) }
    fun edit(change: (MutablePreferences) -> Unit) { scope.launch { ctx.settings.edit { change(it) } } }
    val groups = listOf("Colors & type","Library","Navigation & mini-player","Now Playing & Search")
    val settings = listOf(
        listOf(Setting.TextSize, Setting.Weight, Setting.Corners),
        listOf(Setting.Layout, Setting.Columns, Setting.Spacing, Setting.Artwork, Setting.Shape, Setting.Artist,
            Setting.Duration, Setting.Stars, Setting.Sort, Setting.Order, Setting.Start),
        listOf(Setting.Labels, Setting.Mini, Setting.MiniArt, Setting.Previous, Setting.Next, Setting.Progress),
        listOf(Setting.PlayerArt, Setting.RoundPlayer, Setting.Queue, Setting.Results))
    @Composable fun control(s: Setting) {
        if (s.values == listOf("Off","On")) {
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable { edit { it[s.pref] = 1 - a[s] } },
                verticalAlignment = Alignment.CenterVertically) {
                Text(s.label, Modifier.weight(1f))
                Switch(a.on(s), { on -> edit { it[s.pref] = if (on) 1 else 0 } })
            }
        } else {
            Text(s.label, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.values.forEachIndexed { i, value ->
                    FilterChip(a[s] == i, { edit { it[s.pref] = i } }, { Text(value) })
                }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconKey("Back", back)
            Text("Appearance & layout", style = MaterialTheme.typography.titleLarge, fontWeight = a.weight,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEachIndexed { i, value -> FilterChip(group == i, { group = i }, { Text(value) }) }
        }
        key(group) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                val sample = remember { Track(id = "preview", video = false, title = "Song title", artist = "Artist") }
                Text("Live preview", style = MaterialTheme.typography.labelLarge, color = Accent, modifier = Modifier.padding(top = 8.dp))
                if (group == 3) {
                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        Cover(sample, listOf(88,120,152)[a[Setting.PlayerArt]], player = true)
                    }
                }
                LibraryTile(sample, true, 203000, true, a.on(Setting.Layout), null, null)
                MiniPlayer(sample, false, .42f, null, null, null, null)
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                if (group == 0) {
                    control(Setting.Theme)
                    Text("Accent", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
                    FlowRow(maxItemsInEachRow = 4, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for ((label, hex) in swatches) {
                            val chosen = hex == a.accent
                            Box(Modifier.size(48.dp).semantics { contentDescription = label; selected = chosen }
                                .clip(CircleShape).clickable { edit { it[colorKey] = hex } }.padding(5.dp)
                                .background(rgb(hex), CircleShape), contentAlignment = Alignment.Center) {
                                if (chosen) Text("✓", color = foreground(rgb(hex)), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(custom, { custom = it.removePrefix("#").take(6).uppercase() },
                            Modifier.weight(1f), singleLine = true, label = { Text("Custom RGB") }, prefix = { Text("#") },
                            isError = custom.length == 6 && !validHex(custom))
                        TextButton({ edit { it[colorKey] = custom } }, enabled = validHex(custom)) { Text("Apply") }
                    }
                    Text("Colors adjust for readable contrast.", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                if (group == 2) {
                    Text("Tab order", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
                    Text("Home opens first.", color = Muted)
                    a.tabs.forEachIndexed { i, tab ->
                        fun move(to: Int) {
                            val order = a.tabs.toMutableList().apply { add(to, removeAt(i)) }
                            edit { it[tabsKey] = order.joinToString("") }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            DrawIcon(tabNames[tab])
                            Text(tabNames[tab], Modifier.weight(1f).padding(start = 12.dp))
                            if (i > 0) IconKey("Up", "Move ${tabNames[tab]} up") { move(i-1) }
                            if (i < a.tabs.lastIndex) IconKey("Down", "Move ${tabNames[tab]} down") { move(i+1) }
                        }
                    }
                }
                settings[group].forEach { control(it) }
                Spacer(Modifier.height(16.dp))
                OutlinedButton({ custom = BLUE; edit(::clearAppearance) }, Modifier.fillMaxWidth()) { Text("Reset appearance") }
            }
        }
    }
}
