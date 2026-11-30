package com.example.core.common

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.TimeoutException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Isolated per-item batch outcome matching P03:
 * 1 failing item never aborts or swallows successes for the remaining items.
 */
data class BatchResult<I, R>(
    val successes: List<Pair<I, R>>,
    val failures: List<Pair<I, FarError>>,
) {
    val total: Int get() = successes.size + failures.size
    val isCompleteSuccess: Boolean get() = failures.isEmpty()

    fun formatToastSummary(): String = when {
        failures.isEmpty() -> "${successes.size} done"
        successes.isEmpty() -> "${failures.size} failed"
        else -> "${successes.size} done · ${failures.size} failed"
    }
}

/**
 * Executes [block] for every item in [items], isolating per-item errors into [BatchResult.failures].
 * Real coroutine [CancellationException] always propagates cleanly; [TimeoutCancellationException] maps to [FarError.Timeout].
 */
suspend fun <T, I, R> batch(
    items: Iterable<T>,
    idSelector: (T) -> I,
    block: suspend (T) -> R,
): BatchResult<I, R> {
    val successes = ArrayList<Pair<I, R>>()
    val failures = ArrayList<Pair<I, FarError>>()
    for (item in items) {
        currentCoroutineContext().ensureActive()
        val id = idSelector(item)
        when (val res = farCatching { block(item) }) {
            is FarResult.Ok -> successes += id to res.value
            is FarResult.Err -> failures += id to res.error
        }
    }
    return BatchResult(successes = successes, failures = failures)
}

/**
 * Safe boundary for ContentResolver queries/streams. Null returns (e.g., null Cursor or null stream)
 * map to [FarError.ProviderUnavailable] rather than leaking NullPointerException.
 */
suspend fun <T> safeContentResolver(
    timeoutMs: Long = 15_000L,
    scope: String = "media",
    block: suspend () -> T?,
): FarResult<T> = try {
    val value = if (timeoutMs > 0L) withTimeout(timeoutMs) { block() } else block()
    if (value != null) FarResult.Ok(value) else FarResult.Err(FarError.ProviderUnavailable())
} catch (_: TimeoutCancellationException) {
    FarResult.Err(FarError.Timeout())
} catch (e: CancellationException) {
    throw e
} catch (_: TimeoutException) {
    FarResult.Err(FarError.Timeout())
} catch (_: SecurityException) {
    FarResult.Err(FarError.PermissionRevoked(scope))
} catch (_: FileNotFoundException) {
    FarResult.Err(FarError.Missing())
} catch (e: IOException) {
    mapIoException(e)
} catch (_: IllegalStateException) {
    FarResult.Err(FarError.ProviderUnavailable())
} catch (e: IllegalArgumentException) {
    FarResult.Err(FarError.InvalidInput(e.message ?: "invalid resolver argument"))
} catch (_: RuntimeException) {
    FarResult.Err(FarError.Unknown())
}

/** Safe boundary for Storage Access Framework (SAF) document tree calls. */
suspend fun <T> safeSaf(
    timeoutMs: Long = 15_000L,
    block: suspend () -> T?,
): FarResult<T> = safeContentResolver(timeoutMs = timeoutMs, scope = "folder", block = block)

/** Safe boundary for MediaStore queries, inserts, updates, and Consent requests. */
suspend fun <T> safeMediaStore(
    timeoutMs: Long = 15_000L,
    block: suspend () -> T?,
): FarResult<T> = safeContentResolver(timeoutMs = timeoutMs, scope = "media", block = block)

/** Safe boundary for Room database reads/writes. */
suspend fun <T> safeRoom(
    timeoutMs: Long = 10_000L,
    block: suspend () -> T,
): FarResult<T> = try {
    val value = if (timeoutMs > 0L) withTimeout(timeoutMs) { block() } else block()
    FarResult.Ok(value)
} catch (_: TimeoutCancellationException) {
    FarResult.Err(FarError.Timeout())
} catch (e: CancellationException) {
    throw e
} catch (_: SQLiteFullException) {
    FarResult.Err(FarError.StorageFull(null, null))
} catch (_: SQLiteDatabaseCorruptException) {
    FarResult.Err(FarError.Corrupt())
} catch (_: SQLiteException) {
    FarResult.Err(FarError.Io())
} catch (e: IOException) {
    mapIoException(e)
} catch (_: IllegalStateException) {
    FarResult.Err(FarError.ProviderUnavailable())
} catch (_: RuntimeException) {
    FarResult.Err(FarError.Unknown())
}

