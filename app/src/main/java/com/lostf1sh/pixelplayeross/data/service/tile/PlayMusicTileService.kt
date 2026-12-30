package com.lostf1sh.pixelplayeross.data.service.tile

import android.content.ComponentName
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.lostf1sh.pixelplayeross.data.service.MusicService
import timber.log.Timber

/**
 * Quick Settings tile that plays music right away, without opening the app.
 * Tapping it while music is playing pauses it. What it plays is chosen in
 * Settings > Playback > Quick Settings tile (last queue, shuffle all, or a playlist).
 */
class PlayMusicTileService : TileService() {

    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        val serviceIntent = Intent().apply {
            component = ComponentName(this@PlayMusicTileService, MusicService::class.java)
            action = MusicService.ACTION_QS_TILE_PLAY
            // Android 15+ ignores audio focus requests from apps that are not on screen
            // and not running a foreground service, so always start as one.
            putExtra(MusicService.EXTRA_FORCE_FOREGROUND_ON_START, true)
        }
        MusicService.markPendingTemporaryForegroundStart()
        try {
            startForegroundService(serviceIntent)
        } catch (throwable: Throwable) {
            MusicService.unmarkPendingTemporaryForegroundStart()
            Timber.tag("PlayMusicTile").w(throwable, "Could not start playback from tile")
        }
    }
}
