package com.example.core.database

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.example.core.common.FarError
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import kotlinx.coroutines.flow.Flow
import java.io.File

/** App-owned metadata only. MediaStore stays the source of truth for public media; vault metadata stays isolated from backups and search. */
@Entity(tableName = "album")
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String? = null,
    val createdAt: Long,
    val pinned: Boolean = false,
    val sortOrder: Int = 0,
    val coverMediaId: Long? = null,
)

@Entity(tableName = "album_media", primaryKeys = ["albumId", "mediaId"], indices = [Index("mediaId")])
data class AlbumMediaRef(val albumId: Long, val mediaId: Long, val position: Int = 0)

@Entity(tableName = "favorite")
data class FavoriteEntity(@PrimaryKey val mediaId: Long, val addedAt: Long)

@Entity(tableName = "tag")
data class TagEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val color: Int = 0xFF0A84FF.toInt())

@Fts4(contentEntity = TagEntity::class)
@Entity(tableName = "tag_fts")
data class TagFtsEntity(
    val name: String,
)

@Entity(tableName = "media_tag", primaryKeys = ["mediaId", "tagId"], indices = [Index("tagId")])
data class MediaTagRef(val mediaId: Long, val tagId: Long)

@Entity(tableName = "excluded_folder")
data class ExcludedFolder(@PrimaryKey val relativePath: String)

@Entity(tableName = "recent_view")
data class RecentView(@PrimaryKey val mediaId: Long, val viewedAt: Long)

@Entity(tableName = "search_history")
data class SearchHistory(@PrimaryKey val query: String, val at: Long)

@Entity(tableName = "saved_search")
data class SavedSearch(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val queryJson: String)

@Entity(tableName = "folder_grant")
data class FolderGrant(@PrimaryKey val treeUri: String, val displayName: String, val addedAt: Long, val lastValidated: Long = 0)

@Entity(tableName = "file_favorite")
data class FileFavorite(@PrimaryKey val documentUri: String, val name: String)

@Entity(tableName = "edit_recipe", indices = [Index("mediaId")])
data class EditRecipe(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Long,
    val sourceSize: Long,
    val operationsJson: String,
    val outputUri: String?,
    val version: Int = 1,
    val updatedAt: Long,
)

@Entity(tableName = "ocr_index")
data class OcrIndexEntity(
    @PrimaryKey val mediaId: Long,
    val mediaUri: String,
    val extractedText: String,
    val indexedAt: Long,
)

@Fts4(contentEntity = OcrIndexEntity::class)
@Entity(tableName = "ocr_fts")
data class OcrFtsEntity(
    val extractedText: String,
)

object AssetAvailability {
    const val PRESENT = "PRESENT"
    const val MISSING = "MISSING"
}

/** Canonical asset reconciliation row linking MediaStore / SAF URIs, fingerprints, and Far Camera provenance. */
@Entity(
    tableName = "media_asset",
    indices = [
        Index("contentUri"),
        Index("relativePath"),
        Index("sha256"),
        Index(value = ["isTrashed", "dateTakenMs"]),
    ],
)
data class MediaAssetEntity(
    @PrimaryKey val mediaStoreId: Long,
    val contentUri: String,
    val displayName: String,
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val sha256: String? = null,
    val capturedByFar: Boolean = false,
    val isTrashed: Boolean = false,
    val dateTakenMs: Long = 0L,
    val dateModifiedSec: Long = 0L,
    val lastSeenAt: Long = 0L,
    val availability: String = AssetAvailability.PRESENT,
    val perceptualHash: Long? = null,
)

@Fts4(contentEntity = MediaAssetEntity::class)
@Entity(tableName = "media_asset_fts")
data class MediaAssetFtsEntity(
    val displayName: String,
    val relativePath: String,
)

@Entity(
    tableName = "selection_session",
    primaryKeys = ["sessionId", "mediaId"],
    indices = [Index("sessionId")],
)
data class SelectionSessionEntity(
    val sessionId: String,
    val mediaId: Long,
    val addedAt: Long,
)

/** Per-folder visibility, timeline exclusion, and OCR rules. */
@Entity(tableName = "folder_rule")
data class FolderRuleEntity(
    @PrimaryKey val relativePath: String,
    val hidden: Boolean = false,
    val excludedFromTimeline: Boolean = false,
    val excludedFromOcr: Boolean = false,
    val updatedAt: Long = 0L,
)

/** Incremental MediaStore & OCR cursor checkpoint. */
@Entity(tableName = "scan_checkpoint")
data class ScanCheckpointEntity(
    @PrimaryKey val scope: String,
    val lastSyncedAt: Long,
    val lastGeneration: Long = 0L,
    val lastMediaId: Long = 0L,
    val scannedCount: Int = 0,
)

/** Quarantined unreadable/corrupt media or file references for recovery display. */
@Entity(tableName = "quarantine_item")
data class QuarantineItemEntity(
    @PrimaryKey val sourceUri: String,
    val displayName: String,
    val reason: String,
    val errorCode: String,
    val createdAt: Long,
)

/** Operation journal: written BEFORE long work starts so process death can be detected and recovered. */
@Entity(tableName = "operation")
data class OperationRecord(
    @PrimaryKey val id: String,
    val type: String,
    val status: String, // Queued|Running|Paused|Completed|Cancelled|Failed|Interrupted
    val done: Int,
    val total: Int,
    val errorCode: String?,
    val updatedAt: Long,
)

/** Per-item operation journal for crash-safe pause/resume across SAF copy/move/export and Vault handoff jobs. */
@Entity(
    tableName = "operation_item",
    indices = [
        Index("operationId"),
        Index("vaultTransferId"),
    ],
)
data class OperationItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operationId: String,
    val sourceUri: String,
    val destUri: String? = null,
    val status: String, // Pending|Done|Failed|Skipped
    val errorCode: String? = null,
    val updatedAt: Long,
    val vaultTransferId: String? = null,
    val vaultStatus: String? = null,
    val sourceDeleteResult: String? = null,
    val contentSha256: String? = null,
)

