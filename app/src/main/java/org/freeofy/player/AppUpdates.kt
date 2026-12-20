// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import androidx.datastore.preferences.core.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private val daily = booleanPreferencesKey("dailyUpdates")
private val checked = longPreferencesKey("updateCheck")
private const val publisher = "c892bba1cb067a81725f51890b44dcba4c0365c6b803669820a2296dc705433b"
private data class Release(val version: String, val notes: String, val size: Long, val hash: String)
private enum class Phase { Idle, Checking, Current, Available, Downloading, Ready, Verifying }

internal fun newerRelease(version: String, installed: String): Boolean {
    require(Regex("""\d{1,6}\.\d{1,6}\.\d{1,6}""").matches(version))
    return version.split('.').zip(installed.split('.')).firstOrNull { it.first.toInt() != it.second.toInt() }
        ?.let { it.first.toInt() > it.second.toInt() } == true
}
internal fun updateDue(last: Long, now: Long) = now < last || now - last >= 86_400_000
private fun ByteArray.hexDigest() = joinToString("") { "%02x".format(it) }

@Suppress("DEPRECATION")
private fun PackageInfo.official(): Boolean {
    val certs = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
    val cert = certs?.singleOrNull() ?: return false
    return MessageDigest.getInstance("SHA-256").digest(cert.toByteArray()).hexDigest() == publisher
}

@Suppress("DEPRECATION")
private val signatureFlags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
    else PackageManager.GET_SIGNATURES

@Composable
internal fun rememberAppUpdates(activity: MainActivity, prefs: Preferences): AppUpdates? {
    // Store and development builds signed by anyone else keep their own update channel.
    val updates = remember {
        if (BuildConfig.DEBUG || !runCatching {
                activity.packageManager.getPackageInfo(activity.packageName, signatureFlags).official()
            }.getOrDefault(false)) null
        else AppUpdates.instance(activity.application)
    }
    val enabled = prefs[daily] != false
    LaunchedEffect(updates, enabled) {
        if (updates != null && enabled) activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(3000)
                updates.check(false)
                delay(30 * 60_000L)
            }
        }
    }
    return updates
}

