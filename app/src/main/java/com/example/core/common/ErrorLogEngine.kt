package com.example.core.common

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Looper
import android.os.StrictMode
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.Executors

enum class ErrorCause(val storageKey: String) {
    App("App"),
    Device("Device"),
    Network("Network"),
    ThirdPartyService("ThirdPartyService"),
    Unknown("Unknown");

    companion object {
        fun fromKey(raw: String?): ErrorCause =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: Unknown
    }
}

enum class ErrorSeverity(val storageKey: String) {
    Critical("Critical"),
    Error("Error"),
    Warning("Warning"),
    Info("Info");

    companion object {
        fun fromKey(raw: String?): ErrorSeverity =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: Error
    }
}

enum class ErrorStatus(val storageKey: String) {
    Open("Open"),
    Acknowledged("Acknowledged"),
    Resolved("Resolved");

    companion object {
        fun fromKey(raw: String?): ErrorStatus =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: Open
    }
}

@Immutable
data class ErrorLogRecord(
    val id: String,
    val timestampMs: Long,
    val appVersion: String,
    val deviceModel: String,
    val osVersion: String,
    val errorCode: String,
    val errorMessage: String,
    val stackTrace: String,
    val contextSummary: String,
    val cause: ErrorCause,
    val severity: ErrorSeverity,
    val status: ErrorStatus,
    val isFatal: Boolean,
    val stepsToReproduce: List<String>,
)

/** Privacy scrubber ensuring zero PII, raw file paths, URIs, GPS coords, or tokens enter persisted or exported error logs. */
object ErrorPrivacyScrubber {
    private val uriRegex = Regex("""(?i)\b(?:content|file|http|https|ftp)://[^\s'"<>)}\]]+""")
    private val storagePathRegex = Regex("""(?i)/(?:storage|sdcard|mnt|data/data|data/user|emulated|DCIM|Pictures|Download|Downloads|Documents|Movies|Music)/[^\s'"<>)}\]]+""")
    private val mediaFileRegex = Regex("""(?i)\b[A-Za-z0-9._-]{2,}\.(?:jpg|jpeg|png|heic|heif|webp|avif|gif|bmp|tiff|mp4|mov|mkv|webm|3gp|pdf|zip|db|db-wal|db-shm)\b""")
    private val emailRegex = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val gpsRegex = Regex("""[-+]?\d{1,2}\.\d{4,}\s*,\s*[-+]?\d{1,3}\.\d{4,}""")
    private val sensitiveKvRegex = Regex("""(?i)\b(token|secret|password|passcode|pin|iccid|imsi|imei|msisdn|api[_-]?key|auth)\s*[:=]\s*([^\s,;]+)""")

    fun scrub(raw: String?, maxLen: Int = 512, preserveNewlines: Boolean = false): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw
        s = uriRegex.replace(s, "<uri>")
        s = storagePathRegex.replace(s, "<path>")
        s = emailRegex.replace(s, "<email>")
        s = gpsRegex.replace(s, "<coord>")
        s = mediaFileRegex.replace(s, "<file>")
        s = sensitiveKvRegex.replace(s) { m -> "${m.groupValues[1]}=<redacted>" }
        s = if (preserveNewlines) {
            s.replace("\r\n", "\n").replace('\r', '\n').trim()
        } else {
            s.replace('\n', ' ').replace('\r', ' ').replace(Regex("\\s+"), " ").trim()
        }
        return if (s.length > maxLen) s.take(maxLen - 1) + "…" else s
    }

    fun formatThrowableStackTrace(error: Throwable, maxLines: Int = 56, maxChars: Int = 4000): String {
        val sw = StringWriter()
        PrintWriter(sw).use { pw -> error.printStackTrace(pw) }
        val lines = sw.toString()
            .replace("\r\n", "\n")
            .lineSequence()
            .take(maxLines)
            .map { line -> scrub(line, maxLen = 240, preserveNewlines = false) }
            .toList()
        return scrub(lines.joinToString("\n"), maxLen = maxChars, preserveNewlines = true)
    }

    fun syntheticStackTrace(code: String, area: String, detail: String): String {
        val callerFrames = Thread.currentThread().stackTrace
            .asSequence()
            .filter { el ->
                val cls = el.className
                !cls.startsWith("java.lang.Thread") &&
                    !cls.startsWith("dalvik.") &&
                    !cls.contains("ErrorLog") &&
                    !cls.contains("LocalDiagnostics")
            }
            .take(16)
            .map { el -> "    at ${el.className}.${el.methodName}(${el.fileName ?: "Unknown"}:${el.lineNumber})" }
            .toList()
        val header = "NonFatalDiagnostic(code=${scrub(code, 32)}, area=${scrub(area, 48)}, detail=${scrub(detail, 160)})"
        return if (callerFrames.isEmpty()) header else "$header\n${callerFrames.joinToString("\n")}"
    }
}

