// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import android.app.*
import android.content.*
import android.net.*
import android.os.IBinder
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

fun Context.startTransfers() {
    val intent = Intent(this, DownloadService::class.java)
    // A visible activity can request an ordinary start. On cold launch the
    // main thread may still be composing the library, which can exceed the
    // foreground-start deadline before Android even delivers onStartCommand.
    // Both paths promote the service before any queue or network work.
    try {
        startService(intent)
    } catch (_: IllegalStateException) {
        startForegroundService(intent)
    }
}

internal fun mediaProvider(): Provider =
    if (BuildConfig.DEBUG) DownloadService.testProvider ?: Youtube else Youtube

// Optional artwork must never discard an otherwise good song. Preserve user
// cancellation and provider rate limits even when they arrive from the cover.
internal inline fun <T> optionalArtwork(read: () -> T): T? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (e: Failure) {
    if (e.retryAfterMs != null || e.problem in setOf(Problem.LIMIT, Problem.VERIFICATION, Problem.INTERRUPTED)) throw e
    null
} catch (_: Exception) {
    null
}

internal inline fun <T> during(stage: Problem, action: () -> T): T = try {
    action()
} catch (e: CancellationException) {
    throw e
} catch (e: Failure) {
    throw e
} catch (e: Exception) {
    throw Failure(classify(e, stage)).apply { initCause(e) }
}

class DownloadService : Service() {
    companion object {
        // In-process instrumentation may substitute a local fixture. No IPC or URL override.
        @Volatile internal var testProvider: Provider? = null
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db by lazy { Store.get(this) }
    private val dao by lazy { db.catalog() }
    private val library by lazy { Library(this) }
    private val recovery = ImportRecovery(android.os.SystemClock::elapsedRealtime)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var largeMode = false // read only by the queue coordinator
    private val matches = object : LinkedHashMap<String, String>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > 256
    }
    private var worker: Job? = null
    @Volatile private var lastStart = 0
    private val lastNotice = AtomicLong(0)
    private val stop = AtomicBoolean(false)

