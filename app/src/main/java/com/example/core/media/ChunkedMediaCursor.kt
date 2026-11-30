package com.example.core.media

import com.example.core.database.ScanCheckpointDao
import com.example.core.database.ScanCheckpointEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Resumable cursor-style chunked media iterator reading 500–2,000 rows per step and persisting
 * its Room [ScanCheckpointEntity] after each committed chunk so work survives process death.
 */
class ChunkedMediaIterator(
    private val dataSource: MediaDataSource,
    private val checkpointDao: ScanCheckpointDao,
    private val scope: String,
    private val filter: MediaFilter = MediaFilter(),
    private val sort: SortKey = SortKey.Taken,
    private val descending: Boolean = true,
    rawChunkSize: Int = DEFAULT_CHUNK_SIZE,
) {
    val chunkSize: Int = rawChunkSize.coerceIn(MIN_CHUNK_SIZE, MAX_CHUNK_SIZE)

    suspend fun currentOffset(): Int =
        (checkpointDao.get(scope)?.scannedCount ?: 0).coerceAtLeast(0)

    suspend fun resetCheckpoint() {
        checkpointDao.upsert(
            ScanCheckpointEntity(
                scope = scope,
                lastSyncedAt = System.currentTimeMillis(),
                lastGeneration = dataSource.mediaStoreVersion(),
                lastMediaId = 0L,
                scannedCount = 0,
            )
        )
    }

    /** Reads the next chunk starting from the saved checkpoint offset and advances the checkpoint. */
    suspend fun nextChunk(nowMs: Long = System.currentTimeMillis()): List<MediaRow> {
        currentCoroutineContext().ensureActive()
        val offset = currentOffset()
        val batch = dataSource.query(
            filter = filter,
            sort = sort,
            descending = descending,
            offset = offset,
            limit = chunkSize,
        )
        if (batch.isNotEmpty()) {
            checkpointDao.upsert(
                ScanCheckpointEntity(
                    scope = scope,
                    lastSyncedAt = nowMs,
                    lastGeneration = dataSource.mediaStoreVersion(),
                    lastMediaId = batch.last().id,
                    scannedCount = offset + batch.size,
                )
            )
        }
        return batch
    }

    /**
     * Iterates all remaining chunks from the current checkpoint, invoking [onChunk] on each chunk
     * and saving progress to Room after every chunk finishes.
     */
    suspend fun runToCompletion(
        resetIfCompletedPreviously: Boolean = false,
        onChunk: suspend (offset: Int, chunk: List<MediaRow>) -> Unit,
    ): Int {
        var offset = currentOffset()
        var processedThisRun = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val batch = dataSource.query(
                filter = filter,
                sort = sort,
                descending = descending,
                offset = offset,
                limit = chunkSize,
            )
            if (batch.isEmpty()) {
                if (processedThisRun == 0 && offset > 0 && resetIfCompletedPreviously) {
                    resetCheckpoint()
                    offset = 0
                    continue
                }
                break
            }
            onChunk(offset, batch)
            offset += batch.size
            processedThisRun += batch.size
            checkpointDao.upsert(
                ScanCheckpointEntity(
                    scope = scope,
                    lastSyncedAt = System.currentTimeMillis(),
                    lastGeneration = dataSource.mediaStoreVersion(),
                    lastMediaId = batch.last().id,
                    scannedCount = offset,
                )
            )
            if (batch.size < chunkSize) break
        }
        return processedThisRun
    }

    companion object {
        const val MIN_CHUNK_SIZE = 500
        const val DEFAULT_CHUNK_SIZE = 1000
        const val MAX_CHUNK_SIZE = 2000
    }
}
