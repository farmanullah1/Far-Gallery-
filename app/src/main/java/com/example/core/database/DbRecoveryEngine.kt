package com.example.core.database

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.compose.runtime.Immutable
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.core.common.FarError
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

@Immutable
data class TableRecoveryCount(
    val table: String,
    val recovered: Int,
    val lost: Int,
)

@Immutable
data class RecoveryReport(
    val timestampMs: Long,
    val reason: String,
    val integrityCheckPassed: Boolean,
    val integrityMessages: List<String>,
    val snapshotDirName: String?,
    val salvageFileName: String?,
    val perTable: List<TableRecoveryCount>,
    val acknowledged: Boolean = false,
) {
    val totalRecovered: Int get() = perTable.sumOf { it.recovered }
    val totalLost: Int get() = perTable.sumOf { it.lost }
    val albumsRecovered: Int get() = perTable.firstOrNull { it.table == "album" }?.recovered ?: 0
    val tagsRecovered: Int get() = perTable.firstOrNull { it.table == "tag" }?.recovered ?: 0
    val editsRecovered: Int get() = perTable.firstOrNull { it.table == "edit_recipe" }?.recovered ?: 0
    val favoritesRecovered: Int get() = perTable.firstOrNull { it.table == "favorite" }?.recovered ?: 0

    fun toJson(): String = JSONObject().apply {
        put("timestampMs", timestampMs)
        put("reason", reason)
        put("integrityCheckPassed", integrityCheckPassed)
        put("integrityMessages", JSONArray(integrityMessages))
        put("snapshotDirName", snapshotDirName ?: JSONObject.NULL)
        put("salvageFileName", salvageFileName ?: JSONObject.NULL)
        put("acknowledged", acknowledged)
        put("perTable", JSONArray().apply {
            perTable.forEach { row ->
                put(JSONObject().apply {
                    put("table", row.table)
                    put("recovered", row.recovered)
                    put("lost", row.lost)
                })
            }
        })
    }.toString(2)

    companion object {
        fun fromJson(raw: String): RecoveryReport? = runCatching {
            val obj = JSONObject(raw)
            val msgs = obj.optJSONArray("integrityMessages")
            val integrityList = buildList {
                if (msgs != null) {
                    for (i in 0 until msgs.length()) add(msgs.optString(i))
                }
            }
            val arr = obj.optJSONArray("perTable")
            val tableCounts = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val t = arr.optJSONObject(i) ?: continue
                        add(
                            TableRecoveryCount(
                                table = t.optString("table"),
                                recovered = t.optInt("recovered", 0),
                                lost = t.optInt("lost", 0),
                            )
                        )
                    }
                }
            }
            RecoveryReport(
                timestampMs = obj.optLong("timestampMs", 0L),
                reason = obj.optString("reason", "unknown"),
                integrityCheckPassed = obj.optBoolean("integrityCheckPassed", false),
                integrityMessages = integrityList,
                snapshotDirName = if (obj.isNull("snapshotDirName")) null else obj.optString("snapshotDirName"),
                salvageFileName = if (obj.isNull("salvageFileName")) null else obj.optString("salvageFileName"),
                perTable = tableCounts,
                acknowledged = obj.optBoolean("acknowledged", false),
            )
        }.getOrNull()
    }
}

sealed interface DbRecoveryPhase {
    data object Idle : DbRecoveryPhase
    data class Restoring(val progress: Float, val statusMessage: String) : DbRecoveryPhase
    data class Completed(val report: RecoveryReport) : DbRecoveryPhase
    data class DowngradeBlocked(val dbVersion: Int, val appVersion: Int) : DbRecoveryPhase
    data class SnapshotStorageFull(val error: FarError.StorageFull) : DbRecoveryPhase
}

object DbRecoveryStateBus {
    private val _phase = MutableStateFlow<DbRecoveryPhase>(DbRecoveryPhase.Idle)
    val phase: StateFlow<DbRecoveryPhase> = _phase.asStateFlow()

    fun publish(phase: DbRecoveryPhase) {
        _phase.value = phase
    }

    fun reset() {
        _phase.value = DbRecoveryPhase.Idle
    }
}

class DowngradeRefusedException(
    val dbVersion: Int,
    val appVersion: Int,
) : IllegalStateException("Refusing schema downgrade from version $dbVersion to $appVersion")

