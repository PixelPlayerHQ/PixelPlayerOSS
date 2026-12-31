package com.lostf1sh.pixelplayeross.data.worker

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import com.lostf1sh.pixelplayeross.data.database.LocalSongPath
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * MediaStore is a cache, and a cache can be wrong in both directions.
 *
 * - It keeps rows for files that were moved or deleted while nothing told the system scanner
 *   about it, so the library keeps a ghost song whose file is gone.
 * - It misses files that were copied or moved in without the scanner being notified, so a whole
 *   new folder never shows up no matter how often the user refreshes.
 *
 * Re-reading MediaStore cannot fix either case, because the wrong data is inside MediaStore. The
 * system scanner can: a path whose file is gone loses its stale row, and a folder handed to the
 * scanner is scanned recursively, which indexes every file inside it (a folder scan is the only
 * way to find a file MediaStore has never heard of, so the app does not need to walk the disk
 * itself, which scoped storage would deny anyway).
 *
 * This class is the Android-facing part: which volumes are mounted, whether the media provider can
 * still open a song, and asking the scanner to look at paths or folders. What counts as a ghost is
 * a pure function below so it can be unit tested.
 */
@Singleton
class LocalDiskReconciler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /**
     * Storage volumes whose state can be trusted: a path on an unmounted volume looks exactly
     * like a deleted file, so it must never be treated as gone.
     */
    fun mountedVolumeRoots(): List<MountedVolumeRoot> {
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val volumes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && storageManager != null) {
            runCatching {
                storageManager.storageVolumes.mapNotNull { volume ->
                    val directory = volume.directory?.absolutePath ?: return@mapNotNull null
                    MountedVolumeRoot(
                        root = directory,
                        mounted = volume.state == Environment.MEDIA_MOUNTED
                    )
                }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        if (volumes.isNotEmpty()) return volumes
        // No volume list available (older releases or a failed query): fall back to the shared
        // storage root, so only the primary volume is ever verified.
        return listOf(
            MountedVolumeRoot(
                root = Environment.getExternalStorageDirectory().absolutePath,
                mounted = Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED
            )
        )
    }

    /**
     * True while the media provider can still open the song at [contentUriString].
     *
     * Scoped storage can deny the app path access to a file the provider still hands over through
     * its content URI, so a file that `File.exists()` cannot see is not necessarily gone. This is
     * the check that tells a ghost from a file the app just cannot reach.
     */
    fun isReadableThroughProvider(contentUriString: String?): Boolean {
        if (contentUriString.isNullOrBlank()) return false
        return runCatching {
            context.contentResolver
                .openAssetFileDescriptor(Uri.parse(contentUriString), "r")
                ?.use { true } ?: false
        }.getOrDefault(false)
    }

    /**
     * Hands [paths] to the system media scanner. A file gets indexed, a folder gets scanned
     * recursively, a path whose file is gone loses its stale MediaStore row. Never throws and
     * never blocks forever: a scanner that does not answer in time only costs the timeout.
     */
    suspend fun requestRescan(paths: List<String>, timeoutMs: Long = RESCAN_TIMEOUT_MS) {
        if (paths.isEmpty()) return
        withContext(Dispatchers.IO) {
            paths.chunked(RESCAN_CHUNK_SIZE).forEach { chunk ->
                val finished = withTimeoutOrNull(timeoutMs) { scanChunk(chunk) }
                if (finished == null) {
                    Timber.tag(TAG).w(
                        "Media scanner did not answer for ${chunk.size} paths within ${timeoutMs}ms"
                    )
                }
            }
        }
    }

    private suspend fun scanChunk(paths: List<String>): Unit = suspendCancellableCoroutine { continuation ->
        val remaining = AtomicInteger(paths.size)
        val listener = MediaScannerConnection.OnScanCompletedListener { _, _ ->
            if (remaining.decrementAndGet() <= 0 && continuation.isActive) {
                continuation.resume(Unit)
            }
        }
        try {
            MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, listener)
        } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Media scanner refused ${paths.size} paths")
            if (continuation.isActive) continuation.resume(Unit)
        }
    }

    companion object {
        private const val TAG = "LocalDiskReconciler"
        private const val RESCAN_TIMEOUT_MS = 20_000L
        private const val RESCAN_CHUNK_SIZE = 200
    }
}

/** A storage volume root together with whether it is currently mounted. */
data class MountedVolumeRoot(
    val root: String,
    val mounted: Boolean
)

/**
 * True when [path] lives on a volume that is mounted right now. A path outside every known
 * volume is reported as not verified, so its file is never treated as deleted.
 */
internal fun isOnMountedVolume(path: String, volumes: List<MountedVolumeRoot>): Boolean {
    if (path.isBlank() || volumes.isEmpty()) return false
    val normalizedPath = path.trimEnd('/')
    return volumes.any { volume ->
        val root = volume.root.trimEnd('/')
        root.isNotEmpty() && volume.mounted &&
            (normalizedPath == root || normalizedPath.startsWith("$root/"))
    }
}

/**
 * True when [path] is a storage volume root itself (or the shared storage root). Such a folder is
 * never used as a library folder to scan: that would mean a whole-volume scan.
 */
internal fun isVolumeRoot(path: String, volumes: List<MountedVolumeRoot>): Boolean {
    val normalized = path.trimEnd('/')
    val roots = volumes.ifEmpty {
        listOf(
            MountedVolumeRoot(
                root = Environment.getExternalStorageDirectory().absolutePath,
                mounted = true
            )
        )
    }
    return roots.any { volume ->
        val root = volume.root.trimEnd('/')
        root.isNotEmpty() && root == normalized
    }
}

/**
 * Picks the library rows that are ghosts: the file is not on disk any more while its volume is
 * mounted, and the media provider cannot open it either.
 *
 * Both conditions matter. A mounted-volume check keeps an unmounted card from looking deleted, and
 * a provider check keeps scoped storage from turning a file the app simply cannot reach into a
 * deleted one. A library where every single row looks gone is an access problem rather than an
 * emptied library, so nothing is returned then.
 */
internal fun selectGhostRows(
    rows: List<LocalSongPath>,
    volumes: List<MountedVolumeRoot>,
    pathExists: (String) -> Boolean,
    providerOpens: (LocalSongPath) -> Boolean
): List<LocalSongPath> {
    if (rows.isEmpty()) return emptyList()
    val ghosts = rows.filter { row ->
        row.filePath.isNotBlank() &&
            isOnMountedVolume(row.filePath, volumes) &&
            !pathExists(row.filePath) &&
            !providerOpens(row)
    }
    return if (ghosts.size == rows.size) emptyList() else ghosts
}

/**
 * Turns a library folder (the folder a known song lives in) into the folder to hand to the scanner:
 * its parent, so a folder added next to the library is picked up as well. A folder that sits right
 * in the storage root has the volume root as its parent, which is never scanned as a whole, so the
 * folder itself is used instead. A folder that already is the storage root is skipped.
 */
internal fun folderToScanFor(libraryFolder: String, volumes: List<MountedVolumeRoot>): String? {
    val folder = libraryFolder.trimEnd('/')
    if (folder.isEmpty() || isVolumeRoot(folder, volumes)) return null
    val parent = File(folder).parent ?: return null
    return if (isVolumeRoot(parent, volumes)) folder else parent
}
