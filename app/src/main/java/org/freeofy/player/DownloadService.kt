// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import android.app.*
import android.content.*
import android.net.*
import android.os.IBinder
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

fun Context.startTransfers() {
    startForegroundService(Intent(this, DownloadService::class.java))
}

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db by lazy { Store.get(this) }
    private val dao by lazy { db.catalog() }
    private val library by lazy { Library(this) }
    private var worker: Job? = null
    private var lastStart = 0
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
        if (worker?.isActive != true) {
            worker = scope.launch {
                library.recover()
                while (isActive && !stop.get()) {
                    val job = db.runInTransaction<Transfer?> {
                        dao.next()?.also { dao.status(it.id, "Running") }
                    }
                    if (job == null) {
                        val observed = lastStart
                        if (dao.next() != null) continue
                        if (withContext(Dispatchers.Main) {
                                if (lastStart != observed) false else {
                                    worker = null
                                    stopSelfResult(observed)
                                }
                            }) break
                        continue
                    }
                    try {
                        download(job)
                    } catch (e: Exception) {
                        val failure = classify(e)
                        db.runInTransaction {
                            if (dao.job(job.id)?.state == "Running") {
                                val pause = failure in setOf(Problem.FOLDER, Problem.LIMIT, Problem.SPACE,
                                    Problem.NETWORK, Problem.INTERRUPTED)
                                dao.status(job.id, if (pause) "Paused" else "Failed", failure.label)
                                if (pause) dao.pauseAll(failure.label)
                            }
                        }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun download(job: Transfer) {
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
        val id = job.youtube ?: Youtube.search(requireNotNull(previous?.query)).firstOrNull()?.id
            ?: throw Failure(Problem.NO_RESULT)
        db.runInTransaction {
            check(true)
            dao.put(job.copy(youtube = id, state = "Running"))
        }
        val scratch = File(cacheDir, job.id).apply { mkdirs() }
        val audio = File(scratch, "a.mp4")
        val video = File(scratch, "v.mp4")
        val output = File(scratch, "ready.mp4")
        var percent = -1
        fun progress(n: Int) {
            check()
            if (n != percent) {
                percent = n
                dao.progress(job.id, n)
                getSystemService(NotificationManager::class.java).notify(42, notice("Saving media · $n%"))
            }
        }
        try {
            var sources = Youtube.resolve(id)
            repeat(2) { attempt ->
                try {
                    val combined = sources.combined.firstOrNull()
                    val aac = sources.audio.firstOrNull()
                    if (job.video && combined != null) {
                        Youtube.transfer(combined, output) { progress(it * 9 / 10) }
                    } else {
                        Youtube.transfer(aac ?: combined ?: throw Failure(Problem.FORMAT), audio) {
                            progress(if (job.video) it / 4 else it * 9 / 10)
                        }
                        if (job.video) {
                            Youtube.transfer(sources.picture.firstOrNull() ?: throw Failure(Problem.FORMAT), video) {
                                progress(25 + it * 65 / 100)
                            }
                        }
                        Containers.mux(audio, video.takeIf { job.video }, output) { check() }
                    }
                    check(true)
                    val hit = sources.hit
                    val art = hit.image?.let { runCatching { library.art(Youtube.image(it).inputStream()) }.getOrNull() }
                    val track = Track(id = previous?.id ?: uuid(), title = hit.title, artist = hit.artist,
                        video = job.video, source = previous?.source, query = previous?.query, art = art)
                    val ext = if (job.video) "mp4" else "m4a"
                    library.publish(job.root, output, track, ext, if (job.video) "video/mp4" else "audio/mp4",
                        job.copy(youtube = id)) { check(true) }
                    return
                } catch (e: Failure) {
                    if (attempt > 0 || e.problem != Problem.UNAVAILABLE) throw e
                    delay(1500)
                    check(true)
                    sources = Youtube.resolve(id)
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
