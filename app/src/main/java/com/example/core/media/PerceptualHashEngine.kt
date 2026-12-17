package com.example.core.media

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.core.common.FarImageSampling
import com.example.core.database.AssetAvailability
import com.example.core.database.FarDatabase
import com.example.core.database.MediaAssetEntity
import com.example.feature.duplicates.DupItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

data class SimilarGroup(
    val id: String,
    val items: List<DupItem>,
    val bestId: Long,
    val minSimilarityPercent: Int,
)

sealed interface SimilarScan {
    data class Progress(val hashed: Int, val total: Int) : SimilarScan
    data class Done(val hashedPhotos: List<Pair<DupItem, Long>>) : SimilarScan
}

/**
 * Pure offline 64-bit Difference Hash (dHash) perceptual similarity engine.
 * Computes an 8x8 horizontal luminance gradient signature per photo, caches hashes
 * in [MediaAssetEntity.perceptualHash], and clusters visually similar photos in-memory
 * without network calls or external ML models.
 */
object PerceptualHashEngine {

    /**
     * Computes a 64-bit difference hash (dHash) from an arbitrary [Bitmap].
     * Scales to 9x8 and compares horizontal luminance steps (left > right).
     */
    fun dHashFromBitmap(bitmap: Bitmap): Long {
        if (bitmap.width <= 0 || bitmap.height <= 0) return 0L
        val scaled = if (bitmap.width == 9 && bitmap.height == 8) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, 9, 8, true)
        }
        return try {
            val pixels = IntArray(9 * 8)
            scaled.getPixels(pixels, 0, 9, 0, 0, 9, 8)
            var hash = 0L
            var bit = 0
            for (y in 0 until 8) {
                val rowOff = y * 9
                for (x in 0 until 8) {
                    val left = luma(pixels[rowOff + x])
                    val right = luma(pixels[rowOff + x + 1])
                    if (left > right) {
                        hash = hash or (1L shl bit)
                    }
                    bit++
                }
            }
            hash
        } finally {
            if (scaled !== bitmap) {
                scaled.recycle()
            }
        }
    }

    private fun luma(argb: Int): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (299 * r + 587 * g + 114 * b)
    }

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    fun similarityPercent(distance: Int): Int = ((64 - distance.coerceIn(0, 64)) * 100) / 64

    fun computeForUri(resolver: ContentResolver, row: MediaRow): Long? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(row.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val sample = FarImageSampling.calculateInSampleSize(
                srcWidth = bounds.outWidth,
                srcHeight = bounds.outHeight,
                reqWidth = 72,
                reqHeight = 72,
            )
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = resolver.openInputStream(row.uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null
            try {
                dHashFromBitmap(bmp)
            } finally {
                bmp.recycle()
            }
        }.getOrNull()
    }

    fun scanAndHash(
        resolver: ContentResolver,
        db: FarDatabase?,
        rows: List<MediaRow>,
        favorites: Set<Long>,
        inAlbums: Set<Long>,
    ): Flow<SimilarScan> = flow {
        val photos = rows.filter { !it.isVideo }
        val dao = db?.mediaAssets()
        val cachedMap = if (dao != null && photos.isNotEmpty()) {
            runCatching { dao.withPerceptualHashes().associateBy { it.mediaStoreId } }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }

        val hashed = ArrayList<Pair<DupItem, Long>>(photos.size)
        val toPersist = ArrayList<MediaAssetEntity>()
        val now = System.currentTimeMillis()

        photos.forEachIndexed { idx, row ->
            currentCoroutineContext().ensureActive()
            if (idx % 6 == 0 || idx == photos.lastIndex) {
                emit(SimilarScan.Progress(idx + 1, photos.size))
            }
            val modSec = if (row.dateModifiedSec > 0L) row.dateModifiedSec else row.takenMs / 1000L
            val cached = cachedMap[row.id]
            val existingHash = cached?.takeIf {
                it.perceptualHash != null &&
                    it.sizeBytes == row.sizeBytes &&
                    (it.dateModifiedSec == modSec || modSec == 0L)
            }?.perceptualHash

            val dHash = existingHash ?: computeForUri(resolver, row)?.also { computed ->
                if (dao != null) {
                    toPersist += MediaAssetEntity(
                        mediaStoreId = row.id,
                        contentUri = row.uri.toString(),
                        displayName = row.name,
                        relativePath = row.relativePath.orEmpty(),
                        mimeType = row.mime,
                        sizeBytes = row.sizeBytes,
                        width = row.width,
                        height = row.height,
                        durationMs = row.durationMs,
                        sha256 = cached?.sha256,
                        perceptualHash = computed,
                        capturedByFar = cached?.capturedByFar ?: false,
                        isTrashed = false,
                        dateTakenMs = row.takenMs,
                        dateModifiedSec = modSec,
                        lastSeenAt = now,
                        availability = AssetAvailability.PRESENT,
                    )
                }
            }
            if (dHash != null) {
                hashed += DupItem(row, row.id in favorites, row.id in inAlbums) to dHash
            }
        }

        if (dao != null && toPersist.isNotEmpty()) {
            runCatching {
                val farIds = dao.allIdsWithCapturedByFar().toHashSet()
                toPersist.chunked(200).forEach { chunk ->
                    dao.upsertAll(chunk.map { it.copy(capturedByFar = it.capturedByFar || it.mediaStoreId in farIds) })
                }
            }
        }
        emit(SimilarScan.Done(hashed))
    }.flowOn(Dispatchers.IO)

    /**
     * Star-clustering around quality-ranked anchors prevents transitive chaining across large galleries.
     */
    fun clusterSimilar(
        hashedPhotos: List<Pair<DupItem, Long>>,
        maxHammingDistance: Int = 8,
    ): List<SimilarGroup> {
        if (hashedPhotos.size < 2) return emptyList()
        val ordered = hashedPhotos.sortedWith(
            compareByDescending<Pair<DupItem, Long>> { it.first.protected }
                .thenByDescending { it.first.row.width.toLong() * it.first.row.height.toLong() }
                .thenByDescending { it.first.row.sizeBytes }
        )
        val assigned = BooleanArray(ordered.size)
        val groups = ArrayList<SimilarGroup>()

        for (i in ordered.indices) {
            if (assigned[i]) continue
            val (anchorItem, anchorHash) = ordered[i]
            val cluster = ArrayList<DupItem>()
            cluster += anchorItem
            var worstDistance = 0
            for (j in i + 1 until ordered.size) {
                if (assigned[j]) continue
                val (candItem, candHash) = ordered[j]
                val dist = hammingDistance(anchorHash, candHash)
                if (dist <= maxHammingDistance) {
                    assigned[j] = true
                    cluster += candItem
                    if (dist > worstDistance) worstDistance = dist
                }
            }
            if (cluster.size >= 2) {
                assigned[i] = true
                groups += SimilarGroup(
                    id = "sim_${anchorItem.row.id}_$worstDistance",
                    items = cluster,
                    bestId = anchorItem.row.id,
                    minSimilarityPercent = similarityPercent(worstDistance),
                )
            }
        }
        return groups.sortedByDescending { it.items.sumOf { d -> d.row.sizeBytes } }
    }
}
