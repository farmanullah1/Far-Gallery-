package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.AppLockGateOverlay
import com.example.core.common.AppLockStateHolder
import com.example.core.common.AppLockTimeout
import com.example.core.database.FarDatabase
import com.example.core.database.OperationItemEntity
import com.example.core.database.OperationRecord
import com.example.core.media.MediaScanner
import com.example.core.storage.Collision
import com.example.core.storage.FileTransferWorker
import com.example.core.storage.TransferJobSpec
import com.example.core.storage.TransferJobStore
import com.example.feature.settings.SettingsStore
import com.example.ui.theme.FarTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase1SafetyAndAppLockTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        AppLockStateHolder.resetForTests()
        MediaScanner.consumePendingRefresh()
    }

    @After
    fun tearDown() {
        AppLockStateHolder.resetForTests()
    }

    @Test
    fun appLockStateHolder_enforcesColdStartConfigImmunityAndTimeout() {
        AppLockStateHolder.syncSettingsLoaded(true)
        assertTrue(AppLockStateHolder.locked.value)

        AppLockStateHolder.onUnlocked(nowElapsedMs = 1_000L)
        assertFalse(AppLockStateHolder.locked.value)

        // Configuration change must never lock
        AppLockStateHolder.onBackgroundEntered(isChangingConfigurations = true, nowElapsedMs = 2_000L)
        AppLockStateHolder.onForegroundEntered(enabled = true, timeoutSec = 0, nowElapsedMs = 2_200L)
        assertFalse(AppLockStateHolder.locked.value)

        // In-app picker suppression avoids relock on immediate return
        AppLockStateHolder.suppressNextBackgroundLock()
        AppLockStateHolder.onBackgroundEntered(isChangingConfigurations = false, nowElapsedMs = 3_000L)
        AppLockStateHolder.onForegroundEntered(enabled = true, timeoutSec = 0, nowElapsedMs = 4_000L)
        assertFalse(AppLockStateHolder.locked.value)

        // Within 30s grace window remains unlocked
        AppLockStateHolder.onBackgroundEntered(isChangingConfigurations = false, nowElapsedMs = 10_000L)
        AppLockStateHolder.onForegroundEntered(enabled = true, timeoutSec = 30, nowElapsedMs = 25_000L)
        assertFalse(AppLockStateHolder.locked.value)

        // Exceeding 30s relock window locks app
        AppLockStateHolder.onBackgroundEntered(isChangingConfigurations = false, nowElapsedMs = 30_000L)
        AppLockStateHolder.onForegroundEntered(enabled = true, timeoutSec = 30, nowElapsedMs = 61_000L)
        assertTrue(AppLockStateHolder.locked.value)

        AppLockStateHolder.onSettingDisabled()
        assertFalse(AppLockStateHolder.locked.value)
    }

    @Test
    fun appLockGateOverlay_rendersPrivacyShieldAndTriggersUnlock() {
        var unlockClicks = 0
        var settingsClicks = 0
        composeRule.setContent {
            FarTheme {
                AppLockGateOverlay(
                    enabled = true,
                    locked = true,
                    authMessage = "Credential required",
                    noCredential = true,
                    onUnlockRequested = { unlockClicks++ },
                    onOpenSecuritySettings = { settingsClicks++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("app_lock_error_text").assertIsDisplayed()
        composeRule.onNodeWithTag("app_lock_unlock_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("app_lock_security_settings_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // 1 initial auto-prompt + 1 explicit click = 2
        assertTrue(unlockClicks >= 2)
        assertEquals(1, settingsClicks)
    }

    @Test
    fun settingsStore_persistsAppLockPreferences() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = SettingsStore(app)
        store.update {
            it.copy(
                appLockEnabled = true,
                appLockTimeoutSec = AppLockTimeout.OneMinute.seconds,
                lockHideRecents = false,
            )
        }
        val readBack = store.flow.first()
        assertTrue(readBack.appLockEnabled)
        assertEquals(60, readBack.appLockTimeoutSec)
        assertFalse(readBack.lockHideRecents)
    }

    @Test
    fun transferJobStore_andOperationDao_handleCheckpointResumeAndReset() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val spec = TransferJobSpec(
            opId = "op-transfer-1",
            srcTree = "content://com.example.src/tree/root",
            dstTree = "content://com.example.dst/tree/root",
            srcParentDocId = "srcParent",
            dstParentDocId = "dstParent",
            move = true,
            policy = Collision.Rename.name,
        )
        TransferJobStore.save(app, spec)
        val loaded = TransferJobStore.get(app, "op-transfer-1")
        assertNotNull(loaded)
        assertEquals(spec, loaded)

        val db = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.operations().upsert(
                OperationRecord(
                    id = "op-transfer-1",
                    type = FileTransferWorker.TYPE_MOVE,
                    status = FileTransferWorker.STATUS_OP_PAUSED,
                    done = 1,
                    total = 3,
                    errorCode = null,
                    updatedAt = 100L,
                )
            )
            db.operationItems().upsertAll(
                listOf(
                    OperationItemEntity(
                        operationId = "op-transfer-1",
                        sourceUri = "content://src/1",
                        status = FileTransferWorker.STATUS_DONE,
                        destUri = "content://dst/1",
                        updatedAt = 100L,
                    ),
                    OperationItemEntity(
                        operationId = "op-transfer-1",
                        sourceUri = "content://src/2",
                        status = FileTransferWorker.STATUS_FAILED,
                        errorCode = "FG-DOC-GONE",
                        updatedAt = 100L,
                    ),
                    OperationItemEntity(
                        operationId = "op-transfer-1",
                        sourceUri = "content://src/3",
                        status = FileTransferWorker.STATUS_PENDING,
                        updatedAt = 100L,
                    ),
                )
            )

            db.operations().markInterrupted(200L)
            val interrupted = db.operations().interrupted().first()
            assertEquals(1, interrupted.size)
            assertEquals("op-transfer-1", interrupted.first().id)

            db.operationItems().resetFailedToPending("op-transfer-1", 300L)
            val rows = db.operationItems().forOperation("op-transfer-1")
            assertEquals(FileTransferWorker.STATUS_DONE, rows[0].status)
            assertEquals(FileTransferWorker.STATUS_PENDING, rows[1].status)
            assertNull(rows[1].errorCode)
            assertEquals(FileTransferWorker.STATUS_PENDING, rows[2].status)
        } finally {
            db.close()
        }

        TransferJobStore.remove(app, "op-transfer-1")
        assertNull(TransferJobStore.get(app, "op-transfer-1"))
    }

    @Test
    fun mediaScanner_notifyMediaChanged_setsConsumablePendingFlag() {
        assertFalse(MediaScanner.consumePendingRefresh())
        MediaScanner.notifyMediaChanged()
        assertTrue(MediaScanner.consumePendingRefresh())
        assertFalse(MediaScanner.consumePendingRefresh())
    }

    @Test
    fun strings_noStalePrivateVaultClaims() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val about = app.getString(R.string.about_offline_note)
        val diag = app.getString(R.string.diagnostics_preview_note)
        assertFalse("About text must not claim Private Vault exists", about.contains("Vault", ignoreCase = true))
        assertFalse("About text must not claim Keystore vault encryption", about.contains("Keystore", ignoreCase = true))
        assertFalse("Diagnostics text must not mention Vault data", diag.contains("Vault", ignoreCase = true))
    }
}
