package com.example.core.common

import android.content.ClipData
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.TimeoutException
import kotlin.coroutines.cancellation.CancellationException

enum class RecoveryActionType {
    Retry,
    OpenSettings,
    OpenWithOtherApp,
    ChooseFolder,
    FreeSpace,
    ResolveConflict,
    Dismiss,
}

data class RecoveryAction(
    val type: RecoveryActionType,
    val label: String,
    val payload: String? = null,
)

/** ---------- Typed errors ---------- */
sealed interface FarError {
    val code: String
    data class Unsupported(val reason: String, override val code: String = "FG-FMT") : FarError
    data class Corrupt(override val code: String = "FG-COR") : FarError
    data class Missing(override val code: String = "FG-MIS") : FarError
    data class PermissionRevoked(val scope: String, override val code: String = "FG-PRM") : FarError
    data class StorageFull(val neededBytes: Long?, val availableBytes: Long?, override val code: String = "FG-SPC") : FarError
    data class VolumeRemoved(val label: String?, override val code: String = "FG-VOL") : FarError
    data class ProviderUnavailable(override val code: String = "FG-PRV") : FarError
    data class OutOfMemory(override val code: String = "FG-OOM") : FarError
    data class Io(override val code: String = "FG-IO") : FarError
    data class InvalidInput(val reason: String, override val code: String = "FG-INP") : FarError
    data class Cancelled(override val code: String = "FG-CNC") : FarError
    data class Timeout(override val code: String = "FG-TMO") : FarError
    data class Hardware(val detail: String = "", override val code: String = "FG-HW") : FarError
    data class Model(val detail: String = "", override val code: String = "FG-MDL") : FarError
    data class Conflict(val detail: String = "", override val code: String = "FG-CNF") : FarError
    data class Unknown(override val code: String = "FG-UNK") : FarError
}

val FarError.loggableCode: String get() = code
val FarError.userMessage: String get() = userSummary()
val FarError.isRetryable: Boolean
    get() = when (this) {
        is FarError.ProviderUnavailable,
        is FarError.Timeout,
        is FarError.Io,
        is FarError.Hardware,
        is FarError.Model,
        is FarError.Unknown -> true
        is FarError.Unsupported,
        is FarError.Corrupt,
        is FarError.Missing,
        is FarError.PermissionRevoked,
        is FarError.StorageFull,
        is FarError.VolumeRemoved,
        is FarError.OutOfMemory,
        is FarError.InvalidInput,
        is FarError.Conflict,
        is FarError.Cancelled -> false
    }

fun FarError.recoveryAction(): RecoveryAction = when (this) {
    is FarError.PermissionRevoked -> RecoveryAction(RecoveryActionType.OpenSettings, "Open Settings", scope)
    is FarError.StorageFull -> RecoveryAction(RecoveryActionType.FreeSpace, "Manage storage")
    is FarError.VolumeRemoved -> RecoveryAction(RecoveryActionType.ChooseFolder, "Choose folder", label)
    is FarError.Unsupported, is FarError.Corrupt -> RecoveryAction(RecoveryActionType.OpenWithOtherApp, "Open with another app")
    is FarError.Conflict -> RecoveryAction(RecoveryActionType.ResolveConflict, "Review conflict")
    is FarError.ProviderUnavailable, is FarError.Timeout, is FarError.Io, is FarError.Hardware, is FarError.Model ->
        RecoveryAction(RecoveryActionType.Retry, "Try again")
    is FarError.Missing, is FarError.OutOfMemory, is FarError.InvalidInput, is FarError.Cancelled, is FarError.Unknown ->
        RecoveryAction(RecoveryActionType.Dismiss, "Dismiss")
}

