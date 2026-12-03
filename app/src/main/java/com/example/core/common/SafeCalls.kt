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
): FarResult<T> {
    val area = when (scope) {
        "folder" -> "saf_storage"
        "media" -> "media_resolver"
        else -> "content_resolver"
    }
    return try {
        val value = if (timeoutMs > 0L) withTimeout(timeoutMs) { block() } else block()
        if (value != null) FarResult.Ok(value)
        else recordAndErr(FarError.ProviderUnavailable(), area, detail = "null resolver result")
    } catch (e: TimeoutCancellationException) {
        recordAndErr(FarError.Timeout(), area, e)
    } catch (e: CancellationException) {
        throw e
    } catch (e: TimeoutException) {
        recordAndErr(FarError.Timeout(), area, e)
    } catch (e: SecurityException) {
        recordAndErr(FarError.PermissionRevoked(scope), area, e)
    } catch (e: FileNotFoundException) {
        recordAndErr(FarError.Missing(), area, e)
    } catch (e: IOException) {
        mapIoException(e, area)
    } catch (e: IllegalStateException) {
        recordAndErr(FarError.ProviderUnavailable(), area, e)
    } catch (e: IllegalArgumentException) {
        recordAndErr(FarError.InvalidInput(e.message ?: "invalid resolver argument"), area, e)
    } catch (e: RuntimeException) {
        recordAndErr(FarError.Unknown(), area, e)
    }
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
} catch (e: TimeoutCancellationException) {
    recordAndErr(FarError.Timeout(), "room_database", e)
} catch (e: CancellationException) {
    throw e
} catch (e: SQLiteFullException) {
    recordAndErr(FarError.StorageFull(null, null), "room_database", e)
} catch (e: SQLiteDatabaseCorruptException) {
    recordAndErr(FarError.Corrupt(), "room_database", e)
} catch (e: SQLiteException) {
    recordAndErr(FarError.Io(), "room_database", e)
} catch (e: IOException) {
    mapIoException(e, "room_database")
} catch (e: IllegalStateException) {
    recordAndErr(FarError.ProviderUnavailable(), "room_database", e)
} catch (e: RuntimeException) {
    recordAndErr(FarError.Unknown(), "room_database", e)
}

/** Safe boundary for CameraX / Camera2 hardware calls. */
inline fun <T> safeCamera(block: () -> T): FarResult<T> = try {
    FarResult.Ok(block())
} catch (e: CancellationException) {
    throw e
} catch (e: SecurityException) {
    recordAndErr(FarError.PermissionRevoked("camera"), "camera_hardware", e)
} catch (e: IllegalStateException) {
    recordAndErr(FarError.Hardware(e.message?.take(48).orEmpty()), "camera_hardware", e)
} catch (e: IllegalArgumentException) {
    recordAndErr(FarError.InvalidInput(e.message ?: "unsupported camera option"), "camera_hardware", e)
} catch (e: RuntimeException) {
    recordAndErr(FarError.Hardware(e.javaClass.simpleName), "camera_hardware", e)
}

/** Safe boundary for Media3 ExoPlayer / Transformer calls. */
inline fun <T> safeMedia3(block: () -> T): FarResult<T> = try {
    FarResult.Ok(block())
} catch (e: CancellationException) {
    throw e
} catch (e: SecurityException) {
    recordAndErr(FarError.PermissionRevoked("media"), "media3_playback", e)
} catch (e: FileNotFoundException) {
    recordAndErr(FarError.Missing(), "media3_playback", e)
} catch (e: OutOfMemoryError) {
    recordAndErr(FarError.OutOfMemory(), "media3_playback", e)
} catch (e: IOException) {
    mapIoException(e, "media3_playback")
} catch (e: IllegalStateException) {
    recordAndErr(FarError.Hardware(e.javaClass.simpleName), "media3_playback", e)
} catch (e: IllegalArgumentException) {
    recordAndErr(FarError.Unsupported(e.message?.take(48) ?: "codec"), "media3_playback", e)
} catch (e: RuntimeException) {
    recordAndErr(FarError.Corrupt(), "media3_playback", e)
}

/** Safe boundary for on-device ML Kit / OCR / Barcode inference calls. */
suspend fun <T> safeMl(
    timeoutMs: Long = 15_000L,
    block: suspend () -> T,
): FarResult<T> = try {
    val value = if (timeoutMs > 0L) withTimeout(timeoutMs) { block() } else block()
    FarResult.Ok(value)
} catch (e: TimeoutCancellationException) {
    recordAndErr(FarError.Timeout(), "ml_inference", e)
} catch (e: CancellationException) {
    throw e
} catch (e: OutOfMemoryError) {
    recordAndErr(FarError.OutOfMemory(), "ml_inference", e)
} catch (e: FileNotFoundException) {
    recordAndErr(FarError.Missing(), "ml_inference", e)
} catch (e: SecurityException) {
    recordAndErr(FarError.PermissionRevoked("media"), "ml_inference", e)
} catch (e: IOException) {
    mapIoException(e, "ml_inference")
} catch (e: Exception) {
    recordAndErr(FarError.Model(e.javaClass.simpleName), "ml_inference", e)
}

/**
 * Narrow decoder wrapper: catches [OutOfMemoryError] strictly around bitmap/media decode paths,
 * and maps null/malformed stream failures to [FarError.Corrupt].
 */
inline fun <T> safeDecode(block: () -> T?): FarResult<T> = try {
    val decoded = block()
    if (decoded != null) FarResult.Ok(decoded)
    else recordAndErr(FarError.Corrupt(), "image_decoder", detail = "null decode output")
} catch (e: CancellationException) {
    throw e
} catch (e: OutOfMemoryError) {
    recordAndErr(FarError.OutOfMemory(), "image_decoder", e)
} catch (e: FileNotFoundException) {
    recordAndErr(FarError.Missing(), "image_decoder", e)
} catch (e: SecurityException) {
    recordAndErr(FarError.PermissionRevoked("media"), "image_decoder", e)
} catch (e: IOException) {
    val msg = e.message.orEmpty()
    val err = if ("ENOSPC" in msg || "No space left" in msg) FarError.StorageFull(null, null) else FarError.Corrupt()
    recordAndErr(err, "image_decoder", e)
} catch (e: IllegalStateException) {
    recordAndErr(FarError.Corrupt(), "image_decoder", e)
} catch (e: IllegalArgumentException) {
    recordAndErr(FarError.Unsupported("decode"), "image_decoder", e)
} catch (e: RuntimeException) {
    recordAndErr(FarError.Corrupt(), "image_decoder", e)
}

@PublishedApi
internal fun recordAndErr(
    err: FarError,
    area: String,
    throwable: Throwable? = null,
    detail: String = "",
): FarResult.Err {
    ErrorLogEngine.recordBoundaryFailure(err, area, throwable, detail)
    return FarResult.Err(err)
}

@PublishedApi
internal fun mapIoException(e: IOException, area: String = "io"): FarResult.Err {
    val msg = e.message.orEmpty()
    val err = when {
        "ENOSPC" in msg || "No space left" in msg -> FarError.StorageFull(null, null)
        "EROFS" in msg || "Read-only" in msg -> FarError.Io()
        else -> FarError.Io()
    }
    return recordAndErr(err, area, e)
}
