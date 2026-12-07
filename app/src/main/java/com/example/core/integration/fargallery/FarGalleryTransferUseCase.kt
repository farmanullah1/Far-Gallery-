package com.example.core.integration.fargallery

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Parcelable
import androidx.core.content.IntentCompat
import com.example.core.common.LocalDiagnostics
import com.example.core.database.FarDatabase
import com.example.core.database.OperationItemEntity
import com.example.core.database.OperationRecord
import com.example.core.integration.simservice.SimServiceConnectionState
import com.example.core.integration.simservice.SimServiceGateway
import com.example.core.integration.simservice.SimServiceStatusSnapshot
import com.example.core.storage.FileTransferWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

enum class VaultRemovalMode {
    Trash,
    PermanentDelete,
}

data class PendingVaultItem(
    val itemId: String,
    val uri: Uri,
)

data class VaultFailedItem(
    val itemId: String,
    val uri: Uri,
    val status: String,
    val errorCode: String?,
)

sealed interface VaultDispatchResult {
    data class ReadyToLaunch(
        val transferId: String,
        val intent: Intent,
        val itemCount: Int,
        val removalMode: VaultRemovalMode,
    ) : VaultDispatchResult

    data class CompanionNotReady(
        val snapshot: SimServiceStatusSnapshot,
    ) : VaultDispatchResult

    data object NoValidContentUris : VaultDispatchResult
}

data class VaultTransferOutcome(
    val transferId: String?,
    val removalMode: VaultRemovalMode,
    val verifiedUris: List<Uri>,
    val failedItems: List<VaultFailedItem>,
    val totalCount: Int,
    val cancelled: Boolean = false,
    val protocolMismatch: Boolean = false,
    val errorCode: String? = null,
)

/**
 * Lifecycle-safe coordinator for the Far-Gallery <-> Vault-Secure-App "Hide in Vault" workflow:
 * 1. Validates companion availability, protocol v1 support, and content:// URIs
 * 2. Persists a Room OperationRecord + per-item OperationItemEntity journal BEFORE launching Vault
 * 3. Builds a package-scoped ACTION_SEND / ACTION_SEND_MULTIPLE intent with ClipData + read grants + item IDs
 * 4. Matches returned per-item result bundles strictly by RESULT_ITEM_ID before allowing source Trash/Delete
 */