fun FarError.resolveRecoveryAction(ctx: Context): RecoveryAction = when (this) {
    is FarError.PermissionRevoked -> RecoveryAction(RecoveryActionType.OpenSettings, ctx.getString(com.example.R.string.action_open_settings), scope)
    is FarError.StorageFull -> RecoveryAction(RecoveryActionType.FreeSpace, ctx.getString(com.example.R.string.action_free_space))
    is FarError.VolumeRemoved -> RecoveryAction(RecoveryActionType.ChooseFolder, ctx.getString(com.example.R.string.action_choose_folder), label)
    is FarError.Unsupported, is FarError.Corrupt -> RecoveryAction(RecoveryActionType.OpenWithOtherApp, ctx.getString(com.example.R.string.viewer_open_with))
    is FarError.Conflict -> RecoveryAction(RecoveryActionType.ResolveConflict, ctx.getString(com.example.R.string.action_resolve_conflict))
    is FarError.ProviderUnavailable, is FarError.Timeout, is FarError.Io, is FarError.Hardware, is FarError.Model ->
        RecoveryAction(RecoveryActionType.Retry, ctx.getString(com.example.R.string.action_try_again))
    is FarError.Missing, is FarError.OutOfMemory, is FarError.InvalidInput, is FarError.Cancelled, is FarError.Unknown ->
        RecoveryAction(RecoveryActionType.Dismiss, ctx.getString(com.example.R.string.action_dismiss))
}

sealed interface FarResult<out T> {
    data class Ok<T>(val value: T) : FarResult<T>
    data class Err(val error: FarError) : FarResult<Nothing>
}

/**
 * Wrap any I/O or decode call at the repository boundary.
 * - TimeoutCancellationException maps to FarError.Timeout cleanly.
 * - CancellationException is ALWAYS rethrown (never swallowed).
 * - OutOfMemoryError is mapped only here (around bitmap/decoder work); caller should downsample + trim caches.
 * - Anything unexpected becomes Unknown so the UI shows a safe card instead of crashing.
 */
@PublishedApi
internal fun mapThrowableToFarError(t: Throwable): FarError = when (t) {
    is TimeoutCancellationException -> FarError.Timeout()
    is CancellationException -> throw t
    is TimeoutException -> FarError.Timeout()
    is FileNotFoundException -> FarError.Missing()
    is SecurityException -> FarError.PermissionRevoked("media")
    is OutOfMemoryError -> FarError.OutOfMemory()
    is SQLiteFullException -> FarError.StorageFull(null, null)
    is SQLiteDatabaseCorruptException -> FarError.Corrupt()
    is SQLiteException -> FarError.Io()
    is IOException -> {
        val msg = t.message.orEmpty()
        if ("ENOSPC" in msg || "No space left" in msg) FarError.StorageFull(null, null)
        else FarError.Io()
    }
    is IllegalStateException -> FarError.ProviderUnavailable()
    is IllegalArgumentException -> FarError.InvalidInput(t.message ?: "unsupported uri scheme")
    else -> FarError.Unknown()
}

inline fun <T> farCatching(block: () -> T): FarResult<T> = try {
    FarResult.Ok(block())
} catch (e: TimeoutCancellationException) {
    val err = FarError.Timeout()
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
} catch (e: CancellationException) {
    throw e
} catch (e: TimeoutException) {
    val err = FarError.Timeout()
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
} catch (e: FileNotFoundException) {
    val err = FarError.Missing()
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
} catch (e: SecurityException) {
    val err = FarError.PermissionRevoked("media")
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
} catch (e: OutOfMemoryError) {
    val err = FarError.OutOfMemory()
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
} catch (e: SQLiteFullException) {
    val err = FarError.StorageFull(null, null)
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
} catch (e: SQLiteDatabaseCorruptException) {
    val err = FarError.Corrupt()
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
} catch (e: SQLiteException) {
    val err = FarError.Io()
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
} catch (e: IOException) {
    val msg = e.message.orEmpty()
    val err = if ("ENOSPC" in msg || "No space left" in msg) FarError.StorageFull(null, null) else FarError.Io()
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
} catch (e: IllegalStateException) {
    val err = FarError.ProviderUnavailable()
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
} catch (e: IllegalArgumentException) {
    val err = FarError.InvalidInput(e.message ?: "unsupported uri scheme")
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
} catch (e: RuntimeException) {
    val err = FarError.Unknown()
    ErrorLogEngine.recordBoundaryFailure(err, "far_catching", e)
    FarResult.Err(err)
}