/** Deterministic offline classifier mapping throwables, domain errors, codes, and areas to root cause and severity. */
object ErrorClassifier {

    fun classifyCause(
        throwable: Throwable? = null,
        error: FarError? = null,
        code: String = "",
        area: String = "",
        detail: String = "",
    ): ErrorCause {
        val chain = throwable?.let { t -> generateSequence(t) { it.cause }.take(6).toList() }.orEmpty()
        val combinedMeta = "$code $area $detail".lowercase()

        // 1. Network-type failures (detected via exception classes or explicit tags without requiring network permissions)
        val hasNetworkThrowable = chain.any { t ->
            val name = t.javaClass.name.lowercase()
            "java.net." in name || "javax.net." in name || "unknownhost" in name || "connectexception" in name
        }
        if (hasNetworkThrowable || "network" in combinedMeta || "socket" in combinedMeta || "dns" in combinedMeta || "fg-net" in combinedMeta) {
            return ErrorCause.Network
        }

        // 2. Strong third-party/provider/SAF failures (explicit provider/model errors or missing external components)
        val hasThirdPartyThrowable = chain.any { t ->
            val n = t.javaClass.simpleName.lowercase()
            "namenotfoundexception" in n || "activitynotfoundexception" in n
        }
        if (error is FarError.ProviderUnavailable || error is FarError.Model || hasThirdPartyThrowable) {
            return ErrorCause.ThirdPartyService
        }

        // 3. Device hardware / storage / OS resource failures
        val isDeviceError = error is FarError.StorageFull ||
            error is FarError.VolumeRemoved ||
            error is FarError.Hardware ||
            error is FarError.OutOfMemory ||
            error is FarError.PermissionRevoked ||
            chain.any { t ->
                val n = t.javaClass.simpleName.lowercase()
                val msg = t.message.orEmpty().lowercase()
                "outofmemory" in n ||
                    "sqlitefull" in n ||
                    "cameraaccessexception" in n ||
                    "codec" in n ||
                    "enospc" in msg ||
                    "no space left" in msg
            } ||
            listOf("fg-cam", "fg-rec", "fg-spc", "fg-vol", "fg-hw", "fg-oom", "fg-prm", "camera_", "storage", "trimmer", "video_trimmer")
                .any { it in combinedMeta }
        if (isDeviceError) {
            return ErrorCause.Device
        }

        // 4. Contextual third-party/provider/SAF/companion areas
        val isThirdPartyArea = listOf("sim", "companion", "handoff", "saf", "provider", "incoming", "intent", "share", "picker", "qr", "ocr_model", "external")
            .any { it in combinedMeta }
        if (isThirdPartyArea) {
            return ErrorCause.ThirdPartyService
        }

        // 4. App internal logic / database / codec / state errors
        val isAppError = error is FarError.InvalidInput ||
            error is FarError.Corrupt ||
            error is FarError.Conflict ||
            error is FarError.Unsupported ||
            error is FarError.Io ||
            error is FarError.Missing ||
            error is FarError.Timeout ||
            chain.any { t ->
                val n = t.javaClass.simpleName.lowercase()
                val hasAppFrame = t.stackTrace.any { it.className.startsWith("com.example.") }
                "nullpointer" in n ||
                    "illegalstate" in n ||
                    "illegalargument" in n ||
                    "indexoutofbounds" in n ||
                    "classcast" in n ||
                    "sqlite" in n ||
                    "json" in n ||
                    "assertion" in n ||
                    hasAppFrame
            } ||
            listOf("fg-db", "fg-app", "fg-prefs", "fg-edit", "fg-inp", "fg-cor", "fg-io", "fg-crash", "fg-mq", "fg-cmp")
                .any { it in combinedMeta }
        if (isAppError) {
            return ErrorCause.App
        }

        // 5. Fallback
        return ErrorCause.Unknown
    }

