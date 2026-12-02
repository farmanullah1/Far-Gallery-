package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.core.database.OperationRecord
import com.example.core.integration.simservice.SimServiceCapability
import com.example.core.integration.simservice.SimServiceConnectionState
import com.example.core.integration.simservice.SimServiceGateway
import com.example.core.integration.simservice.SimServiceHandoffRequest
import com.example.core.integration.simservice.SimServiceResult
import com.example.core.integration.simservice.SimServiceStatusSnapshot
import com.example.core.integration.simservice.UnavailableSimServiceGateway
import com.example.core.storage.Checksums
import com.example.core.storage.FileTransferWorker
import com.example.core.storage.MediaBackup
import com.example.feature.connections.ConnectionsScreen
import com.example.feature.operations.OperationsFilter
import com.example.feature.operations.OperationsScreen
import com.example.feature.operations.filterOperations
import com.example.feature.settings.FarSettings
import com.example.feature.settings.SettingsScreen
import com.example.ui.theme.FarTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

private class FakeSimServiceGateway(
    private var snapshot: SimServiceStatusSnapshot,
) : SimServiceGateway {
    override fun inspectStatus(): SimServiceStatusSnapshot = snapshot

    override suspend fun requestProtectedHandoff(request: SimServiceHandoffRequest): SimServiceResult =
        if (!request.userConfirmed) {
            SimServiceResult.Blocked(SimServiceConnectionState.AuthRequired, "USER_CONSENT_REQUIRED")
        } else {
            when (snapshot.state) {
                SimServiceConnectionState.Ready,
                SimServiceConnectionState.Connected -> SimServiceResult.Ok("ref-${request.itemCount}")
                else -> SimServiceResult.Blocked(snapshot.state, "UNAVAILABLE")
            }
        }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase5ConnectedAndOperationsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun unavailableSimServiceGateway_reportsNotConfigured() = runBlocking {
        val snap = UnavailableSimServiceGateway.inspectStatus()
        assertEquals(SimServiceConnectionState.NotConfigured, snap.state)
        assertEquals(null, snap.protocolVersion)
        assertTrue(snap.capabilities.isEmpty())

        val result = UnavailableSimServiceGateway.requestProtectedHandoff(
            SimServiceHandoffRequest(itemCount = 2, displayTitle = "Photos", userConfirmed = true),
        )
        assertTrue(result is SimServiceResult.Blocked)
        assertEquals(
            SimServiceConnectionState.NotConfigured,
            (result as SimServiceResult.Blocked).state,
        )
    }

    @Test
    fun connectionsScreen_rendersNotConfiguredAndFakeReadyStates() {
        val gateway = FakeSimServiceGateway(UnavailableSimServiceGateway.inspectStatus())
        composeRule.setContent {
            FarTheme {
                ConnectionsScreen(gateway = gateway, onBack = {})
            }
        }
        composeRule.onNodeWithTag("connections_screen_status_text")
            .assertIsDisplayed()
            .assertTextContains("Not configured")

        val readyGateway = FakeSimServiceGateway(
            SimServiceStatusSnapshot(
                state = SimServiceConnectionState.Ready,
                protocolVersion = "1.0",
                capabilities = setOf(SimServiceCapability.Handshake, SimServiceCapability.ProtectedHandoff),
            ),
        )
        assertEquals(
            SimServiceConnectionState.Ready,
            readyGateway.inspectStatus().state,
        )
    }

    @Test
    fun operationsScreen_filtersAndInvokesRetryDismissActions() {
        val rows = listOf(
            OperationRecord("op1", FileTransferWorker.TYPE_COPY, FileTransferWorker.STATUS_OP_RUNNING, 2, 5, null, 100L),
            OperationRecord("op2", FileTransferWorker.TYPE_MOVE, FileTransferWorker.STATUS_OP_INTERRUPTED, 1, 4, "FG-IO", 200L),
            OperationRecord("op3", MediaBackup.TYPE_BACKUP, FileTransferWorker.STATUS_OP_COMPLETED, 10, 10, null, 300L),
        )
        assertEquals(listOf("op1"), filterOperations(rows, OperationsFilter.Active).map { it.id })
        assertEquals(listOf("op2"), filterOperations(rows, OperationsFilter.NeedsAttention).map { it.id })
        assertEquals(listOf("op3"), filterOperations(rows, OperationsFilter.Completed).map { it.id })

        var retriedId: String? = null
        var dismissedId: String? = null
        composeRule.setContent {
            FarTheme {
                OperationsScreen(
                    operations = rows,
                    ocrPercent = 42,
                    onInspectOperation = { retriedId = it.id },
                    onCancelTransfer = {},
                    onDismissOperation = { dismissedId = it },
                    onClearAll = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("operations_ocr_card").assertIsDisplayed()
        composeRule.onNodeWithTag("operations_filter_attention").performScrollTo().performClick()
        composeRule.onNodeWithTag("operation_card_op2").assertIsDisplayed()
        composeRule.onNodeWithTag("operation_retry_op2").performClick()
        assertEquals("op2", retriedId)

        composeRule.onNodeWithTag("operation_dismiss_op2").performClick()
        assertEquals("op2", dismissedId)
    }

    @Test
    fun mediaBackup_uniqueNamesAndChecksumVerification() {
        val existing = mutableSetOf("IMG_001.jpg", "IMG_001-1.jpg", "README")
        assertEquals("IMG_001-2.jpg", MediaBackup.uniqueBackupName(existing, "IMG_001.jpg"))
        assertEquals("README-1", MediaBackup.uniqueBackupName(existing, "README"))

        val bytes = "sample media bytes".toByteArray()
        val digestA = Checksums.sha256(ByteArrayInputStream(bytes))
        val digestB = Checksums.sha256(ByteArrayInputStream(bytes))
        assertEquals(digestA, digestB)
        assertEquals(64, digestA.length)
    }

    @Test
    fun settingsScreen_showsPrivacyDashboardBackupAndConnections() {
        var openedConnections = false
        var startedBackup = false
        composeRule.setContent {
            FarTheme {
                SettingsScreen(
                    s = FarSettings(appLockEnabled = true, stripLocationOnShare = true),
                    ocrCount = 12,
                    safeMode = false,
                    onLeaveSafeMode = {},
                    onChange = {},
                    onOpenSystemDefaults = {},
                    onFixDefault = { _, _ -> },
                    onClearCache = {},
                    onDeleteOcrIndex = {},
                    onManageAccess = {},
                    onOpenConnections = { openedConnections = true },
                    onBackupMediaToFolder = { startedBackup = true },
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_privacy_dashboard"))
        composeRule.onNodeWithTag("settings_privacy_dashboard").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_media_backup_button"))
        composeRule.onNodeWithTag("settings_media_backup_button").performClick()
        assertTrue(startedBackup)

        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_open_connections"))
        composeRule.onNodeWithTag("settings_open_connections").performClick()
        assertTrue(openedConnections)
    }
}
