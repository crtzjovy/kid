package com.vyrel.app

import android.app.Application
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer

class VyrelApp : Application() {
    lateinit var store: Store
    lateinit var exo: ExoPlayer
    lateinit var player: PlayerManager
    lateinit var downloads: DownloadManager
    lateinit var listen: ListenManager
    lateinit var images: ArtistImages
    lateinit var lyricsAuto: LyricsAuto

    override fun onCreate() {
        super.onCreate()
        I = this
        Prefs.init(this)
        store = Store(this)
        exo = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        player = PlayerManager(this, store, exo)
        downloads = DownloadManager(store)
        listen = ListenManager(this, store)
        images = ArtistImages(store)
        lyricsAuto = LyricsAuto()
    }

    companion object {
        lateinit var I: VyrelApp
            private set
    }
}