    fun classifySeverity(
        isFatal: Boolean,
        throwable: Throwable? = null,
        error: FarError? = null,
        code: String = "",
        detail: String = "",
    ): ErrorSeverity {
        if (isFatal) return ErrorSeverity.Critical
        val codeUpper = code.uppercase()
        val detailLower = detail.lowercase()
        val chain = throwable?.let { t -> generateSequence(t) { it.cause }.take(6).toList() }.orEmpty()
        if (error is FarError.OutOfMemory ||
            error is FarError.Corrupt && "DB" in codeUpper ||
            "CRASH" in codeUpper ||
            "DB-REC" in codeUpper ||
            "DB-INIT" in codeUpper ||
            chain.any { it is OutOfMemoryError || it.javaClass.simpleName.contains("Corrupt", ignoreCase = true) }
        ) {
            return ErrorSeverity.Critical
        }
        if (error is FarError.Cancelled || "CANCEL" in codeUpper || codeUpper.endsWith("-INFO") || detailLower == "cancelled") {
            return ErrorSeverity.Info
        }
        if (error is FarError.Timeout ||
            error is FarError.VolumeRemoved ||
            error is FarError.Conflict ||
            error is FarError.Missing ||
            error is FarError.PermissionRevoked ||
            error is FarError.Unsupported ||
            error is FarError.InvalidInput ||
            error is FarError.Model ||
            "TMO" in codeUpper ||
            "VOL" in codeUpper ||
            "WARN" in codeUpper
        ) {
            return ErrorSeverity.Warning
        }
        return ErrorSeverity.Error
    }
}

/** Converts recent sanitized breadcrumbs + current failure context into clear steps to reproduce. */
object StepsToReproduceSynthesizer {
    fun buildSteps(
        ctx: Context,
        code: String,
        area: String,
        isFatal: Boolean,
        extraBreadcrumb: String? = null,
    ): List<String> {
        val rawCrumbs = LocalDiagnostics.readBreadcrumbsChronological(ctx, limit = 12)
        val steps = ArrayList<String>(rawCrumbs.size + 2)
        rawCrumbs.forEach { line ->
            val parts = line.split('|', limit = 4)
            if (parts.size >= 3) {
                val screen = ErrorPrivacyScrubber.scrub(parts[1], 40)
                val action = ErrorPrivacyScrubber.scrub(parts[2], 60)
                val kind = parts.getOrNull(3)?.takeIf { it.isNotBlank() && it != "ok" }
                val step = if (kind != null) {
                    "In $screen: perform $action (signal: ${ErrorPrivacyScrubber.scrub(kind, 32)})"
                } else {
                    "In $screen: perform $action"
                }
                if (steps.lastOrNull() != step) {
                    steps += step
                }
            }
        }
        extraBreadcrumb?.takeIf { it.isNotBlank() }?.let {
            val cleanExtra = ErrorPrivacyScrubber.scrub(it, 120)
            if (steps.lastOrNull() != cleanExtra) steps += cleanExtra
        }
        val safeArea = ErrorPrivacyScrubber.scrub(area, 48).ifBlank { "app" }
        val safeCode = ErrorPrivacyScrubber.scrub(code, 32).ifBlank { "FG-UNK" }
        steps += if (isFatal) {
            "Uncaught crash occurred in $safeArea ($safeCode)"
        } else {
            "Error triggered in $safeArea ($safeCode)"
        }
        return steps
            .takeLast(15)
            .mapIndexed { index, text -> "${index + 1}. $text" }
    }
}

object DeviceMetadataSnapshot {
    fun appVersion(): String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    fun deviceModel(): String {
        val mfg = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val raw = when {
            mfg.isBlank() && model.isBlank() -> "Android Device"
            model.startsWith(mfg, ignoreCase = true) -> model
            else -> "$mfg $model"
        }
        return ErrorPrivacyScrubber.scrub(raw, maxLen = 72)
    }

    fun osVersion(): String {
        val release = Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: Build.VERSION.SDK_INT.toString()
        return ErrorPrivacyScrubber.scrub("Android $release (API ${Build.VERSION.SDK_INT})", maxLen = 48)
    }
}

