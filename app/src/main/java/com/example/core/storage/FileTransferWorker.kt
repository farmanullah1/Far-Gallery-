package com.example.core.storage

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.core.common.LocalDiagnostics
import com.example.core.common.safeParseMediaUri
import com.example.core.common.userTitle
import com.example.core.database.FarDatabase
import com.example.core.database.OperationItemEntity
import com.example.core.database.OperationRecord
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.util.Collections
import java.util.UUID

/**
 * Coordinates pause/resume/cancel state and refresh signals across WorkManager SAF transfers.
 */
object TransferQueueController {
    val paused = MutableStateFlow(false)
    private val cancelledOps = Collections.synchronizedSet(HashSet<String>())
    private val _transfersChanged = MutableSharedFlow<Long>(extraBufferCapacity = 16)
    val transfersChanged: SharedFlow<Long> = _transfersChanged.asSharedFlow()

    fun setPaused(isPaused: Boolean) {
        paused.value = isPaused
    }

    fun markCancelled(opId: String) {
        cancelledOps.add(opId)
    }

    fun clearCancelled(opId: String) {
        cancelledOps.remove(opId)
    }

    fun isCancelled(opId: String): Boolean = opId in cancelledOps

    fun notifyChanged() {
        _transfersChanged.tryEmit(System.currentTimeMillis())
    }
}