/** Privacy-safe local crash, 30-event error log & 200-breadcrumb ring buffer (no file names, URIs, GPS, or OCR text). */
object LocalDiagnostics {
    private const val MAX_LOG_LINES = 30
    private const val MAX_BREADCRUMBS = 200
    private const val DIAGNOSTICS_EXPORT_PREFIX = "far_diagnostics_"
    private val lock = Any()
    private val diagScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun isRobolectric(): Boolean =
        android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    private fun shouldRunSync(): Boolean =
        android.os.Looper.myLooper() != android.os.Looper.getMainLooper() || isRobolectric()

    private fun sanitizeToken(raw: String, maxLen: Int = 48): String =
        raw.replace('\n', ' ')
            .replace('\r', ' ')
            .replace('/', '_')
            .replace('\\', '_')
            .replace('|', '_')
            .trim()
            .take(maxLen)

    fun readLastCrash(ctx: Context): String? {
        val f = File(ctx.filesDir, "last_crash.txt")
        return if (f.exists()) runCatching { f.readText().takeIf { it.isNotBlank() } }.getOrNull() else null
    }

    fun dismissLastCrash(ctx: Context) {
        runCatching { File(ctx.filesDir, "last_crash.txt").delete() }
    }

    @JvmOverloads
    fun recordEvent(
        ctx: Context,
        code: String,
        area: String,
        detail: String = "",
        recordStructured: Boolean = true,
    ) {
        val appCtx = ctx.applicationContext
        val task = {
            runCatching {
                synchronized(lock) {
                    val f = File(appCtx.filesDir, "diagnostics.log")
                    val existing = if (f.exists()) f.readLines() else emptyList()
                    val safeDetail = detail.replace('\n', ' ').replace('\r', ' ').take(80)
                    val entry = "${System.currentTimeMillis()}|${sanitizeToken(code, 24)}|${sanitizeToken(area, 32)}|$safeDetail"
                    val trimmed = (existing + entry).takeLast(MAX_LOG_LINES)
                    f.writeText(trimmed.joinToString("\n"))
                }
                if (recordStructured) {
                    ErrorLogEngine.recordNonFatal(ctx = appCtx, code = code, area = area, detail = detail)
                }
            }
            Unit
        }
        if (shouldRunSync()) {
            task()
        } else {
            diagScope.launch { task() }
        }
    }

    fun recordBreadcrumb(ctx: Context, screen: String, action: String, errorKind: String? = null) {
        val appCtx = ctx.applicationContext
        val task = {
            runCatching {
                synchronized(lock) {
                    val f = File(appCtx.filesDir, "breadcrumbs.log")
                    val existing = if (f.exists()) f.readLines() else emptyList()
                    val kind = errorKind?.let { sanitizeToken(it, 24) } ?: "ok"
                    val entry = "${System.currentTimeMillis()}|${sanitizeToken(screen, 32)}|${sanitizeToken(action, 40)}|$kind"
                    val trimmed = (existing + entry).takeLast(MAX_BREADCRUMBS)
                    f.writeText(trimmed.joinToString("\n"))
                }
            }
            Unit
        }
        if (shouldRunSync()) {
            task()
        } else {
            diagScope.launch { task() }
        }
    }

    fun readEvents(ctx: Context): List<String> = synchronized(lock) {
        val f = File(ctx.filesDir, "diagnostics.log")
        if (f.exists()) runCatching { f.readLines().filter { it.isNotBlank() }.asReversed() }.getOrDefault(emptyList())
        else emptyList()
    }

    fun readBreadcrumbs(ctx: Context): List<String> = synchronized(lock) {
        val f = File(ctx.filesDir, "breadcrumbs.log")
        if (f.exists()) runCatching { f.readLines().filter { it.isNotBlank() }.asReversed() }.getOrDefault(emptyList())
        else emptyList()
    }

    fun readBreadcrumbsChronological(ctx: Context, limit: Int = 12): List<String> = synchronized(lock) {
        val f = File(ctx.filesDir, "breadcrumbs.log")
        if (f.exists()) runCatching { f.readLines().filter { it.isNotBlank() }.takeLast(limit) }.getOrDefault(emptyList())
        else emptyList()
    }