/** Private Vault encrypted media item pointing to an AES-256-GCM blob inside internal app storage. */
@Entity(
    tableName = "vault_item",
    indices = [Index("createdAt")],
)
data class VaultItemEntity(
    @PrimaryKey val id: String,
    val encryptedFileName: String,
    val ivHex: String,
    val originalName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isVideo: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val createdAt: Long,
    val originalUri: String? = null,
)

/** Hardware-encrypted personal Identity Document record (Passport, National ID, Driver's License, Insurance, Custom). */
@Entity(
    tableName = "identity_doc",
    indices = [Index("expiryDateMs")],
)
data class IdentityDocEntity(
    @PrimaryKey val id: String,
    val docType: String,
    val title: String,
    val holderName: String,
    val docNumberCipherB64: String,
    val docNumberIvHex: String,
    val issuer: String,
    val issuedDateMs: Long? = null,
    val expiryDateMs: Long? = null,
    val notesCipherB64: String? = null,
    val notesIvHex: String? = null,
    val frontFileName: String? = null,
    val frontIvHex: String? = null,
    val backFileName: String? = null,
    val backIvHex: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Structured offline diagnostic error & crash log entry (privacy-sanitized, no PII). */
@Entity(
    tableName = "error_log",
    indices = [
        Index("timestampMs"),
        Index("status"),
        Index("severity"),
        Index("cause"),
    ],
)
data class ErrorLogEntity(
    @PrimaryKey val id: String,
    val timestampMs: Long,
    val appVersion: String,
    val deviceModel: String,
    val osVersion: String,
    val errorCode: String,
    val errorMessage: String,
    val stackTrace: String,
    val contextSummary: String,
    val cause: String,
    val severity: String,
    val status: String,
    val isFatal: Boolean,
    val stepsToReproduceJson: String,
)

@Dao
interface AlbumDao {
    @Query("SELECT * FROM album ORDER BY pinned DESC, sortOrder, name")
    fun albums(): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM album")
    suspend fun allSnapshot(): List<AlbumEntity>

    @Query("SELECT * FROM album_media")
    fun allRefs(): Flow<List<AlbumMediaRef>>

    @Query("SELECT * FROM album_media")
    suspend fun allRefsSnapshot(): List<AlbumMediaRef>

    @Query("SELECT mediaId FROM album_media WHERE albumId = :albumId ORDER BY position")
    fun mediaIds(albumId: Long): Flow<List<Long>>

    @Query("SELECT COUNT(*) FROM album_media WHERE albumId = :albumId")
    fun count(albumId: Long): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(a: AlbumEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMedia(refs: List<AlbumMediaRef>)

    @Query("DELETE FROM album_media WHERE albumId = :albumId AND mediaId IN (:ids)")
    suspend fun removeMediaBatch(albumId: Long, ids: List<Long>)

    @androidx.room.Transaction
    suspend fun removeMedia(albumId: Long, ids: List<Long>) {
        if (ids.isEmpty()) return
        ids.distinct().chunked(500).forEach { chunk ->
            removeMediaBatch(albumId, chunk)
        }
    }

    @Query("DELETE FROM album WHERE id = :id")
    suspend fun deleteAlbum(id: Long)

    @Query("DELETE FROM album_media WHERE albumId = :id")
    suspend fun clearAlbum(id: Long)

    @Query("UPDATE album SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("UPDATE album SET pinned = :pinned WHERE id = :id")
    suspend fun pin(id: Long, pinned: Boolean)

    @Query("UPDATE album SET coverMediaId = :mediaId WHERE id = :id")
    suspend fun setCover(id: Long, mediaId: Long?)
}

@Dao
interface FavoriteDao {
    @Query("SELECT mediaId FROM favorite")
    fun ids(): Flow<List<Long>>

    @Query("SELECT * FROM favorite")
    suspend fun allSnapshot(): List<FavoriteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(f: FavoriteEntity)

    @Query("DELETE FROM favorite WHERE mediaId = :id")
    suspend fun remove(id: Long)
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tag ORDER BY name")
    fun allTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tag")
    suspend fun allTagsSnapshot(): List<TagEntity>

    @Query("SELECT * FROM media_tag")
    suspend fun allRefsSnapshot(): List<MediaTagRef>

    @Query("SELECT t.* FROM tag t INNER JOIN media_tag mt ON t.id = mt.tagId WHERE mt.mediaId = :mediaId ORDER BY t.name")
    fun tagsForMedia(mediaId: Long): Flow<List<TagEntity>>

    @Query("SELECT DISTINCT mt.mediaId FROM media_tag mt INNER JOIN tag t ON t.id = mt.tagId INNER JOIN tag_fts ON t.rowid = tag_fts.rowid WHERE tag_fts MATCH :ftsQuery")
    suspend fun findMediaIdsByTagFts(ftsQuery: String): List<Long>

    suspend fun findMediaIdsByTagQuery(query: String): List<Long> {
        val tokens = Regex("[\\p{L}\\p{N}_]+").findAll(query).map { "${it.value}*" }.toList()
        if (tokens.isEmpty()) return emptyList()
        return runCatching { findMediaIdsByTagFts(tokens.joinToString(" ")) }
            .getOrDefault(emptyList())
    }

    @Query("SELECT mt.mediaId FROM media_tag mt INNER JOIN tag t ON t.id = mt.tagId WHERE LOWER(t.name) = LOWER(:name)")
    suspend fun findMediaIdsByExactTag(name: String): List<Long>

    @Query("SELECT * FROM tag WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTag(tag: TagEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun attach(ref: MediaTagRef)

    @Query("DELETE FROM media_tag WHERE mediaId = :mediaId AND tagId = :tagId")
    suspend fun detach(mediaId: Long, tagId: Long)
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folder_grant ORDER BY addedAt")
    fun grants(): Flow<List<FolderGrant>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(g: FolderGrant)

    @Query("DELETE FROM folder_grant WHERE treeUri = :uri")
    suspend fun remove(uri: String)

    @Query("SELECT * FROM excluded_folder ORDER BY relativePath")
    fun excluded(): Flow<List<ExcludedFolder>>

    @Query("SELECT * FROM excluded_folder")
    suspend fun excludedSnapshot(): List<ExcludedFolder>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun exclude(f: ExcludedFolder)

    @Query("DELETE FROM excluded_folder WHERE relativePath = :p")
    suspend fun include(p: String)

    @Query("SELECT * FROM file_favorite ORDER BY name")
    fun favoriteFolders(): Flow<List<FileFavorite>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavoriteFile(f: FileFavorite)

    @Query("DELETE FROM file_favorite WHERE documentUri = :uri")
    suspend fun removeFavoriteFile(uri: String)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM search_history ORDER BY at DESC LIMIT 20")
    fun recent(): Flow<List<SearchHistory>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(h: SearchHistory)

    @Query("DELETE FROM search_history")
    suspend fun clear()

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun remove(query: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun view(r: RecentView)

    @Query("SELECT mediaId FROM recent_view ORDER BY viewedAt DESC LIMIT 200")
    fun recentViews(): Flow<List<Long>>
}

@Dao
interface OperationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(o: OperationRecord)

    @Query("SELECT * FROM operation WHERE id = :id LIMIT 1")
    suspend fun get(id: String): OperationRecord?

    @Query("SELECT * FROM operation WHERE type = :type ORDER BY updatedAt DESC LIMIT 1")
    fun latestOfType(type: String): Flow<OperationRecord?>

    @Query("UPDATE operation SET status = 'Interrupted', updatedAt = :now WHERE status IN ('Queued','Running','Paused')")
    suspend fun markInterrupted(now: Long)

    @Query("SELECT * FROM operation WHERE status = 'Interrupted'")
    fun interrupted(): Flow<List<OperationRecord>>

    @Query("SELECT * FROM operation ORDER BY updatedAt DESC LIMIT 50")
    fun recent(): Flow<List<OperationRecord>>

    @Query("DELETE FROM operation WHERE id = :id")
    suspend fun dismiss(id: String)

    @Query("DELETE FROM operation")
    suspend fun clearAll()
}

@Dao
interface OperationItemDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<OperationItemEntity>)

    @Query("SELECT * FROM operation_item WHERE operationId = :opId ORDER BY id")
    suspend fun forOperation(opId: String): List<OperationItemEntity>

    @Query("SELECT * FROM operation_item WHERE vaultTransferId = :transferId ORDER BY id")
    suspend fun forVaultTransfer(transferId: String): List<OperationItemEntity>

    @Query("UPDATE operation_item SET status = :status, destUri = :destUri, errorCode = :errorCode, updatedAt = :now WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, destUri: String?, errorCode: String?, now: Long)

    @Query(
        "UPDATE operation_item SET status = :status, vaultStatus = :vaultStatus, contentSha256 = :sha256, " +
            "sourceDeleteResult = :sourceDeleteResult, errorCode = :errorCode, updatedAt = :now WHERE id = :id"
    )
    suspend fun updateVaultItemResult(
        id: Long,
        status: String,
        vaultStatus: String?,
        sha256: String?,
        sourceDeleteResult: String?,
        errorCode: String?,
        now: Long,
    )

    @Query(
        "UPDATE operation_item SET sourceDeleteResult = :sourceDeleteResult, updatedAt = :now " +
            "WHERE operationId = :opId AND sourceUri IN (:uris)"
    )
    suspend fun updateSourceDeleteForUrisBatch(
        opId: String,
        uris: List<String>,
        sourceDeleteResult: String,
        now: Long,
    )

    @androidx.room.Transaction
    suspend fun updateSourceDeleteForUris(
        opId: String,
        uris: List<String>,
        sourceDeleteResult: String,
        now: Long,
    ) {
        if (uris.isEmpty()) return
        uris.distinct().chunked(500).forEach { chunk ->
            updateSourceDeleteForUrisBatch(opId, chunk, sourceDeleteResult, now)
        }
    }

    @Query("UPDATE operation_item SET status = 'PENDING', errorCode = NULL, updatedAt = :now WHERE operationId = :opId AND status = 'FAILED'")
    suspend fun resetFailedToPending(opId: String, now: Long)

    @Query("DELETE FROM operation_item WHERE operationId = :opId")
    suspend fun clearForOperation(opId: String)

    @Query("DELETE FROM operation_item")
    suspend fun clearAll()
}

@Dao
interface EditRecipeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(recipe: EditRecipe): Long

    @Query("SELECT * FROM edit_recipe WHERE mediaId = :mediaId ORDER BY updatedAt DESC LIMIT 1")
    suspend fun latestForMedia(mediaId: Long): EditRecipe?

    @Query("SELECT * FROM edit_recipe")
    suspend fun allSnapshot(): List<EditRecipe>
}

@Dao
interface OcrDao {
    @Query("SELECT * FROM ocr_index WHERE mediaId = :mediaId LIMIT 1")
    suspend fun get(mediaId: Long): OcrIndexEntity?

    @Query("SELECT ocr_index.mediaId FROM ocr_index INNER JOIN ocr_fts ON ocr_index.mediaId = ocr_fts.rowid WHERE ocr_fts MATCH :ftsQuery")
    suspend fun searchIdsFts(ftsQuery: String): List<Long>

    suspend fun searchIds(query: String): List<Long> {
        val tokens = Regex("[\\p{L}\\p{N}_]+").findAll(query).map { "${it.value}*" }.toList()
        if (tokens.isEmpty()) return emptyList()
        return runCatching { searchIdsFts(tokens.joinToString(" ")) }
            .getOrDefault(emptyList())
    }

    @Query("SELECT mediaId FROM ocr_index WHERE mediaId IN (:ids)")
    suspend fun existingIdsBatch(ids: List<Long>): List<Long>

    suspend fun existingIdsChunked(ids: Collection<Long>): Set<Long> {
        if (ids.isEmpty()) return emptySet()
        val out = HashSet<Long>()
        ids.distinct().chunked(500).forEach { chunk ->
            out.addAll(existingIdsBatch(chunk))
        }
        return out
    }

    @Query("SELECT COUNT(*) FROM ocr_index WHERE extractedText != ''")
    fun indexedCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OcrIndexEntity)

    @Query("DELETE FROM ocr_index")
    suspend fun clearAll()
}

@Dao
interface SavedSearchDao {
    @Query("SELECT * FROM saved_search ORDER BY id DESC")
    fun all(): Flow<List<SavedSearch>>

    @Query("SELECT * FROM saved_search")
    suspend fun allSnapshot(): List<SavedSearch>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(search: SavedSearch): Long

    @Query("DELETE FROM saved_search WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface MediaAssetDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(assets: List<MediaAssetEntity>)

    @Query("SELECT * FROM media_asset WHERE mediaStoreId = :id LIMIT 1")
    suspend fun get(id: Long): MediaAssetEntity?

    @Query("SELECT * FROM media_asset WHERE capturedByFar = 1 ORDER BY dateTakenMs DESC")
    fun capturedByFar(): Flow<List<MediaAssetEntity>>

    @Query("UPDATE media_asset SET capturedByFar = 1 WHERE mediaStoreId = :id")
    suspend fun markCapturedByFar(id: Long)

    @Query("UPDATE media_asset SET sha256 = :sha256 WHERE mediaStoreId = :id")
    suspend fun updateSha256(id: Long, sha256: String)

    @Query("SELECT * FROM media_asset WHERE sha256 IS NOT NULL")
    suspend fun withSha256(): List<MediaAssetEntity>

    @Query("UPDATE media_asset SET perceptualHash = :hash WHERE mediaStoreId = :id")
    suspend fun updatePerceptualHash(id: Long, hash: Long)

    @Query("SELECT * FROM media_asset WHERE perceptualHash IS NOT NULL AND isTrashed = 0")
    suspend fun withPerceptualHashes(): List<MediaAssetEntity>

    @Query("SELECT mediaStoreId FROM media_asset WHERE capturedByFar = 1")
    suspend fun allIdsWithCapturedByFar(): List<Long>

    @Query("SELECT * FROM media_asset")
    suspend fun allSnapshot(): List<MediaAssetEntity>

    @Query("SELECT * FROM media_asset WHERE availability = 'MISSING'")
    suspend fun missingAssets(): List<MediaAssetEntity>

    @Query("SELECT * FROM media_asset WHERE availability = 'MISSING'")
    fun missingAssetsFlow(): Flow<List<MediaAssetEntity>>

    @Query("UPDATE media_asset SET availability = :availability WHERE mediaStoreId = :id")
    suspend fun updateAvailability(id: Long, availability: String)

    @Query("UPDATE media_asset SET availability = 'MISSING' WHERE lastSeenAt < :cutoffMs AND mediaStoreId IN (SELECT mediaId FROM album_media UNION SELECT mediaId FROM favorite UNION SELECT mediaId FROM media_tag UNION SELECT mediaId FROM edit_recipe)")
    suspend fun markReferencedMissingNotSeenSince(cutoffMs: Long): Int

    @Query("DELETE FROM media_asset WHERE lastSeenAt < :cutoffMs AND mediaStoreId NOT IN (SELECT mediaId FROM album_media UNION SELECT mediaId FROM favorite UNION SELECT mediaId FROM media_tag UNION SELECT mediaId FROM edit_recipe)")
    suspend fun deleteUnreferencedNotSeenSince(cutoffMs: Long): Int

    @androidx.room.Transaction
    suspend fun deleteNotSeenSince(cutoffMs: Long): Int {
        markReferencedMissingNotSeenSince(cutoffMs)
        return deleteUnreferencedNotSeenSince(cutoffMs)
    }

    @Query("SELECT COUNT(*) FROM media_asset")
    suspend fun count(): Int

    @Query("SELECT media_asset.mediaStoreId FROM media_asset INNER JOIN media_asset_fts ON media_asset.rowid = media_asset_fts.rowid WHERE media_asset_fts MATCH :ftsQuery")
    suspend fun searchIdsFts(ftsQuery: String): List<Long>

    suspend fun searchIdsByNameOrPath(query: String): List<Long> {
        val tokens = Regex("[\\p{L}\\p{N}_]+").findAll(query).map { "${it.value}*" }.toList()
        if (tokens.isEmpty()) return emptyList()
        return runCatching { searchIdsFts(tokens.joinToString(" ")) }.getOrDefault(emptyList())
    }

    @Query("SELECT mediaStoreId FROM media_asset ORDER BY mediaStoreId ASC LIMIT :limit OFFSET :offset")
    suspend fun pageIds(limit: Int, offset: Int): List<Long>

    @Query("DELETE FROM media_asset WHERE mediaStoreId IN (:ids)")
    suspend fun deleteByIdsBatch(ids: List<Long>)

    @androidx.room.Transaction
    suspend fun deleteMissing(activeIds: Collection<Long>) {
        val activeSet = if (activeIds is Set<Long>) activeIds else activeIds.toHashSet()
        val toDelete = ArrayList<Long>()
        var offset = 0
        val step = 1000
        while (true) {
            val page = pageIds(step, offset)
            if (page.isEmpty()) break
            for (id in page) {
                if (id !in activeSet) toDelete += id
            }
            if (page.size < step) break
            offset += page.size
        }
        toDelete.chunked(500).forEach { chunk ->
            deleteByIdsBatch(chunk)
        }
    }
}

@Dao
interface SelectionSessionDao {
    @Query("SELECT mediaId FROM selection_session WHERE sessionId = :sessionId ORDER BY addedAt ASC, mediaId ASC")
    fun observeIds(sessionId: String): Flow<List<Long>>

    @Query("SELECT COUNT(*) FROM selection_session WHERE sessionId = :sessionId")
    fun countFlow(sessionId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM selection_session WHERE sessionId = :sessionId")
    suspend fun count(sessionId: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM selection_session WHERE sessionId = :sessionId AND mediaId = :mediaId)")
    suspend fun contains(sessionId: String, mediaId: Long): Boolean

    @Query("SELECT mediaId FROM selection_session WHERE sessionId = :sessionId ORDER BY addedAt ASC, mediaId ASC")
    suspend fun allIds(sessionId: String): List<Long>

    @Query("SELECT mediaId FROM selection_session WHERE sessionId = :sessionId ORDER BY mediaId ASC LIMIT :limit OFFSET :offset")
    suspend fun pageIds(sessionId: String, limit: Int, offset: Int): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBatch(items: List<SelectionSessionEntity>)

    @Query("DELETE FROM selection_session WHERE sessionId = :sessionId AND mediaId IN (:ids)")
    suspend fun deleteBatch(sessionId: String, ids: List<Long>)

    @Query("DELETE FROM selection_session WHERE sessionId = :sessionId")
    suspend fun clearSession(sessionId: String)

    @androidx.room.Transaction
    suspend fun addChunked(sessionId: String, ids: Collection<Long>, addedAt: Long = System.currentTimeMillis()) {
        if (ids.isEmpty()) return
        ids.distinct().chunked(500).forEach { chunk ->
            insertBatch(chunk.map { SelectionSessionEntity(sessionId, it, addedAt) })
        }
    }

    @androidx.room.Transaction
    suspend fun removeChunked(sessionId: String, ids: Collection<Long>) {
        if (ids.isEmpty()) return
        ids.distinct().chunked(500).forEach { chunk ->
            deleteBatch(sessionId, chunk)
        }
    }

    @androidx.room.Transaction
    suspend fun replaceAllChunked(sessionId: String, ids: Collection<Long>, addedAt: Long = System.currentTimeMillis()) {
        clearSession(sessionId)
        addChunked(sessionId, ids, addedAt)
    }
}

@Dao
interface FolderRuleDao {
    @Query("SELECT * FROM folder_rule ORDER BY relativePath")
    fun all(): Flow<List<FolderRuleEntity>>

    @Query("SELECT * FROM folder_rule")
    suspend fun allSnapshot(): List<FolderRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: FolderRuleEntity)

    @Query("DELETE FROM folder_rule WHERE relativePath = :path")
    suspend fun delete(path: String)
}

@Dao
interface ScanCheckpointDao {
    @Query("SELECT * FROM scan_checkpoint WHERE scope = :scope LIMIT 1")
    suspend fun get(scope: String): ScanCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(cp: ScanCheckpointEntity)
}

@Dao
interface QuarantineDao {
    @Query("SELECT * FROM quarantine_item ORDER BY createdAt DESC")
    fun all(): Flow<List<QuarantineItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: QuarantineItemEntity)

    @Query("DELETE FROM quarantine_item WHERE sourceUri = :uri")
    suspend fun remove(uri: String)

    @Query("DELETE FROM quarantine_item")
    suspend fun clearAll()
}

@Dao
interface VaultDao {
    @Query("SELECT * FROM vault_item ORDER BY createdAt DESC")
    fun all(): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_item ORDER BY createdAt DESC")
    suspend fun allSnapshot(): List<VaultItemEntity>

    @Query("SELECT * FROM vault_item WHERE id = :id LIMIT 1")
    suspend fun get(id: String): VaultItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: VaultItemEntity)

    @Query("DELETE FROM vault_item WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface IdentityDocDao {
    @Query("SELECT * FROM identity_doc ORDER BY updatedAt DESC")
    fun all(): Flow<List<IdentityDocEntity>>

    @Query("SELECT * FROM identity_doc WHERE id = :id LIMIT 1")
    suspend fun get(id: String): IdentityDocEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(doc: IdentityDocEntity)

    @Query("DELETE FROM identity_doc WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface ErrorLogDao {
    @Query("SELECT * FROM error_log ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<ErrorLogEntity>>

    @Query("SELECT * FROM error_log ORDER BY timestampMs DESC")
    suspend fun allSnapshot(): List<ErrorLogEntity>

    @Query("SELECT COUNT(*) FROM error_log WHERE status != 'Resolved'")
    fun openCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM error_log WHERE isFatal = 1 AND status != 'Resolved'")
    fun openCrashCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM error_log")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ErrorLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ErrorLogEntity>)

    @Query("UPDATE error_log SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Query("DELETE FROM error_log WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM error_log WHERE status = 'Resolved'")
    suspend fun clearResolved()

    @Query("DELETE FROM error_log")
    suspend fun clearAll()

    @Query(
        "DELETE FROM error_log WHERE id IN (" +
            "SELECT id FROM error_log ORDER BY CASE WHEN status = 'Resolved' THEN 0 ELSE 1 END ASC, timestampMs ASC LIMIT :excess" +
            ")"
    )
    suspend fun pruneExcess(excess: Int)

    @androidx.room.Transaction
    suspend fun insertAndTrim(items: List<ErrorLogEntity>, maxEntries: Int = 500) {
        if (items.isNotEmpty()) upsertAll(items)
        val total = count()
        if (total > maxEntries) pruneExcess(total - maxEntries)
    }
}

@Database(
    entities = [
        AlbumEntity::class,
        AlbumMediaRef::class,
        FavoriteEntity::class,
        TagEntity::class,
        TagFtsEntity::class,
        MediaTagRef::class,
        ExcludedFolder::class,
        RecentView::class,
        SearchHistory::class,
        SavedSearch::class,
        FolderGrant::class,
        FileFavorite::class,
        EditRecipe::class,
        OperationRecord::class,
        OcrIndexEntity::class,
        OcrFtsEntity::class,
        MediaAssetEntity::class,
        MediaAssetFtsEntity::class,
        SelectionSessionEntity::class,
        FolderRuleEntity::class,
        ScanCheckpointEntity::class,
        QuarantineItemEntity::class,
        OperationItemEntity::class,
        VaultItemEntity::class,
        IdentityDocEntity::class,
        ErrorLogEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
abstract class FarDatabase : RoomDatabase() {
    abstract fun albums(): AlbumDao
    abstract fun favorites(): FavoriteDao
    abstract fun tags(): TagDao
    abstract fun folders(): FolderDao
    abstract fun history(): HistoryDao
    abstract fun operations(): OperationDao
    abstract fun operationItems(): OperationItemDao
    abstract fun editRecipes(): EditRecipeDao
    abstract fun ocr(): OcrDao
    abstract fun savedSearches(): SavedSearchDao
    abstract fun mediaAssets(): MediaAssetDao
    abstract fun selectionSessions(): SelectionSessionDao
    abstract fun folderRules(): FolderRuleDao
    abstract fun scanCheckpoints(): ScanCheckpointDao
    abstract fun quarantine(): QuarantineDao
    abstract fun vaultItems(): VaultDao
    abstract fun identityDocs(): IdentityDocDao
    abstract fun errorLogs(): ErrorLogDao

    companion object {
        @Volatile
        private var instance: FarDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_asset` (
                        `mediaStoreId` INTEGER NOT NULL,
                        `contentUri` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `relativePath` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `width` INTEGER NOT NULL,
                        `height` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `sha256` TEXT,
                        `capturedByFar` INTEGER NOT NULL,
                        `isTrashed` INTEGER NOT NULL,
                        `dateTakenMs` INTEGER NOT NULL,
                        `dateModifiedSec` INTEGER NOT NULL,
                        `lastSeenAt` INTEGER NOT NULL,
                        PRIMARY KEY(`mediaStoreId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_asset_contentUri` ON `media_asset` (`contentUri`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_asset_relativePath` ON `media_asset` (`relativePath`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_asset_sha256` ON `media_asset` (`sha256`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `folder_rule` (
                        `relativePath` TEXT NOT NULL,
                        `hidden` INTEGER NOT NULL,
                        `excludedFromTimeline` INTEGER NOT NULL,
                        `excludedFromOcr` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`relativePath`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `scan_checkpoint` (
                        `scope` TEXT NOT NULL,
                        `lastSyncedAt` INTEGER NOT NULL,
                        `lastGeneration` INTEGER NOT NULL,
                        `lastMediaId` INTEGER NOT NULL,
                        `scannedCount` INTEGER NOT NULL,
                        PRIMARY KEY(`scope`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `quarantine_item` (
                        `sourceUri` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `errorCode` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`sourceUri`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `operation_item` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `operationId` TEXT NOT NULL,
                        `sourceUri` TEXT NOT NULL,
                        `destUri` TEXT,
                        `status` TEXT NOT NULL,
                        `errorCode` TEXT,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_operation_item_operationId` ON `operation_item` (`operationId`)")

                db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `ocr_fts` USING FTS4(`extractedText` TEXT NOT NULL, content=`ocr_index`)")
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_ocr_fts_BEFORE_UPDATE BEFORE UPDATE ON `ocr_index` BEGIN DELETE FROM `ocr_fts` WHERE `docid`=OLD.`rowid`; END
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_ocr_fts_BEFORE_DELETE BEFORE DELETE ON `ocr_index` BEGIN DELETE FROM `ocr_fts` WHERE `docid`=OLD.`rowid`; END
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_ocr_fts_AFTER_UPDATE AFTER UPDATE ON `ocr_index` BEGIN INSERT INTO `ocr_fts`(`docid`, `extractedText`) VALUES (NEW.`rowid`, NEW.`extractedText`); END
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_ocr_fts_AFTER_INSERT AFTER INSERT ON `ocr_index` BEGIN INSERT INTO `ocr_fts`(`docid`, `extractedText`) VALUES (NEW.`rowid`, NEW.`extractedText`); END
                    """.trimIndent()
                )
                db.execSQL("INSERT INTO `ocr_fts`(`ocr_fts`) VALUES('rebuild')")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_item` (
                        `id` TEXT NOT NULL,
                        `encryptedFileName` TEXT NOT NULL,
                        `ivHex` TEXT NOT NULL,
                        `originalName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `isVideo` INTEGER NOT NULL,
                        `width` INTEGER NOT NULL,
                        `height` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `originalUri` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vault_item_createdAt` ON `vault_item` (`createdAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `identity_doc` (
                        `id` TEXT NOT NULL,
                        `docType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `holderName` TEXT NOT NULL,
                        `docNumberCipherB64` TEXT NOT NULL,
                        `docNumberIvHex` TEXT NOT NULL,
                        `issuer` TEXT NOT NULL,
                        `issuedDateMs` INTEGER,
                        `expiryDateMs` INTEGER,
                        `notesCipherB64` TEXT,
                        `notesIvHex` TEXT,
                        `frontFileName` TEXT,
                        `frontIvHex` TEXT,
                        `backFileName` TEXT,
                        `backIvHex` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_identity_doc_expiryDateMs` ON `identity_doc` (`expiryDateMs`)")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `media_asset` ADD COLUMN `availability` TEXT NOT NULL DEFAULT 'PRESENT'")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `selection_session` (
                        `sessionId` TEXT NOT NULL,
                        `mediaId` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`sessionId`, `mediaId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_selection_session_sessionId` ON `selection_session` (`sessionId`)")

                db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `media_asset_fts` USING FTS4(`displayName` TEXT NOT NULL, `relativePath` TEXT NOT NULL, content=`media_asset`)")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_asset_fts_BEFORE_UPDATE BEFORE UPDATE ON `media_asset` BEGIN DELETE FROM `media_asset_fts` WHERE `docid`=OLD.`rowid`; END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_asset_fts_BEFORE_DELETE BEFORE DELETE ON `media_asset` BEGIN DELETE FROM `media_asset_fts` WHERE `docid`=OLD.`rowid`; END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_asset_fts_AFTER_UPDATE AFTER UPDATE ON `media_asset` BEGIN INSERT INTO `media_asset_fts`(`docid`, `displayName`, `relativePath`) VALUES (NEW.`rowid`, NEW.`displayName`, NEW.`relativePath`); END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_asset_fts_AFTER_INSERT AFTER INSERT ON `media_asset` BEGIN INSERT INTO `media_asset_fts`(`docid`, `displayName`, `relativePath`) VALUES (NEW.`rowid`, NEW.`displayName`, NEW.`relativePath`); END")
                db.execSQL("INSERT INTO `media_asset_fts`(`media_asset_fts`) VALUES('rebuild')")

                db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `tag_fts` USING FTS4(`name` TEXT NOT NULL, content=`tag`)")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tag_fts_BEFORE_UPDATE BEFORE UPDATE ON `tag` BEGIN DELETE FROM `tag_fts` WHERE `docid`=OLD.`rowid`; END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tag_fts_BEFORE_DELETE BEFORE DELETE ON `tag` BEGIN DELETE FROM `tag_fts` WHERE `docid`=OLD.`rowid`; END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tag_fts_AFTER_UPDATE AFTER UPDATE ON `tag` BEGIN INSERT INTO `tag_fts`(`docid`, `name`) VALUES (NEW.`rowid`, NEW.`name`); END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tag_fts_AFTER_INSERT AFTER INSERT ON `tag` BEGIN INSERT INTO `tag_fts`(`docid`, `name`) VALUES (NEW.`rowid`, NEW.`name`); END")
                db.execSQL("INSERT INTO `tag_fts`(`tag_fts`) VALUES('rebuild')")
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `error_log` (
                        `id` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        `appVersion` TEXT NOT NULL,
                        `deviceModel` TEXT NOT NULL,
                        `osVersion` TEXT NOT NULL,
                        `errorCode` TEXT NOT NULL,
                        `errorMessage` TEXT NOT NULL,
                        `stackTrace` TEXT NOT NULL,
                        `contextSummary` TEXT NOT NULL,
                        `cause` TEXT NOT NULL,
                        `severity` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `isFatal` INTEGER NOT NULL,
                        `stepsToReproduceJson` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_error_log_timestampMs` ON `error_log` (`timestampMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_error_log_status` ON `error_log` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_error_log_severity` ON `error_log` (`severity`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_error_log_cause` ON `error_log` (`cause`)")
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `operation_item` ADD COLUMN `vaultTransferId` TEXT")
                db.execSQL("ALTER TABLE `operation_item` ADD COLUMN `vaultStatus` TEXT")
                db.execSQL("ALTER TABLE `operation_item` ADD COLUMN `sourceDeleteResult` TEXT")
                db.execSQL("ALTER TABLE `operation_item` ADD COLUMN `contentSha256` TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_operation_item_vaultTransferId` ON `operation_item` (`vaultTransferId`)")
            }
        }

        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `media_asset` ADD COLUMN `perceptualHash` INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_asset_isTrashed_dateTakenMs` ON `media_asset` (`isTrashed`, `dateTakenMs`)")
            }
        }

        const val CURRENT_VERSION = 8
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
        )

        fun get(ctx: Context): FarDatabase = instance ?: synchronized(this) {
            val appCtx = ctx.applicationContext
            instance ?: Room.databaseBuilder(appCtx, FarDatabase::class.java, "far.db")
                .addMigrations(*ALL_MIGRATIONS)
                .openHelperFactory(RecoveringOpenHelperFactory(appCtx, FrameworkSQLiteOpenHelperFactory()))
                .build().also { instance = it }
        }

        @androidx.annotation.VisibleForTesting
        internal fun resetForTests() = synchronized(this) {
            runCatching { instance?.close() }
            instance = null
        }
    }
}

private class RecoveringOpenHelperFactory(
    private val appContext: Context,
    private val delegate: SupportSQLiteOpenHelper.Factory,
) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val origCallback = configuration.callback
        val nonDestructiveCallback = object : SupportSQLiteOpenHelper.Callback(origCallback.version) {
            override fun onConfigure(db: SupportSQLiteDatabase) = origCallback.onConfigure(db)
            override fun onCreate(db: SupportSQLiteDatabase) = origCallback.onCreate(db)
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                origCallback.onUpgrade(db, oldVersion, newVersion)
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                origCallback.onDowngrade(db, oldVersion, newVersion)
            override fun onOpen(db: SupportSQLiteDatabase) = origCallback.onOpen(db)
            override fun onCorruption(db: SupportSQLiteDatabase) {
                // Never delegate to Room/DefaultDatabaseErrorHandler (which calls deleteDatabase).
                // Throw so RecoveringOpenHelper executes non-destructive snapshot + salvage recovery.
                throw android.database.sqlite.SQLiteDatabaseCorruptException("SQLite corruption callback intercepted")
            }
        }
        val safeConfig = SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
            .name(configuration.name)
            .callback(nonDestructiveCallback)
            .noBackupDirectory(configuration.useNoBackupDirectory)
            .allowDataLossOnRecovery(false)
            .build()
        val initial = delegate.create(safeConfig)
        return RecoveringOpenHelper(appContext, safeConfig.name, initial) {
            delegate.create(safeConfig)
        }
    }
}

private class RecoveringOpenHelper(
    private val appContext: Context,
    private val dbName: String?,
    initial: SupportSQLiteOpenHelper,
    private val recreate: () -> SupportSQLiteOpenHelper,
) : SupportSQLiteOpenHelper {
    @Volatile
    private var current: SupportSQLiteOpenHelper = initial

    @Volatile
    private var preOpenChecked: Boolean = false

    @Volatile
    private var pendingMigrationSnapshotDir: File? = null

    @Volatile
    private var pendingHeaderSalvageDump: SalvageDump? = null

    @Volatile
    private var pendingHeaderSalvageCause: Throwable? = null

    override val databaseName: String?
        get() = current.databaseName

    override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
        current.setWriteAheadLoggingEnabled(enabled)
    }

    override val writableDatabase: SupportSQLiteDatabase
        get() = openSafely { it.writableDatabase }

    override val readableDatabase: SupportSQLiteDatabase
        get() = openSafely { it.readableDatabase }

    @Synchronized
    private fun prepareBeforeFirstOpen() {
        if (preOpenChecked) return
        preOpenChecked = true
        val name = dbName?.takeIf { it.isNotBlank() } ?: return
        val dbFile = appContext.getDatabasePath(name)
        if (!dbFile.exists()) return

        if (DbRecoveryEngine.isGenuineNewerRoomDatabase(dbFile, FarDatabase.CURRENT_VERSION)) {
            val dbVer = DbRecoveryEngine.readSqliteHeaderVersion(dbFile) ?: 0
            DbRecoveryStateBus.publish(DbRecoveryPhase.DowngradeBlocked(dbVer, FarDatabase.CURRENT_VERSION))
            throw DowngradeRefusedException(dbVer, FarDatabase.CURRENT_VERSION)
        }

        val headerVersion = DbRecoveryEngine.readSqliteHeaderVersion(dbFile)
        if (headerVersion == null) {
            val cause = android.database.sqlite.SQLiteDatabaseCorruptException("Invalid or truncated SQLite header")
            LocalDiagnostics.recordEvent(appContext, "FG-DB-REC", "pre_open_header", cause.javaClass.simpleName)
            runCatching { current.close() }
            pendingHeaderSalvageDump = runCatching {
                DbRecoveryEngine.snapshotAndSalvage(
                    ctx = appContext,
                    dbFile = dbFile,
                    currentVersion = FarDatabase.CURRENT_VERSION,
                    cause = cause,
                )
            }.getOrElse {
                deleteDbAndSidecars(name)
                SalvageDump(emptyMap(), emptyMap(), false, emptyList(), null, null, null, System.currentTimeMillis())
            }
            pendingHeaderSalvageCause = cause
            current = recreate()
            return
        }

        if (headerVersion in 1 until FarDatabase.CURRENT_VERSION) {
            when (
                val snap = DbSnapshotManager.createSnapshot(
                    ctx = appContext,
                    dbFile = dbFile,
                    fromVersion = headerVersion,
                    toVersion = FarDatabase.CURRENT_VERSION,
                    reason = "migration_${headerVersion}_to_${FarDatabase.CURRENT_VERSION}",
                )
            ) {
                is FarResult.Ok -> pendingMigrationSnapshotDir = snap.value.snapshotDir
                is FarResult.Err -> if (snap.error is FarError.StorageFull) {
                    DbRecoveryStateBus.publish(DbRecoveryPhase.SnapshotStorageFull(snap.error))
                    throw SnapshotStorageFullException(snap.error)
                }
            }
        }
    }

    @Synchronized
    private fun openSafely(op: (SupportSQLiteOpenHelper) -> SupportSQLiteDatabase): SupportSQLiteDatabase {
        prepareBeforeFirstOpen()
        return try {
            val db = op(current)
            val dump = pendingHeaderSalvageDump
            if (dump != null) {
                val cause = pendingHeaderSalvageCause
                    ?: android.database.sqlite.SQLiteDatabaseCorruptException("Invalid or truncated SQLite header")
                pendingHeaderSalvageDump = null
                pendingHeaderSalvageCause = null
                runCatching { DbRecoveryEngine.restoreAndWriteReport(appContext, db, dump, cause) }
            }
            val snapDir = pendingMigrationSnapshotDir
            if (snapDir != null && db.version == FarDatabase.CURRENT_VERSION) {
                pendingMigrationSnapshotDir = null
                runCatching { DbSnapshotManager.markMigrationSucceeded(appContext, snapDir, FarDatabase.CURRENT_VERSION) }
            }
            db
        } catch (e: DowngradeRefusedException) {
            throw e
        } catch (e: SnapshotStorageFullException) {
            throw e
        } catch (e: IllegalStateException) {
            recover(e, op)
        } catch (e: SQLiteException) {
            recover(e, op)
        }
    }

    /**
     * Non-destructive database salvage via [DbRecoveryEngine]:
     * 1. Checkpoint WAL and copy DB/WAL/SHM to `filesDir/snapshots/far-YYYYMMDD-HHMMSS/`.
     * 2. Run `PRAGMA integrity_check` read-only and dump salvageable rows + JSON sidecar.
     * 3. Build fresh schema, import validated rows, write [RecoveryReport], and publish UI summary.
     */
    @Synchronized
    private fun recover(
        cause: Throwable,
        op: (SupportSQLiteOpenHelper) -> SupportSQLiteDatabase,
    ): SupportSQLiteDatabase {
        return try {
            val db = op(current)
            val snapDir = pendingMigrationSnapshotDir
            if (snapDir != null && db.version == FarDatabase.CURRENT_VERSION) {
                pendingMigrationSnapshotDir = null
                runCatching { DbSnapshotManager.markMigrationSucceeded(appContext, snapDir, FarDatabase.CURRENT_VERSION) }
            }
            db
        } catch (e: DowngradeRefusedException) {
            throw e
        } catch (e: SnapshotStorageFullException) {
            throw e
        } catch (_: Throwable) {
            LocalDiagnostics.recordEvent(appContext, "FG-DB-REC", "room_open", cause.javaClass.simpleName)
            runCatching { current.close() }
            val name = dbName?.takeIf { it.isNotBlank() }
            val dump = if (name != null) {
                runCatching {
                    DbRecoveryEngine.snapshotAndSalvage(
                        ctx = appContext,
                        dbFile = appContext.getDatabasePath(name),
                        currentVersion = FarDatabase.CURRENT_VERSION,
                        cause = cause,
                    )
                }.getOrElse {
                    deleteDbAndSidecars(name)
                    SalvageDump(emptyMap(), emptyMap(), false, emptyList(), null, null, null, System.currentTimeMillis())
                }
            } else {
                SalvageDump(emptyMap(), emptyMap(), false, emptyList(), null, null, null, System.currentTimeMillis())
            }
            current = recreate()
            val freshDb = try {
                op(current)
            } catch (e: DowngradeRefusedException) {
                throw e
            } catch (e: SnapshotStorageFullException) {
                throw e
            } catch (retryErr: Throwable) {
                LocalDiagnostics.recordEvent(appContext, "FG-DB-REC", "recreate_retry", retryErr.javaClass.simpleName)
                runCatching { current.close() }
                if (name != null) deleteDbAndSidecars(name)
                current = recreate()
                op(current)
            }
            runCatching { DbRecoveryEngine.restoreAndWriteReport(appContext, freshDb, dump, cause) }
            freshDb
        }
    }

    private fun deleteDbAndSidecars(name: String) {
        val dbFile = appContext.getDatabasePath(name)
        runCatching {
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
            File("${dbFile.absolutePath}-journal").delete()
        }
    }

    @Synchronized
    override fun close() {
        runCatching { current.close() }
    }
}
