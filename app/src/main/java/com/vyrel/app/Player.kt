package com.vyrel.app

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PlayerManager(private val app: Application, private val store: Store, val exo: ExoPlayer) {
    var current by mutableStateOf<Track?>(null)
        private set
    var queue by mutableStateOf<List<Track>>(emptyList())
        private set
    var qIndex by mutableIntStateOf(0)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    // Playback position lives in its own state so only the mini bar, now playing and lyrics redraw 4x per second.
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationSec by mutableDoubleStateOf(0.0)
        private set
    var shuffle by mutableStateOf(false)
    var repeatAll by mutableStateOf(false)
    var showNowPlaying by mutableStateOf(false)
    var message by mutableStateOf("")
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var controllerStarted = false

    val positionSec: Double get() = positionMs / 1000.0

    init {
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && current != null) trackEnded()
                if (state == Player.STATE_READY) syncDuration()
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (current != null) isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                val t = current
                message = "\"${t?.title ?: "This song"}\" could not be played."
                if (queue.size > 1 && qIndex + 1 < queue.size) { qIndex += 1; startCurrent() } else isPlaying = false
            }
        })
        scope.launch {
            while (true) {
                delay(250)
                if (current != null && exo.currentMediaItem != null) {
                    positionMs = exo.currentPosition.coerceAtLeast(0L)
                    syncDuration()
                    val playing = exo.isPlaying || (exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING)
                    if (playing != isPlaying) isPlaying = playing
                }
            }
        }
    }

    private fun syncDuration() {
        val d = exo.duration
        if (d > 0 && d != androidx.media3.common.C.TIME_UNSET) {
            val s = d / 1000.0
            if (Math.abs(s - durationSec) > 0.5) durationSec = s
        }
    }

    // Connecting a controller starts the media service, which shows the lock-screen / notification controls.
    private fun ensureService() {
        if (controllerStarted) return
        controllerStarted = true
        try {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            MediaController.Builder(app, token).buildAsync()
        } catch (e: Exception) {
            controllerStarted = false
        }
    }

    fun play(tracks: List<Track>, startAt: Int) {
        if (tracks.isEmpty() || startAt < 0 || startAt >= tracks.size) return
        queue = tracks
        qIndex = startAt
        startCurrent()
    }

    fun playPreview(title: String, artist: String, url: String, duration: Int = 30) {
        val t = Track(id = -1, title = title, artist = artist, durationSec = duration, remoteURL = url)
        queue = listOf(t)
        qIndex = 0
        startCurrent()
    }

    private fun resolveUri(t: Track): Uri? {
        if (t.remoteURL.isNotEmpty()) return Uri.parse(t.remoteURL)
        if (t.fileName.isNotEmpty()) return store.fileFor(t)?.let { Uri.fromFile(it) }
        if (t.mediaID.isNotEmpty()) return Importer.mediaStoreUri(t.mediaID)
        return null
    }

    private fun startCurrent() {
        if (qIndex < 0 || qIndex >= queue.size) return
        val t = queue[qIndex]
        val uri = resolveUri(t)
        if (uri == null) {
            message = "\"${t.title}\" cannot be found any more (the file was removed or is not on this phone)."
            if (queue.size > 1 && qIndex + 1 < queue.size) { qIndex += 1; startCurrent() } else isPlaying = false
            return
        }
        message = ""
        ensureService()
        current = t
        positionMs = 0
        durationSec = t.durationSec.toDouble()
        val item = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(t.title)
                    .setArtist(store.displayArtist(t))
                    .setAlbumTitle(t.album.ifEmpty { null })
                    .build()
            )
            .build()
        exo.setMediaItem(item)
        exo.prepare()
        exo.play()
        isPlaying = true
        if (t.id > 0) store.incPlays(t.id)
        requestLyricsIfNeeded(t)
    }

    private fun trackEnded() {
        if (queue.size == 1 && !repeatAll) {
            isPlaying = false
            positionMs = 0
            exo.pause()
            exo.seekTo(0)
            return
        }
        next(true)
    }

    fun toggle() {
        if (current == null) return
        if (isPlaying) pause() else resume()
    }

    fun pause() {
        exo.pause()
        isPlaying = false
    }

    fun resume() {
        if (current == null) return
        if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0)
        exo.play()
        isPlaying = true
    }

    fun next(auto: Boolean = false) {
        if (queue.isEmpty()) return
        if (shuffle && queue.size > 1) {
            var n = qIndex
            while (n == qIndex) n = queue.indices.random()
            qIndex = n
        } else if (qIndex + 1 < queue.size) {
            qIndex += 1
        } else if (repeatAll) {
            qIndex = 0
        } else if (auto) {
            isPlaying = false
            exo.pause()
            return
        } else {
            return
        }
        startCurrent()
    }

    fun previous() {
        if (queue.isEmpty()) return
        if (positionSec > 3) { seek(0.0); return }
        if (qIndex > 0) qIndex -= 1 else if (repeatAll) qIndex = queue.size - 1 else { seek(0.0); return }
        startCurrent()
    }

    fun seek(seconds: Double) {
        val t = maxOf(0.0, seconds)
        exo.seekTo((t * 1000).toLong())
        positionMs = (t * 1000).toLong()
    }

    fun jump(i: Int) {
        if (i < 0 || i >= queue.size) return
        qIndex = i
        startCurrent()
    }

    fun stop() {
        exo.stop()
        exo.clearMediaItems()
        current = null
        queue = emptyList()
        isPlaying = false
        positionMs = 0
        durationSec = 0.0
    }

    fun playNext(t: Track) {
        if (queue.isEmpty() || current == null) { play(listOf(t), 0); return }
        val q = queue.toMutableList()
        q.add(minOf(qIndex + 1, q.size), t)
        queue = q
    }

    fun addToQueue(t: Track) {
        if (queue.isEmpty() || current == null) { play(listOf(t), 0); return }
        queue = queue + t
    }

    fun forget(id: Int) {
        if (current?.id == id) stop() else queue = queue.filter { it.id != id }
    }

    private fun requestLyricsIfNeeded(t: Track) {
        if (t.id <= 0 || t.lyrics.isNotEmpty() || t.lyricsTried) return
        val id = t.id
        scope.launch {
            val text = LyricsService.fetchOnline(t.artist, t.title, t.durationSec, true)
            if (text.isEmpty()) store.markLyricsTried(id) else store.saveAutoLyrics(id, text)
        }
    }

    val currentIsVideo: Boolean get() = current?.isVideo ?: false
}

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val app = VyrelApp.I
        // Next / previous from the notification and lock screen go through Vyrel's own queue.
        val wrapped = object : ForwardingPlayer(app.exo) {
            override fun getAvailableCommands(): Player.Commands =
                super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .build()

            override fun isCommandAvailable(command: Int): Boolean =
                command == Player.COMMAND_SEEK_TO_NEXT || command == Player.COMMAND_SEEK_TO_PREVIOUS || super.isCommandAvailable(command)

            override fun hasNextMediaItem(): Boolean = true
            override fun hasPreviousMediaItem(): Boolean = true
            override fun seekToNext() { VyrelApp.I.player.next() }
            override fun seekToPrevious() { VyrelApp.I.player.previous() }
            override fun seekToNextMediaItem() { VyrelApp.I.player.next() }
            override fun seekToPreviousMediaItem() { VyrelApp.I.player.previous() }
        }
        session = MediaSession.Builder(this, wrapped).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        val p = VyrelApp.I.exo
        if (!p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }
}