/**
 * Crash-safe local JSON spool (`error_log_spool.json`) + runtime sink bridge.
 * Fatal crashes write synchronously to the spool without opening SQLite; subsequent database initialization
 * or UI reads drain pending spooled records into Room (`error_log`).
 */
object ErrorLogEngine {
    const val SPOOL_FILE_NAME = "error_log_spool.json"
    private const val MAX_SPOOL_ENTRIES = 50
    private const val BOUNDARY_COOLDOWN_MS = 1_500L
    private val spoolLock = Any()
    private val boundaryLock = Any()
    private val recentBoundaryTimestamps = LinkedHashMap<String, Long>(32, 0.75f, true)
    private val inBoundaryCapture = ThreadLocal<Boolean>()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    internal var appContext: Context? = null

    @Volatile
    internal var onRecordHook: ((Context, ErrorLogRecord) -> Unit)? = null

    fun bindApplicationContext(ctx: Context) {
        appContext = ctx.applicationContext
    }

    internal fun resetBoundaryCooldownForTests() {
        synchronized(boundaryLock) {
            recentBoundaryTimestamps.clear()
        }
    }

    @PublishedApi
    internal fun recordBoundaryFailure(
        error: FarError,
        area: String,
        throwable: Throwable? = null,
        detail: String = "",
    ) {
        if (error is FarError.Cancelled) return
        if (inBoundaryCapture.get() == true) return
        val ctx = appContext ?: return
        val nowMs = System.currentTimeMillis()
        val key = "${error.code}|$area"
        synchronized(boundaryLock) {
            val prev = recentBoundaryTimestamps[key]
            if (prev != null && nowMs - prev < BOUNDARY_COOLDOWN_MS) {
                return
            }
            recentBoundaryTimestamps[key] = nowMs
            if (recentBoundaryTimestamps.size > 32) {
                val oldestKey = recentBoundaryTimestamps.entries.firstOrNull()?.key
                if (oldestKey != null) recentBoundaryTimestamps.remove(oldestKey)
            }
        }
        inBoundaryCapture.set(true)
        try {
            recordNonFatal(
                ctx = ctx,
                code = error.code,
                area = area,
                detail = detail,
                throwable = throwable,
                farError = error,
                nowMs = nowMs,
            )
        } finally {
            inBoundaryCapture.set(false)
        }
    }

    private fun isRobolectric(): Boolean =
        Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    private fun shouldRunSync(): Boolean =
        Looper.myLooper() != Looper.getMainLooper() || isRobolectric()

    fun createRecord(
        ctx: Context,
        code: String,
        area: String,
        detail: String = "",
        throwable: Throwable? = null,
        farError: FarError? = null,
        isFatal: Boolean = false,
        severityOverride: ErrorSeverity? = null,
        causeOverride: ErrorCause? = null,
        screenRoute: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): ErrorLogRecord {
        val safeCode = ErrorPrivacyScrubber.scrub(code.ifBlank { farError?.code ?: "FG-UNK" }, maxLen = 32)
        val safeArea = ErrorPrivacyScrubber.scrub(area.ifBlank { "app" }, maxLen = 48)
        val rawMsg = buildString {
            if (farError != null) {
                append(farError.userTitle())
                val summary = farError.userSummary()
                if (summary.isNotBlank()) {
                    append(": ").append(summary)
                }
            } else if (throwable != null) {
                append(throwable.javaClass.simpleName)
                throwable.message?.takeIf { it.isNotBlank() }?.let {
                    append(": ").append(it)
                }
            }
            if (detail.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(detail)
            }
            if (isEmpty()) append(safeCode)
        }
        val cleanMsg = ErrorPrivacyScrubber.scrub(rawMsg, maxLen = 280)
        val stack = if (throwable != null) {
            ErrorPrivacyScrubber.formatThrowableStackTrace(throwable)
        } else {
            ErrorPrivacyScrubber.syntheticStackTrace(safeCode, safeArea, detail)
        }
        val contextSummary = ErrorPrivacyScrubber.scrub(
            buildString {
                append("area=").append(safeArea)
                screenRoute?.takeIf { it.isNotBlank() }?.let { append(", screen=").append(it) }
                append(", thread=").append(Thread.currentThread().name)
                if (isFatal) append(", fatal=true")
                if (detail.isNotBlank()) append(", detail=").append(detail)
            },
            maxLen = 320,
        )
        val cause = causeOverride ?: ErrorClassifier.classifyCause(
            throwable = throwable,
            error = farError,
            code = safeCode,
            area = safeArea,
            detail = detail,
        )
        val severity = severityOverride ?: ErrorClassifier.classifySeverity(
            isFatal = isFatal,
            throwable = throwable,
            error = farError,
            code = safeCode,
            detail = detail,
        )
        val steps = StepsToReproduceSynthesizer.buildSteps(
            ctx = ctx,
            code = safeCode,
            area = safeArea,
            isFatal = isFatal,
        )
        return ErrorLogRecord(
            id = UUID.randomUUID().toString(),
            timestampMs = nowMs,
            appVersion = DeviceMetadataSnapshot.appVersion(),
            deviceModel = DeviceMetadataSnapshot.deviceModel(),
            osVersion = DeviceMetadataSnapshot.osVersion(),
            errorCode = safeCode,
            errorMessage = cleanMsg,
            stackTrace = stack,
            contextSummary = contextSummary,
            cause = cause,
            severity = severity,
            status = ErrorStatus.Open,
            isFatal = isFatal,
            stepsToReproduce = steps,
        )
    }

