package com.example.core.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import com.example.core.common.safeMediaStore
import com.example.core.common.safeRoom
import com.example.core.common.userTitle
import com.example.core.database.AssetAvailability
import com.example.core.database.FarDatabase
import com.example.core.database.MediaAssetEntity
import com.example.core.database.ScanCheckpointEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

data class ScanSummary(
    val syncedCount: Int,
    val prunedCount: Int,
)

/**
 * Reconciles MediaStore source-of-truth rows into Room `media_asset` for canonical identity,
 * Far Camera capture provenance (`capturedByFar`), and fast incremental scanning.
 */
object MediaScanner {
    const val SCOPE_MEDIA_STORE = "media_store"

    private val _mutations = MutableSharedFlow<Long>(extraBufferCapacity = 16)
    val mutations: SharedFlow<Long> = _mutations.asSharedFlow()
    private val pendingRefresh = AtomicBoolean(false)

    fun notifyMediaChanged() {
        pendingRefresh.set(true)
        _mutations.tryEmit(System.currentTimeMillis())
    }

    fun consumePendingRefresh(): Boolean = pendingRefresh.getAndSet(false)

    suspend fun syncIncremental(
        ctx: Context,
        db: FarDatabase,
        dataSource: MediaDataSource = ContentResolverMediaDataSource(ctx.contentResolver) {
            MediaStore.getVersion(ctx).hashCode().toLong()
        },
        chunkSize: Int = ChunkedMediaIterator.DEFAULT_CHUNK_SIZE,
    ): FarResult<ScanSummary> = withContext(Dispatchers.IO) {
        safeMediaStore(timeoutMs = 30_000L) {
            val now = System.currentTimeMillis()
            val dao = db.mediaAssets()
            val farIds = dao.allIdsWithCapturedByFar().toHashSet()
            val cachedShaById = dao.withSha256().associateBy { it.mediaStoreId }
            val safeChunk = chunkSize.coerceIn(ChunkedMediaIterator.MIN_CHUNK_SIZE, ChunkedMediaIterator.MAX_CHUNK_SIZE)
            val versionHash = dataSource.mediaStoreVersion()
            var offset = 0
            var totalSynced = 0
            var maxId = 0L

            while (true) {
                currentCoroutineContext().ensureActive()
                val batch = dataSource.query(
                    filter = MediaFilter(),
                    sort = SortKey.Taken,
                    descending = true,
                    offset = offset,
                    limit = safeChunk,
                )
                if (batch.isEmpty()) break
                val entities = batch.map { r ->
                    if (r.id > maxId) maxId = r.id
                    val modSec = if (r.dateModifiedSec > 0L) r.dateModifiedSec else r.takenMs / 1000L
                    val prev = cachedShaById[r.id]
                    val cachedSha = if (prev != null && prev.sizeBytes == r.sizeBytes && prev.dateModifiedSec == modSec) {
                        prev.sha256
                    } else {
                        null
                    }
                    MediaAssetEntity(
                        mediaStoreId = r.id,
                        contentUri = r.uri.toString(),
                        displayName = r.name,
                        relativePath = r.relativePath.orEmpty(),
                        mimeType = r.mime,
                        sizeBytes = r.sizeBytes,
                        width = r.width,
                        height = r.height,
                        durationMs = r.durationMs,
                        sha256 = cachedSha,
                        capturedByFar = r.id in farIds,
                        isTrashed = false,
                        dateTakenMs = r.takenMs,
                        dateModifiedSec = modSec,
                        lastSeenAt = now,
                        availability = AssetAvailability.PRESENT,
                    )
                }
                dao.upsertAll(entities)
                totalSynced += entities.size
                db.scanCheckpoints().upsert(
                    ScanCheckpointEntity(
                        scope = SCOPE_MEDIA_STORE,
                        lastSyncedAt = now,
                        lastGeneration = versionHash,
                        lastMediaId = maxId,
                        scannedCount = totalSynced,
                    )
                )
                if (batch.size < safeChunk) break
                offset += batch.size
            }

            val pruned = dao.deleteNotSeenSince(now)
            db.scanCheckpoints().upsert(
                ScanCheckpointEntity(
                    scope = SCOPE_MEDIA_STORE,
                    lastSyncedAt = now,
                    lastGeneration = versionHash,
                    lastMediaId = maxId,
                    scannedCount = totalSynced,
                )
            )
            ScanSummary(syncedCount = totalSynced, prunedCount = pruned)
        }.also { res ->
            when (res) {
                is FarResult.Ok -> LocalDiagnostics.recordBreadcrumb(ctx, "scanner", "sync_incremental")
                is FarResult.Err -> {
                    LocalDiagnostics.recordEvent(ctx, res.error.code, "media_scanner", res.error.userTitle())
                    LocalDiagnostics.recordBreadcrumb(ctx, "scanner", "sync_incremental", res.error.code)
                }
            }
        }
    }

    suspend fun markCapturedByFar(ctx: Context, db: FarDatabase, uri: Uri): FarResult<Unit> = withContext(Dispatchers.IO) {
        safeRoom {
            val id = ContentUris.parseId(uri)
            val existing = db.mediaAssets().get(id)
            if (existing != null) {
                db.mediaAssets().markCapturedByFar(id)
            } else {
                db.mediaAssets().upsertAll(
                    listOf(
                        MediaAssetEntity(
                            mediaStoreId = id,
                            contentUri = uri.toString(),
                            displayName = uri.lastPathSegment ?: "FAR_$id",
                            relativePath = "DCIM/Camera/",
                            mimeType = ctx.contentResolver.getType(uri) ?: "image/jpeg",
                            sizeBytes = 0L,
                            capturedByFar = true,
                            isTrashed = false,
                            dateTakenMs = System.currentTimeMillis(),
                            dateModifiedSec = System.currentTimeMillis() / 1000L,
                            lastSeenAt = System.currentTimeMillis(),
                            availability = AssetAvailability.PRESENT,
                        )
                    )
                )
            }
        }.also { res ->
            notifyMediaChanged()
            if (res is FarResult.Err) {
                LocalDiagnostics.recordBreadcrumb(ctx, "scanner", "mark_captured_by_far", res.error.code)
            }
        }
    }
}
