package com.lostf1sh.pixelplayeross.presentation.screens

import com.lostf1sh.pixelplayeross.data.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class PlaylistSearchFilterTest {

    private val entries = listOf(
        song("1", "Canción del Mar", artist = "José Feliciano", album = "Raíces"),
        song("2", "Blue Sky", artist = "The Band", album = "Horizons"),
        song("1", "Canción del Mar", artist = "José Feliciano", album = "Raíces"),
        song("3", "Night Drive", artist = "Marina", album = "Blue")
    ).withIndex().toList()

    @Test
    fun `blank query returns the same entries`() {
        assertSame(entries, filterPlaylistEntries(entries, "  "))
    }

    @Test
    fun `matches title ignoring case and diacritics`() {
        val result = filterPlaylistEntries(entries, "CANCION")
        assertEquals(listOf(0, 2), result.map { it.index })
    }

    @Test
    fun `matches artist and album ignoring diacritics`() {
        assertEquals(listOf(0, 2), filterPlaylistEntries(entries, "jose").map { it.index })
        assertEquals(listOf(0, 2), filterPlaylistEntries(entries, "raices").map { it.index })
    }

    @Test
    fun `every token must match, across fields`() {
        assertEquals(listOf(3), filterPlaylistEntries(entries, "marina blue").map { it.index })
        assertEquals(emptyList<Int>(), filterPlaylistEntries(entries, "marina horizons").map { it.index })
    }

    @Test
    fun `duplicates keep occurrence identity and order`() {
        val result = filterPlaylistEntries(entries, "mar")
        assertEquals(listOf(0, 2, 3), result.map { it.index })
        assertEquals(listOf("1", "1", "3"), result.map { it.value.id })
    }

    private fun song(
        id: String,
        title: String,
        artist: String,
        album: String
    ) = Song(
        id = id,
        title = title,
        artist = artist,
        artistId = 1L,
        album = album,
        albumId = 1L,
        path = "/storage/emulated/0/Music/$id.mp3",
        contentUriString = "content://media/external/audio/media/$id",
        albumArtUriString = null,
        duration = 180_000L,
        mimeType = "audio/mpeg",
        bitrate = 320_000,
        sampleRate = 44_100
    )
}