class FarGalleryTransferUseCase(
    private val ctx: Context,
    private val db: FarDatabase,
    private val gateway: SimServiceGateway,
) {
    private val vaultPackage = FarGalleryIntegrationContract.VAULT_PACKAGE

    private data class ActiveTransfer(
        val transferId: String,
        val removalMode: VaultRemovalMode,
        val items: List<PendingVaultItem>,
    )

    private val activeTransfers = LinkedHashMap<String, ActiveTransfer>()

    fun inspectStatus(): SimServiceStatusSnapshot = gateway.inspectStatus()

    suspend fun prepareAndRecordTransfer(
        uris: List<Uri>,
        removalMode: VaultRemovalMode,
    ): VaultDispatchResult {
        val validUris = uris
            .distinct()
            .filter { it.scheme.equals("content", ignoreCase = true) }
        if (validUris.isEmpty()) {
            return VaultDispatchResult.NoValidContentUris
        }

        val status = withContext(Dispatchers.IO) { gateway.inspectStatus() }
        if (status.state != SimServiceConnectionState.Ready) {
            return VaultDispatchResult.CompanionNotReady(status)
        }

        val transferId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val pendingItems = validUris.mapIndexed { idx, uri ->
            PendingVaultItem(
                itemId = "fg_${idx}_${UUID.randomUUID().toString().take(8)}",
                uri = uri,
            )
        }
        val pendingDeleteMarker = when (removalMode) {
            VaultRemovalMode.Trash -> FarGalleryIntegrationContract.SOURCE_DELETE_PENDING_TRASH
            VaultRemovalMode.PermanentDelete -> FarGalleryIntegrationContract.SOURCE_DELETE_PENDING_DELETE
        }

        withContext(Dispatchers.IO) {
            db.operations().upsert(
                OperationRecord(
                    id = transferId,
                    type = FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE,
                    status = FileTransferWorker.STATUS_OP_RUNNING,
                    done = 0,
                    total = pendingItems.size,
                    errorCode = null,
                    updatedAt = now,
                ),
            )
            db.operationItems().upsertAll(
                pendingItems.map { item ->
                    OperationItemEntity(
                        operationId = transferId,
                        sourceUri = item.uri.toString(),
                        destUri = item.itemId,
                        status = FileTransferWorker.STATUS_PENDING,
                        errorCode = null,
                        updatedAt = now,
                        vaultTransferId = transferId,
                        vaultStatus = null,
                        sourceDeleteResult = pendingDeleteMarker,
                        contentSha256 = null,
                    )
                },
            )
        }

        activeTransfers[transferId] = ActiveTransfer(
            transferId = transferId,
            removalMode = removalMode,
            items = pendingItems,
        )

        val intent = buildTransferIntent(transferId, pendingItems)
        LocalDiagnostics.recordBreadcrumb(ctx, "vault_handoff", "prepared", "count=${pendingItems.size}")
        return VaultDispatchResult.ReadyToLaunch(
            transferId = transferId,
            intent = intent,
            itemCount = pendingItems.size,
            removalMode = removalMode,
        )
    }

    suspend fun onLaunchFailed(transferId: String, throwable: Throwable) {
        activeTransfers.remove(transferId)
        val now = System.currentTimeMillis()
        LocalDiagnostics.recordEvent(ctx, "FG-VAULT", "launch_failed", throwable.javaClass.simpleName)
        withContext(Dispatchers.IO) {
            val op = db.operations().get(transferId)
            val rows = db.operationItems().forOperation(transferId)
            rows.forEach { row ->
                db.operationItems().updateVaultItemResult(
                    id = row.id,
                    status = FileTransferWorker.STATUS_FAILED,
                    vaultStatus = FarGalleryIntegrationContract.STATUS_RETRY_REQUIRED,
                    sha256 = null,
                    sourceDeleteResult = FarGalleryIntegrationContract.SOURCE_DELETE_NOT_APPLICABLE,
                    errorCode = FarGalleryIntegrationContract.ERROR_LAUNCH_FAILED,
                    now = now,
                )
            }
            if (op != null) {
                db.operations().upsert(
                    op.copy(
                        status = FileTransferWorker.STATUS_OP_FAILED,
                        errorCode = FarGalleryIntegrationContract.ERROR_LAUNCH_FAILED,
                        updatedAt = now,
                    ),
                )
            }
        }
    }

    suspend fun handleActivityResult(resultCode: Int, data: Intent?): VaultTransferOutcome {
        val returnedTransferId = data?.getStringExtra(FarGalleryIntegrationContract.RESULT_TRANSFER_ID)?.takeIf { it.isNotBlank() }
        val active = when {
            returnedTransferId != null -> activeTransfers.remove(returnedTransferId)
            activeTransfers.size == 1 -> {
                val singleKey = activeTransfers.keys.first()
                activeTransfers.remove(singleKey)
            }
            else -> null
        }

        val resolvedTransferId = returnedTransferId ?: active?.transferId
        val dbItems = withContext(Dispatchers.IO) {
            if (resolvedTransferId != null) {
                val byOp = db.operationItems().forOperation(resolvedTransferId)
                if (byOp.isNotEmpty()) byOp else db.operationItems().forVaultTransfer(resolvedTransferId)
            } else {
                emptyList()
            }
        }

        if (active == null && dbItems.isEmpty()) {
            return VaultTransferOutcome(
                transferId = resolvedTransferId,
                removalMode = VaultRemovalMode.Trash,
                verifiedUris = emptyList(),
                failedItems = emptyList(),
                totalCount = 0,
                cancelled = resultCode == Activity.RESULT_CANCELED,
                protocolMismatch = returnedTransferId != null,
                errorCode = if (resultCode == Activity.RESULT_CANCELED) {
                    FarGalleryIntegrationContract.ERROR_CANCELLED
                } else {
                    FarGalleryIntegrationContract.ERROR_TRANSFER_MISMATCH
                },
            )
        }

        val removalMode = active?.removalMode ?: inferRemovalMode(dbItems)
        val expectedItems = active?.items ?: dbItems.mapNotNull { row ->
            val itemId = row.destUri?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val uri = runCatching { Uri.parse(row.sourceUri) }.getOrNull() ?: return@mapNotNull null
            PendingVaultItem(itemId = itemId, uri = uri)
        }
        val dbRowByItemId = dbItems.mapNotNull { row ->
            row.destUri?.let { it to row }
        }.toMap()
        val now = System.currentTimeMillis()
        val finalTransferId = active?.transferId ?: resolvedTransferId.orEmpty()

        val rawBundles = extractResultBundles(data)

        // Handle cancellation with no returned item envelope
        if (resultCode != Activity.RESULT_OK && rawBundles.isEmpty()) {
            withContext(Dispatchers.IO) {
                dbItems.forEach { row ->
                    db.operationItems().updateVaultItemResult(
                        id = row.id,
                        status = FileTransferWorker.STATUS_SKIPPED,
                        vaultStatus = null,
                        sha256 = null,
                        sourceDeleteResult = FarGalleryIntegrationContract.SOURCE_DELETE_NOT_APPLICABLE,
                        errorCode = FarGalleryIntegrationContract.ERROR_CANCELLED,
                        now = now,
                    )
                }
                db.operations().upsert(
                    OperationRecord(
                        id = finalTransferId,
                        type = FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE,
                        status = FileTransferWorker.STATUS_OP_CANCELLED,
                        done = 0,
                        total = expectedItems.size,
                        errorCode = FarGalleryIntegrationContract.ERROR_CANCELLED,
                        updatedAt = now,
                    ),
                )
            }
            return VaultTransferOutcome(
                transferId = finalTransferId,
                removalMode = removalMode,
                verifiedUris = emptyList(),
                failedItems = emptyList(),
                totalCount = expectedItems.size,
                cancelled = true,
                errorCode = FarGalleryIntegrationContract.ERROR_CANCELLED,
            )
        }

        val protocolVersion = data?.getIntExtra(FarGalleryIntegrationContract.RESULT_PROTOCOL_VERSION, 0) ?: 0
        if (protocolVersion != FarGalleryIntegrationContract.PROTOCOL_VERSION) {
            markAllFailed(
                transferId = finalTransferId,
                dbItems = dbItems,
                totalCount = expectedItems.size,
                errorCode = FarGalleryIntegrationContract.ERROR_PROTOCOL_MISMATCH,
                vaultStatus = FarGalleryIntegrationContract.STATUS_UNSUPPORTED,
                now = now,
            )
            return VaultTransferOutcome(
                transferId = finalTransferId,
                removalMode = removalMode,
                verifiedUris = emptyList(),
                failedItems = expectedItems.map {
                    VaultFailedItem(
                        itemId = it.itemId,
                        uri = it.uri,
                        status = FarGalleryIntegrationContract.STATUS_UNSUPPORTED,
                        errorCode = FarGalleryIntegrationContract.ERROR_PROTOCOL_MISMATCH,
                    )
                },
                totalCount = expectedItems.size,
                protocolMismatch = true,
                errorCode = FarGalleryIntegrationContract.ERROR_PROTOCOL_MISMATCH,
            )
        }

        if (returnedTransferId != null && finalTransferId.isNotBlank() && returnedTransferId != finalTransferId) {
            markAllFailed(
                transferId = finalTransferId,
                dbItems = dbItems,
                totalCount = expectedItems.size,
                errorCode = FarGalleryIntegrationContract.ERROR_TRANSFER_MISMATCH,
                vaultStatus = FarGalleryIntegrationContract.STATUS_VERIFY_FAILED,
                now = now,
            )
            return VaultTransferOutcome(
                transferId = finalTransferId,
                removalMode = removalMode,
                verifiedUris = emptyList(),
                failedItems = expectedItems.map {
                    VaultFailedItem(
                        itemId = it.itemId,
                        uri = it.uri,
                        status = FarGalleryIntegrationContract.STATUS_VERIFY_FAILED,
                        errorCode = FarGalleryIntegrationContract.ERROR_TRANSFER_MISMATCH,
                    )
                },
                totalCount = expectedItems.size,
                protocolMismatch = true,
                errorCode = FarGalleryIntegrationContract.ERROR_TRANSFER_MISMATCH,
            )
        }

        if (rawBundles.isEmpty()) {
            markAllFailed(
                transferId = finalTransferId,
                dbItems = dbItems,
                totalCount = expectedItems.size,
                errorCode = FarGalleryIntegrationContract.ERROR_EMPTY_RESULT,
                vaultStatus = FarGalleryIntegrationContract.STATUS_RETRY_REQUIRED,
                now = now,
            )
            return VaultTransferOutcome(
                transferId = finalTransferId,
                removalMode = removalMode,
                verifiedUris = emptyList(),
                failedItems = expectedItems.map {
                    VaultFailedItem(
                        itemId = it.itemId,
                        uri = it.uri,
                        status = FarGalleryIntegrationContract.STATUS_RETRY_REQUIRED,
                        errorCode = FarGalleryIntegrationContract.ERROR_EMPTY_RESULT,
                    )
                },
                totalCount = expectedItems.size,
                errorCode = FarGalleryIntegrationContract.ERROR_EMPTY_RESULT,
            )
        }

        val expectedById = expectedItems.associateBy { it.itemId }
        val seenIds = HashSet<String>()
        val verifiedUris = ArrayList<Uri>()
        val failedItems = ArrayList<VaultFailedItem>()
        val pendingDeleteMarker = when (removalMode) {
            VaultRemovalMode.Trash -> FarGalleryIntegrationContract.SOURCE_DELETE_PENDING_TRASH
            VaultRemovalMode.PermanentDelete -> FarGalleryIntegrationContract.SOURCE_DELETE_PENDING_DELETE
        }

        withContext(Dispatchers.IO) {
            for (bundle in rawBundles) {
                val itemId = bundle.getString(FarGalleryIntegrationContract.RESULT_ITEM_ID)?.trim().orEmpty()
                if (itemId.isEmpty() || !seenIds.add(itemId)) continue
                val expected = expectedById[itemId] ?: continue
                val itemStatus = bundle.getString(FarGalleryIntegrationContract.RESULT_ITEM_STATUS)?.trim().orEmpty()
                val sha256 = bundle.getString(FarGalleryIntegrationContract.RESULT_ITEM_SHA256)?.takeIf { it.isNotBlank() }
                val itemError = bundle.getString(FarGalleryIntegrationContract.RESULT_ITEM_ERROR_CODE)?.takeIf { it.isNotBlank() }
                val dbRow = dbRowByItemId[itemId]

                if (itemStatus == FarGalleryIntegrationContract.STATUS_VERIFIED ||
                    itemStatus == FarGalleryIntegrationContract.STATUS_DUPLICATE_REUSED
                ) {
                    verifiedUris += expected.uri
                    if (dbRow != null) {
                        db.operationItems().updateVaultItemResult(
                            id = dbRow.id,
                            status = FileTransferWorker.STATUS_DONE,
                            vaultStatus = itemStatus,
                            sha256 = sha256,
                            sourceDeleteResult = pendingDeleteMarker,
                            errorCode = null,
                            now = now,
                        )
                    }
                } else {
                    val effectiveStatus = itemStatus.ifBlank { FarGalleryIntegrationContract.STATUS_RETRY_REQUIRED }
                    val effectiveError = itemError ?: effectiveStatus
                    failedItems += VaultFailedItem(
                        itemId = itemId,
                        uri = expected.uri,
                        status = effectiveStatus,
                        errorCode = effectiveError,
                    )
                    if (dbRow != null) {
                        db.operationItems().updateVaultItemResult(
                            id = dbRow.id,
                            status = FileTransferWorker.STATUS_FAILED,
                            vaultStatus = effectiveStatus,
                            sha256 = sha256,
                            sourceDeleteResult = FarGalleryIntegrationContract.SOURCE_DELETE_NOT_APPLICABLE,
                            errorCode = effectiveError,
                            now = now,
                        )
                    }
                }
            }

            // Any expected item omitted from the companion envelope MUST fail closed and remain untouched.
            for (expected in expectedItems) {
                if (expected.itemId in seenIds) continue
                failedItems += VaultFailedItem(
                    itemId = expected.itemId,
                    uri = expected.uri,
                    status = FarGalleryIntegrationContract.STATUS_RETRY_REQUIRED,
                    errorCode = FarGalleryIntegrationContract.STATUS_RETRY_REQUIRED,
                )
                val dbRow = dbRowByItemId[expected.itemId]
                if (dbRow != null) {
                    db.operationItems().updateVaultItemResult(
                        id = dbRow.id,
                        status = FileTransferWorker.STATUS_FAILED,
                        vaultStatus = FarGalleryIntegrationContract.STATUS_RETRY_REQUIRED,
                        sha256 = null,
                        sourceDeleteResult = FarGalleryIntegrationContract.SOURCE_DELETE_NOT_APPLICABLE,
                        errorCode = FarGalleryIntegrationContract.STATUS_RETRY_REQUIRED,
                        now = now,
                    )
                }
            }

            val firstErr = failedItems.firstOrNull()?.errorCode ?: failedItems.firstOrNull()?.status
            val opStatus = when {
                verifiedUris.size == expectedItems.size && failedItems.isEmpty() -> FileTransferWorker.STATUS_OP_COMPLETED
                verifiedUris.isNotEmpty() && failedItems.isNotEmpty() -> FileTransferWorker.STATUS_OP_PARTIAL
                else -> FileTransferWorker.STATUS_OP_FAILED
            }
            db.operations().upsert(
                OperationRecord(
                    id = finalTransferId,
                    type = FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE,
                    status = opStatus,
                    done = verifiedUris.size,
                    total = expectedItems.size,
                    errorCode = firstErr,
                    updatedAt = now,
                ),
            )
        }

        return VaultTransferOutcome(
            transferId = finalTransferId,
            removalMode = removalMode,
            verifiedUris = verifiedUris,
            failedItems = failedItems,
            totalCount = expectedItems.size,
            cancelled = false,
            protocolMismatch = false,
            errorCode = failedItems.firstOrNull()?.errorCode ?: failedItems.firstOrNull()?.status,
        )
    }

    suspend fun recordSourceRemovalResult(
        transferId: String,
        uris: List<Uri>,
        deleteResult: String,
    ) {
        if (transferId.isBlank() || uris.isEmpty()) return
        val now = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            db.operationItems().updateSourceDeleteForUris(
                opId = transferId,
                uris = uris.map { it.toString() },
                sourceDeleteResult = deleteResult,
                now = now,
            )
        }
    }

    suspend fun retryableUrisForOperation(opId: String): List<Uri> = withContext(Dispatchers.IO) {
        db.operationItems().forOperation(opId)
            .filter {
                it.status == FileTransferWorker.STATUS_FAILED ||
                    it.status == FileTransferWorker.STATUS_PENDING ||
                    it.status == FileTransferWorker.STATUS_SKIPPED
            }
            .mapNotNull { row ->
                runCatching { Uri.parse(row.sourceUri) }
                    .getOrNull()
                    ?.takeIf { it.scheme.equals("content", ignoreCase = true) }
            }
    }

    private fun buildTransferIntent(transferId: String, items: List<PendingVaultItem>): Intent {
        val uris = items.map { it.uri }
        val resolvedMimes = uris.map { uri ->
            runCatching { ctx.contentResolver.getType(uri) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: "*/*"
        }.distinct().toTypedArray()
        val singleMime = if (resolvedMimes.size == 1) resolvedMimes[0] else "*/*"
        val clip = ClipData("Far Gallery Media", resolvedMimes, ClipData.Item(uris.first())).apply {
            for (i in 1 until uris.size) {
                addItem(ClipData.Item(uris[i]))
            }
        }
        return Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            setPackage(vaultPackage)
            type = singleMime
            clipData = clip
            if (uris.size == 1) {
                putExtra(Intent.EXTRA_STREAM, uris.first())
            } else {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Parcelable>(uris))
            }
            putExtra(
                FarGalleryIntegrationContract.EXTRA_PROTOCOL_VERSION,
                FarGalleryIntegrationContract.PROTOCOL_VERSION,
            )
            putExtra(FarGalleryIntegrationContract.EXTRA_TRANSFER_ID, transferId)
            putExtra(
                FarGalleryIntegrationContract.EXTRA_SOURCE_APP,
                FarGalleryIntegrationContract.SOURCE_APP_VALUE,
            )
            putExtra(
                FarGalleryIntegrationContract.EXTRA_DESTINATION_FOLDER,
                FarGalleryIntegrationContract.DESTINATION_FOLDER_VALUE,
            )
            putExtra(
                FarGalleryIntegrationContract.EXTRA_IMPORT_MODE,
                FarGalleryIntegrationContract.IMPORT_MODE_VALUE,
            )
            putExtra(
                FarGalleryIntegrationContract.EXTRA_SOURCE_ACTION,
                FarGalleryIntegrationContract.SOURCE_ACTION_VALUE,
            )
            putStringArrayListExtra(
                FarGalleryIntegrationContract.EXTRA_ITEM_IDS,
                ArrayList(items.map { it.itemId }),
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun extractResultBundles(data: Intent?): List<Bundle> {
        if (data == null) return emptyList()
        val typed = runCatching {
            IntentCompat.getParcelableArrayListExtra(
                data,
                FarGalleryIntegrationContract.RESULT_ITEM_RESULTS,
                Bundle::class.java,
            )
        }.getOrNull()
        if (!typed.isNullOrEmpty()) return typed
        val fallback = runCatching {
            IntentCompat.getParcelableArrayListExtra(
                data,
                FarGalleryIntegrationContract.RESULT_ITEM_RESULTS,
                Parcelable::class.java,
            )
        }.getOrNull()
        return fallback?.mapNotNull { it as? Bundle }.orEmpty()
    }

    private suspend fun markAllFailed(
        transferId: String,
        dbItems: List<OperationItemEntity>,
        totalCount: Int,
        errorCode: String,
        vaultStatus: String,
        now: Long,
    ) {
        withContext(Dispatchers.IO) {
            dbItems.forEach { row ->
                db.operationItems().updateVaultItemResult(
                    id = row.id,
                    status = FileTransferWorker.STATUS_FAILED,
                    vaultStatus = vaultStatus,
                    sha256 = null,
                    sourceDeleteResult = FarGalleryIntegrationContract.SOURCE_DELETE_NOT_APPLICABLE,
                    errorCode = errorCode,
                    now = now,
                )
            }
            if (transferId.isNotBlank()) {
                db.operations().upsert(
                    OperationRecord(
                        id = transferId,
                        type = FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE,
                        status = FileTransferWorker.STATUS_OP_FAILED,
                        done = 0,
                        total = totalCount,
                        errorCode = errorCode,
                        updatedAt = now,
                    ),
                )
            }
        }
    }

    private fun inferRemovalMode(rows: List<OperationItemEntity>): VaultRemovalMode =
        if (rows.any { it.sourceDeleteResult == FarGalleryIntegrationContract.SOURCE_DELETE_PENDING_DELETE }) {
            VaultRemovalMode.PermanentDelete
        } else {
            VaultRemovalMode.Trash
        }
}
