package com.example.core.database

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.room.withTransaction
import com.example.core.common.FarError
import com.example.core.common.FarResult
import com.example.core.common.farCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class MetadataConflict(
    val entityType: String,
    val key: String,
    val resolution: String,
)

@Immutable
data class MetadataRestoreSummary(
    val albums: Int,
    val favorites: Int,
    val tags: Int,
    val folderRules: Int,
    val savedSearches: Int,
    val editRecipes: Int = 0,
    val relinkedByFallback: Int = 0,
    val missingOrphans: Int = 0,
    val conflicts: List<MetadataConflict> = emptyList(),
)

private data class FallbackAssetKey(
    val mediaId: Long,
    val displayName: String,
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateTakenMs: Long,
    val sha256: String?,
)

/**
 * Offline versioned JSON backup/restore of user-authored Room metadata (albums, memberships with
 * stable + fallback asset keys, favorites, tags, folder rules, excluded folders, saved searches,
 * edit recipes, and non-sensitive settings subset).
 * Never exports Vault secrets or private identity documents.
 */
object MetadataBackup {
    const val BACKUP_FORMAT_VERSION = 2
    const val SCHEMA_DOC_ID = "far-gallery-metadata-v2"

    suspend fun exportJson(
        db: FarDatabase,
        settingsSubset: Map<String, Any?> = emptyMap(),
    ): FarResult<String> = withContext(Dispatchers.IO) {
        farCatching {
            val albums = db.albums().allSnapshot()
            val albumRefs = db.albums().allRefsSnapshot()
            val favorites = db.favorites().allSnapshot()
            val tags = db.tags().allTagsSnapshot()
            val tagRefs = db.tags().allRefsSnapshot()
            val excludedFolders = db.folders().excludedSnapshot()
            val folderRules = db.folderRules().allSnapshot()
            val savedSearches = db.savedSearches().allSnapshot()
            val editRecipes = db.editRecipes().allSnapshot()
            val assetsById = db.mediaAssets().allSnapshot().associateBy { it.mediaStoreId }

            fun putFallbackFields(target: JSONObject, mediaId: Long) {
                val asset = assetsById[mediaId] ?: return
                target.put("displayName", asset.displayName)
                target.put("relativePath", asset.relativePath)
                target.put("mimeType", asset.mimeType)
                target.put("sizeBytes", asset.sizeBytes)
                target.put("dateTakenMs", asset.dateTakenMs)
                if (!asset.sha256.isNullOrBlank()) target.put("sha256", asset.sha256)
            }

            val referencedAssetIds = LinkedHashSet<Long>().apply {
                albums.mapNotNullTo(this) { it.coverMediaId }
                albumRefs.mapTo(this) { it.mediaId }
                favorites.mapTo(this) { it.mediaId }
                tagRefs.mapTo(this) { it.mediaId }
                editRecipes.mapTo(this) { it.mediaId }
            }

            val root = JSONObject().apply {
                put("formatVersion", BACKUP_FORMAT_VERSION)
                put("schema", SCHEMA_DOC_ID)
                put("exportedAt", System.currentTimeMillis())

                put("assetFallbackKeys", JSONArray().apply {
                    referencedAssetIds.forEach { mediaId ->
                        val asset = assetsById[mediaId] ?: return@forEach
                        put(JSONObject().apply {
                            put("mediaId", asset.mediaStoreId)
                            put("displayName", asset.displayName)
                            put("relativePath", asset.relativePath)
                            put("mimeType", asset.mimeType)
                            put("sizeBytes", asset.sizeBytes)
                            put("dateTakenMs", asset.dateTakenMs)
                            if (!asset.sha256.isNullOrBlank()) put("sha256", asset.sha256)
                        })
                    }
                })

                put("albums", JSONArray().apply {
                    albums.forEach { a ->
                        put(JSONObject().apply {
                            put("id", a.id)
                            put("name", a.name)
                            put("description", a.description ?: JSONObject.NULL)
                            put("createdAt", a.createdAt)
                            put("pinned", a.pinned)
                            put("sortOrder", a.sortOrder)
                            put("coverMediaId", a.coverMediaId ?: JSONObject.NULL)
                        })
                    }
                })

                put("albumRefs", JSONArray().apply {
                    albumRefs.forEach { r ->
                        put(JSONObject().apply {
                            put("albumId", r.albumId)
                            put("mediaId", r.mediaId)
                            put("position", r.position)
                            putFallbackFields(this, r.mediaId)
                        })
                    }
                })

                put("favorites", JSONArray().apply {
                    favorites.forEach { f ->
                        put(JSONObject().apply {
                            put("mediaId", f.mediaId)
                            put("addedAt", f.addedAt)
                            putFallbackFields(this, f.mediaId)
                        })
                    }
                })

                put("tags", JSONArray().apply {
                    tags.forEach { t ->
                        put(JSONObject().apply {
                            put("id", t.id)
                            put("name", t.name)
                            put("color", t.color)
                        })
                    }
                })

                put("tagRefs", JSONArray().apply {
                    tagRefs.forEach { tr ->
                        put(JSONObject().apply {
                            put("mediaId", tr.mediaId)
                            put("tagId", tr.tagId)
                            putFallbackFields(this, tr.mediaId)
                        })
                    }
                })

                put("excludedFolders", JSONArray().apply {
                    excludedFolders.forEach { put(it.relativePath) }
                })

                put("folderRules", JSONArray().apply {
                    folderRules.forEach { fr ->
                        put(JSONObject().apply {
                            put("relativePath", fr.relativePath)
                            put("hidden", fr.hidden)
                            put("excludedFromTimeline", fr.excludedFromTimeline)
                            put("excludedFromOcr", fr.excludedFromOcr)
                            put("updatedAt", fr.updatedAt)
                        })
                    }
                })

                put("savedSearches", JSONArray().apply {
                    savedSearches.forEach { ss ->
                        put(JSONObject().apply {
                            put("name", ss.name)
                            put("queryJson", ss.queryJson)
                        })
                    }
                })

                put("editRecipes", JSONArray().apply {
                    editRecipes.forEach { er ->
                        put(JSONObject().apply {
                            put("mediaId", er.mediaId)
                            put("sourceSize", er.sourceSize)
                            put("operationsJson", er.operationsJson)
                            put("outputUri", er.outputUri ?: JSONObject.NULL)
                            put("version", er.version)
                            put("updatedAt", er.updatedAt)
                            putFallbackFields(this, er.mediaId)
                        })
                    }
                })

                if (settingsSubset.isNotEmpty()) {
                    put("settingsSubset", JSONObject().apply {
                        settingsSubset.forEach { (k, v) -> put(k, v ?: JSONObject.NULL) }
                    })
                }
            }
            root.toString(2)
        }
    }