    fun clearAll(ctx: Context) {
        runCatching {
            synchronized(lock) {
                File(ctx.filesDir, "last_crash.txt").delete()
                File(ctx.filesDir, "diagnostics.log").delete()
                File(ctx.filesDir, "breadcrumbs.log").delete()
                File(ctx.filesDir, "crash_timestamps.txt").delete()
                File(ctx.filesDir, "crash_count.txt").delete()
            }
            ErrorLogEngine.clearSpool(ctx)
        }
    }

    fun buildReport(ctx: Context): String = buildString {
        appendLine("Far Gallery Local Diagnostics (offline, zero PII)")
        appendLine("SDK: ${android.os.Build.VERSION.SDK_INT}")
        readLastCrash(ctx)?.let { appendLine("Last crash: $it") }
        val events = readEvents(ctx)
        if (events.isEmpty()) {
            appendLine("Recent error events: none")
        } else {
            appendLine("Recent error events (${events.size}):")
            events.forEach { appendLine(" - $it") }
        }
        val crumbs = readBreadcrumbs(ctx)
        if (crumbs.isNotEmpty()) {
            appendLine("Breadcrumbs (${crumbs.size}):")
            crumbs.take(40).forEach { appendLine(" * $it") }
        }
    }.trim()

    /** Saves the sanitized report strictly locally into Downloads/Far Gallery (never uploaded). */
    fun exportToDownloads(ctx: Context): FarResult<String> = farCatching {
        val reportText = buildReport(ctx)
        val fileName = "${DIAGNOSTICS_EXPORT_PREFIX}${System.currentTimeMillis()}.txt"
        val resolver = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Far Gallery")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(reportText.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: throw IOException("Unable to open diagnostics output stream")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            fileName
        } else {
            val fallbackDir = File(ctx.filesDir, "diagnostics_exports").apply { mkdirs() }
            val outFile = File(fallbackDir, fileName)
            outFile.writeText(reportText, Charsets.UTF_8)
            outFile.absolutePath
        }
    }
}

/** Tracks uncaught crash timestamps for Safe Mode (>= 3 crashes inside 2 minutes). */
object CrashLoopTracker {
    private const val WINDOW_MS = 120_000L
    private const val THRESHOLD = 3
    private val lock = Any()

    fun recordCrash(ctx: Context, error: Throwable, startMs: Long, nowMs: Long = System.currentTimeMillis()) {
        runCatching {
            synchronized(lock) {
                File(ctx.filesDir, "last_crash.txt").writeText(
                    "$nowMs|${error.javaClass.name}|api=${android.os.Build.VERSION.SDK_INT}|startup=${nowMs - startMs < 8000}"
                )
                val tsFile = File(ctx.filesDir, "crash_timestamps.txt")
                val recent = if (tsFile.exists()) {
                    tsFile.readLines().mapNotNull { it.trim().toLongOrNull() }.filter { nowMs - it <= WINDOW_MS }
                } else emptyList()
                val updated = (recent + nowMs).takeLast(10)
                tsFile.writeText(updated.joinToString("\n"))

                val countFile = File(ctx.filesDir, "crash_count.txt")
                countFile.writeText(updated.size.toString())
            }
            ErrorLogEngine.recordFatalCrashSync(ctx, error, startMs, nowMs)
        }
    }

    fun isCrashLoopActive(ctx: Context, nowMs: Long = System.currentTimeMillis()): Boolean = runCatching {
        synchronized(lock) {
            val tsFile = File(ctx.filesDir, "crash_timestamps.txt")
            if (tsFile.exists()) {
                val recent = tsFile.readLines()
                    .mapNotNull { it.trim().toLongOrNull() }
                    .filter { nowMs - it <= WINDOW_MS }
                return@runCatching recent.size >= THRESHOLD
            }
            val legacyCount = File(ctx.filesDir, "crash_count.txt")
            (legacyCount.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0) >= THRESHOLD
        }
    }.getOrDefault(false)

    fun clearCrashLoop(ctx: Context) {
        runCatching {
            synchronized(lock) {
                File(ctx.filesDir, "crash_timestamps.txt").delete()
                File(ctx.filesDir, "crash_count.txt").delete()
            }
        }
    }
}