    /** Called inside uncaught crash handler: synchronously appends sanitized record to crash spool. */
    fun recordFatalCrashSync(
        ctx: Context,
        throwable: Throwable,
        startMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): ErrorLogRecord? = runCatching {
        val startup = nowMs - startMs < 8_000L
        val record = createRecord(
            ctx = ctx,
            code = "FG-CRASH",
            area = if (startup) "app_startup" else "process_runtime",
            detail = "startup=$startup",
            throwable = throwable,
            isFatal = true,
            severityOverride = ErrorSeverity.Critical,
            nowMs = nowMs,
        )
        appendToSpoolSync(ctx, record)
        record
    }.getOrNull()

    /** Records a non-fatal error (dispatches off main thread on real devices to respect StrictMode). */
    fun recordNonFatal(
        ctx: Context,
        code: String,
        area: String,
        detail: String = "",
        throwable: Throwable? = null,
        farError: FarError? = null,
        severityOverride: ErrorSeverity? = null,
        causeOverride: ErrorCause? = null,
        screenRoute: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val appCtx = ctx.applicationContext
        val persist = {
            runCatching {
                val record = createRecord(
                    ctx = appCtx,
                    code = code,
                    area = area,
                    detail = detail,
                    throwable = throwable,
                    farError = farError,
                    isFatal = false,
                    severityOverride = severityOverride,
                    causeOverride = causeOverride,
                    screenRoute = screenRoute,
                    nowMs = nowMs,
                )
                val hook = onRecordHook
                if (hook != null) {
                    hook.invoke(appCtx, record)
                } else {
                    appendToSpoolSync(appCtx, record)
                }
            }
            Unit
        }
        if (shouldRunSync()) {
            persist()
        } else {
            ioScope.launch { persist() }
        }
    }

    fun recordFarError(
        ctx: Context,
        error: FarError,
        area: String,
        detail: String = "",
        screenRoute: String? = null,
    ) {
        if (error is FarError.Cancelled) return
        val fullDetail = if (detail.isBlank()) error.userSummary() else "$detail · ${error.userSummary()}"
        LocalDiagnostics.recordEvent(ctx, error.code, area, fullDetail, recordStructured = false)
        recordNonFatal(
            ctx = ctx,
            code = error.code,
            area = area,
            detail = detail,
            farError = error,
            screenRoute = screenRoute,
        )
    }

    fun appendToSpoolSync(ctx: Context, record: ErrorLogRecord) {
        synchronized(spoolLock) {
            val file = File(ctx.filesDir, SPOOL_FILE_NAME)
            val existing = readSpoolLocked(file)
            val updated = (existing + record).takeLast(MAX_SPOOL_ENTRIES)
            writeSpoolLocked(file, updated)
        }
    }

    fun readSpool(ctx: Context): List<ErrorLogRecord> = synchronized(spoolLock) {
        readSpoolLocked(File(ctx.filesDir, SPOOL_FILE_NAME))
    }