private val Context.transferJobStore by preferencesDataStore(
    name = "far_transfer_jobs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

data class TransferJobSpec(
    val opId: String,
    val srcTree: String,
    val dstTree: String,
    val srcParentDocId: String?,
    val dstParentDocId: String,
    val move: Boolean,
    val policy: String,
)

/**
 * Persists SAF copy/move parameters in DataStore keyed by [OperationRecord.id] so interrupted or
 * partial transfers can be resumed or retried cleanly across process restarts.
 */
object TransferJobStore {
    private fun keyFor(opId: String) = stringPreferencesKey("job_$opId")

    suspend fun save(ctx: Context, spec: TransferJobSpec) {
        runCatching {
            val json = JSONObject().apply {
                put("opId", spec.opId)
                put("srcTree", spec.srcTree)
                put("dstTree", spec.dstTree)
                if (spec.srcParentDocId != null) put("srcParent", spec.srcParentDocId)
                put("dstParent", spec.dstParentDocId)
                put("move", spec.move)
                put("policy", spec.policy)
            }.toString()
            ctx.applicationContext.transferJobStore.edit { prefs ->
                prefs[keyFor(spec.opId)] = json
            }
        }
    }

    suspend fun get(ctx: Context, opId: String): TransferJobSpec? {
        val raw = runCatching {
            ctx.applicationContext.transferJobStore.data
                .catch { emit(emptyPreferences()) }
                .first()[keyFor(opId)]
        }.getOrNull() ?: return null
        return runCatching {
            val o = JSONObject(raw)
            TransferJobSpec(
                opId = o.getString("opId"),
                srcTree = o.getString("srcTree"),
                dstTree = o.getString("dstTree"),
                srcParentDocId = if (o.has("srcParent") && !o.isNull("srcParent")) o.optString("srcParent").takeIf { it.isNotBlank() } else null,
                dstParentDocId = o.getString("dstParent"),
                move = o.optBoolean("move", false),
                policy = o.optString("policy", Collision.Rename.name),
            )
        }.getOrNull()
    }

    suspend fun remove(ctx: Context, opId: String) {
        runCatching {
            ctx.applicationContext.transferJobStore.edit { it.remove(keyFor(opId)) }
        }
    }

    suspend fun clearAll(ctx: Context) {
        runCatching {
            ctx.applicationContext.transferJobStore.edit { it.clear() }
        }
    }
}

/**
 * WorkManager-backed worker for checkpointed copy/move file queues persisted in Room `operation`
 * and `operation_item`. Cross-volume moves copy, verify size and readability, then delete sources.
 */
class FileTransferWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val opId = inputData.getString(KEY_OP_ID) ?: return Result.failure()
        val srcTreeStr = inputData.getString(KEY_SRC_TREE) ?: return Result.failure()
        val dstTreeStr = inputData.getString(KEY_DST_TREE) ?: return Result.failure()
        val srcParent = inputData.getString(KEY_SRC_PARENT)
        val dstParent = inputData.getString(KEY_DST_PARENT) ?: return Result.failure()
        val move = inputData.getBoolean(KEY_MOVE, false)
        val policy = inputData.getString(KEY_POLICY)?.let {
            runCatching { Collision.valueOf(it) }.getOrNull()
        } ?: Collision.Rename
        val opType = if (move) TYPE_MOVE else TYPE_COPY

        val srcTree = safeParseMediaUri(srcTreeStr) ?: return Result.failure()
        val dstTree = safeParseMediaUri(dstTreeStr) ?: return Result.failure()

        val db = FarDatabase.get(applicationContext)
        val ops = DocumentOps(applicationContext.contentResolver)
        val allRows = db.operationItems().forOperation(opId)
        val total = allRows.size.coerceAtLeast(1)
        val initialDone = allRows.count { it.status == STATUS_DONE || it.status == STATUS_SKIPPED }
        val pendingItems = allRows.filter { it.status == STATUS_PENDING }

        if (pendingItems.isEmpty()) {
            val failedCount = allRows.count { it.status == STATUS_FAILED }
            val skippedCount = allRows.count { it.status == STATUS_SKIPPED }
            val finalStatus = when {
                failedCount > 0 && initialDone > 0 -> STATUS_OP_PARTIAL
                failedCount > 0 -> STATUS_OP_FAILED
                else -> STATUS_OP_COMPLETED
            }
            db.operations().upsert(
                OperationRecord(
                    id = opId,
                    type = opType,
                    status = finalStatus,
                    done = initialDone,
                    total = allRows.size,
                    errorCode = allRows.firstOrNull { !it.errorCode.isNullOrBlank() }?.errorCode,
                    updatedAt = System.currentTimeMillis(),
                )
            )
            if (finalStatus == STATUS_OP_COMPLETED) TransferJobStore.remove(applicationContext, opId)
            return Result.success(
                workDataOf(
                    KEY_OP_ID to opId,
                    KEY_DONE to initialDone,
                    KEY_SKIPPED to skippedCount,
                    KEY_FAILED to failedCount,
                    KEY_TOTAL to allRows.size,
                    KEY_MOVE to move,
                )
            )
        }

        db.operations().upsert(
            OperationRecord(
                id = opId,
                type = opType,
                status = STATUS_OP_RUNNING,
                done = initialDone,
                total = total,
                errorCode = null,
                updatedAt = System.currentTimeMillis(),
            )
        )

        var done = initialDone
        var skipped = allRows.count { it.status == STATUS_SKIPPED }
        var failed = allRows.count { it.status == STATUS_FAILED }
        var firstErrCode: String? = allRows.firstOrNull { !it.errorCode.isNullOrBlank() }?.errorCode
        var abortedByCriticalError = false

        for (row in pendingItems) {
            if (TransferQueueController.paused.value) {
                db.operations().upsert(
                    OperationRecord(opId, opType, STATUS_OP_PAUSED, done, total, firstErrCode, System.currentTimeMillis())
                )
                while (TransferQueueController.paused.value && !isStopped && !TransferQueueController.isCancelled(opId)) {
                    delay(150)
                }
                if (!isStopped && !TransferQueueController.isCancelled(opId)) {
                    db.operations().upsert(
                        OperationRecord(opId, opType, STATUS_OP_RUNNING, done, total, firstErrCode, System.currentTimeMillis())
                    )
                }
            }

            if (isStopped || TransferQueueController.isCancelled(opId)) {
                val cancelled = TransferQueueController.isCancelled(opId)
                TransferQueueController.clearCancelled(opId)
                db.operations().upsert(
                    OperationRecord(
                        id = opId,
                        type = opType,
                        status = if (cancelled) STATUS_OP_CANCELLED else STATUS_OP_INTERRUPTED,
                        done = done,
                        total = total,
                        errorCode = firstErrCode,
                        updatedAt = System.currentTimeMillis(),
                    )
                )
                TransferQueueController.notifyChanged()
                val out = workDataOf(
                    KEY_OP_ID to opId,
                    KEY_DONE to done,
                    KEY_SKIPPED to skipped,
                    KEY_FAILED to failed,
                    KEY_TOTAL to total,
                    KEY_MOVE to move,
                    KEY_CANCELLED to cancelled,
                )
                return if (cancelled) Result.failure(out) else Result.retry()
            }

            val parsedSource = safeParseMediaUri(row.sourceUri)
            val entry = parsedSource?.let { ops.inspectDoc(it) }
            if (entry == null) {
                failed++
                if (firstErrCode == null) firstErrCode = "FG-DOC-GONE"
                db.operationItems().updateStatus(
                    id = row.id,
                    status = STATUS_FAILED,
                    destUri = null,
                    errorCode = "FG-DOC-GONE",
                    now = System.currentTimeMillis(),
                )
                db.operations().upsert(
                    OperationRecord(opId, opType, STATUS_OP_RUNNING, done, total, firstErrCode, System.currentTimeMillis())
                )
                setProgress(
                    workDataOf(
                        KEY_OP_ID to opId,
                        KEY_DONE to done,
                        KEY_SKIPPED to skipped,
                        KEY_FAILED to failed,
                        KEY_TOTAL to total,
                        KEY_CURRENT to (parsedSource?.lastPathSegment ?: ""),
                        KEY_MOVE to move,
                    )
                )
                continue
            }

            setProgress(
                workDataOf(
                    KEY_OP_ID to opId,
                    KEY_DONE to done,
                    KEY_SKIPPED to skipped,
                    KEY_FAILED to failed,
                    KEY_TOTAL to total,
                    KEY_CURRENT to entry.name,
                    KEY_MOVE to move,
                )
            )

            ops.transfer(
                srcTree = srcTree,
                items = listOf(entry),
                dstTree = dstTree,
                dstParentDocId = dstParent,
                move = move,
                policy = policy,
                srcParentDocId = srcParent,
                paused = TransferQueueController.paused,
                onItemResult = { _, ok, destStr, errCode ->
                    val status = when {
                        ok && destStr == null && errCode == null -> STATUS_SKIPPED
                        ok -> STATUS_DONE
                        else -> STATUS_FAILED
                    }
                    when (status) {
                        STATUS_SKIPPED -> skipped++
                        STATUS_DONE -> done++
                        else -> {
                            failed++
                            if (firstErrCode == null && errCode != null) firstErrCode = errCode
                        }
                    }
                    kotlinx.coroutines.runBlocking {
                        db.operationItems().updateStatus(
                            id = row.id,
                            status = status,
                            destUri = destStr,
                            errorCode = errCode,
                            now = System.currentTimeMillis(),
                        )
                    }
                },
            ).collect { ev ->
                if (ev is OpEvent.Aborted) {
                    abortedByCriticalError = true
                    if (firstErrCode == null) firstErrCode = ev.error.code
                    LocalDiagnostics.recordEvent(applicationContext, ev.error.code, "transfer_worker", ev.error.userTitle())
                }
            }

            db.operations().upsert(
                OperationRecord(opId, opType, STATUS_OP_RUNNING, done, total, firstErrCode, System.currentTimeMillis())
            )
            setProgress(
                workDataOf(
                    KEY_OP_ID to opId,
                    KEY_DONE to done,
                    KEY_SKIPPED to skipped,
                    KEY_FAILED to failed,
                    KEY_TOTAL to total,
                    KEY_CURRENT to entry.name,
                    KEY_MOVE to move,
                )
            )

            if (abortedByCriticalError) break
        }

        val finalRows = db.operationItems().forOperation(opId)
        val finalDone = finalRows.count { it.status == STATUS_DONE }
        val finalSkipped = finalRows.count { it.status == STATUS_SKIPPED }
        val finalFailed = finalRows.count { it.status == STATUS_FAILED }
        val finalPending = finalRows.count { it.status == STATUS_PENDING }
        val finalStatus = when {
            abortedByCriticalError || finalPending > 0 -> STATUS_OP_INTERRUPTED
            finalFailed > 0 && finalDone > 0 -> STATUS_OP_PARTIAL
            finalFailed > 0 -> STATUS_OP_FAILED
            else -> STATUS_OP_COMPLETED
        }
        db.operations().upsert(
            OperationRecord(
                id = opId,
                type = opType,
                status = finalStatus,
                done = finalDone,
                total = total,
                errorCode = firstErrCode,
                updatedAt = System.currentTimeMillis(),
            )
        )
        if (finalStatus == STATUS_OP_COMPLETED) {
            TransferJobStore.remove(applicationContext, opId)
        }
        TransferQueueController.setPaused(false)
        TransferQueueController.clearCancelled(opId)
        TransferQueueController.notifyChanged()
        postCompletionNotification(opType, finalStatus, finalDone, total, finalFailed)

        val output = workDataOf(
            KEY_OP_ID to opId,
            KEY_DONE to finalDone,
            KEY_SKIPPED to finalSkipped,
            KEY_FAILED to finalFailed,
            KEY_TOTAL to total,
            KEY_MOVE to move,
            KEY_ERROR_CODE to firstErrCode,
        )
        return if (finalStatus == STATUS_OP_FAILED || finalStatus == STATUS_OP_INTERRUPTED) {
            Result.failure(output)
        } else {
            Result.success(output)
        }
    }

    private fun postCompletionNotification(
        opType: String,
        status: String,
        done: Int,
        total: Int,
        failed: Int,
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channelId = "far_transfers"
            val ch = NotificationChannel(channelId, "File Transfers", NotificationManager.IMPORTANCE_LOW)
            nm.createNotificationChannel(ch)
            val title = when (status) {
                STATUS_OP_COMPLETED -> "$opType completed ($done/$total)"
                STATUS_OP_PARTIAL -> "$opType finished with $failed failure(s)"
                STATUS_OP_INTERRUPTED -> "$opType interrupted ($done/$total saved)"
                else -> "$opType failed ($failed item(s))"
            }
            val notif = NotificationCompat.Builder(applicationContext, channelId)
                .setSmallIcon(R.drawable.ic_theme_tile)
                .setContentTitle(title)
                .setAutoCancel(true)
                .build()
            nm.notify(NOTIFICATION_ID, notif)
        }
    }

    companion object {
        const val KEY_OP_ID = "op_id"
        const val KEY_SRC_TREE = "src_tree"
        const val KEY_DST_TREE = "dst_tree"
        const val KEY_SRC_PARENT = "src_parent"
        const val KEY_DST_PARENT = "dst_parent"
        const val KEY_MOVE = "move"
        const val KEY_POLICY = "policy"
        const val KEY_DONE = "done"
        const val KEY_SKIPPED = "skipped"
        const val KEY_FAILED = "failed"
        const val KEY_TOTAL = "total"
        const val KEY_CURRENT = "current"
        const val KEY_CANCELLED = "cancelled"
        const val KEY_ERROR_CODE = "error_code"

        const val STATUS_PENDING = "PENDING"
        const val STATUS_DONE = "DONE"
        const val STATUS_FAILED = "FAILED"
        const val STATUS_SKIPPED = "SKIPPED"

        const val STATUS_OP_QUEUED = "Queued"
        const val STATUS_OP_RUNNING = "Running"
        const val STATUS_OP_PAUSED = "Paused"
        const val STATUS_OP_COMPLETED = "Completed"
        const val STATUS_OP_PARTIAL = "Partial"
        const val STATUS_OP_FAILED = "Failed"
        const val STATUS_OP_CANCELLED = "Cancelled"
        const val STATUS_OP_INTERRUPTED = "Interrupted"

        const val TYPE_COPY = "Copy"
        const val TYPE_MOVE = "Move"
        const val WORK_TAG = "far_transfer"
        private const val NOTIFICATION_ID = 4102

        fun uniqueWorkName(opId: String): String = "far_transfer_$opId"

        suspend fun enqueue(
            ctx: Context,
            db: FarDatabase,
            srcTree: Uri,
            dstTree: Uri,
            srcParentDocId: String?,
            dstParentDocId: String,
            items: List<DocEntry>,
            move: Boolean,
            policy: Collision,
        ): String {
            val opId = UUID.randomUUID().toString()
            val ops = DocumentOps(ctx.contentResolver)
            val now = System.currentTimeMillis()
            val spec = TransferJobSpec(
                opId = opId,
                srcTree = srcTree.toString(),
                dstTree = dstTree.toString(),
                srcParentDocId = srcParentDocId,
                dstParentDocId = dstParentDocId,
                move = move,
                policy = policy.name,
            )
            TransferJobStore.save(ctx, spec)
            db.operations().upsert(
                OperationRecord(
                    id = opId,
                    type = if (move) TYPE_MOVE else TYPE_COPY,
                    status = STATUS_OP_QUEUED,
                    done = 0,
                    total = items.size,
                    errorCode = null,
                    updatedAt = now,
                )
            )
            db.operationItems().upsertAll(
                items.map { e ->
                    OperationItemEntity(
                        operationId = opId,
                        sourceUri = ops.docUri(srcTree, e.docId).toString(),
                        status = STATUS_PENDING,
                        updatedAt = now,
                    )
                }
            )
            enqueueSpec(ctx, spec)
            return opId
        }

        suspend fun resumeOrRetry(
            ctx: Context,
            db: FarDatabase,
            opId: String,
            retryFailed: Boolean = true,
        ): String? {
            val spec = TransferJobStore.get(ctx, opId) ?: return null
            val now = System.currentTimeMillis()
            if (retryFailed) {
                db.operationItems().resetFailedToPending(opId, now)
            }
            val rows = db.operationItems().forOperation(opId)
            val pending = rows.count { it.status == STATUS_PENDING }
            if (pending == 0) return null
            val done = rows.count { it.status == STATUS_DONE }
            TransferQueueController.clearCancelled(opId)
            TransferQueueController.setPaused(false)
            db.operations().upsert(
                OperationRecord(
                    id = opId,
                    type = if (spec.move) TYPE_MOVE else TYPE_COPY,
                    status = STATUS_OP_QUEUED,
                    done = done,
                    total = rows.size,
                    errorCode = null,
                    updatedAt = now,
                )
            )
            enqueueSpec(ctx, spec)
            return opId
        }

        fun cancel(ctx: Context, opId: String) {
            TransferQueueController.markCancelled(opId)
            TransferQueueController.setPaused(false)
            WorkManager.getInstance(ctx.applicationContext).cancelUniqueWork(uniqueWorkName(opId))
        }

        private fun enqueueSpec(ctx: Context, spec: TransferJobSpec) {
            val data = Data.Builder()
                .putString(KEY_OP_ID, spec.opId)
                .putString(KEY_SRC_TREE, spec.srcTree)
                .putString(KEY_DST_TREE, spec.dstTree)
                .putString(KEY_SRC_PARENT, spec.srcParentDocId)
                .putString(KEY_DST_PARENT, spec.dstParentDocId)
                .putBoolean(KEY_MOVE, spec.move)
                .putString(KEY_POLICY, spec.policy)
                .build()
            val req = OneTimeWorkRequestBuilder<FileTransferWorker>()
                .addTag(WORK_TAG)
                .setInputData(data)
                .build()
            WorkManager.getInstance(ctx.applicationContext).enqueueUniqueWork(
                uniqueWorkName(spec.opId),
                ExistingWorkPolicy.REPLACE,
                req,
            )
        }
    }
}