class SnapshotStorageFullException(
    val storageError: FarError.StorageFull,
) : IllegalStateException("Insufficient storage for pre-migration snapshot")

data class SalvageDump(
    val tableRows: Map<String, List<ContentValues>>,
    val dumpLostCounts: Map<String, Int>,
    val integrityPassed: Boolean,
    val integrityMessages: List<String>,
    val snapshotDir: File?,
    val salvageFile: File?,
    val backupDbFile: File?,
    val timestampMs: Long,
)

object DbRecoveryEngine {
    const val RECOVERY_REPORT_FILE = "recovery_report.json"
    const val LEGACY_RECOVERY_NOTE_FILE = "last_db_recovery.txt"
    const val SALVAGE_JSON_FILE = "salvage.json"

    private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    val SALVAGE_TABLES = listOf(
        "album",
        "album_media",
        "favorite",
        "tag",
        "media_tag",
        "excluded_folder",
        "saved_search",
        "folder_grant",
        "file_favorite",
        "edit_recipe",
        "folder_rule",
        "media_asset",
        "vault_item",
        "identity_doc",
        "error_log",
    )

    private val PRIVATE_NO_SIDECAR_TABLES = setOf("vault_item", "identity_doc")

    private val REQUIRED_COLUMNS: Map<String, List<String>> = mapOf(
        "album" to listOf("name", "createdAt"),
        "album_media" to listOf("albumId", "mediaId"),
        "favorite" to listOf("mediaId", "addedAt"),
        "tag" to listOf("name"),
        "media_tag" to listOf("mediaId", "tagId"),
        "excluded_folder" to listOf("relativePath"),
        "saved_search" to listOf("name", "queryJson"),
        "folder_grant" to listOf("treeUri", "displayName"),
        "file_favorite" to listOf("documentUri", "name"),
        "edit_recipe" to listOf("mediaId", "operationsJson"),
        "folder_rule" to listOf("relativePath"),
        "media_asset" to listOf("mediaStoreId", "displayName"),
        "vault_item" to listOf("id", "encryptedFileName", "ivHex"),
        "identity_doc" to listOf("id", "title", "docNumberCipherB64", "docNumberIvHex"),
        "error_log" to listOf("id", "timestampMs", "errorCode", "errorMessage"),
    )

    fun readSqliteHeaderVersion(dbFile: File): Int? {
        if (!dbFile.exists() || dbFile.length() < 68L) return null
        return runCatching {
            RandomAccessFile(dbFile, "r").use { raf ->
                val header = ByteArray(68)
                val read = raf.read(header)
                if (read < 68) return null
                for (i in SQLITE_MAGIC.indices) {
                    if (header[i] != SQLITE_MAGIC[i]) return null
                }
                ByteBuffer.wrap(header, 60, 4).order(ByteOrder.BIG_ENDIAN).int
            }
        }.getOrNull()
    }

    private val NON_DESTRUCTIVE_ERROR_HANDLER = android.database.DatabaseErrorHandler { _ ->
        // Never allow Android's DefaultDatabaseErrorHandler to call deleteDatabase().
    }

