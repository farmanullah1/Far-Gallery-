package com.example.core.database

import android.content.Context
import com.example.core.common.ErrorCause
import com.example.core.common.ErrorLogEngine
import com.example.core.common.ErrorLogRecord
import com.example.core.common.ErrorSeverity
import com.example.core.common.ErrorStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

fun ErrorLogRecord.toEntity(): ErrorLogEntity = ErrorLogEntity(
    id = id,
    timestampMs = timestampMs,
    appVersion = appVersion,
    deviceModel = deviceModel,
    osVersion = osVersion,
    errorCode = errorCode,
    errorMessage = errorMessage,
    stackTrace = stackTrace,
    contextSummary = contextSummary,
    cause = cause.storageKey,
    severity = severity.storageKey,
    status = status.storageKey,
    isFatal = isFatal,
    stepsToReproduceJson = ErrorLogEngine.encodeSteps(stepsToReproduce),
)

fun ErrorLogEntity.toRecord(): ErrorLogRecord = ErrorLogRecord(
    id = id,
    timestampMs = timestampMs,
    appVersion = appVersion,
    deviceModel = deviceModel,
    osVersion = osVersion,
    errorCode = errorCode,
    errorMessage = errorMessage,
    stackTrace = stackTrace,
    contextSummary = contextSummary,
    cause = ErrorCause.fromKey(cause),
    severity = ErrorSeverity.fromKey(severity),
    status = ErrorStatus.fromKey(status),
    isFatal = isFatal,
    stepsToReproduce = ErrorLogEngine.decodeSteps(stepsToReproduceJson),
)

/**
 * Offline repository unifying the crash-safe JSON spool (`error_log_spool.json`) and Room (`error_log`).
 * Spooled fatal/early-boot records drain atomically into Room whenever flushed or initialized.
 */
class ErrorLogRepository(
    private val appContext: Context,
    private val dao: ErrorLogDao,
) {
    val logs: Flow<List<ErrorLogRecord>> = dao.observeAll().map { rows -> rows.map { it.toRecord() } }
    val openCount: Flow<Int> = dao.openCount()
    val openCrashCount: Flow<Int> = dao.openCrashCount()

    suspend fun flushSpool(): Int = spoolFlushMutex.withLock {
        val pending = ErrorLogEngine.drainSpool(appContext)
        if (pending.isEmpty()) return 0
        runCatching {
            dao.insertAndTrim(pending.map { it.toEntity() })
            pending.size
        }.getOrElse {
            // Re-spool if Room insert failed unexpectedly so no crash record is ever lost.
            pending.forEach { ErrorLogEngine.appendToSpoolSync(appContext, it) }
            0
        }
    }

    suspend fun record(record: ErrorLogRecord) {
        runCatching {
            dao.insertAndTrim(listOf(record.toEntity()))
        }.onFailure {
            ErrorLogEngine.appendToSpoolSync(appContext, record)
        }
    }

    suspend fun updateStatus(id: String, status: ErrorStatus) {
        dao.updateStatus(id, status.storageKey)
    }

    suspend fun deleteEntry(id: String) {
        dao.deleteById(id)
    }

    suspend fun clearResolved() {
        dao.clearResolved()
    }

    suspend fun clearAll() = spoolFlushMutex.withLock {
        dao.clearAll()
        ErrorLogEngine.clearSpool(appContext)
    }

    suspend fun allSnapshot(): List<ErrorLogRecord> =
        dao.allSnapshot().map { it.toRecord() }

    companion object {
        private val spoolFlushMutex = Mutex()
    }
}
