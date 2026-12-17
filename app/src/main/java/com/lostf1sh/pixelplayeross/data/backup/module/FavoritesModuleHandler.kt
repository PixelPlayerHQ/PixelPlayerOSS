package com.lostf1sh.pixelplayeross.data.backup.module

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import com.lostf1sh.pixelplayeross.data.backup.model.BackupSection
import com.lostf1sh.pixelplayeross.data.database.FavoritesDao
import com.lostf1sh.pixelplayeross.data.database.FavoritesEntity
import com.lostf1sh.pixelplayeross.di.BackupGson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One backed-up favorite. [metadata] lets restore match the song on another device, where the
 * MediaStore [songId] means nothing (see [BackupSongResolver]); backups made before metadata was
 * added simply don't have the field.
 */
private data class FavoriteBackupEntry(
    @SerializedName(value = "songId", alternate = ["song_id"])
    val songId: Long,
    @SerializedName(value = "isFavorite", alternate = ["is_favorite"])
    val isFavorite: Boolean = true,
    @SerializedName(value = "timestamp", alternate = ["addedAt", "added_at"])
    val timestamp: Long = System.currentTimeMillis(),
    val metadata: BackupSongMetadata? = null
)

@Singleton
class FavoritesModuleHandler @Inject constructor(
    private val favoritesDao: FavoritesDao,
    private val songResolver: BackupSongResolver,
    @BackupGson private val gson: Gson
) : BackupModuleHandler {

    override val section = BackupSection.FAVORITES

    override suspend fun export(): String = withContext(Dispatchers.IO) {
        val favorites = favoritesDao.getAllFavoritesOnce()
        val metadata = songResolver.metadataFor(favorites.map { it.songId.toString() })
        gson.toJson(
            favorites.map { favorite ->
                FavoriteBackupEntry(
                    songId = favorite.songId,
                    isFavorite = favorite.isFavorite,
                    timestamp = favorite.timestamp,
                    metadata = metadata[favorite.songId.toString()]
                )
            }
        )
    }

    override suspend fun countEntries(): Int = withContext(Dispatchers.IO) {
        favoritesDao.getAllFavoritesOnce().size
    }

    override suspend fun snapshot(): String = export()

    override suspend fun restore(payload: String) = withContext(Dispatchers.IO) {
        val type = TypeToken.getParameterized(List::class.java, FavoriteBackupEntry::class.java).type
        val entries: List<FavoriteBackupEntry> = gson.fromJson(payload, type) ?: emptyList()
        val library = songResolver.library()
        // Resolve every entry against the current library. Unresolved entries are dropped:
        // keeping their backup id could mark a different song as favorite, since MediaStore
        // ids differ between devices and get reused. Legacy entries without metadata only
        // resolve when the id still exists locally (same-device restore).
        val favorites = entries.mapNotNull { entry ->
            val resolvedId = library.resolve(entry.songId.toString(), entry.metadata)
                ?.toLongOrNull() ?: return@mapNotNull null
            FavoritesEntity(
                songId = resolvedId,
                isFavorite = entry.isFavorite,
                timestamp = entry.timestamp
            )
        }.distinctBy { it.songId }
        // Restoring before the library has been scanned resolves nothing; replacing then
        // would wipe the existing favorites for no gain, so keep them instead.
        if (entries.isNotEmpty() && favorites.isEmpty()) return@withContext
        favoritesDao.replaceAll(favorites)
    }

    override suspend fun rollback(snapshot: String) = restore(snapshot)
}
