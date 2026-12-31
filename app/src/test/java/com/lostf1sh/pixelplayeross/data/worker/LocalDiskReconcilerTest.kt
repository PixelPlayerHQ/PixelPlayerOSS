package com.lostf1sh.pixelplayeross.data.worker

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

class LocalDiskReconcilerTest {

    @TempDir
    lateinit var tempDir: Path

    private fun collectFiles(
        roots: Collection<String>,
        knownPaths: Set<String>,
        isBlockedDirectory: (String) -> Boolean = { false },
        maxFiles: Int = MAX_DISCOVERED_FILES
    ): List<String> =
        collectUnindexedAudioFiles(
            roots = roots,
            knownPaths = knownPaths,
            isBlockedDirectory = isBlockedDirectory,
            maxFiles = maxFiles
        ).files

    private fun writeFile(relativePath: String): String {
        val file = tempDir.resolve(relativePath)
        Files.createDirectories(file.parent)
        Files.write(file, byteArrayOf(1, 2, 3))
        return file.toFile().absolutePath
    }

    @Test
    fun `mounted volume check accepts paths under a mounted root`() {
        val volumes = listOf(
            MountedVolumeRoot("/storage/emulated/0", mounted = true),
            MountedVolumeRoot("/storage/ABCD-1234", mounted = false)
        )

        assertTrue(isOnMountedVolume("/storage/emulated/0/Music/a.mp3", volumes))
        assertTrue(isOnMountedVolume("/storage/emulated/0", volumes))
        // An unmounted card looks like a missing file, so nothing on it is ever called gone.
        assertFalse(isOnMountedVolume("/storage/ABCD-1234/Music/a.mp3", volumes))
        // A root that only shares a prefix is not the same volume.
        assertFalse(isOnMountedVolume("/storage/emulated/01/Music/a.mp3", volumes))
        // Paths outside every known volume are never verified.
        assertFalse(isOnMountedVolume("/data/user/0/a.mp3", volumes))
        assertFalse(isOnMountedVolume("/>?", emptyList()))
    }

    @Test
    fun `collect finds audio files on disk that the library does not know yet`() {
        val known = writeFile("known.mp3")
        val moved = writeFile("New Folder/moved.flac")
        val copied = writeFile("New Folder/nested/copied.opus")
        writeFile("New Folder/readme.txt")

        val found = collectFiles(
            roots = listOf(tempDir.toFile().absolutePath),
            knownPaths = setOf(known)
        )

        assertEquals(setOf(moved, copied), found.toSet())
    }

    @Test
    fun `collect skips hidden folders the Android folder and blocked folders`() {
        writeFile(".hidden/secret.mp3")
        writeFile("Android/data/placeholder.mp3")
        writeFile("Excluded/skipme.mp3")
        val kept = writeFile("Music/kept.mp3")

        val found = collectFiles(
            roots = listOf(tempDir.toFile().absolutePath),
            knownPaths = emptySet(),
            isBlockedDirectory = { path -> File(path).name == "Excluded" }
        )

        assertEquals(listOf(kept), found)
    }

    @Test
    fun `collect stops at the file cap`() {
        writeFile("Music/a.mp3")
        writeFile("Music/b.mp3")
        writeFile("Music/c.mp3")

        val found = collectFiles(
            roots = listOf(tempDir.toFile().absolutePath),
            knownPaths = emptySet(),
            maxFiles = 2
        )

        assertEquals(2, found.size)
    }

    @Test
    fun `collect returns nothing when no root exists`() {
        val found = collectFiles(
            roots = listOf(tempDir.resolve("does-not-exist").toFile().absolutePath),
            knownPaths = emptySet()
        )

        assertTrue(found.isEmpty())
        assertTrue(collectFiles(emptyList(), emptySet()).isEmpty())
    }

    @Test
    fun `only library audio extensions count as songs`() {
        assertTrue(isLibraryAudioFile(File(tempDir.toFile(), "song.MP3").apply { createNewFile() }))
        assertFalse(isLibraryAudioFile(File(tempDir.toFile(), "cover.jpg").apply { createNewFile() }))
        assertFalse(isLibraryAudioFile(File(tempDir.toFile(), ".mp3").apply { createNewFile() }))
        assertFalse(isLibraryAudioFile(File(tempDir.toFile(), "folder.mp3")))
    }

    @Test
    fun `user facing incremental sync requests the disk reconcile only when asked`() {
        val plain = SyncWorker.incrementalSyncWork(runMaintenance = false, bypassPlaybackDeferral = true)
        assertFalse(plain.workSpec.input.getBoolean(SyncWorker.INPUT_RECONCILE_DISK, true))

        val refreshing = SyncWorker.incrementalSyncWork(
            runMaintenance = false,
            bypassPlaybackDeferral = true,
            reconcileDisk = true
        )
        assertTrue(refreshing.workSpec.input.getBoolean(SyncWorker.INPUT_RECONCILE_DISK, false))
    }

    @Test
    fun `a folder that cannot be listed is reported so the caller can fall back to the scanner`() {
        writeFile("Music/a.mp3")
        val listed = collectUnindexedAudioFiles(
            roots = listOf(tempDir.toFile().absolutePath),
            knownPaths = emptySet()
        )
        assertTrue(listed.couldListDirectories)
        val missing = collectUnindexedAudioFiles(
            roots = listOf(tempDir.resolve("does-not-exist").toFile().absolutePath),
            knownPaths = emptySet()
        )
        assertFalse(missing.couldListDirectories)
    }

    @Test
    fun `volume roots are never handed to the scanner`() {
        val volumes = listOf(
            MountedVolumeRoot("/storage/emulated/0", mounted = true),
            MountedVolumeRoot("/storage/ABCD-1234", mounted = true)
        )
        assertTrue(isVolumeRoot("/storage/emulated/0", volumes))
        assertTrue(isVolumeRoot("/storage/emulated/0/", volumes))
        assertTrue(isVolumeRoot("/storage/ABCD-1234", volumes))
        assertFalse(isVolumeRoot("/storage/emulated/0/Music", volumes))
        assertFalse(isVolumeRoot("/storage/ABCD-1234/Music", volumes))
        assertFalse(isVolumeRoot("/storage/BCD-1234", volumes))
    }
}
