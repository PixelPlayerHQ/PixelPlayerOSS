package com.lostf1sh.pixelplayeross.data.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

class MigrationNoticePreferenceTest {

    @Test
    fun `migration notice is pending until dismissed and stays out of backups`() = runTest {
        val tempDir = Files.createTempDirectory("migration-notice-preference-test")
        try {
            val repository = UserPreferencesRepository(
                dataStore = PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { tempDir.resolve("settings.preferences_pb").toFile() }
                ),
                json = Json
            )

            assertFalse(repository.migrationNoticeShownFlow.first())

            repository.setMigrationNoticeShown()

            assertTrue(repository.migrationNoticeShownFlow.first())
            assertFalse(repository.exportPreferencesForBackup().any { it.key == "migration_notice_shown" })
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }
}
