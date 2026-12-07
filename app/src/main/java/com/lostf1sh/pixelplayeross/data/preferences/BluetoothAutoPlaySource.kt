package com.lostf1sh.pixelplayeross.data.preferences

/**
 * What "Bluetooth auto play" starts when a Bluetooth audio device connects.
 * Stored as a single string in DataStore: [LAST_QUEUE], [SHUFFLE_ALL] or `playlist:<id>`.
 */
object BluetoothAutoPlaySource {
    const val LAST_QUEUE = "last"
    const val SHUFFLE_ALL = "shuffle_all"
    const val PLAYLIST_PREFIX = "playlist:"

    fun playlist(playlistId: String): String = PLAYLIST_PREFIX + playlistId

    fun playlistIdOrNull(source: String): String? =
        source.takeIf { it.startsWith(PLAYLIST_PREFIX) }?.removePrefix(PLAYLIST_PREFIX)?.takeIf { it.isNotBlank() }
}
