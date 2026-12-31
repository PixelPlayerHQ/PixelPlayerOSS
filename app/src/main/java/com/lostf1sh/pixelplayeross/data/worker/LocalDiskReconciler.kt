package com.lostf1sh.pixelplayeross.data.worker

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * MediaStore is a cache, and a cache can be wrong in both directions.
 *
 * - It keeps rows for files that were moved or deleted while nothing told the system scanner
 *   about it. The library then shows a ghost song whose stored path no longer exists (moved a
 *   folder, and the old entry stays forever).
 * - It misses files that were copied or moved without the scanner being notified, so a whole
 *   new folder never shows up in the library, no matter how often the user refreshes.
 *
 * Reading MediaStore again cannot fix either case, because the wrong data is inside MediaStore
 * itself (and in the stored paths derived from it). The disk can: files whose stored path is
 * gone are dropped, files that are on disk but unknown are handed to the system scanner, and
 * both results land in MediaStore so the regular library scan picks them up.
 *
 * Everything that reads the disk runs off the main thread and only for user-initiated scans
 * (pull-to-refresh, full rescan) and the periodic maintenance pass, never for the cheap delta
 * scans that follow a storage change.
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
     * Asks the system media scanner to re-read [paths]. A path that no longer exists loses its
     * stale MediaStore row, a path that exists gets indexed, so the next library scan sees both
     * from MediaStore as usual. Never throws and never blocks forever: a scanner that does not
     * answer in time only costs the timeout.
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

    /**
     * Asks the media provider whether the file behind [contentUriString] still exists. Scoped
     * storage can deny the app path access to a file the provider is still willing to hand over
     * through its content URI, so a false File.exists() alone never proves a file is gone.
     */
    fun isReadableThroughProvider(contentUriString: String?): Boolean {
        if (contentUriString.isNullOrBlank()) return false
        return runCatching {
            context.contentResolver
                .openAssetFileDescriptor(Uri.parse(contentUriString), "r")
                ?.use { true } ?: false
        }.getOrDefault(false)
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
        root.isNotEmpty() &&
            volume.mounted &&
            (normalizedPath == root || normalizedPath.startsWith("$root/"))
    }
}

/** File extensions the library can hold, used to notice files MediaStore has not indexed yet. */
private val AUDIO_FILE_EXTENSIONS = setOf(
    "mp3",
    "flac",
    "wav",
    "aif",
    "aiff",
    "opus",
    "ogg",
    "oga",
    "m4a",
    "m4b",
    "aac",
    "wma",
    "mka",
    "mid",
    "midi",
    "ape",
    "alac",
    "dsf"
)

internal fun isLibraryAudioFile(file: File): Boolean {
    if (!file.isFile) return false
    if (file.name.startsWith(".")) return false
    return file.extension.lowercase(Locale.ROOT) in AUDIO_FILE_EXTENSIONS
}

internal data class DiskDiscovery(
    val files: List<String>,
    val couldListDirectories: Boolean
)

/**
 * Walks [roots] (breadth first) and returns the audio files that are on disk but not in
 * [knownPaths]. Hidden folders and `Android` are skipped, blocked folders are skipped, and the
 * walk is bounded by depth, visited folders and found files so a mistyped root can never turn a
 * refresh into a full-storage crawl. Runs on the caller's IO dispatcher.
 */
internal fun collectUnindexedAudioFiles(
    roots: Collection<String>,
    knownPaths: Set<String>,
    isBlockedDirectory: (String) -> Boolean = { false },
    maxDepth: Int = MAX_DISCOVERY_DEPTH,
    maxFiles: Int = MAX_DISCOVERED_FILES,
    maxDirectories: Int = MAX_VISITED_DIRECTORIES
): DiskDiscovery {
    if (roots.isEmpty()) return DiskDiscovery(emptyList(), couldListDirectories = false)

    var couldListDirectories = false
    val found = LinkedHashSet<String>()
    val visited = HashSet<String>()
    val queue = ArrayDeque<Pair<File, Int>>()
    roots.forEach { root ->
        if (root.isNotBlank()) queue.add(File(root) to 0)
    }

    var visitedDirectories = 0
    while (
        queue.isNotEmpty() &&
        found.size < maxFiles &&
        visitedDirectories < maxDirectories
    ) {
        val (directory, depth) = queue.removeFirst()
        val canonical = runCatching { directory.canonicalPath }.getOrElse { directory.absolutePath }
        if (!visited.add(canonical)) continue
        if (!directory.isDirectory) continue
        if (depth > 0 && (directory.name.startsWith(".") || directory.name == "Android")) continue
        if (isBlockedDirectory(directory.absolutePath)) continue
        visitedDirectories++

        val entries = runCatching { directory.listFiles() }.getOrNull() ?: continue
        couldListDirectories = true
        for (entry in entries) {
            if (entry.isDirectory) {
                if (depth < maxDepth && !entry.name.startsWith(".") && entry.name != "Android") {
                    queue.add(entry to depth + 1)
                }
            } else if (isLibraryAudioFile(entry)) {
                if (entry.absolutePath !in knownPaths) {
                    found.add(entry.absolutePath)
                    if (found.size >= maxFiles) break
                }
            }
        }
    }
    return DiskDiscovery(found.toList(), couldListDirectories)
}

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

internal const val MAX_DISCOVERY_DEPTH = 8
internal const val MAX_DISCOVERED_FILES = 5_000
internal const val MAX_VISITED_DIRECTORIES = 5_000