    fun drainSpool(ctx: Context): List<ErrorLogRecord> = synchronized(spoolLock) {
        val file = File(ctx.filesDir, SPOOL_FILE_NAME)
        val items = readSpoolLocked(file)
        if (items.isNotEmpty()) {
            file.delete()
        }
        items
    }

    fun clearSpool(ctx: Context) = synchronized(spoolLock) {
        runCatching { File(ctx.filesDir, SPOOL_FILE_NAME).delete() }
        Unit
    }

    private fun readSpoolLocked(file: File): List<ErrorLogRecord> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    recordFromJson(obj)?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeSpoolLocked(file: File, items: List<ErrorLogRecord>) {
        val arr = JSONArray()
        items.forEach { arr.put(recordToJson(it)) }
        file.parentFile?.mkdirs()
        file.writeText(arr.toString())
    }

    fun recordToJson(r: ErrorLogRecord): JSONObject = JSONObject().apply {
        put("id", r.id)
        put("timestampMs", r.timestampMs)
        put("appVersion", ErrorPrivacyScrubber.scrub(r.appVersion, 64))
        put("deviceModel", ErrorPrivacyScrubber.scrub(r.deviceModel, 72))
        put("osVersion", ErrorPrivacyScrubber.scrub(r.osVersion, 48))
        put("errorCode", ErrorPrivacyScrubber.scrub(r.errorCode, 32))
        put("errorMessage", ErrorPrivacyScrubber.scrub(r.errorMessage, 280))
        put("stackTrace", ErrorPrivacyScrubber.scrub(r.stackTrace, 4000, preserveNewlines = true))
        put("contextSummary", ErrorPrivacyScrubber.scrub(r.contextSummary, 320))
        put("cause", r.cause.storageKey)
        put("severity", r.severity.storageKey)
        put("status", r.status.storageKey)
        put("isFatal", r.isFatal)
        put("stepsToReproduce", JSONArray(r.stepsToReproduce.map { ErrorPrivacyScrubber.scrub(it, 160) }))
    }

    fun recordFromJson(obj: JSONObject): ErrorLogRecord? = runCatching {
        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
        val stepsArr = obj.optJSONArray("stepsToReproduce")
        val steps = buildList {
            if (stepsArr != null) {
                for (i in 0 until stepsArr.length()) {
                    stepsArr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }
        ErrorLogRecord(
            id = id,
            timestampMs = obj.optLong("timestampMs", 0L),
            appVersion = obj.optString("appVersion", DeviceMetadataSnapshot.appVersion()),
            deviceModel = obj.optString("deviceModel", DeviceMetadataSnapshot.deviceModel()),
            osVersion = obj.optString("osVersion", DeviceMetadataSnapshot.osVersion()),
            errorCode = obj.optString("errorCode", "FG-UNK"),
            errorMessage = obj.optString("errorMessage", ""),
            stackTrace = obj.optString("stackTrace", ""),
            contextSummary = obj.optString("contextSummary", ""),
            cause = ErrorCause.fromKey(obj.optString("cause")),
            severity = ErrorSeverity.fromKey(obj.optString("severity")),
            status = ErrorStatus.fromKey(obj.optString("status")),
            isFatal = obj.optBoolean("isFatal", false),
            stepsToReproduce = steps,
        )
    }.getOrNull()

    fun encodeSteps(steps: List<String>): String =
        JSONArray(steps.map { ErrorPrivacyScrubber.scrub(it, 160) }).toString()

    fun decodeSteps(rawJson: String): List<String> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }
}

enum class ErrorLogExportFormat(val extension: String, val mimeType: String) {
    Json("json", "application/json"),
    Text("txt", "text/plain"),
}

/** Formats, exports locally to Downloads/Far Gallery, and prepares redacted FileProvider share intents. */
object ErrorLogExporter {
    private const val EXPORT_PREFIX = "far_error_log_"