    /**
     * Checks whether [dbFile] is a valid, uncorrupted Room database of a newer app version.
     * Genuine newer Room schemas have `room_master_table`, pass `PRAGMA integrity_check`, and have `user_version > currentVersion`.
     */
    fun isGenuineNewerRoomDatabase(dbFile: File, currentVersion: Int): Boolean {
        val headerVersion = readSqliteHeaderVersion(dbFile) ?: return false
        if (headerVersion <= currentVersion) return false
        return runCatching {
            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY,
                NON_DESTRUCTIVE_ERROR_HANDLER,
            ).use { ro ->
                ro.rawQuery("PRAGMA busy_timeout = 5000", null)?.close()
                var hasMaster = false
                ro.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name='room_master_table'",
                    null,
                )?.use { c -> hasMaster = c.moveToFirst() }
                if (!hasMaster) return false
                val (ok, _) = runIntegrityCheck(ro)
                ok
            }
        }.getOrDefault(false)
    }

    fun runIntegrityCheck(db: SQLiteDatabase): Pair<Boolean, List<String>> {
        return runCatching {
            val messages = ArrayList<String>()
            db.rawQuery("PRAGMA integrity_check", null)?.use { c ->
                while (c.moveToNext()) {
                    messages += c.getString(0).orEmpty()
                }
            }
            val passed = messages.size == 1 && messages.first().equals("ok", ignoreCase = true)
            passed to messages
        }.getOrElse { t ->
            false to listOf(t.javaClass.simpleName)
        }
    }

    fun snapshotAndSalvage(
        ctx: Context,
        dbFile: File,
        currentVersion: Int,
        cause: Throwable,
        nowMs: Long = System.currentTimeMillis(),
    ): SalvageDump {
        DbRecoveryStateBus.publish(DbRecoveryPhase.Restoring(0.15f, "Backing up library metadata"))

        val headerVersion = readSqliteHeaderVersion(dbFile)
        // 1. Best-effort WAL checkpoint if DB has a valid SQLite header
        if (headerVersion != null) {
            runCatching {
                SQLiteDatabase.openDatabase(
                    dbFile.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READWRITE,
                    NON_DESTRUCTIVE_ERROR_HANDLER,
                ).use { raw ->
                    raw.rawQuery("PRAGMA busy_timeout = 5000", null)?.close()
                    raw.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null)?.use { it.moveToFirst() }
                }
            }
        }

        // 2. Copy primary DB + WAL/SHM to app-private snapshots/far-YYYYMMDD-HHMMSS/
        val snapshotOutcome = DbSnapshotManager.createSnapshot(
            ctx = ctx,
            dbFile = dbFile,
            fromVersion = headerVersion ?: 0,
            toVersion = currentVersion,
            reason = "recovery_${cause.javaClass.simpleName}",
            nowMs = nowMs,
        )
        val snapshotDir = (snapshotOutcome as? FarResult.Ok)?.value?.snapshotDir

        // Keep legacy db_corrupt archive copy (max 3) for operational visibility & existing contract
        val corruptDir = File(ctx.filesDir, "db_corrupt").apply { mkdirs() }
        val backupDb = File(corruptDir, "${nowMs}_${dbFile.name}")
        runCatching {
            val sourceDb = snapshotDir?.let { File(it, dbFile.name) }?.takeIf { it.exists() } ?: dbFile
            sourceDb.copyTo(backupDb, overwrite = true)
            File("${dbFile.absolutePath}-wal").takeIf { it.exists() }?.copyTo(File("${backupDb.absolutePath}-wal"), overwrite = true)
            File("${dbFile.absolutePath}-shm").takeIf { it.exists() }?.copyTo(File("${backupDb.absolutePath}-shm"), overwrite = true)
            corruptDir.listFiles { f -> f.name.endsWith("_${dbFile.name}") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(3)
                ?.forEach { old ->
                    old.delete()
                    File("${old.absolutePath}-wal").delete()
                    File("${old.absolutePath}-shm").delete()
                }
        }

        DbRecoveryStateBus.publish(DbRecoveryPhase.Restoring(0.45f, "Checking database integrity"))

        // 3. Open snapshot read-only -> PRAGMA integrity_check -> table-by-table dump -> JSON sidecar
        val readableTarget = snapshotDir?.let { File(it, dbFile.name) }?.takeIf { it.exists() } ?: backupDb
        val salvaged = LinkedHashMap<String, List<ContentValues>>()
        val dumpLostCounts = LinkedHashMap<String, Int>()
        var integrityPassed = false
        var integrityMessages: List<String> = emptyList()

        if (readSqliteHeaderVersion(readableTarget) == null) {
            integrityMessages = listOf("Invalid or truncated SQLite header")
        } else {
            runCatching {
                SQLiteDatabase.openDatabase(
                    readableTarget.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY,
                    NON_DESTRUCTIVE_ERROR_HANDLER,
                ).use { ro ->
                    ro.rawQuery("PRAGMA busy_timeout = 5000", null)?.close()
                    val check = runIntegrityCheck(ro)
                    integrityPassed = check.first
                    integrityMessages = check.second

                    val existingTables = HashSet<String>()
                    ro.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null)?.use { c ->
                        while (c.moveToNext()) existingTables += c.getString(0)
                    }

                    for (table in SALVAGE_TABLES) {
                        if (table !in existingTables) continue
                        val (rows, lostDuringRead) = dumpTableSafely(ro, table)
                        if (rows.isNotEmpty()) salvaged[table] = rows
                        if (lostDuringRead > 0) dumpLostCounts[table] = lostDuringRead
                    }
                }
            }.onFailure { err ->
                if (integrityMessages.isEmpty()) {
                    integrityMessages = listOf(err.javaClass.simpleName)
                }
            }
        }

        DbRecoveryStateBus.publish(DbRecoveryPhase.Restoring(0.65f, "Writing recovery sidecar"))

        // Write JSON salvage sidecar (skipping private vault/identity rows from plain JSON)
        val sidecarFile = snapshotDir?.let { File(it, SALVAGE_JSON_FILE) }
        if (sidecarFile != null) {
            runCatching {
                val root = JSONObject().apply {
                    put("timestampMs", nowMs)
                    put("integrityPassed", integrityPassed)
                    put("tables", JSONObject().apply {
                        salvaged.forEach { (table, rows) ->
                            if (table !in PRIVATE_NO_SIDECAR_TABLES) {
                                put(table, JSONArray().apply {
                                    rows.forEach { cv -> put(contentValuesToJson(cv)) }
                                })
                            }
                        }
                    })
                }
                sidecarFile.writeText(root.toString(2))
            }
        }

        // Remove damaged primary DB files so SupportSQLiteOpenHelper builds a clean schema
        runCatching {
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
            File("${dbFile.absolutePath}-journal").delete()
        }

        return SalvageDump(
            tableRows = salvaged,
            dumpLostCounts = dumpLostCounts,
            integrityPassed = integrityPassed,
            integrityMessages = integrityMessages,
            snapshotDir = snapshotDir,
            salvageFile = sidecarFile,
            backupDbFile = backupDb.takeIf { it.exists() },
            timestampMs = nowMs,
        )
    }

    private fun dumpTableSafely(ro: SQLiteDatabase, table: String): Pair<List<ContentValues>, Int> {
        val rows = ArrayList<ContentValues>()
        var lost = 0
        val fastOk = runCatching {
            ro.rawQuery("SELECT * FROM `$table`", null)?.use { c ->
                while (c.moveToNext()) {
                    rows += cursorRowToContentValues(c)
                }
            }
            true
        }.getOrDefault(false)

        if (fastOk) return rows to lost

        // Fallback: rowid-by-rowid salvage in case a corrupt B-tree page aborts full scan
        rows.clear()
        val rowIds = ArrayList<Long>()
        runCatching {
            ro.rawQuery("SELECT rowid FROM `$table`", null)?.use { c ->
                while (c.moveToNext()) {
                    rowIds += c.getLong(0)
                }
            }
        }
        for (rid in rowIds) {
            val rowRes = runCatching {
                ro.rawQuery("SELECT * FROM `$table` WHERE rowid = ?", arrayOf(rid.toString()))?.use { c ->
                    if (c.moveToFirst()) cursorRowToContentValues(c) else null
                }
            }.getOrNull()
            if (rowRes != null) rows += rowRes else lost++
        }
        return rows to lost
    }

    private fun cursorRowToContentValues(c: Cursor): ContentValues {
        val cols = c.columnNames
        val cv = ContentValues()
        for (i in cols.indices) {
            when (c.getType(i)) {
                Cursor.FIELD_TYPE_NULL -> cv.putNull(cols[i])
                Cursor.FIELD_TYPE_INTEGER -> cv.put(cols[i], c.getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> cv.put(cols[i], c.getDouble(i))
                Cursor.FIELD_TYPE_STRING -> cv.put(cols[i], c.getString(i))
                Cursor.FIELD_TYPE_BLOB -> cv.put(cols[i], c.getBlob(i))
            }
        }
        return cv
    }

    fun restoreAndWriteReport(
        ctx: Context,
        target: SupportSQLiteDatabase,
        dump: SalvageDump,
        cause: Throwable,
    ): RecoveryReport {
        DbRecoveryStateBus.publish(DbRecoveryPhase.Restoring(0.85f, "Importing salvaged library data"))
        val perTable = ArrayList<TableRecoveryCount>()
        val targetColsCache = HashMap<String, Set<String>>()

        if (dump.tableRows.isNotEmpty() || dump.dumpLostCounts.isNotEmpty()) {
            target.beginTransaction()
            try {
                for (table in SALVAGE_TABLES) {
                    val candidates = dump.tableRows[table].orEmpty()
                    val dumpLost = dump.dumpLostCounts[table] ?: 0
                    if (candidates.isEmpty() && dumpLost == 0) continue

                    val validCols = targetColsCache.getOrPut(table) { readTableColumns(target, table) }
                    var restored = 0
                    var lost = dumpLost

                    for (cv in candidates) {
                        val filtered = filterAndValidateRow(table, cv, validCols)
                        if (filtered == null) {
                            lost++
                            continue
                        }
                        val rowId = runCatching {
                            target.insert(table, SQLiteDatabase.CONFLICT_IGNORE, filtered)
                        }.getOrDefault(-1L)
                        if (rowId != -1L) restored++ else lost++
                    }

                    perTable += TableRecoveryCount(table = table, recovered = restored, lost = lost)
                }
                target.setTransactionSuccessful()
            } finally {
                target.endTransaction()
            }
        }

        val report = RecoveryReport(
            timestampMs = dump.timestampMs,
            reason = cause.javaClass.simpleName,
            integrityCheckPassed = dump.integrityPassed,
            integrityMessages = dump.integrityMessages,
            snapshotDirName = dump.snapshotDir?.name,
            salvageFileName = dump.salvageFile?.name,
            perTable = perTable,
            acknowledged = false,
        )

        saveReport(ctx, report)
        runCatching {
            File(ctx.filesDir, LEGACY_RECOVERY_NOTE_FILE).writeText(
                "${dump.timestampMs}|reason=${cause.javaClass.simpleName}|salvagedRows=${report.totalRecovered}|lostRows=${report.totalLost}|backup=${dump.backupDbFile?.name ?: dump.snapshotDir?.name ?: "none"}"
            )
        }
        DbRecoveryStateBus.publish(DbRecoveryPhase.Completed(report))
        return report
    }

    private fun readTableColumns(db: SupportSQLiteDatabase, table: String): Set<String> {
        val cols = HashSet<String>()
        runCatching {
            db.query("PRAGMA table_info(`$table`)").use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    if (nameIdx >= 0) cols += c.getString(nameIdx)
                }
            }
        }
        return cols
    }

    private fun filterAndValidateRow(
        table: String,
        source: ContentValues,
        validColumns: Set<String>,
    ): ContentValues? {
        if (validColumns.isEmpty()) return null
        val filtered = ContentValues()
        for (key in source.keySet()) {
            if (key !in validColumns) continue
            when (val v = source.get(key)) {
                null -> filtered.putNull(key)
                is String -> filtered.put(key, v)
                is Long -> filtered.put(key, v)
                is Int -> filtered.put(key, v)
                is Double -> filtered.put(key, v)
                is Float -> filtered.put(key, v)
                is Boolean -> filtered.put(key, v)
                is ByteArray -> filtered.put(key, v)
            }
        }
        // Populate default for new columns added in newer schemas if missing from legacy snapshot
        if (table == "media_asset" && "availability" in validColumns && !filtered.containsKey("availability")) {
            filtered.put("availability", AssetAvailability.PRESENT)
        }
        val required = REQUIRED_COLUMNS[table].orEmpty()
        for (req in required) {
            if (!filtered.containsKey(req) || filtered.get(req) == null) return null
            if (req == "name" && filtered.getAsString(req).isNullOrBlank()) return null
        }
        return filtered
    }

    private fun contentValuesToJson(cv: ContentValues): JSONObject = JSONObject().apply {
        for (key in cv.keySet()) {
            when (val v = cv.get(key)) {
                null -> put(key, JSONObject.NULL)
                is ByteArray -> put(key, v.joinToString("") { "%02x".format(it) })
                else -> put(key, v)
            }
        }
    }

    fun saveReport(ctx: Context, report: RecoveryReport) {
        runCatching {
            File(ctx.filesDir, RECOVERY_REPORT_FILE).writeText(report.toJson())
        }
    }

    fun loadLastReport(ctx: Context): RecoveryReport? {
        val f = File(ctx.filesDir, RECOVERY_REPORT_FILE)
        if (!f.exists()) return null
        return runCatching { RecoveryReport.fromJson(f.readText()) }.getOrNull()
    }

    fun loadUnacknowledgedReport(ctx: Context): RecoveryReport? =
        loadLastReport(ctx)?.takeIf { !it.acknowledged }

    fun acknowledgeReport(ctx: Context) {
        val current = loadLastReport(ctx) ?: return
        saveReport(ctx, current.copy(acknowledged = true))
        DbRecoveryStateBus.reset()
    }
}