fun FarError.userTitle(): String = when (this) {
    is FarError.Unsupported -> "Unsupported file format"
    is FarError.Corrupt -> "Damaged or unreadable file"
    is FarError.Missing -> "File not found"
    is FarError.PermissionRevoked -> "Permission required"
    is FarError.StorageFull -> "Not enough storage space"
    is FarError.VolumeRemoved -> "Storage drive disconnected"
    is FarError.ProviderUnavailable -> "Media provider unavailable"
    is FarError.OutOfMemory -> "Image too large to process"
    is FarError.Io -> "File read/write failed"
    is FarError.InvalidInput -> "Invalid operation"
    is FarError.Cancelled -> "Operation cancelled"
    is FarError.Timeout -> "Operation timed out"
    is FarError.Hardware -> "Camera or hardware unavailable"
    is FarError.Model -> "On-device model unavailable"
    is FarError.Conflict -> "Item already exists"
    is FarError.Unknown -> "Unexpected problem"
}

fun FarError.userSummary(): String = when (this) {
    is FarError.Unsupported -> "This format isn't supported here ($reason)."
    is FarError.Corrupt -> "The file appears damaged or incomplete. Originals are untouched."
    is FarError.Missing -> "The item was moved or deleted outside Far Gallery."
    is FarError.PermissionRevoked -> "Android blocked access to $scope. Re-grant access to continue."
    is FarError.StorageFull -> "Free up space on your device and try again."
    is FarError.VolumeRemoved -> "The SD card or USB volume is no longer mounted."
    is FarError.ProviderUnavailable -> "The storage provider stopped responding. Try again shortly."
    is FarError.OutOfMemory -> "Try processing a smaller batch or lower resolution."
    is FarError.Io -> "An I/O error prevented completion. Original files are safe."
    is FarError.InvalidInput -> "Check your input and try again ($reason)."
    is FarError.Cancelled -> "The task was stopped before finishing. Originals are untouched."
    is FarError.Timeout -> "The operation took too long to finish. Try again on a smaller batch."
    is FarError.Hardware -> if (detail.isBlank()) "The device hardware isn't ready right now." else "The device hardware isn't ready ($detail)."
    is FarError.Model -> if (detail.isBlank()) "The offline recognition model isn't ready yet." else "The offline recognition model isn't ready ($detail)."
    is FarError.Conflict -> if (detail.isBlank()) "Another file with this name already exists here." else "Another file with this name already exists ($detail)."
    is FarError.Unknown -> "Something went wrong, but your original files were not modified."
}

fun FarError.resolveTitle(ctx: Context): String = when (this) {
    is FarError.Unsupported -> ctx.getString(com.example.R.string.err_unsupported_title)
    is FarError.Corrupt -> ctx.getString(com.example.R.string.err_corrupt_title)
    is FarError.Missing -> ctx.getString(com.example.R.string.err_missing_title)
    is FarError.PermissionRevoked -> ctx.getString(com.example.R.string.err_permission_title)
    is FarError.StorageFull -> ctx.getString(com.example.R.string.err_storage_title)
    is FarError.VolumeRemoved -> ctx.getString(com.example.R.string.err_volume_title)
    is FarError.ProviderUnavailable -> ctx.getString(com.example.R.string.err_provider_title)
    is FarError.OutOfMemory -> ctx.getString(com.example.R.string.err_oom_title)
    is FarError.Io -> ctx.getString(com.example.R.string.err_io_title)
    is FarError.InvalidInput -> ctx.getString(com.example.R.string.err_invalid_title)
    is FarError.Cancelled -> ctx.getString(com.example.R.string.err_cancelled_title)
    is FarError.Timeout -> ctx.getString(com.example.R.string.err_timeout_title)
    is FarError.Hardware -> ctx.getString(com.example.R.string.err_hardware_title)
    is FarError.Model -> ctx.getString(com.example.R.string.err_model_title)
    is FarError.Conflict -> ctx.getString(com.example.R.string.err_conflict_title)
    is FarError.Unknown -> ctx.getString(com.example.R.string.err_unknown_title)
}

