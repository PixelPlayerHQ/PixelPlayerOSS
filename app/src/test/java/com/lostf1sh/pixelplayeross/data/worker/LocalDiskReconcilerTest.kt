package com.lostf1sh.pixelplayeross.data.worker

import com.lostf1sh.pixelplayeross.data.database.LocalSongPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LocalDiskReconcilerTest {

    private val volumes = listOf(
        MountedVolumeRoot("/storage/emulated/0", mounted = true),
        MountedVolumeRoot("/storage/ABCD-1234", mounted = true),
        MountedVolumeRoot("/storage/UNMOUNTED", mounted = false)
    )

    private fun row(id: Long, path: String, uri: String? = "content://media/external/audio/media/$id") =
        LocalSongPath(id = id, filePath = path, contentUri = uri)

    @Test
    fun `mounted volume check accepts paths under a mounted root`() {
        val mixed = listOf(
            MountedVolumeRoot("/storage/emulated/0", mounted = true),
            MountedVolumeRoot("/storage/ABCD-1234", mounted = false)
        )
        assertTrue(isOnMountedVolume("/storage/emulated/0/Music/a.mp3", mixed))
        assertTrue(isOnMountedVolume("/storage/emulated/0", mixed))
        // An unmounted card looks like a missing file, so nothing on it is ever called gone.
        assertFalse(isOnMountedVolume("/storage/ABCD-1234/Music/a.mp3", mixed))
        // A root that only shares a prefix is not the same volume.
        assertFalse(isOnMountedVolume("/storage/emulated/01/Music/a.mp3", mixed))
        // Paths outside every known volume are never verified.
        assertFalse(isOnMountedVolume("/data/user/0/a.mp3", mixed))
        assertFalse(isOnMountedVolume(">?", emptyList()))
    }

    @Test
    fun `volume roots are never handed to the scanner`() {
        assertTrue(isVolumeRoot("/storage/emulated/0", volumes))
        assertTrue(isVolumeRoot("/storage/emulated/0/", volumes))
        assertTrue(isVolumeRoot("/storage/ABCD-1234", volumes))
        assertFalse(isVolumeRoot("/storage/emulated/0/Music", volumes))
        assertFalse(isVolumeRoot("/storage/ABCD-1234/Music", volumes))
        assertFalse(isVolumeRoot("/storage/BCD-1234", volumes))
    }

    @Test
    fun `a row whose file is gone and that the provider cannot open is a ghost`() {
        val rows = listOf(
            row(1, "/storage/emulated/0/Music/here.mp3"),
            row(2, "/storage/emulated/0/Music/gone.mp3")
        )
        val ghosts = selectGhostRows(
            rows = rows,
            volumes = volumes,
            pathExists = { it.endsWith("here.mp3") },
            providerOpens = { false }
        )
        assertEquals(listOf(2L), ghosts.map { it.id })
    }

    @Test
    fun `a file the app cannot see but the provider still opens is kept`() {
        // Scoped storage can hide a file from File.exists() while MediaStore still serves it.
        val rows = listOf(
            row(1, "/storage/emulated/0/Music/a.mp3"),
            row(2, "/storage/emulated/0/Music/b.mp3")
        )
        val ghosts = selectGhostRows(
            rows = rows,
            volumes = volumes,
            pathExists = { false },
            providerOpens = { it.id == 1L }
        )
        assertEquals(listOf(2L), ghosts.map { it.id })
    }

    @Test
    fun `rows on an unmounted volume are never ghosts`() {
        val rows = listOf(
            row(1, "/storage/UNMOUNTED/Music/a.mp3"),
            row(2, "/data/user/0/elsewhere/b.mp3"),
            row(3, "/storage/emulated/0/Music/here.mp3")
        )
        val ghosts = selectGhostRows(
            rows = rows,
            volumes = volumes,
            pathExists = { it.contains("here.mp3") },
            providerOpens = { false }
        )
        assertTrue(ghosts.isEmpty())
    }

    @Test
    fun `a library whose every song was deleted empties out`() {
        val rows = listOf(
            row(1, "/storage/emulated/0/Music/a.mp3"),
            row(2, "/storage/emulated/0/Music/b.mp3")
        )
        val ghosts = selectGhostRows(
            rows = rows,
            volumes = volumes,
            pathExists = { false },
            providerOpens = { false }
        )
        assertEquals(listOf(1L, 2L), ghosts.map { it.id })
    }

    @Test
    fun `the only song of a library is removed when its file is gone`() {
        val rows = listOf(row(7, "/storage/emulated/0/Music/only.mp3"))
        val ghosts = selectGhostRows(
            rows = rows,
            volumes = volumes,
            pathExists = { false },
            providerOpens = { false }
        )
        assertEquals(listOf(7L), ghosts.map { it.id })
    }

    @Test
    fun `an empty library has no ghosts`() {
        assertTrue(
            selectGhostRows(emptyList(), volumes, pathExists = { false }, providerOpens = { false })
                .isEmpty()
        )
    }

    @Test
    fun `a library folder is scanned through its parent so neighbouring folders are picked up`() {
        assertEquals(
            "/storage/emulated/0/cvby",
            folderToScanFor("/storage/emulated/0/cvby/cvbyMUSIC", volumes)
        )
        assertEquals(
            "/storage/emulated/0/cvby",
            folderToScanFor("/storage/emulated/0/cvby/cvbyMUSIC/", volumes)
        )
    }

    @Test
    fun `a top level library folder is scanned itself instead of the volume root`() {
        assertEquals(
            "/storage/emulated/0/Podcasts",
            folderToScanFor("/storage/emulated/0/Podcasts", volumes)
        )
    }

    @Test
    fun `a volume root is never turned into a scan root`() {
        assertNull(folderToScanFor("/storage/emulated/0", volumes))
        assertNull(folderToScanFor("/storage/emulated/0/", volumes))
        assertNull(folderToScanFor("", volumes))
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
}
