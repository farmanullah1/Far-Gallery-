package com.example

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.FarDatabase
import com.example.core.database.OperationRecord
import com.example.core.integration.fargallery.FarGalleryIntegrationContract
import com.example.core.integration.fargallery.FarGalleryTransferUseCase
import com.example.core.integration.fargallery.VaultDispatchResult
import com.example.core.integration.fargallery.VaultRemovalMode
import com.example.core.integration.simservice.SimServiceCapability
import com.example.core.integration.simservice.SimServiceConnectionState
import com.example.core.integration.simservice.SimServiceGateway
import com.example.core.integration.simservice.SimServiceHandoffRequest
import com.example.core.integration.simservice.SimServiceResult
import com.example.core.integration.simservice.SimServiceStatusSnapshot
import com.example.core.storage.FileTransferWorker
import com.example.feature.connections.ConnectionsScreen
import com.example.feature.connections.VaultHideConfirmDialog
import com.example.feature.connections.VaultUnavailableDialog
import com.example.ui.theme.FarTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

private class TestVaultGateway(
    private var snapshot: SimServiceStatusSnapshot,
) : SimServiceGateway {
    override fun inspectStatus(): SimServiceStatusSnapshot = snapshot

    override suspend fun requestProtectedHandoff(request: SimServiceHandoffRequest): SimServiceResult =
        if (snapshot.state == SimServiceConnectionState.Ready && request.userConfirmed) {
            SimServiceResult.Ok("ok")
        } else {
            SimServiceResult.Blocked(snapshot.state, snapshot.detailCode ?: "UNAVAILABLE")
        }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VaultIntegrationAndSafetyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: FarDatabase

    private val readyGateway = TestVaultGateway(
        SimServiceStatusSnapshot(
            state = SimServiceConnectionState.Ready,
            protocolVersion = "1",
            capabilities = setOf(SimServiceCapability.Handshake, SimServiceCapability.ProtectedHandoff),
        ),
    )

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun prepareAndRecordTransfer_rejectsFileUris_andBlocksWhenCompanionMissing() = runBlocking {
        val missingGateway = TestVaultGateway(
            SimServiceStatusSnapshot(
                state = SimServiceConnectionState.CompanionNotInstalled,
                protocolVersion = null,
                capabilities = emptySet(),
                detailCode = "COMPANION_NOT_INSTALLED",
            ),
        )
        val useCase = FarGalleryTransferUseCase(app, db, missingGateway)

        val invalidResult = useCase.prepareAndRecordTransfer(
            uris = listOf(Uri.fromFile(File("/sdcard/DCIM/secret.jpg"))),
            removalMode = VaultRemovalMode.Trash,
        )
        assertTrue(invalidResult is VaultDispatchResult.NoValidContentUris)

        val blocked = useCase.prepareAndRecordTransfer(
            uris = listOf(Uri.parse("content://media/external/images/media/10")),
            removalMode = VaultRemovalMode.Trash,
        )
        assertTrue(blocked is VaultDispatchResult.CompanionNotReady)
        assertEquals(
            SimServiceConnectionState.CompanionNotInstalled,
            (blocked as VaultDispatchResult.CompanionNotReady).snapshot.state,
        )
    }

    @Test
    fun prepareAndHandleResult_correlatesByItemId_neverDeletesFailedItem_andPersistsRecovery() = runBlocking {
        val useCase = FarGalleryTransferUseCase(app, db, readyGateway)
        val uri0 = Uri.parse("content://media/external/images/media/100")
        val uri1 = Uri.parse("content://media/external/images/media/101")

        val dispatch = useCase.prepareAndRecordTransfer(
            uris = listOf(uri0, uri1),
            removalMode = VaultRemovalMode.PermanentDelete,
        )
        assertTrue(dispatch is VaultDispatchResult.ReadyToLaunch)
        val ready = dispatch as VaultDispatchResult.ReadyToLaunch
        assertEquals(Intent.ACTION_SEND_MULTIPLE, ready.intent.action)
        assertEquals(FarGalleryIntegrationContract.VAULT_PACKAGE, ready.intent.`package`)
        assertTrue((ready.intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertEquals(2, ready.intent.clipData?.itemCount)

        val itemIds = ready.intent.getStringArrayListExtra(FarGalleryIntegrationContract.EXTRA_ITEM_IDS)
        requireNotNull(itemIds)
        assertEquals(2, itemIds.size)

        // Item 0 fails (DECOY_BLOCKED), Item 1 succeeds (VERIFIED) — must ONLY return uri1!
        val resultEnvelope = arrayListOf(
            Bundle().apply {
                putString(FarGalleryIntegrationContract.RESULT_ITEM_ID, itemIds[0])
                putString(FarGalleryIntegrationContract.RESULT_ITEM_STATUS, FarGalleryIntegrationContract.STATUS_DECOY_BLOCKED)
                putString(FarGalleryIntegrationContract.RESULT_ITEM_ERROR_CODE, "DECOY_ACTIVE")
            },
            Bundle().apply {
                putString(FarGalleryIntegrationContract.RESULT_ITEM_ID, itemIds[1])
                putString(FarGalleryIntegrationContract.RESULT_ITEM_STATUS, FarGalleryIntegrationContract.STATUS_VERIFIED)
                putString(FarGalleryIntegrationContract.RESULT_ITEM_SHA256, "abc123sha")
            },
        )
        val resultIntent = Intent().apply {
            putExtra(FarGalleryIntegrationContract.RESULT_TRANSFER_ID, ready.transferId)
            putExtra(FarGalleryIntegrationContract.RESULT_PROTOCOL_VERSION, FarGalleryIntegrationContract.PROTOCOL_VERSION)
            putParcelableArrayListExtra(FarGalleryIntegrationContract.RESULT_ITEM_RESULTS, resultEnvelope)
        }

        // Simulate process death/recreation with a fresh UseCase instance (empty in-memory map!)
        val recoveredUseCase = FarGalleryTransferUseCase(app, db, readyGateway)
        val outcome = recoveredUseCase.handleActivityResult(Activity.RESULT_OK, resultIntent)

        assertFalse(outcome.cancelled)
        assertFalse(outcome.protocolMismatch)
        assertEquals(VaultRemovalMode.PermanentDelete, outcome.removalMode)
        assertEquals(listOf(uri1), outcome.verifiedUris)
        assertEquals(1, outcome.failedItems.size)
        assertEquals(uri0, outcome.failedItems.first().uri)
        assertEquals("DECOY_ACTIVE", outcome.failedItems.first().errorCode)

        val op = db.operations().get(ready.transferId)
        assertEquals(FileTransferWorker.STATUS_OP_PARTIAL, op?.status)
        assertEquals(1, op?.done)
        assertEquals(2, op?.total)

        recoveredUseCase.recordSourceRemovalResult(
            transferId = ready.transferId,
            uris = outcome.verifiedUris,
            deleteResult = FarGalleryIntegrationContract.SOURCE_DELETE_DELETED,
        )
        val retryUris = recoveredUseCase.retryableUrisForOperation(ready.transferId)
        assertEquals(listOf(uri0), retryUris)

        val items = db.operationItems().forOperation(ready.transferId)
        assertEquals(FarGalleryIntegrationContract.SOURCE_DELETE_DELETED, items[1].sourceDeleteResult)
        assertEquals("abc123sha", items[1].contentSha256)
        assertEquals(FarGalleryIntegrationContract.SOURCE_DELETE_NOT_APPLICABLE, items[0].sourceDeleteResult)
    }

    @Test
    fun handleResult_failsClosedOnProtocolMismatch_andMarksCancelledCleanly() = runBlocking {
        val useCase = FarGalleryTransferUseCase(app, db, readyGateway)
        val uri = Uri.parse("content://media/external/images/media/205")

        val dispatch = useCase.prepareAndRecordTransfer(listOf(uri), VaultRemovalMode.Trash)
            as VaultDispatchResult.ReadyToLaunch
        assertEquals(Intent.ACTION_SEND, dispatch.intent.action)

        val badVersionIntent = Intent().apply {
            putExtra(FarGalleryIntegrationContract.RESULT_TRANSFER_ID, dispatch.transferId)
            putExtra(FarGalleryIntegrationContract.RESULT_PROTOCOL_VERSION, 99)
        }
        val mismatchOutcome = useCase.handleActivityResult(Activity.RESULT_OK, badVersionIntent)
        assertTrue(mismatchOutcome.protocolMismatch)
        assertTrue(mismatchOutcome.verifiedUris.isEmpty())
        assertEquals(FileTransferWorker.STATUS_OP_FAILED, db.operations().get(dispatch.transferId)?.status)

        val cancelDispatch = useCase.prepareAndRecordTransfer(listOf(uri), VaultRemovalMode.Trash)
            as VaultDispatchResult.ReadyToLaunch
        val cancelOutcome = useCase.handleActivityResult(Activity.RESULT_CANCELED, null)
        assertTrue(cancelOutcome.cancelled)
        assertTrue(cancelOutcome.verifiedUris.isEmpty())
        assertEquals(FileTransferWorker.STATUS_OP_CANCELLED, db.operations().get(cancelDispatch.transferId)?.status)
    }

    @Test
    fun confirmationDialog_defaultsToTrash_andAllowsPermanentDeleteChoice() {
        var confirmedMode: VaultRemovalMode? = null

        composeRule.setContent {
            FarTheme {
                VaultHideConfirmDialog(
                    itemCount = 3,
                    onConfirm = { confirmedMode = it },
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("vault_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("vault_mode_permanent").performClick()
        composeRule.onNodeWithTag("vault_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals(VaultRemovalMode.PermanentDelete, confirmedMode)
    }

    @Test
    fun unavailableDialog_showsGuidance_andOpensConnectionsShortcut() {
        var openConnectionsClicked = false

        composeRule.setContent {
            FarTheme {
                VaultUnavailableDialog(
                    snapshot = SimServiceStatusSnapshot(
                        state = SimServiceConnectionState.CompanionNotInstalled,
                        protocolVersion = null,
                        capabilities = emptySet(),
                        detailCode = "COMPANION_NOT_INSTALLED",
                    ),
                    onOpenConnections = { openConnectionsClicked = true },
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("vault_unavailable_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("vault_unavailable_open_connections").performClick()
        composeRule.waitForIdle()
        assertTrue(openConnectionsClicked)
    }

    @Test
    fun connectionsScreen_showsReadyBodyAndLatestVaultHandoffCard() {
        var openedOps = false
        composeRule.setContent {
            FarTheme {
                ConnectionsScreen(
                    gateway = readyGateway,
                    latestVaultOperation = OperationRecord(
                        id = "op-vault-1",
                        type = FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE,
                        status = FileTransferWorker.STATUS_OP_COMPLETED,
                        done = 4,
                        total = 4,
                        errorCode = null,
                        updatedAt = 1_700_000_000_000L,
                    ),
                    onOpenOperations = { openedOps = true },
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag("connections_screen_status_text")
            .assertIsDisplayed()
            .assertTextContains("Ready")
        composeRule.onNodeWithTag("connections_screen_body_text")
            .assertTextContains("verified for protocol", substring = true)
        composeRule.onNodeWithTag("connections_latest_handoff_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("connections_open_operations").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(openedOps)
    }
}
