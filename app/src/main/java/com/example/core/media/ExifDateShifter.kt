package com.example.core.media

import android.content.ContentValues
import android.content.Context
import android.media.ExifInterface
import android.provider.MediaStore
import com.example.core.common.FarError
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import com.example.core.common.farCatching
import com.example.core.common.userTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure offline batch EXIF + MediaStore timestamp shifter for fixing wrong camera clocks or timezone offsets.
 */
object ExifDateShifter {
    private val EXIF_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.US)

    fun computeShiftedEpochMs(originalMs: Long, deltaHours: Long, deltaMinutes: Long): Long {
        val deltaMs = (deltaHours * 3_600_000L) + (deltaMinutes * 60_000L)
        return (originalMs + deltaMs).coerceAtLeast(0L)
    }

    fun formatExifDateTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        EXIF_FORMAT.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun formatExifOffset(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val offset = zone.rules.getOffset(Instant.ofEpochMilli(epochMs))
        val id = offset.id
        return if (id == "Z") "+00:00" else id
    }

    fun shiftExifAttributes(exif: ExifInterface, newEpochMs: Long, zone: ZoneId = ZoneId.systemDefault()) {
        val formatted = formatExifDateTime(newEpochMs, zone)
        val offsetStr = formatExifOffset(newEpochMs, zone)
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, formatted)
        exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, formatted)
        exif.setAttribute(ExifInterface.TAG_DATETIME, formatted)
        exif.setAttribute("OffsetTimeOriginal", offsetStr)
        exif.setAttribute("OffsetTimeDigitized", offsetStr)
        exif.setAttribute("OffsetTime", offsetStr)
    }

    suspend fun shiftBatch(
        ctx: Context,
        rows: List<MediaRow>,
        deltaMs: Long,
        onProgress: (done: Int, total: Int, currentName: String) -> Unit,
    ): BatchOpSummary = withContext(Dispatchers.IO) {
        val resolver = ctx.contentResolver
        var succeeded = 0
        var skipped = 0
        var failed = 0
        var firstErr: FarError? = null
        val zone = ZoneId.systemDefault()

        rows.forEachIndexed { idx, row ->
            currentCoroutineContext().ensureActive()
            onProgress(idx, rows.size, row.name)
            val baseTaken = if (row.takenMs > 0L) row.takenMs else System.currentTimeMillis()
            val newEpochMs = (baseTaken + deltaMs).coerceAtLeast(1_000L)

            val r = farCatching {
                if (!row.isVideo) {
                    val mime = row.mime.lowercase(Locale.US)
                    val exifSupported = mime.contains("jpeg") || mime.contains("jpg") ||
                        mime.contains("webp") || mime.contains("png") || mime.contains("heic")
                    if (exifSupported) {
                        resolver.openFileDescriptor(row.uri, "rw")?.use { pfd ->
                            val exif = ExifInterface(pfd.fileDescriptor)
                            shiftExifAttributes(exif, newEpochMs, zone)
                            exif.saveAttributes()
                        }
                    }
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DATE_TAKEN, newEpochMs)
                    put(MediaStore.MediaColumns.DATE_MODIFIED, newEpochMs / 1000L)
                }
                val updated = resolver.update(row.uri, values, null, null)
                if (updated <= 0) {
                    throw SecurityException("MediaStore update returned 0 rows for ${row.name}")
                }
            }

            when (r) {
                is FarResult.Ok -> succeeded++
                is FarResult.Err -> {
                    failed++
                    if (firstErr == null) firstErr = r.error
                    LocalDiagnostics.recordEvent(ctx, r.error.code, "exif_date_shift", r.error.userTitle())
                }
            }
        }
        onProgress(rows.size, rows.size, "")
        BatchOpSummary(succeeded = succeeded, skipped = skipped, failed = failed, firstError = firstErr)
    }
}
