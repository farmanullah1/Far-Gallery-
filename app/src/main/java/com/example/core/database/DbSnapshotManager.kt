package com.example.core.database

import android.content.Context
import android.os.Build
import android.os.StatFs
import com.example.core.common.ErrorLogEngine
import com.example.core.common.FarError
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import com.example.core.common.mapThrowableToFarError
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DbSnapshotMetadata(
    val dirName: String,
    val timestampMs: Long,
    val fromVersion: Int,
    val toVersion: Int,
    val reason: String,
    val files: List<String>,
    val completed: Boolean,
    val migrationSucceeded: Boolean,
    val completedAtMs: Long,
)

data class DbSnapshotOutcome(
    val snapshotDir: File,
    val copiedFiles: List<String>,
    val timestampMs: Long,
)

/**
 * Manages pre-migration and pre-recovery snapshots under `filesDir/snapshots/far-YYYYMMDD-HHMMSS/`.
 *
 * Safety invariants:
 * - Verifies available disk space BEFORE copying DB/WAL/SHM files (returns `FarError.StorageFull` on tight storage).
 * - Writes `.complete` marker and `snapshot.json` only after `fd.sync()` finishes, so half-written snapshots are cleanly detected and discarded.
 * - Retains at least the latest 3 completed snapshots and only prunes older snapshots when the latest migration succeeded AND >= 24 hours have passed.
 */
object DbSnapshotManager {
    const val SNAPSHOTS_FOLDER = "snapshots"
    const val COMPLETE_MARKER = ".complete"
    const val METADATA_FILE = "snapshot.json"
    const val ONE_DAY_MS = 24L * 60L * 60L * 1000L
    const val DEFAULT_MAX_KEEP = 3
    private const val SAFETY_HEADROOM_BYTES = 512L * 1024L

    fun snapshotsRoot(ctx: Context): File = File(ctx.filesDir, SNAPSHOTS_FOLDER)

    fun defaultAvailableBytes(dir: File): Long {
        val target = if (dir.exists()) dir else (dir.parentFile ?: dir)
        val stat = runCatching { StatFs(target.absolutePath) }.getOrNull()
        val statAvail = stat?.availableBytes
        val statTotal = stat?.totalBytes ?: 0L
        val isRobo = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        return when {
            statAvail != null && (!isRobo || statTotal > 0L) -> statAvail
            else -> runCatching { target.usableSpace }.getOrDefault(Long.MAX_VALUE)
        }
    }

    fun formatStamp(nowMs: Long): String {
        val fmt = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
        return fmt.format(Date(nowMs))
    }