/** Safe boundary for CameraX / Camera2 hardware calls. */
inline fun <T> safeCamera(block: () -> T): FarResult<T> = try {
    FarResult.Ok(block())
} catch (e: CancellationException) {
    throw e
} catch (_: SecurityException) {
    FarResult.Err(FarError.PermissionRevoked("camera"))
} catch (e: IllegalStateException) {
    FarResult.Err(FarError.Hardware(e.message?.take(48).orEmpty()))
} catch (e: IllegalArgumentException) {
    FarResult.Err(FarError.InvalidInput(e.message ?: "unsupported camera option"))
} catch (e: RuntimeException) {
    FarResult.Err(FarError.Hardware(e.javaClass.simpleName))
}

/** Safe boundary for Media3 ExoPlayer / Transformer calls. */
inline fun <T> safeMedia3(block: () -> T): FarResult<T> = try {
    FarResult.Ok(block())
} catch (e: CancellationException) {
    throw e
} catch (_: SecurityException) {
    FarResult.Err(FarError.PermissionRevoked("media"))
} catch (_: FileNotFoundException) {
    FarResult.Err(FarError.Missing())
} catch (_: OutOfMemoryError) {
    FarResult.Err(FarError.OutOfMemory())
} catch (e: IOException) {
    mapIoException(e)
} catch (e: IllegalStateException) {
    FarResult.Err(FarError.Hardware(e.javaClass.simpleName))
} catch (e: IllegalArgumentException) {
    FarResult.Err(FarError.Unsupported(e.message?.take(48) ?: "codec"))
} catch (_: RuntimeException) {
    FarResult.Err(FarError.Corrupt())
}

/** Safe boundary for on-device ML Kit / OCR / Barcode inference calls. */
suspend fun <T> safeMl(
    timeoutMs: Long = 15_000L,
    block: suspend () -> T,
): FarResult<T> = try {
    val value = if (timeoutMs > 0L) withTimeout(timeoutMs) { block() } else block()
    FarResult.Ok(value)
} catch (_: TimeoutCancellationException) {
    FarResult.Err(FarError.Timeout())
} catch (e: CancellationException) {
    throw e
} catch (_: OutOfMemoryError) {
    FarResult.Err(FarError.OutOfMemory())
} catch (_: FileNotFoundException) {
    FarResult.Err(FarError.Missing())
} catch (_: SecurityException) {
    FarResult.Err(FarError.PermissionRevoked("media"))
} catch (e: IOException) {
    mapIoException(e)
} catch (e: Exception) {
    FarResult.Err(FarError.Model(e.javaClass.simpleName))
}

/**
 * Narrow decoder wrapper: catches [OutOfMemoryError] strictly around bitmap/media decode paths,
 * and maps null/malformed stream failures to [FarError.Corrupt].
 */
inline fun <T> safeDecode(block: () -> T?): FarResult<T> = try {
    val decoded = block()
    if (decoded != null) FarResult.Ok(decoded) else FarResult.Err(FarError.Corrupt())
} catch (e: CancellationException) {
    throw e
} catch (_: OutOfMemoryError) {
    FarResult.Err(FarError.OutOfMemory())
} catch (_: FileNotFoundException) {
    FarResult.Err(FarError.Missing())
} catch (_: SecurityException) {
    FarResult.Err(FarError.PermissionRevoked("media"))
} catch (e: IOException) {
    val msg = e.message.orEmpty()
    when {
        "ENOSPC" in msg || "No space left" in msg -> FarResult.Err(FarError.StorageFull(null, null))
        else -> FarResult.Err(FarError.Corrupt())
    }
} catch (_: IllegalStateException) {
    FarResult.Err(FarError.Corrupt())
} catch (_: IllegalArgumentException) {
    FarResult.Err(FarError.Unsupported("decode"))
} catch (_: RuntimeException) {
    FarResult.Err(FarError.Corrupt())
}

@PublishedApi
internal fun mapIoException(e: IOException): FarResult.Err {
    val msg = e.message.orEmpty()
    return when {
        "ENOSPC" in msg || "No space left" in msg -> FarResult.Err(FarError.StorageFull(null, null))
        "EROFS" in msg || "Read-only" in msg -> FarResult.Err(FarError.Io())
        else -> FarResult.Err(FarError.Io())
    }
}