    suspend fun importJson(db: FarDatabase, rawJson: String): FarResult<MetadataRestoreSummary> = withContext(Dispatchers.IO) {
        farCatching {
            val root = JSONObject(rawJson)
            val version = root.optInt("formatVersion", -1)
            if (version !in 1..BACKUP_FORMAT_VERSION) {
                throw IllegalArgumentException("unsupported backup version $version")
            }

            var albumCount = 0
            var favCount = 0
            var tagCount = 0
            var ruleCount = 0
            var searchCount = 0
            var recipeCount = 0
            var relinkedByFallback = 0
            var missingOrphans = 0
            val conflicts = ArrayList<MetadataConflict>()

            db.withTransaction {
                val localAssets = db.mediaAssets().allSnapshot()
                val presentById = localAssets.filter { it.availability == AssetAvailability.PRESENT }.associateBy { it.mediaStoreId }
                val allLocalById = localAssets.associateBy { it.mediaStoreId }
                val localBySha = localAssets
                    .mapNotNull { asset ->
                        if (asset.availability == AssetAvailability.PRESENT) {
                            asset.sha256?.takeIf { it.isNotBlank() }?.let { it to asset }
                        } else null
                    }.toMap()
                val localByFallback = localAssets
                    .filter { it.availability == AssetAvailability.PRESENT }
                    .groupBy { fallbackKey(it.displayName, it.sizeBytes, it.dateTakenMs) }

                val fallbackHints = HashMap<Long, FallbackAssetKey>()
                fun collectHint(o: JSONObject, mediaId: Long) {
                    if (mediaId <= 0L) return
                    val dn = o.optString("displayName").trim()
                    val size = o.optLong("sizeBytes", -1L)
                    val taken = o.optLong("dateTakenMs", -1L)
                    if (dn.isNotEmpty() && size >= 0L && taken >= 0L) {
                        fallbackHints[mediaId] = FallbackAssetKey(
                            mediaId = mediaId,
                            displayName = dn,
                            relativePath = o.optString("relativePath", ""),
                            mimeType = o.optString("mimeType", "image/*"),
                            sizeBytes = size,
                            dateTakenMs = taken,
                            sha256 = o.optString("sha256").takeIf { it.isNotBlank() },
                        )
                    }
                }

                val hintsArr = root.optJSONArray("assetFallbackKeys")
                if (hintsArr != null) {
                    for (i in 0 until hintsArr.length()) {
                        val o = hintsArr.optJSONObject(i) ?: continue
                        collectHint(o, o.optLong("mediaId", 0L))
                    }
                }

                val resolvedCache = HashMap<Long, Long>()
                val markedMissingIds = HashSet<Long>()

                suspend fun resolveMediaId(rawMediaId: Long, inlineObj: JSONObject? = null): Long {
                    if (rawMediaId <= 0L) return 0L
                    resolvedCache[rawMediaId]?.let { return it }
                    if (inlineObj != null) collectHint(inlineObj, rawMediaId)

                    if (rawMediaId in presentById) {
                        resolvedCache[rawMediaId] = rawMediaId
                        return rawMediaId
                    }

                    val hint = fallbackHints[rawMediaId]
                    if (hint != null) {
                        val shaMatch = hint.sha256?.let { localBySha[it] }
                        val keyMatch = localByFallback[fallbackKey(hint.displayName, hint.sizeBytes, hint.dateTakenMs)]
                            ?.singleOrNull()
                        val matched = shaMatch ?: keyMatch
                        if (matched != null) {
                            relinkedByFallback++
                            conflicts += MetadataConflict(
                                entityType = "asset",
                                key = hint.displayName,
                                resolution = "relinked_by_fallback",
                            )
                            resolvedCache[rawMediaId] = matched.mediaStoreId
                            return matched.mediaStoreId
                        }

                        // Referenced item is absent on this device -> record availability=MISSING without phantom file
                        val existing = allLocalById[rawMediaId]
                        if (existing == null) {
                            db.mediaAssets().upsertAll(
                                listOf(
                                    MediaAssetEntity(
                                        mediaStoreId = rawMediaId,
                                        contentUri = "",
                                        displayName = hint.displayName,
                                        relativePath = hint.relativePath,
                                        mimeType = hint.mimeType.ifBlank { "application/octet-stream" },
                                        sizeBytes = hint.sizeBytes,
                                        sha256 = hint.sha256,
                                        dateTakenMs = hint.dateTakenMs,
                                        dateModifiedSec = hint.dateTakenMs / 1000L,
                                        lastSeenAt = 0L,
                                        availability = AssetAvailability.MISSING,
                                    )
                                )
                            )
                        } else if (existing.availability != AssetAvailability.MISSING) {
                            db.mediaAssets().updateAvailability(rawMediaId, AssetAvailability.MISSING)
                        }
                        if (markedMissingIds.add(rawMediaId)) {
                            missingOrphans++
                            conflicts += MetadataConflict(
                                entityType = "orphan",
                                key = hint.displayName,
                                resolution = "marked_missing",
                            )
                        }
                    } else if (allLocalById[rawMediaId]?.availability == AssetAvailability.MISSING) {
                        if (markedMissingIds.add(rawMediaId)) {
                            missingOrphans++
                        }
                    }

                    resolvedCache[rawMediaId] = rawMediaId
                    return rawMediaId
                }

                val albumIdRemap = HashMap<Long, Long>()
                val albumsArr = root.optJSONArray("albums")
                if (albumsArr != null) {
                    val existing = db.albums().allSnapshot().associateBy { it.name.lowercase() }
                    for (i in 0 until albumsArr.length()) {
                        val o = albumsArr.optJSONObject(i) ?: continue
                        val oldId = o.optLong("id", 0L)
                        val name = o.optString("name").trim()
                        if (name.isEmpty()) continue
                        val match = existing[name.lowercase()]
                        val rawCoverId = if (o.isNull("coverMediaId")) null else o.optLong("coverMediaId").takeIf { it > 0L }
                        val resolvedCoverId = rawCoverId?.let { resolveMediaId(it) }
                        val targetId = if (match != null) {
                            conflicts += MetadataConflict("album", name, "merged")
                            match.id
                        } else {
                            db.albums().insert(
                                AlbumEntity(
                                    name = name,
                                    description = if (o.isNull("description")) null else o.optString("description"),
                                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                                    pinned = o.optBoolean("pinned", false),
                                    sortOrder = o.optInt("sortOrder", 0),
                                    coverMediaId = resolvedCoverId,
                                )
                            )
                        }
                        if (oldId > 0L) albumIdRemap[oldId] = targetId
                        albumCount++
                    }
                }

                val refsArr = root.optJSONArray("albumRefs")
                if (refsArr != null) {
                    val refs = ArrayList<AlbumMediaRef>()
                    for (i in 0 until refsArr.length()) {
                        val o = refsArr.optJSONObject(i) ?: continue
                        val mappedAlbumId = albumIdRemap[o.optLong("albumId", 0L)] ?: continue
                        val rawMediaId = o.optLong("mediaId", 0L)
                        val targetMediaId = resolveMediaId(rawMediaId, o)
                        if (targetMediaId > 0L) {
                            refs += AlbumMediaRef(mappedAlbumId, targetMediaId, o.optInt("position", 0))
                        }
                    }
                    if (refs.isNotEmpty()) db.albums().addMedia(refs)
                }

                val favArr = root.optJSONArray("favorites")
                if (favArr != null) {
                    for (i in 0 until favArr.length()) {
                        val o = favArr.optJSONObject(i) ?: continue
                        val rawMediaId = o.optLong("mediaId", 0L)
                        val targetMediaId = resolveMediaId(rawMediaId, o)
                        if (targetMediaId > 0L) {
                            db.favorites().add(FavoriteEntity(targetMediaId, o.optLong("addedAt", System.currentTimeMillis())))
                            favCount++
                        }
                    }
                }

                val tagIdRemap = HashMap<Long, Long>()
                val tagsArr = root.optJSONArray("tags")
                if (tagsArr != null) {
                    for (i in 0 until tagsArr.length()) {
                        val o = tagsArr.optJSONObject(i) ?: continue
                        val oldId = o.optLong("id", 0L)
                        val name = o.optString("name").trim()
                        if (name.isEmpty()) continue
                        val existing = db.tags().findByName(name)
                        val targetId = if (existing != null) {
                            conflicts += MetadataConflict("tag", name, "merged")
                            existing.id
                        } else {
                            val inserted = db.tags().insertTag(TagEntity(name = name, color = o.optInt("color", 0xFF0A84FF.toInt())))
                            if (inserted > 0L) inserted else db.tags().findByName(name)?.id ?: 0L
                        }
                        if (oldId > 0L && targetId > 0L) tagIdRemap[oldId] = targetId
                        if (targetId > 0L) tagCount++
                    }
                }

                val tagRefsArr = root.optJSONArray("tagRefs")
                if (tagRefsArr != null) {
                    for (i in 0 until tagRefsArr.length()) {
                        val o = tagRefsArr.optJSONObject(i) ?: continue
                        val mappedTagId = tagIdRemap[o.optLong("tagId", 0L)] ?: continue
                        val rawMediaId = o.optLong("mediaId", 0L)
                        val targetMediaId = resolveMediaId(rawMediaId, o)
                        if (targetMediaId > 0L) db.tags().attach(MediaTagRef(targetMediaId, mappedTagId))
                    }
                }

                val exclArr = root.optJSONArray("excludedFolders")
                if (exclArr != null) {
                    for (i in 0 until exclArr.length()) {
                        val p = exclArr.optString(i).trim()
                        if (p.isNotEmpty()) db.folders().exclude(ExcludedFolder(p))
                    }
                }

                val rulesArr = root.optJSONArray("folderRules")
                if (rulesArr != null) {
                    val existingPaths = db.folderRules().allSnapshot().map { it.relativePath }.toSet()
                    for (i in 0 until rulesArr.length()) {
                        val o = rulesArr.optJSONObject(i) ?: continue
                        val p = o.optString("relativePath").trim()
                        if (p.isNotEmpty()) {
                            if (p in existingPaths) {
                                conflicts += MetadataConflict("folderRule", p, "updated")
                            }
                            db.folderRules().upsert(
                                FolderRuleEntity(
                                    relativePath = p,
                                    hidden = o.optBoolean("hidden", false),
                                    excludedFromTimeline = o.optBoolean("excludedFromTimeline", false),
                                    excludedFromOcr = o.optBoolean("excludedFromOcr", false),
                                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                                )
                            )
                            ruleCount++
                        }
                    }
                }

                val searchesArr = root.optJSONArray("savedSearches")
                if (searchesArr != null) {
                    val existingNames = db.savedSearches().allSnapshot().map { it.name.lowercase() }.toSet()
                    for (i in 0 until searchesArr.length()) {
                        val o = searchesArr.optJSONObject(i) ?: continue
                        val name = o.optString("name").trim()
                        val queryJson = o.optString("queryJson")
                        if (name.isEmpty()) continue
                        if (name.lowercase() in existingNames) {
                            conflicts += MetadataConflict("savedSearch", name, "kept_existing")
                        } else {
                            db.savedSearches().upsert(SavedSearch(name = name, queryJson = queryJson))
                            searchCount++
                        }
                    }
                }

                val recipesArr = root.optJSONArray("editRecipes")
                if (recipesArr != null) {
                    for (i in 0 until recipesArr.length()) {
                        val o = recipesArr.optJSONObject(i) ?: continue
                        val rawMediaId = o.optLong("mediaId", 0L)
                        val targetMediaId = resolveMediaId(rawMediaId, o)
                        val opsJson = o.optString("operationsJson")
                        if (targetMediaId > 0L && opsJson.isNotBlank()) {
                            db.editRecipes().upsert(
                                EditRecipe(
                                    mediaId = targetMediaId,
                                    sourceSize = o.optLong("sourceSize", 0L),
                                    operationsJson = opsJson,
                                    outputUri = if (o.isNull("outputUri")) null else o.optString("outputUri"),
                                    version = o.optInt("version", 1),
                                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                                )
                            )
                            recipeCount++
                        }
                    }
                }
            }
            MetadataRestoreSummary(
                albums = albumCount,
                favorites = favCount,
                tags = tagCount,
                folderRules = ruleCount,
                savedSearches = searchCount,
                editRecipes = recipeCount,
                relinkedByFallback = relinkedByFallback,
                missingOrphans = missingOrphans,
                conflicts = conflicts,
            )
        }
    }

