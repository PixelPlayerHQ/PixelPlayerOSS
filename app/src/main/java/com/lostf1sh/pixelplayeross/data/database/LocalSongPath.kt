package com.lostf1sh.pixelplayeross.data.database

/**
 * Projection of a local (MediaStore-backed) song's id and the file path it was last scanned at.
 * Used to check the library against what is really on disk, see `LocalDiskReconciler`.
 */
data class LocalSongPath(
    val id: Long,
    val filePath: String,
    val contentUri: String?
)
