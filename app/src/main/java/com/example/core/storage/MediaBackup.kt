package com.example.core.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import com.example.core.common.openOutputStreamResilient
import com.example.core.database.FarDatabase
import com.example.core.database.OperationItemEntity
import com.example.core.database.OperationRecord
import com.example.core.media.MediaRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.UUID

data class MediaBackupSummary(
    val opId: String,
    val total: Int,
    val succeeded: Int,
    val failed: Int,
    val firstErrorCode: String?,
)

/**
 * User-directed SAF media backup utility. Copies originals into a user-selected SAF tree,
 * verifies destination SHA-256 against the source stream, never overwrites silently, and never
 * deletes or alters the user's originals.
 */
object MediaBackup {
    const val TYPE_BACKUP = "Media backup"
    private const val BACKUP_DIR_NAME = "Far Gallery Backup"

    fun uniqueBackupName(existingNames: MutableSet<String>, desiredName: String): String {
        val clean = desiredName.trim().ifEmpty { "media_${System.currentTimeMillis()}" }
        if (clean !in existingNames) {
            existingNames.add(clean)
            return clean
        }
        val dot = clean.lastIndexOf('.').takeIf { it > 0 }
        val stem = dot?.let { clean.substring(0, it) } ?: clean
        val ext = dot?.let { clean.substring(it) } ?: ""
        var counter = 1
        while (true) {
            val candidate = "$stem-$counter$ext"
            if (candidate !in existingNames) {
                existingNames.add(candidate)
                return candidate
            }
            counter++
        }
    }

    suspend fun backupToTree(
        ctx: Context,
        db: FarDatabase,
        items: List<MediaRow>,
        targetTree: Uri,
        onProgress: (done: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> },
    ): MediaBackupSummary = withContext(Dispatchers.IO) {
        val opId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        if (items.isEmpty()) {
            return@withContext MediaBackupSummary(opId, 0, 0, 0, null)
        }
        val resolver = ctx.contentResolver
        val ops = DocumentOps(resolver)
        val rootId = runCatching { ops.rootDocId(targetTree) }.getOrNull()
            ?: return@withContext MediaBackupSummary(opId, items.size, 0, items.size, "FG-BACKUP-TREE")

        db.operations().upsert(
            OperationRecord(
                id = opId,
                type = TYPE_BACKUP,
                status = FileTransferWorker.STATUS_OP_RUNNING,
                done = 0,
                total = items.size,
                errorCode = null,
                updatedAt = now,
            )
        )

        val rootEntries = (ops.list(targetTree, rootId) as? FarResult.Ok)?.value.orEmpty()
        val existingSubdir = rootEntries.firstOrNull { it.isDir && it.name == BACKUP_DIR_NAME }
        val targetFolderId = existingSubdir?.docId
            ?: runCatching {
                val createdUri = DocumentsContract.createDocument(
                    resolver,
                    ops.docUri(targetTree, rootId),
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    BACKUP_DIR_NAME,
                )
                createdUri?.let { DocumentsContract.getDocumentId(it) }
            }.getOrNull()
            ?: rootId

        val existingNames = ((ops.list(targetTree, targetFolderId) as? FarResult.Ok)?.value.orEmpty())
            .map { it.name }
            .toMutableSet()

        val targetParentUri = ops.docUri(targetTree, targetFolderId)
        val itemEntities = ArrayList<OperationItemEntity>(items.size)
        var succeeded = 0
        var failed = 0
        var firstErr: String? = null

        for ((index, row) in items.withIndex()) {
            currentCoroutineContext().ensureActive()
            onProgress(index, items.size, row.name)
            val result = backupSingleItem(resolver, targetParentUri, row, existingNames)
            when (result) {
                is SingleBackupOutcome.Ok -> {
                    succeeded++
                    itemEntities += OperationItemEntity(
                        operationId = opId,
                        sourceUri = row.uri.toString(),
                        destUri = result.destUri.toString(),
                        status = FileTransferWorker.STATUS_DONE,
                        errorCode = null,
                        updatedAt = System.currentTimeMillis(),
                    )
                }
                is SingleBackupOutcome.Err -> {
                    failed++
                    if (firstErr == null) firstErr = result.code
                    LocalDiagnostics.recordEvent(ctx, result.code, "media_backup", "item_failed")
                    itemEntities += OperationItemEntity(
                        operationId = opId,
                        sourceUri = row.uri.toString(),
                        destUri = null,
                        status = FileTransferWorker.STATUS_FAILED,
                        errorCode = result.code,
                        updatedAt = System.currentTimeMillis(),
                    )
                }
            }
            db.operations().upsert(
                OperationRecord(
                    id = opId,
                    type = TYPE_BACKUP,
                    status = FileTransferWorker.STATUS_OP_RUNNING,
                    done = succeeded,
                    total = items.size,
                    errorCode = firstErr,
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }

        if (itemEntities.isNotEmpty()) {
            db.operationItems().upsertAll(itemEntities)
        }
        val finalStatus = when {
            failed > 0 && succeeded > 0 -> FileTransferWorker.STATUS_OP_PARTIAL
            failed > 0 -> FileTransferWorker.STATUS_OP_FAILED
            else -> FileTransferWorker.STATUS_OP_COMPLETED
        }
        db.operations().upsert(
            OperationRecord(
                id = opId,
                type = TYPE_BACKUP,
                status = finalStatus,
                done = succeeded,
                total = items.size,
                errorCode = firstErr,
                updatedAt = System.currentTimeMillis(),
            )
        )
        MediaBackupSummary(opId, items.size, succeeded, failed, firstErr)
    }

    private sealed interface SingleBackupOutcome {
        data class Ok(val destUri: Uri) : SingleBackupOutcome
        data class Err(val code: String) : SingleBackupOutcome
    }

    private fun backupSingleItem(
        resolver: ContentResolver,
        targetParentUri: Uri,
        row: MediaRow,
        existingNames: MutableSet<String>,
    ): SingleBackupOutcome {
        val targetName = uniqueBackupName(existingNames, row.name)
        val mime = row.mime.ifBlank { if (row.isVideo) "video/*" else "image/*" }
        val destUri = runCatching {
            DocumentsContract.createDocument(resolver, targetParentUri, mime, targetName)
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            return SingleBackupOutcome.Err("FG-BACKUP-CREATE")
        } ?: return SingleBackupOutcome.Err("FG-BACKUP-CREATE")

        val sourceHash = runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(64 * 1024)
            resolver.openInputStream(row.uri)?.use { input ->
                resolver.openOutputStreamResilient(destUri)?.use { out ->
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        md.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                    out.flush()
                } ?: error("openOutputStream null")
            } ?: error("openInputStream null")
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            runCatching { DocumentsContract.deleteDocument(resolver, destUri) }
            return SingleBackupOutcome.Err("FG-BACKUP-IO")
        }

        val verified = runCatching {
            resolver.openInputStream(destUri)?.use { Checksums.sha256(it) } == sourceHash
        }.getOrDefault(false)

        if (!verified) {
            runCatching { DocumentsContract.deleteDocument(resolver, destUri) }
            return SingleBackupOutcome.Err("FG-BACKUP-VERIFY")
        }
        return SingleBackupOutcome.Ok(destUri)
    }
}