internal class AppUpdates private constructor(private val app: Application) {
    companion object {
        private var shared: AppUpdates? = null
        fun instance(app: Application) = shared ?: AppUpdates(app).also { shared = it }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val http = OkHttpClient.Builder().followSslRedirects(false)
        .readTimeout(30, TimeUnit.SECONDS).callTimeout(10, TimeUnit.MINUTES).build()
    private val apk = File(app.cacheDir, "updates/Freeofy.apk")
    private var phase by mutableStateOf(Phase.Idle)
    private var release by mutableStateOf<Release?>(null)
    private var error by mutableStateOf("")
    private var hidden by mutableStateOf(false)
    private var progress by mutableIntStateOf(0)
    private val working get() = phase in listOf(Phase.Checking, Phase.Downloading, Phase.Verifying)

    init { apk.delete() }

    private fun latest(): Release? {
        val request = Request.Builder().url("https://api.github.com/repos/CryptoExplo/Freeofy/releases/latest").build()
        val data = http.newCall(request).execute().use {
            require(it.isSuccessful)
            val source = it.body.source()
            require(!source.request(512 * 1024L))
            JSONObject(source.readUtf8())
        }
        val tag = data.getString("tag_name")
        require(tag.startsWith("v") && !data.getBoolean("draft") && !data.getBoolean("prerelease"))
        val version = tag.drop(1)
        if (!newerRelease(version, BuildConfig.VERSION_NAME)) return null
        val files = data.getJSONArray("assets")
        val file = (0 until files.length()).map { files.getJSONObject(it) }.single { it.getString("name") == "Freeofy.apk" }
        val digest = file.getString("digest")
        val size = file.getLong("size")
        require(Regex("sha256:[a-f0-9]{64}").matches(digest) && size in 1..128L * 1024 * 1024)
        return Release(version, data.optString("body").substringBefore("\n\n").take(450), size, digest.drop(7))
    }

    fun check(manual: Boolean) {
        if (working) return
        if (manual) hidden = false
        if (phase == Phase.Ready) return
        scope.launch {
            val before = phase
            try {
                val prefs = app.settings.data.first()
                val now = System.currentTimeMillis()
                if (working || phase == Phase.Ready) return@launch
                if (!manual && (prefs[daily] == false || !updateDue(prefs[checked] ?: 0L, now))) return@launch
                phase = Phase.Checking
                app.settings.edit { it[checked] = now }
                hidden = false
                error = ""
                release = withContext(Dispatchers.IO) { latest() }
                phase = if (release == null) Phase.Current else Phase.Available
            } catch (_: Exception) {
                phase = if (before == Phase.Current) Phase.Idle else before
                error = "Couldn’t check GitHub. Try again later."
            }
        }
    }

    private suspend fun requireNetwork() {
        val manager = app.getSystemService(ConnectivityManager::class.java)
        if (app.settings.data.first()[wifiKey] == true &&
            manager?.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true)
            throw WifiRequired()
    }
    private class WifiRequired : Exception()

    private fun verify(update: Release) {
        require(apk.length() == update.size)
        val hash = MessageDigest.getInstance("SHA-256")
        apk.inputStream().use {
            val buffer = ByteArray(65536)
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
        }
        require(hash.digest().hexDigest() == update.hash)
        val info = requireNotNull(app.packageManager.getPackageArchiveInfo(apk.path, signatureFlags))
        require(info.packageName == app.packageName && info.versionName == update.version && info.official())
        require(PackageInfoCompat.getLongVersionCode(info) > BuildConfig.VERSION_CODE)
    }

    private fun download(update: Release) {
        if (phase != Phase.Available) return
        hidden = false
        error = ""
        progress = 0
        phase = Phase.Downloading
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNetwork()
                    apk.parentFile!!.mkdirs()
                    val url = "https://github.com/CryptoExplo/Freeofy/releases/download/v" + update.version + "/Freeofy.apk"
                    http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        require(response.isSuccessful)
                        val input = response.body.byteStream()
                        val buffer = ByteArray(65536)
                        var total = 0L
                        var nextCheck = 0L
                        apk.outputStream().use { out ->
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= update.size)
                                if (android.os.SystemClock.elapsedRealtime() >= nextCheck) {
                                    requireNetwork()
                                    nextCheck = android.os.SystemClock.elapsedRealtime() + 3000
                                }
                                out.write(buffer, 0, count)
                                progress = (total * 100 / update.size).toInt()
                            }
                        }
                    }
                    verify(update)
                }
                phase = Phase.Ready
            } catch (e: Exception) {
                apk.delete()
                error = if (e is WifiRequired) "Connect to Wi-Fi and retry."
                    else "Download or verification failed. Check your connection and storage, then retry."
                phase = Phase.Available
            }
        }
    }

    private fun install(context: Context, update: Release) {
        if (phase != Phase.Ready) return
        phase = Phase.Verifying
        error = ""
        scope.launch {
            try {
                withContext(Dispatchers.IO) { verify(update) }
                phase = Phase.Ready
                val uri = FileProvider.getUriForFile(context, app.packageName + ".updates", apk)
                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            } catch (_: Exception) {
                if (phase == Phase.Verifying) {
                    apk.delete()
                    phase = Phase.Available
                }
                error = "Couldn’t open a verified update. Try again."
            }
        }
    }

    @Composable
    fun Banner() {
        if (hidden || release == null || phase == Phase.Checking) return
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) { Status(true) }
        }
    }

    @Composable
    fun Settings(prefs: Preferences) {
        Heading("Updates")
        Status(false)
        TextButton({ check(true) }, enabled = !working) { Text("Check for updates") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Check GitHub daily", Modifier.weight(1f))
            Switch(prefs[daily] != false, { on -> scope.launch { app.settings.edit { it[daily] = on } } })
        }
        Text("You choose when to download. Android will ask you to confirm installation.", color = Muted)
    }

    @Composable
    private fun Status(banner: Boolean) {
        val update = release
        var expanded by remember(update) { mutableStateOf(false) }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        when (phase) {
            Phase.Checking -> Text("Checking for updates…")
            Phase.Current -> Text("Freeofy is up to date.")
            Phase.Verifying -> Text("Verifying update…")
            Phase.Downloading -> {
                Text("Downloading Freeofy " + update?.version + " · $progress%")
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            }
            Phase.Available, Phase.Ready -> if (update != null) {
                val context = LocalContext.current
                val permission = rememberLauncherForActivityResult(StartActivityForResult()) {
                    if (app.packageManager.canRequestPackageInstalls()) install(context, update)
                    else error = "Allow installs from Freeofy to continue."
                }
                val ready = phase == Phase.Ready
                Text("Freeofy " + update.version + if (ready) " is ready" else " is available")
                if (!banner || expanded) Text(update.notes)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button({
                        if (!ready) download(update)
                        else if (app.packageManager.canRequestPackageInstalls()) install(context, update)
                        else try {
                            permission.launch(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                ("package:" + app.packageName).toUri()))
                        } catch (_: Exception) { error = "Allow installs from Freeofy in Android Settings." }
                    }) { Text(if (ready) "Install update" else "Update now") }
                    if (banner) TextButton({ hidden = true }) { Text("Remind me later") }
                }
                if (banner) TextButton({ expanded = !expanded }) { Text(if (expanded) "Hide notes" else "What’s new") }
            }
            Phase.Idle -> Unit
        }
    }
}