    private fun fallbackKey(displayName: String, sizeBytes: Long, dateTakenMs: Long): String =
        "${displayName.trim().lowercase()}|$sizeBytes|$dateTakenMs"

    suspend fun exportToUri(
        ctx: Context,
        db: FarDatabase,
        uri: Uri,
        settingsSubset: Map<String, Any?> = emptyMap(),
    ): FarResult<Unit> = withContext(Dispatchers.IO) {
        when (val jsonRes = exportJson(db, settingsSubset)) {
            is FarResult.Err -> jsonRes
            is FarResult.Ok -> farCatching {
                val out = ctx.contentResolver.openOutputStream(uri)
                    ?: throw java.io.IOException("backup output stream unavailable")
                out.use { it.write(jsonRes.value.toByteArray(Charsets.UTF_8)) }
            }
        }
    }

    private const val MAX_IMPORT_BYTES = 32L * 1024L * 1024L

    suspend fun importFromUri(ctx: Context, db: FarDatabase, uri: Uri): FarResult<MetadataRestoreSummary> =
        withContext(Dispatchers.IO) {
            val declaredSize = runCatching {
                ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
                }
            }.getOrNull()
            if (declaredSize != null && declaredSize > MAX_IMPORT_BYTES) {
                return@withContext FarResult.Err(FarError.InvalidInput("backup exceeds 32 MB limit"))
            }
            val textRes = farCatching {
                val stream = ctx.contentResolver.openInputStream(uri)
                    ?: throw java.io.FileNotFoundException("backup input stream unavailable")
                stream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_IMPORT_BYTES) {
                            throw IllegalArgumentException("backup exceeds 32 MB limit")
                        }
                        out.write(buf, 0, n)
                    }
                    out.toByteArray().toString(Charsets.UTF_8)
                }
            }
            when (textRes) {
                is FarResult.Err -> textRes
                is FarResult.Ok -> importJson(db, textRes.value)
            }
        }
}