    fun cleanupIncompleteSnapshots(root: File, excludeDir: File? = null) {
        if (!root.exists()) return
        root.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name.startsWith("far-") && child != excludeDir) {
                if (!File(child, COMPLETE_MARKER).exists()) {
                    runCatching { child.deleteRecursively() }
                }
            }
        }
    }

    fun createSnapshot(
        ctx: Context,
        dbFile: File,
        fromVersion: Int,
        toVersion: Int,
        reason: String,
        nowMs: Long = System.currentTimeMillis(),
        safetyHeadroomBytes: Long = SAFETY_HEADROOM_BYTES,
        availableBytesProvider: (File) -> Long = ::defaultAvailableBytes,
    ): FarResult<DbSnapshotOutcome> {
        if (!dbFile.exists()) {
            return FarResult.Err(FarError.Missing())
        }
        val root = snapshotsRoot(ctx).apply { mkdirs() }
        cleanupIncompleteSnapshots(root)

        val candidates = listOf(
            dbFile,
            File("${dbFile.absolutePath}-wal"),
            File("${dbFile.absolutePath}-shm"),
            File("${dbFile.absolutePath}-journal"),
        ).filter { it.exists() && it.isFile }

        val totalBytes = candidates.sumOf { it.length() }.coerceAtLeast(1L)
        val requiredBytes = totalBytes + safetyHeadroomBytes.coerceAtLeast(0L)
        val availableBytes = runCatching { availableBytesProvider(root) }.getOrDefault(0L)
        if (availableBytes < requiredBytes) {
            LocalDiagnostics.recordEvent(ctx, "FG-STOR", "db_snapshot", "low_space")
            return FarResult.Err(FarError.StorageFull(neededBytes = requiredBytes, availableBytes = availableBytes))
        }

        val baseName = "far-${formatStamp(nowMs)}"
        var targetDir = File(root, baseName)
        var suffix = 1
        while (targetDir.exists()) {
            targetDir = File(root, "$baseName-$suffix")
            suffix++
        }

        if (!targetDir.mkdirs()) {
            return FarResult.Err(FarError.Io())
        }

        return try {
            val copied = ArrayList<String>(candidates.size)
            for (src in candidates) {
                val dst = File(targetDir, src.name)
                FileInputStream(src).use { input ->
                    FileOutputStream(dst).use { out ->
                        input.copyTo(out)
                        runCatching { out.fd.sync() }
                    }
                }
                copied += src.name
            }

            val meta = JSONObject().apply {
                put("dirName", targetDir.name)
                put("timestampMs", nowMs)
                put("fromVersion", fromVersion)
                put("toVersion", toVersion)
                put("reason", reason)
                put("files", JSONArray(copied))
                put("migrationSucceeded", false)
                put("completedAtMs", 0L)
            }
            File(targetDir, METADATA_FILE).writeText(meta.toString(2))
            File(targetDir, COMPLETE_MARKER).writeText(nowMs.toString())

            LocalDiagnostics.recordBreadcrumb(ctx, "database", "snapshot_created", reason)
            FarResult.Ok(DbSnapshotOutcome(targetDir, copied, nowMs))
        } catch (t: Throwable) {
            runCatching { targetDir.deleteRecursively() }
            val mapped = runCatching { mapThrowableToFarError(t) }.getOrElse { FarError.Io() }
            LocalDiagnostics.recordEvent(ctx, mapped.code, "db_snapshot", t.javaClass.simpleName, recordStructured = false)
            ErrorLogEngine.recordNonFatal(
                ctx = ctx,
                code = mapped.code,
                area = "db_snapshot",
                detail = t.javaClass.simpleName,
                throwable = t,
                farError = mapped,
            )
            FarResult.Err(mapped)
        }
    }

    fun markMigrationSucceeded(
        ctx: Context,
        snapshotDir: File,
        toVersion: Int,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        runCatching {
            val metaFile = File(snapshotDir, METADATA_FILE)
            val json = if (metaFile.exists()) JSONObject(metaFile.readText()) else JSONObject()
            json.put("migrationSucceeded", true)
            json.put("completedAtMs", nowMs)
            json.put("toVersion", toVersion)
            metaFile.writeText(json.toString(2))
        }
        pruneOldSnapshots(ctx, nowMs = nowMs)
    }

    fun listCompletedSnapshots(ctx: Context): List<DbSnapshotMetadata> {
        val root = snapshotsRoot(ctx)
        if (!root.exists()) return emptyList()
        return root.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("far-") && File(it, COMPLETE_MARKER).exists() }
            ?.mapNotNull { dir -> readMetadata(dir) }
            ?.sortedByDescending { it.timestampMs }
            .orEmpty()
    }

    /**
     * Retains the latest [maxKeep] (3) completed snapshots, deleting older ones ONLY when the latest
     * migration completed successfully and at least 24 hours have passed since that completion.
     */
    fun pruneOldSnapshots(
        ctx: Context,
        nowMs: Long = System.currentTimeMillis(),
        maxKeep: Int = DEFAULT_MAX_KEEP,
    ): Int {
        val root = snapshotsRoot(ctx)
        cleanupIncompleteSnapshots(root)
        val completed = listCompletedSnapshots(ctx)
        if (completed.size <= maxKeep) return 0

        val latestMigration = completed.firstOrNull { it.reason.startsWith("migration") }
        if (latestMigration != null) {
            if (!latestMigration.migrationSucceeded) return 0
            if ((nowMs - latestMigration.completedAtMs) < ONE_DAY_MS) return 0
        } else {
            val newest = completed.first()
            if ((nowMs - newest.timestampMs) < ONE_DAY_MS) return 0
        }

        var deleted = 0
        completed.drop(maxKeep).forEach { old ->
            val dir = File(root, old.dirName)
            if (dir.deleteRecursively()) {
                deleted++
            }
        }
        return deleted
    }

    private fun readMetadata(dir: File): DbSnapshotMetadata? {
        val metaFile = File(dir, METADATA_FILE)
        return if (metaFile.exists()) {
            runCatching {
                val obj = JSONObject(metaFile.readText())
                val arr = obj.optJSONArray("files")
                val files = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) add(arr.optString(i))
                    }
                }
                DbSnapshotMetadata(
                    dirName = obj.optString("dirName", dir.name),
                    timestampMs = obj.optLong("timestampMs", dir.lastModified()),
                    fromVersion = obj.optInt("fromVersion", 0),
                    toVersion = obj.optInt("toVersion", 0),
                    reason = obj.optString("reason", "unknown"),
                    files = files,
                    completed = File(dir, COMPLETE_MARKER).exists(),
                    migrationSucceeded = obj.optBoolean("migrationSucceeded", false),
                    completedAtMs = obj.optLong("completedAtMs", 0L),
                )
            }.getOrNull()
        } else {
            DbSnapshotMetadata(
                dirName = dir.name,
                timestampMs = dir.lastModified(),
                fromVersion = 0,
                toVersion = 0,
                reason = "legacy",
                files = dir.list()?.toList().orEmpty(),
                completed = File(dir, COMPLETE_MARKER).exists(),
                migrationSucceeded = false,
                completedAtMs = 0L,
            )
        }
    }
}
