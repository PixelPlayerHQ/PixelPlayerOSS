package com.lostf1sh.pixelplayeross.data.backup.module

import com.google.gson.GsonBuilder
import com.lostf1sh.pixelplayeross.data.database.FavoritesDao
import com.lostf1sh.pixelplayeross.data.database.FavoritesEntity
import com.lostf1sh.pixelplayeross.data.database.MusicDao
import com.lostf1sh.pixelplayeross.data.database.SongSummary
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FavoritesModuleHandlerTest {

    private val favoritesDao: FavoritesDao = mockk(relaxed = true)
    private val musicDao: MusicDao = mockk(relaxed = true)
    private val handler = FavoritesModuleHandler(
        favoritesDao = favoritesDao,
        songResolver = BackupSongResolver(musicDao),
        gson = GsonBuilder().serializeNulls().create()
    )

    private fun summary(id: Long, title: String, artist: String = "Artist", album: String = "Album") =
        SongSummary(id, title, artist, album, 200_000)

    @Test
    fun `export uses stable canonical field names and includes song metadata`() = runTest {
        coEvery { favoritesDao.getAllFavoritesOnce() } returns listOf(
            FavoritesEntity(
                songId = 123L,
                isFavorite = true,
                timestamp = 1_700_000_000_000L
            )
        )
        coEvery { musicDao.getAllLocalSongSummaries() } returns listOf(summary(123L, "Song"))

        val payload = handler.export()

        assertTrue(payload.contains("\"songId\""))
        assertTrue(payload.contains("\"isFavorite\""))
        assertTrue(payload.contains("\"timestamp\""))
        assertTrue(payload.contains("\"metadata\""))
        assertTrue(payload.contains("\"title\":\"Song\""))
        assertFalse(payload.contains("\"song_id\""))
    }

    @Test
    fun `restore resolves favorite from another device by metadata`() = runTest {
        // The backup was made where the song had id 123; here it is id 999.
        coEvery { musicDao.getAllLocalSongSummaries() } returns listOf(summary(999L, "Song"))
        val payload = """
            [
              {"songId": 123, "isFavorite": true, "timestamp": 1700000000000,
               "metadata": {"title": "Song", "artist": "Artist", "album": "Album", "duration": 200000}}
            ]
        """.trimIndent()

        handler.restore(payload)

        coVerify(exactly = 1) {
            favoritesDao.replaceAll(
                listOf(FavoritesEntity(songId = 999L, isFavorite = true, timestamp = 1_700_000_000_000L))
            )
        }
    }

    @Test
    fun `restore keeps existing favorites when none of the entries resolve`() = runTest {
        coEvery { musicDao.getAllLocalSongSummaries() } returns listOf(summary(999L, "Other"))
        val payload = """
            [
              {"songId": 123, "isFavorite": true, "timestamp": 1700000000000,
               "metadata": {"title": "Song", "artist": "Artist", "album": "Album", "duration": 200000}}
            ]
        """.trimIndent()

        handler.restore(payload)

        coVerify(exactly = 0) { favoritesDao.replaceAll(any()) }
    }

    @Test
    fun `restore does not keep a reused id that now names a different song`() = runTest {
        // Id 123 exists here but is a different song; the metadata match is id 999.
        coEvery { musicDao.getAllLocalSongSummaries() } returns listOf(
            summary(123L, "Different"),
            summary(999L, "Song")
        )
        val payload = """
            [
              {"songId": 123, "isFavorite": true, "timestamp": 1700000000000,
               "metadata": {"title": "Song", "artist": "Artist", "album": "Album", "duration": 200000}}
            ]
        """.trimIndent()

        handler.restore(payload)

        coVerify(exactly = 1) {
            favoritesDao.replaceAll(
                listOf(FavoritesEntity(songId = 999L, isFavorite = true, timestamp = 1_700_000_000_000L))
            )
        }
    }

    @Test
    fun `restore accepts legacy snake case payload when the song exists locally`() = runTest {
        coEvery { musicDao.getAllLocalSongSummaries() } returns listOf(summary(123L, "Song"))
        val payload = """
            [
              {"song_id": 123, "is_favorite": true, "added_at": 1700000000000}
            ]
        """.trimIndent()

        handler.restore(payload)

        coVerify(exactly = 1) {
            favoritesDao.replaceAll(
                listOf(
                    FavoritesEntity(
                        songId = 123L,
                        isFavorite = true,
                        timestamp = 1_700_000_000_000L
                    )
                )
            )
        }
    }

    @Test
    fun `restore drops legacy entries whose id does not exist locally`() = runTest {
        coEvery { musicDao.getAllLocalSongSummaries() } returns emptyList()
        val payload = """
            [
              {"song_id": 123, "is_favorite": true, "added_at": 1700000000000}
            ]
        """.trimIndent()

        handler.restore(payload)

        coVerify(exactly = 0) { favoritesDao.replaceAll(any()) }
    }
}
