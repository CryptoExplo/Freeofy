// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import android.content.ComponentName
import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import kotlinx.coroutines.*

fun Track.media(file: Asset) = MediaItem.Builder().setMediaId(id)
    .setUri(file.uri.toUri()).setMediaMetadata(MediaMetadata.Builder()
        .setTitle(name).setArtist(by).setAlbumTitle(album)
        .setMediaType(if (video) MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_MUSIC)
        .build()).build()

class PlaybackService : MediaSessionService() {
    private lateinit var session: MediaSession
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dao by lazy { Store.get(this).catalog() }
    private var restored = false
    private val writes = Dispatchers.IO.limitedParallelism(1)

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setHandleAudioBecomingNoisy(true)
        }
        session = MediaSession.Builder(this, player).build()
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (restored && events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) save(player)
            }
        })
        scope.launch {
            val (saved, queue) = withContext(Dispatchers.IO) {
                val saved = dao.playback()
                val queue = saved?.queue?.split(',').orEmpty().mapIndexedNotNull { index, id ->
                    val track = dao.track(id) ?: return@mapIndexedNotNull null
                    val asset = track.asset?.let(dao::asset)?.takeIf { it.present } ?: return@mapIndexedNotNull null
                    index to track.media(asset)
                }
                saved to queue
            }
            if (saved != null && queue.isNotEmpty() && player.mediaItemCount == 0) {
                val selected = queue.indexOfFirst { it.first == saved.current }
                player.setMediaItems(queue.map { it.second }, selected.coerceAtLeast(0),
                    if (selected >= 0) saved.position else 0L)
                player.repeatMode = saved.repeat
                player.shuffleModeEnabled = saved.shuffle
                player.prepare()
            }
            restored = true
            while (isActive) {
                delay(3000)
                if (player.isPlaying) save(player)
            }
        }
    }

    private fun save(player: Player) {
        val state = Playback(queue = (0 until player.mediaItemCount).joinToString(",") { player.getMediaItemAt(it).mediaId },
            current = player.currentMediaItemIndex, position = player.currentPosition.coerceAtLeast(0),
            repeat = player.repeatMode, shuffle = player.shuffleModeEnabled)
        scope.launch(writes) { dao.put(state) }
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session
    override fun onDestroy() {
        scope.cancel()
        session.player.release()
        session.release()
        super.onDestroy()
    }
}

fun Context.token() = SessionToken(this, ComponentName(this, PlaybackService::class.java))