    fun buildJsonBundle(records: List<ErrorLogRecord>, exportedAtMs: Long = System.currentTimeMillis()): String {
        val root = JSONObject().apply {
            put("schemaVersion", 1)
            put("app", "Far Gallery")
            put("offline", true)
            put("privacyNotice", "Sanitized offline diagnostic bundle. Raw file paths, URIs, GPS, OCR text, and secrets removed.")
            put("exportedAtMs", exportedAtMs)
            put("appVersion", DeviceMetadataSnapshot.appVersion())
            put("deviceModel", DeviceMetadataSnapshot.deviceModel())
            put("osVersion", DeviceMetadataSnapshot.osVersion())
            put("entryCount", records.size)
            put("entries", JSONArray().apply {
                records.forEach { put(ErrorLogEngine.recordToJson(it)) }
            })
        }
        return root.toString(2)
    }

    fun buildTextBundle(records: List<ErrorLogRecord>, exportedAtMs: Long = System.currentTimeMillis()): String {
        val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM)
        return buildString {
            appendLine("Far Gallery Error Log Report (Offline · Privacy-Safe)")
            appendLine("Exported: ${fmt.format(Date(exportedAtMs))}")
            appendLine("App: ${DeviceMetadataSnapshot.appVersion()} | Device: ${DeviceMetadataSnapshot.deviceModel()} | OS: ${DeviceMetadataSnapshot.osVersion()}")
            appendLine("Entries: ${records.size}")
            appendLine("=".repeat(64))
            records.forEachIndexed { idx, r ->
                appendLine()
                appendLine("#${idx + 1} [${r.severity.storageKey}${if (r.isFatal) " · FATAL" else ""}] ${r.errorCode} (${r.status.storageKey})")
                appendLine("Timestamp: ${fmt.format(Date(r.timestampMs))} (${r.timestampMs})")
                appendLine("Version / Device / OS: ${r.appVersion} | ${r.deviceModel} | ${r.osVersion}")
                appendLine("Cause: ${r.cause.storageKey}")
                appendLine("Message: ${ErrorPrivacyScrubber.scrub(r.errorMessage, 280)}")
                appendLine("Context: ${ErrorPrivacyScrubber.scrub(r.contextSummary, 320)}")
                if (r.stepsToReproduce.isNotEmpty()) {
                    appendLine("Steps to reproduce:")
                    r.stepsToReproduce.forEach { step ->
                        appendLine("  ${ErrorPrivacyScrubber.scrub(step, 160)}")
                    }
                }
                if (r.stackTrace.isNotBlank()) {
                    appendLine("Stack trace:")
                    appendLine(ErrorPrivacyScrubber.scrub(r.stackTrace, 4000, preserveNewlines = true))
                }
                appendLine("-".repeat(48))
            }
        }.trim()
    }

    fun formatSingleEntryText(record: ErrorLogRecord): String =
        buildTextBundle(listOf(record), exportedAtMs = record.timestampMs)