    override fun onBind(intent: Intent?): IBinder? = null
    private fun notice(text: String) = Notification.Builder(this, "transfers")
        .setContentTitle("Freeofy downloads").setSmallIcon(R.drawable.mark).setContentText(text)
        .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .setOngoing(true).build()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("transfers", "Downloads", NotificationManager.IMPORTANCE_LOW))
        startForeground(42, notice("Preparing files"))
        wake.trySend(Unit)
        if (worker?.isActive != true) {
            worker = scope.launch {
                val deadline = settings.data.first()[cooldownKey] ?: 0L
                if (deadline > 0) recovery.defer(deadline - System.currentTimeMillis())
                library.recover()
                while (isActive && !stop.get()) {
                    drainQueue(::capacity, ::claim, wake, ::runJob)
                    val observed = lastStart
                    if (dao.next() != null) continue
                    if (withContext(Dispatchers.Main) {
                            if (lastStart != observed) false else {
                                worker = null
                                stopSelfResult(observed)
                            }
                        }) break
                }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun capacity(): Int {
        val prefs = settings.data.first()
        largeMode = prefs[largeImportKey] == true
        val requested = prefs[slotsKey] ?: MAX_SONGS
        val manager = getSystemService(ConnectivityManager::class.java)
        val caps = manager.getNetworkCapabilities(manager.activeNetwork)
        val unmetered = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val fixture = BuildConfig.DEBUG && testProvider != null
        // Reserve the second slot for a manual request only.
        return songLimit(if (largeMode) 2 else requested, unmetered || fixture)
    }

    private fun claim(active: List<Transfer>): Transfer? = db.runInTransaction<Transfer?> {
        if (stop.get()) return@runInTransaction null
        val prioritizeManual = largeMode || recovery.onImportBreak()
        val next = when {
            prioritizeManual && active.isEmpty() -> dao.nextManual() ?: dao.next()
            prioritizeManual -> dao.nextManual()
            active.isEmpty() -> dao.next()
            else -> dao.nextSong(requireNotNull(active.first().batch), active.map { it.id })
        }
        next?.also { dao.status(it.id, "Running") }
    }

    private suspend fun runJob(job: Transfer) {
        val importing = job.batch != null && !job.video
        fun current(): Transfer {
            val row = dao.job(job.id)
            if (stop.get() || row?.state != "Running") throw Failure(Problem.INTERRUPTED)
            return row
        }
        fun waiting(message: String?) {
            val previous = importWaits.value[job.id]
            if (previous == message) return
            importWaits.update { if (message == null) it - job.id else it + (job.id to message) }
            if (message != null) {
                transferProgress.update { it - job.id }
                if (previous == null) getSystemService(NotificationManager::class.java).notify(42,
                    notice(when {
                        message.startsWith("Server") -> "Server cooldown · downloads will resume automatically"
                        message.startsWith("Batch") -> "Batch break · import will resume automatically"
                        message.startsWith("Next") -> "Preparing the next import"
                        else -> message
                    }))
            }
        }
        var paced = false
        try {
            recovery.run(networkWait = {
                current()
                if (!importing) return@run null
                val prefs = settings.data.first()
                paced = prefs[largeImportKey] == true
                // On single-slot networks release a waiting job to let a manual
                // request go first. Never interrupt a transfer already in progress.
                if ((paced || recovery.onImportBreak()) && importWaits.value.containsKey(job.id) && recovery.remaining() == 0L &&
                    dao.nextManual() != null) {
                    db.runInTransaction {
                        if (dao.job(job.id)?.state == "Running" && dao.nextManual() != null) {
                            dao.status(job.id, "Queued")
                        }
                    }
                    current()
                }
                if (job.root != prefs[folderKey]) throw Failure(Problem.FOLDER)
                val manager = getSystemService(ConnectivityManager::class.java)
                val caps = manager.getNetworkCapabilities(manager.activeNetwork)
                when {
                    prefs[wifiKey] == true && caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true ->
                        "Waiting for Wi-Fi · import will resume automatically"
                    BuildConfig.DEBUG && testProvider != null -> null
                    caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true ||
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) ->
                        "Waiting for internet · import will resume automatically"
                    else -> null
                }
            }, waiting = ::waiting, large = { paced }, manual = !importing, saveCooldown = { delay ->
                val wall = System.currentTimeMillis()
                val until = wall + minOf(delay, Long.MAX_VALUE - wall)
                settings.edit { it[cooldownKey] = maxOf(it[cooldownKey] ?: 0L, until) }
            }) {
                // Reload the match saved by a previous attempt. Never repeat a
                // search that succeeded or use the stale Queued snapshot.
                download(current())
            }
        } catch (e: Exception) {
            val failure = classify(e, Problem.INTERNAL)
            db.runInTransaction {
                if (dao.job(job.id)?.state == "Running") {
                    val blocked = failure in setOf(Problem.FOLDER, Problem.VERIFICATION, Problem.SPACE) ||
                        (importing && failure == Problem.LIMIT)
                    val pause = blocked || failure == Problem.INTERRUPTED ||
                        (!importing && failure in setOf(Problem.NETWORK, Problem.LIMIT))
                    dao.status(job.id, if (pause) "Paused" else "Failed", failure.label)
                    if (blocked) {
                        dao.pauseAll(failure.label)
                        if (failure == Problem.VERIFICATION) dao.pauseForVerification(failure.label)
                        else job.batch?.let { dao.pauseBatch(it, failure.label) }
                    }
                }
            }
        } finally {
            waiting(null)
            transferProgress.update { it - job.id }
        }
    }

    private suspend fun download(job: Transfer) = coroutineScope {
        val provider = mediaProvider()
        val prefs = settings.data.first()
        if (job.root != prefs[folderKey]) throw Failure(Problem.FOLDER)
        val wifi = prefs[wifiKey] == true
        val manager = getSystemService(ConnectivityManager::class.java)
        val work = coroutineContextJob()
        var last = 0L
        fun check(force: Boolean = false) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (stop.get() || !work.isActive) throw Failure(Problem.INTERRUPTED)
            if (!force && now - last < 300) return
            last = now
            if (dao.job(job.id)?.state != "Running") throw Failure(Problem.INTERRUPTED)
            if (wifi && manager.getNetworkCapabilities(manager.activeNetwork)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) throw Failure(Problem.NETWORK)
        }
        check(true)
        val previous = job.target?.let { dao.track(it) }
        val large = job.batch != null && !job.video && prefs[largeImportKey] == true
        var results: List<Hit>? = null
        fun search(phrase: String): List<Hit> {
            check(true)
            return results ?: during(Problem.SEARCH) {
                timed("search") { provider.search(phrase) }
            }.also { results = it }
        }
        val id = job.youtube ?: run {
            val phrase = requireNotNull(previous?.query)
            val cached = if (large) synchronized(matches) { matches[phrase] } else null
            cached ?: search(phrase).firstOrNull()?.id?.also { match -> if (large) synchronized(matches) { matches[phrase] = match } }
        }
            ?: throw Failure(Problem.NO_RESULT)
        db.runInTransaction {
            check(true)
            if (job.youtube == null) dao.resolved(job.id, id)
        }
        var duration = 0L
        suspend fun save(match: String) {
            if (previous != null && (large || previous.source?.startsWith(YT_ALBUM) == true) && previous.asset == null &&
                library.reuseAudio(job, match, previous, ::check)) return
            saveMatch(job, previous, match, provider, ::check) { duration = it }
        }
        try {
            save(id)
        } catch (e: Failure) {
            if (!canTryAnother(e.problem) || job.video || job.batch == null || previous?.query == null ||
                previous.asset != null || prefs[alternativeKey] != true || previous.id in prefs[manualMatchKey].orEmpty()) throw e
            val alternative = alternativeFor(previous, id, search(previous.query), duration) ?: throw e
            // The original match stays on disk until the alternative commits.
            check(true)
            save(alternative.id)
            if (large) synchronized(matches) { matches[previous.query] = alternative.id }
        }
    }

    private suspend fun saveMatch(job: Transfer, previous: Track?, id: String, provider: Provider,
                                  check: (Boolean) -> Unit, duration: (Long) -> Unit) = coroutineScope {
        val scratch = File(cacheDir, job.id).apply { mkdirs() }
        val audio = File(scratch, "a.mp4")
        val video = File(scratch, "v.mp4")
        val output = File(scratch, "ready.mp4")
        var percent = -1
        var shown = 0L
        fun resolve(): Sources {
            check(true)
            return during(Problem.EXTRACT) {
                timed("resolve") { if (job.video) provider.resolve(id) else provider.resolveAudio(id) }
            }
        }
        fun progress(n: Int) {
            check(false)
            val now = android.os.SystemClock.elapsedRealtime()
            if (n == percent || (now - shown < 300 && phase(n) == phase(percent))) return
            shown = now
            percent = n
            transferProgress.update { it + (job.id to n) }
            val lastUpdate = lastNotice.get()
            if (now - lastUpdate >= 1000 && lastNotice.compareAndSet(lastUpdate, now)) {
                val active = transferProgress.value.size
                val message = if (active > 1) "Importing $active songs" else "${phase(n)} · $n%"
                getSystemService(NotificationManager::class.java).notify(42, notice(message))
            }
        }
        try {
            var sources = resolve()
            duration(sources.hit.seconds)
            check(true)
            // Fetch the optional cover alongside the media. Keep it in memory until
            // preparation succeeds, so a retry doesn't fetch or store another copy.
            val artwork = sources.hit.image?.let { url ->
                async {
                    timed("artwork") { optionalArtwork { Youtube.image(url) } }
                }
            }
            var choice = 0
            var refreshed = false
            while (true) {
                try {
                    val combined = sources.combined.firstOrNull()
                    val stream = if (job.video) null else {
                        sources.audioChoices().getOrNull(choice) ?: throw Failure(Problem.AUDIO_FORMAT)
                    }
                    val webm = stream?.kind == AudioKind.WEBM
                    progress(1)
                    val prepared = if (job.video && combined != null) {
                        during(Problem.NETWORK) {
                            provider.transfer(combined, output) { progress(1 + it * 73 / 100) }
                        }
                        output
                    } else {
                        during(Problem.NETWORK) {
                            provider.transfer(stream?.url ?: sources.audio.firstOrNull() ?: throw Failure(Problem.FORMAT), audio) {
                                progress(1 + if (job.video) it * 18 / 100 else it * 73 / 100)
                            }
                        }
                        if (job.video) {
                            check(true)
                            during(Problem.NETWORK) {
                                provider.transfer(sources.picture.firstOrNull() ?: throw Failure(Problem.FORMAT), video) {
                                    progress(19 + it * 55 / 100)
                                }
                            }
                        }
                        check(true)
                        progress(75)
                        if (webm || (stream?.kind == AudioKind.AAC && timed("probe", audio) { Containers.canCopyAudio(audio) })) audio
                        else {
                            if (scratch.usableSpace < audio.length() + video.length() + 8388608L) throw Failure(Problem.SPACE)
                            during(Problem.PREPARE) {
                                timed("mux", output) {
                                    Containers.mux(audio, video.takeIf { job.video }, output) { progress(75 + it / 10) }
                                }
                            }
                            output
                        }
                    }
                    check(true)
                    progress(85)
                    val hit = sources.hit
                    val art = artwork?.await()?.let {
                        check(true)
                        timed("cover") { optionalArtwork { library.art(it.inputStream()) } }
                    }
                    val track = previous?.copy(art = art ?: previous.art)
                        ?: Track(video = job.video, title = hit.title, artist = hit.artist, art = art)
                    val (ext, mime) = when {
                        job.video -> "mp4" to "video/mp4"
                        webm -> "webm" to "audio/webm"
                        else -> "m4a" to "audio/mp4"
                    }
                    try {
                        during(Problem.SAVE) {
                            library.publish(job.root, prepared, track, ext, mime,
                                job.copy(youtube = id), ::progress, check)
                        }
                    } catch (e: Exception) {
                        if (art != null && dao.job(job.id)?.state != "Completed") File(filesDir, art).delete()
                        throw e
                    }
                    return@coroutineScope
                } catch (e: Failure) {
                    // Refresh once for a failed transfer. Try each remaining
                    // encoding once. Never replay a storage or verification error.
                    val refresh = !refreshed && percent in 1..74 &&
                        e.problem in setOf(Problem.UNAVAILABLE, Problem.REFUSED, Problem.NETWORK)
                    val fallback = !job.video && choice + 1 < sources.audioChoices().size && canTryAnother(e.problem)
                    if (!refresh && !fallback) {
                        if (!job.video && e.problem == Problem.FORMAT) throw Failure(Problem.AUDIO_FORMAT)
                        throw e
                    }
                    check(true)
                    progress(0)
                    if (refresh) {
                        refreshed = true
                        sources = resolve()
                        choice = 0
                    } else choice++
                }
            }
        } finally {
            audio.delete()
            video.delete()
            output.delete()
            scratch.delete()
        }
    }
    private suspend fun coroutineContextJob() = currentCoroutineContext().job
    override fun onTimeout(startId: Int, fgsType: Int) {
        stop.set(true)
        stopSelf()
    }
    override fun onDestroy() {
        stop.set(true)
        scope.cancel()
        super.onDestroy()
    }
}