fun FarError.resolveSummary(ctx: Context): String = when (this) {
    is FarError.Unsupported -> ctx.getString(com.example.R.string.err_unsupported_summary, reason)
    is FarError.Corrupt -> ctx.getString(com.example.R.string.err_corrupt_summary)
    is FarError.Missing -> ctx.getString(com.example.R.string.err_missing_summary)
    is FarError.PermissionRevoked -> ctx.getString(com.example.R.string.err_permission_summary, scope)
    is FarError.StorageFull -> ctx.getString(com.example.R.string.err_storage_summary)
    is FarError.VolumeRemoved -> ctx.getString(com.example.R.string.err_volume_summary)
    is FarError.ProviderUnavailable -> ctx.getString(com.example.R.string.err_provider_summary)
    is FarError.OutOfMemory -> ctx.getString(com.example.R.string.err_oom_summary)
    is FarError.Io -> ctx.getString(com.example.R.string.err_io_summary)
    is FarError.InvalidInput -> ctx.getString(com.example.R.string.err_invalid_summary, reason)
    is FarError.Cancelled -> ctx.getString(com.example.R.string.err_cancelled_summary)
    is FarError.Timeout -> ctx.getString(com.example.R.string.err_timeout_summary)
    is FarError.Hardware -> ctx.getString(com.example.R.string.err_hardware_summary)
    is FarError.Model -> ctx.getString(com.example.R.string.err_model_summary)
    is FarError.Conflict -> ctx.getString(com.example.R.string.err_conflict_summary)
    is FarError.Unknown -> ctx.getString(com.example.R.string.err_unknown_summary)
}

fun safeParseMediaUri(raw: String?): Uri? {
    if (raw.isNullOrBlank()) return null
    return runCatching { Uri.parse(raw) }.getOrNull()
        ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT || it.scheme == ContentResolver.SCHEME_FILE }
}

/** ---------- Incoming media validation ---------- */
data class IncomingItem(
    val uri: Uri,
    val displayName: String?,
    val sizeBytes: Long?,
    val declaredMime: String?,
    val sniffedMime: String?,
    val mimeMismatch: Boolean,
)

data class IncomingResult(val accepted: List<IncomingItem>, val rejected: List<Pair<Uri?, FarError>>)

class IncomingMediaResolver(private val resolver: ContentResolver, private val maxItems: Int = 500) {

    private val allowedActions = setOf(Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)

        /** Call from a background dispatcher; never from the main thread. */
    fun resolve(intent: Intent): IncomingResult {
        if (intent.action !in allowedActions) {
            return IncomingResult(emptyList(), listOf(null to FarError.InvalidInput("unsupported action")))
        }
        val uris = LinkedHashSet<Uri>()
        intent.data?.let(uris::add)
        when (intent.action) {
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(uris::add)
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(uris::addAll)
        }
        intent.clipData?.let { clip: ClipData ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(uris::add)
        }


        val accepted = ArrayList<IncomingItem>()
        val rejected = ArrayList<Pair<Uri?, FarError>>()
        for (uri in uris.take(maxItems)) {
            when (val r = farCatching { inspect(uri) }) {
                is FarResult.Ok -> accepted += r.value
                is FarResult.Err -> rejected += uri to r.error
            }
        }
        if (uris.size > maxItems) rejected += null to FarError.InvalidInput("too many items (max $maxItems)")
        return IncomingResult(accepted, rejected)
    }

    /** Verify that we can meaningfully reason about this URI before accepting it. */
    internal fun canRead(uri: Uri): Boolean = peekMediaType(uri) != null

    private fun sanitizeDisplayName(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = buildString(raw.length.coerceAtMost(160)) {
            for (ch in raw) {
                if (length >= 160) break
                when {
                    ch == '/' || ch == '\\' || ch.code < 0x20 || ch.code == 0x7F -> append('_')
                    else -> append(ch)
                }
            }
        }.replace("..", "_").trim()
        return cleaned.takeIf { it.isNotEmpty() }
    }