    fun exportToDownloads(
        ctx: Context,
        records: List<ErrorLogRecord>,
        format: ErrorLogExportFormat,
    ): FarResult<String> = farCatching {
        val body = when (format) {
            ErrorLogExportFormat.Json -> buildJsonBundle(records)
            ErrorLogExportFormat.Text -> buildTextBundle(records)
        }
        val fileName = "${EXPORT_PREFIX}${System.currentTimeMillis()}.${format.extension}"
        val resolver = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, format.mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Far Gallery")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(body.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: throw IOException("Unable to open error log export stream")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            fileName
        } else {
            val fallbackDir = File(ctx.filesDir, "diagnostics_exports").apply { mkdirs() }
            val outFile = File(fallbackDir, fileName)
            outFile.writeText(body, Charsets.UTF_8)
            outFile.absolutePath
        }
    }

    fun prepareShareIntent(
        ctx: Context,
        records: List<ErrorLogRecord>,
        format: ErrorLogExportFormat = ErrorLogExportFormat.Json,
        chooserTitle: String = "Share sanitized error log",
    ): FarResult<Intent> = farCatching {
        val body = when (format) {
            ErrorLogExportFormat.Json -> buildJsonBundle(records)
            ErrorLogExportFormat.Text -> buildTextBundle(records)
        }
        val shareDir = File(ctx.cacheDir, "share").apply { mkdirs() }
        shareDir.listFiles { f -> f.isFile && f.name.startsWith(EXPORT_PREFIX) }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(5)
            ?.forEach { it.delete() }

        val outFile = File(shareDir, "${EXPORT_PREFIX}${System.currentTimeMillis()}.${format.extension}")
        outFile.writeText(body, Charsets.UTF_8)
        val authority = "${ctx.packageName}.fileprovider"
        val uri: Uri = FileProvider.getUriForFile(ctx, authority, outFile)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Far Gallery Sanitized Error Log (${records.size} entries)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

/**
 * Configures debug StrictMode policies without crashing the process (`penaltyDeath` disabled).
 * Thread & VM violations still log to Logcat via `penaltyLog()` and are captured as non-fatal
 * deduplicated warnings in [ErrorLogEngine] on a background executor.
 */
object StrictModeGuard {
    private const val COOLDOWN_MS = 10_000L
    private const val MAX_KEYS = 32
    private val lock = Any()
    private val recentSignatures = LinkedHashMap<String, Long>(MAX_KEYS, 0.75f, true)

    private val listenerExecutor: Executor by lazy {
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "far-strictmode").apply { isDaemon = true }
        }
    }

    fun install(ctx: Context, isRobolectric: Boolean) {
        val appCtx = ctx.applicationContext
        StrictMode.setThreadPolicy(buildThreadPolicy(appCtx, isRobolectric))
        StrictMode.setVmPolicy(buildVmPolicy(appCtx, isRobolectric))
    }

    fun buildThreadPolicy(
        ctx: Context,
        isRobolectric: Boolean,
        executor: Executor = listenerExecutor,
    ): StrictMode.ThreadPolicy {
        val builder = StrictMode.ThreadPolicy.Builder()
            .detectDiskReads()
            .detectDiskWrites()
            .detectNetwork()
            .penaltyLog()
        if (!isRobolectric && Build.VERSION.SDK_INT >= 28) {
            val appCtx = ctx.applicationContext
            builder.penaltyListener(executor) { violation ->
                recordViolation(appCtx, "strict_mode_thread", violation)
            }
        }
        return builder.build()
    }

    fun buildVmPolicy(
        ctx: Context,
        isRobolectric: Boolean,
        executor: Executor = listenerExecutor,
    ): StrictMode.VmPolicy {
        val builder = StrictMode.VmPolicy.Builder()
            .detectLeakedClosableObjects()
            .detectLeakedSqlLiteObjects()
            .detectActivityLeaks()
            .penaltyLog()
        if (!isRobolectric && Build.VERSION.SDK_INT >= 28) {
            val appCtx = ctx.applicationContext
            builder.penaltyListener(executor) { violation ->
                recordViolation(appCtx, "strict_mode_vm", violation)
            }
        }
        return builder.build()
    }

    internal fun resetCooldownForTests() {
        synchronized(lock) {
            recentSignatures.clear()
        }
    }

    internal fun recordViolation(
        ctx: Context,
        area: String,
        violation: Throwable,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val stack = violation.stackTrace
        // Prevent any recursive self-logging if an error-log helper triggered StrictMode itself.
        if (stack.any {
                it.className.startsWith("com.example.core.common.ErrorLogEngine") ||
                    it.className.startsWith("com.example.core.common.LocalDiagnostics") ||
                    it.className.startsWith("com.example.core.common.StrictModeGuard")
            }
        ) {
            return false
        }
        val appFrame = stack.firstOrNull { frame ->
            frame.className.startsWith("com.example.")
        } ?: stack.firstOrNull()
        val frameTag = appFrame?.let { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" } ?: "unknown"
        val signature = "$area|${violation.javaClass.simpleName}|$frameTag"
        synchronized(lock) {
            val prev = recentSignatures[signature]
            if (prev != null && nowMs - prev < COOLDOWN_MS) {
                return false
            }
            recentSignatures[signature] = nowMs
            if (recentSignatures.size > MAX_KEYS) {
                val oldest = recentSignatures.entries.firstOrNull()?.key
                if (oldest != null) recentSignatures.remove(oldest)
            }
        }
        val detail = ErrorPrivacyScrubber.scrub("${violation.javaClass.simpleName} at $frameTag", maxLen = 160)
        ErrorLogEngine.recordNonFatal(
            ctx = ctx.applicationContext,
            code = "FG-STRICT",
            area = area,
            detail = detail,
            throwable = violation,
            severityOverride = ErrorSeverity.Warning,
            causeOverride = ErrorCause.App,
            nowMs = nowMs,
        )
        return true
    }
}
