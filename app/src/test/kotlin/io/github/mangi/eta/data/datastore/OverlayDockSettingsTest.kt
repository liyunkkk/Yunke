package io.github.mangi.eta.data.datastore

import io.github.mangi.eta.EtaApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36])
class OverlayDockSettingsTest {
    @Test
    fun overlayDockRoundTripAndBackupPreservesChoice() = runBlocking {
        val before = SettingsDataStore.settings()
        try {
            SettingsDataStore.updateSettings {
                it.copy(memoryEnabled = false, overlayDockEnabled = false)
            }
            assertEquals(false, SettingsDataStore.overlayDockEnabled())
            assertEquals(false, SettingsDataStore.overlayDockEnabledFlow().first())
            assertEquals(false, SettingsDataStore.settings().memoryEnabled)

            val backup = SettingsDataStore.backupSnapshot()
            assertEquals(false, backup.overlayDockEnabled)

            // 旧备份无此字段（null）时恢复应保留现值，不重置为默认开。
            SettingsDataStore.restoreBackup(backup.copy(overlayDockEnabled = null))
            assertEquals(false, SettingsDataStore.overlayDockEnabled())

            SettingsDataStore.restoreBackup(backup.copy(overlayDockEnabled = true))
            assertEquals(true, SettingsDataStore.overlayDockEnabled())

            SettingsDataStore.setOverlayDockEnabled(false)
            assertEquals(false, SettingsDataStore.settings().overlayDockEnabled)
        } finally {
            SettingsDataStore.updateSettings { before }
        }
    }
}