    private fun inspect(uri: Uri): IncomingItem {
        val scheme = uri.scheme
        var name: String? = null
        var size: Long? = null
        var localFile: File? = null
        when (scheme) {
            ContentResolver.SCHEME_CONTENT -> {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = sanitizeDisplayName(c.getString(it)) }
                        c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                    }
                }
            }
            ContentResolver.SCHEME_FILE -> {
                val file = uri.path?.let(::File)?.canonicalFile
                    ?.takeIf { it.isFile && it.canRead() }
                    ?: throw FileNotFoundException("unreadable file uri")
                localFile = file
                name = sanitizeDisplayName(file.name)
                size = file.length()
            }
            else -> {
                val reason = "incoming uri scheme '$scheme' is not supported"
                throw IllegalArgumentException(reason)
            }
        }
        val declared = if (scheme == ContentResolver.SCHEME_CONTENT) resolver.getType(uri) else null
        val header = ByteArray(32)
        val read = when {
            localFile != null -> localFile.inputStream().use { it.read(header) }
            else -> resolver.openInputStream(uri)?.use { it.read(header) } ?: throw FileNotFoundException()
        }
        if (read <= 0) {
            throw IOException("empty stream")
        }
        val sniffed = sniffMime(header, read)
        val mismatch = declared != null && sniffed != null &&
            !declared.equals(sniffed, ignoreCase = true) &&
            !(declared.startsWith("video/") && sniffed.startsWith("video/"))
        val effective = sniffed ?: declared
        if (effective == null || !(effective.startsWith("image/") || effective.startsWith("video/"))) {
            throw IllegalArgumentException("not media")
        }
        return IncomingItem(uri, name, size, declared, sniffed, mismatch)
    }

    internal fun peekMediaType(uri: Uri): IncomingItem? = runCatching {
        val scheme = uri.scheme
        val header = ByteArray(32)
        val read = when (scheme) {
            ContentResolver.SCHEME_CONTENT -> resolver.openInputStream(uri)?.use { it.read(header) } ?: -1
            ContentResolver.SCHEME_FILE -> {
                val file = uri.path?.let(::File)?.canonicalFile
                    ?.takeIf { it.isFile && it.canRead() }
                    ?: return@runCatching null
                file.inputStream().use { it.read(header) }
            }
            else -> return@runCatching null
        }
        if (read <= 0) return@runCatching null
        val sniffed = sniffMime(header, read)
        return if (sniffed != null && (sniffed.startsWith("image/") || sniffed.startsWith("video/"))) {
            IncomingItem(uri, null, null, null, sniffed, false)
        } else null
    }.getOrNull()

    fun sniffMime(b: ByteArray, n: Int): String? {
        fun at(i: Int, vararg v: Int) = n > i + v.size - 1 && v.indices.all { (b[i + it].toInt() and 0xFF) == v[it] }
        fun ascii(i: Int, s: String) = n >= i + s.length && s.indices.all { b[i + it].toInt().toChar() == s[it] }
        return when {
            at(0, 0xFF, 0xD8, 0xFF) -> "image/jpeg"
            at(0, 0x89, 0x50, 0x4E, 0x47) -> "image/png"
            ascii(0, "GIF8") -> "image/gif"
            ascii(0, "RIFF") && ascii(8, "WEBP") -> "image/webp"
            ascii(4, "ftyp") && (ascii(8, "heic") || ascii(8, "heix") || ascii(8, "mif1") || ascii(8, "msf1")) -> "image/heic"
            ascii(4, "ftyp") && ascii(8, "avif") -> "image/avif"
            ascii(4, "ftyp") && ascii(8, "qt") -> "video/quicktime"
            ascii(4, "ftyp") -> "video/mp4"
            at(0, 0x1A, 0x45, 0xDF, 0xA3) -> "video/x-matroska"
            ascii(0, "BM") -> "image/bmp"
            at(0, 0x49, 0x49, 0x2A, 0x00) || at(0, 0x4D, 0x4D, 0x00, 0x2A) -> "image/tiff"
            else -> null
        }
    }
}

/**
 * Opens an output stream for [uri], falling back across `"wt"`, `"w"`, and default mode
 * for physical-device DocumentProviders / SD-card providers that reject `"wt"`.
 */
fun ContentResolver.openOutputStreamResilient(uri: Uri): java.io.OutputStream? {
    for (mode in arrayOf("wt", "w")) {
        val stream = try {
            openOutputStream(uri, mode)
        } catch (_: UnsupportedOperationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        if (stream != null) return stream
    }
    return openOutputStream(uri)
}

