package com.example

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.ErrorCause
import com.example.core.common.ErrorClassifier
import com.example.core.common.ErrorLogEngine
import com.example.core.common.ErrorLogExportFormat
import com.example.core.common.ErrorLogExporter
import com.example.core.common.ErrorLogRecord
import com.example.core.common.ErrorPrivacyScrubber
import com.example.core.common.ErrorSeverity
import com.example.core.common.ErrorStatus
import com.example.core.common.FarError
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import com.example.core.common.farCatching
import com.example.core.common.safeCamera
import com.example.core.common.safeContentResolver
import com.example.core.common.safeMedia3
import com.example.core.common.safeRoom
import com.example.core.database.ErrorLogRepository
import com.example.core.database.FarDatabase
import com.example.feature.diagnostics.ErrorFatalFilter
import com.example.feature.diagnostics.ErrorLogFilterState
import com.example.feature.diagnostics.ErrorLogScreen
import com.example.feature.diagnostics.filterErrorLogs
import com.example.feature.operations.OperationsScreen
import com.example.feature.settings.FarSettings
import com.example.feature.settings.SettingsScreen
import com.example.ui.theme.FarTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ErrorLogFeatureTest {

    @get:Rule
    val composeRule = createComposeRule()

    @org.junit.Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ErrorLogEngine.bindApplicationContext(app)
        ErrorLogEngine.onRecordHook = null
        ErrorLogEngine.resetBoundaryCooldownForTests()
        LocalDiagnostics.clearAll(app)
    }

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        ErrorLogEngine.onRecordHook = null
        LocalDiagnostics.clearAll(app)
        FarDatabase.resetForTests()
    }

    @Test
    fun privacyScrubber_redactsPathsUrisEmailsCoordinatesAndSecrets() {
        val raw = "Failed reading /storage/emulated/0/DCIM/Camera/passport_scan.jpg uri=content://media/external/file/99 " +
            "owner=alice@example.com gps=33.6844, 73.0479 token=secret12345"
        val cleaned = ErrorPrivacyScrubber.scrub(raw)

        assertFalse(cleaned.contains("/storage/emulated"))
        assertFalse(cleaned.contains("passport_scan.jpg"))
        assertFalse(cleaned.contains("content://media"))
        assertFalse(cleaned.contains("alice@example.com"))
        assertFalse(cleaned.contains("33.6844"))
        assertFalse(cleaned.contains("secret12345"))
        assertTrue(cleaned.contains("<path>"))
        assertTrue(cleaned.contains("<uri>"))
        assertTrue(cleaned.contains("<email>"))
        assertTrue(cleaned.contains("<coord>"))
        assertTrue(cleaned.contains("token=<redacted>"))
    }

    @Test
    fun classifier_categorizesAllFiveCausesAndSeveritiesAccurately() {
        assertEquals(
            ErrorCause.App,
            ErrorClassifier.classifyCause(throwable = IllegalStateException("bad state"), code = "FG-APP"),
        )
        assertEquals(
            ErrorCause.Device,
            ErrorClassifier.classifyCause(error = FarError.StorageFull(100L, 0L), code = "FG-SPC"),
        )
        assertEquals(
            ErrorCause.Network,
            ErrorClassifier.classifyCause(throwable = UnknownHostException("offline"), code = "FG-NET"),
        )
        assertEquals(
            ErrorCause.ThirdPartyService,
            ErrorClassifier.classifyCause(error = FarError.ProviderUnavailable(), area = "saf_provider"),
        )
        assertEquals(
            ErrorCause.Unknown,
            ErrorClassifier.classifyCause(error = FarError.Unknown(), area = "misc_task"),
        )

        assertEquals(
            ErrorSeverity.Critical,
            ErrorClassifier.classifySeverity(isFatal = true, throwable = RuntimeException("boom")),
        )
        assertEquals(
            ErrorSeverity.Error,
            ErrorClassifier.classifySeverity(isFatal = false, error = FarError.Io()),
        )
        assertEquals(
            ErrorSeverity.Warning,
            ErrorClassifier.classifySeverity(isFatal = false, error = FarError.Timeout()),
        )
        assertEquals(
            ErrorSeverity.Info,
            ErrorClassifier.classifySeverity(isFatal = false, error = FarError.Cancelled()),
        )
    }

    @Test
    fun boundaryWrappers_automaticallyCaptureSanitizedNonFatalErrorsWithoutLoggingCancellation() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        LocalDiagnostics.clearAll(app)
        ErrorLogEngine.resetBoundaryCooldownForTests()

        var caughtCancellation = false
        try {
            farCatching<Unit> { throw CancellationException("routine cancel") }
        } catch (_: CancellationException) {
            caughtCancellation = true
        }
        assertTrue(caughtCancellation)
        assertTrue(ErrorLogEngine.readSpool(app).isEmpty())

        val ioRes = farCatching<Unit> {
            throw java.io.IOException("Failed writing /storage/emulated/0/DCIM/secret_photo.jpg: ENOSPC")
        }
        assertTrue(ioRes is FarResult.Err && ioRes.error is FarError.StorageFull)

        val camRes = safeCamera<Unit> { throw IllegalStateException("Camera device disconnected") }
        assertTrue(camRes is FarResult.Err && camRes.error is FarError.Hardware)

        val m3Res = safeMedia3<Unit> { throw IllegalArgumentException("Unsupported HEVC track") }
        assertTrue(m3Res is FarResult.Err && m3Res.error is FarError.Unsupported)

        val resolverPermRes = safeContentResolver<String> { throw SecurityException("Permission revoked") }
        assertTrue(resolverPermRes is FarResult.Err && resolverPermRes.error is FarError.PermissionRevoked)

        val resolverNullRes = safeContentResolver<String> { null }
        assertTrue(resolverNullRes is FarResult.Err && resolverNullRes.error is FarError.ProviderUnavailable)

        val roomCorruptRes = safeRoom<Unit> { throw android.database.sqlite.SQLiteDatabaseCorruptException("corrupt db") }
        assertTrue(roomCorruptRes is FarResult.Err && roomCorruptRes.error is FarError.Corrupt)

        val captured = ErrorLogEngine.readSpool(app)
        assertEquals(6, captured.size)
        assertTrue(captured.all { !it.isFatal })

        val storageEntry = captured.first { it.errorCode == "FG-SPC" }
        assertEquals(ErrorCause.Device, storageEntry.cause)
        assertFalse(storageEntry.stackTrace.contains("secret_photo.jpg"))
        assertFalse(storageEntry.stackTrace.contains("/storage/emulated"))
        assertTrue(storageEntry.stackTrace.contains("IOException"))

        val permEntry = captured.first { it.errorCode == "FG-PRM" }
        assertEquals(ErrorCause.Device, permEntry.cause)

        val nullProviderEntry = captured.first { it.errorCode == "FG-PRV" }
        assertEquals(ErrorCause.ThirdPartyService, nullProviderEntry.cause)

        val roomEntry = captured.first { it.errorCode == "FG-COR" }
        assertEquals(ErrorCause.App, roomEntry.cause)
    }

    @Test
    fun spoolAndRoomRepository_captureFatalAndNonFatalDrainTransitionsAndClear() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        LocalDiagnostics.clearAll(app)

        // Populate navigation/user breadcrumbs for stepsToReproduce synthesis
        LocalDiagnostics.recordBreadcrumb(app, "main", "open_tab")
        LocalDiagnostics.recordBreadcrumb(app, "gallery", "select_item")

        // 1. Fatal crash captured synchronously to JSON spool
        val fatalRecord = ErrorLogEngine.recordFatalCrashSync(
            ctx = app,
            throwable = IllegalStateException("Crash with /storage/emulated/0/Pictures/private.png"),
            startMs = 1_000L,
            nowMs = 5_000L,
        )!!
        assertTrue(fatalRecord.isFatal)
        assertEquals(ErrorSeverity.Critical, fatalRecord.severity)
        assertEquals(ErrorStatus.Open, fatalRecord.status)
        assertTrue(fatalRecord.appVersion.isNotBlank())
        assertTrue(fatalRecord.deviceModel.isNotBlank())
        assertTrue(fatalRecord.osVersion.startsWith("Android "))
        assertTrue(fatalRecord.stepsToReproduce.any { "gallery" in it })
        assertFalse(fatalRecord.errorMessage.contains("private.png"))

        // 2. Non-fatal error captured to spool before DB opens
        ErrorLogEngine.recordNonFatal(
            ctx = app,
            code = "FG-SPC",
            area = "camera_video",
            detail = "Disk full",
            farError = FarError.StorageFull(2048L, 128L),
            nowMs = 6_000L,
        )
        assertEquals(2, ErrorLogEngine.readSpool(app).size)

        // 3. Open Room database & drain spool
        val db = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = ErrorLogRepository(app, db.errorLogs())
            val drained = repo.flushSpool()
            assertEquals(2, drained)
            assertTrue(ErrorLogEngine.readSpool(app).isEmpty())

            val stored = repo.logs.first()
            assertEquals(2, stored.size)
            assertEquals("FG-SPC", stored.first().errorCode)
            assertEquals(ErrorCause.Device, stored.first().cause)

            // 4. Status transitions & selective clearing
            repo.updateStatus(stored.first().id, ErrorStatus.Acknowledged)
            assertEquals(ErrorStatus.Acknowledged, repo.allSnapshot().first { it.id == stored.first().id }.status)
            repo.updateStatus(stored.first().id, ErrorStatus.Resolved)
            assertEquals(1, repo.openCount.first())
            assertEquals(1, repo.openCrashCount.first())

            repo.clearResolved()
            val afterClearResolved = repo.allSnapshot()
            assertEquals(1, afterClearResolved.size)
            assertTrue(afterClearResolved.first().isFatal)

            repo.clearAll()
            assertTrue(repo.allSnapshot().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun exporter_buildsSanitizedJsonTextAndFileProviderShareIntent() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val sample = ErrorLogRecord(
            id = "e-1",
            timestampMs = 1_700_000_000_000L,
            appVersion = "1.0 (1)",
            deviceModel = "Pixel Test",
            osVersion = "Android 15 (API 35)",
            errorCode = "FG-PRV",
            errorMessage = "Provider failed for <uri>",
            stackTrace = "NonFatalDiagnostic(code=FG-PRV)",
            contextSummary = "area=saf_provider, thread=worker",
            cause = ErrorCause.ThirdPartyService,
            severity = ErrorSeverity.Error,
            status = ErrorStatus.Open,
            isFatal = false,
            stepsToReproduce = listOf("1. In files: perform open_folder", "2. Error triggered in saf_provider (FG-PRV)"),
        )

        val json = ErrorLogExporter.buildJsonBundle(listOf(sample))
        assertTrue(json.contains("\"schemaVersion\": 1"))
        assertTrue(json.contains("\"ThirdPartyService\""))
        assertTrue(json.contains("Steps") || json.contains("stepsToReproduce"))

        val txt = ErrorLogExporter.buildTextBundle(listOf(sample))
        assertTrue(txt.contains("FG-PRV"))
        assertTrue(txt.contains("Pixel Test"))
        assertTrue(txt.contains("Steps to reproduce:"))

        val shareRes = ErrorLogExporter.prepareShareIntent(app, listOf(sample), ErrorLogExportFormat.Json)
        assertTrue(shareRes is FarResult.Ok)
        val chooser = (shareRes as FarResult.Ok).value
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue((chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        val shareFiles = File(app.cacheDir, "share").listFiles().orEmpty()
        assertTrue(shareFiles.any { it.name.startsWith("far_error_log_") && it.name.endsWith(".json") })
    }

    @Test
    fun errorLogScreen_filtersInspectsUpdatesStatusExportsAndClears() {
        val crashEntry = ErrorLogRecord(
            id = "err-crash",
            timestampMs = 2_000L,
            appVersion = "1.0 (1)",
            deviceModel = "Pixel 9",
            osVersion = "Android 15 (API 35)",
            errorCode = "FG-CRASH",
            errorMessage = "Unhandled database exception in timeline",
            stackTrace = "java.lang.IllegalStateException: Unhandled\n    at com.example.Gallery.load(Gallery.kt:42)",
            contextSummary = "area=app_runtime, fatal=true",
            cause = ErrorCause.App,
            severity = ErrorSeverity.Critical,
            status = ErrorStatus.Open,
            isFatal = true,
            stepsToReproduce = listOf("1. In main: perform navigate", "2. Uncaught crash occurred"),
        )
        val deviceEntry = ErrorLogRecord(
            id = "err-spc",
            timestampMs = 1_000L,
            appVersion = "1.0 (1)",
            deviceModel = "Pixel 9",
            osVersion = "Android 15 (API 35)",
            errorCode = "FG-SPC",
            errorMessage = "Not enough storage space for video recording",
            stackTrace = "NonFatalDiagnostic(code=FG-SPC)",
            contextSummary = "area=camera_video",
            cause = ErrorCause.Device,
            severity = ErrorSeverity.Error,
            status = ErrorStatus.Acknowledged,
            isFatal = false,
            stepsToReproduce = listOf("1. In camera: perform record_video"),
        )

        assertEquals(
            listOf("err-crash"),
            filterErrorLogs(listOf(crashEntry, deviceEntry), ErrorLogFilterState(fatalFilter = ErrorFatalFilter.CrashesOnly)).map { it.id },
        )

        var updatedStatus: Pair<String, ErrorStatus>? = null
        var clearedAll = false
        var exportedFormat: ErrorLogExportFormat? = null

        composeRule.setContent {
            FarTheme {
                ErrorLogScreen(
                    logs = listOf(crashEntry, deviceEntry),
                    onUpdateStatus = { id, status -> updatedStatus = id to status },
                    onDeleteEntry = {},
                    onClearResolved = {},
                    onClearAll = { clearedAll = true },
                    onExportDownloads = { _, format -> exportedFormat = format },
                    onShareBundle = { _, _ -> },
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("error_log_summary_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("error_log_list").performScrollToNode(hasTestTag("error_log_card_err-crash"))
        composeRule.onNodeWithTag("error_log_card_err-crash").assertIsDisplayed()
        composeRule.onNodeWithTag("error_log_list").performScrollToNode(hasTestTag("error_log_card_err-spc"))
        composeRule.onNodeWithTag("error_log_card_err-spc").assertIsDisplayed()

        // Filter to crashes only
        composeRule.onNodeWithTag("error_log_filter_crashes").performScrollTo().performClick()
        composeRule.onNodeWithTag("error_log_card_err-crash").assertIsDisplayed()
        composeRule.onNodeWithTag("error_log_card_err-spc").assertDoesNotExist()

        // Open detail sheet and transition status -> Resolved
        composeRule.onNodeWithTag("error_log_card_err-crash").performClick()
        composeRule.onNodeWithTag("error_log_detail_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("error_log_detail_steps").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("error_log_detail_stack").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("error_log_detail_status_Resolved").performScrollTo().performClick()
        assertEquals("err-crash" to ErrorStatus.Resolved, updatedStatus)

        composeRule.onNodeWithTag("error_log_detail_export").performScrollTo().performClick()
        assertEquals(ErrorLogExportFormat.Text, exportedFormat)
        composeRule.onNodeWithTag("error_log_detail_close").performScrollTo().performClick()

        // Search and clear confirmation dialog
        composeRule.onNodeWithTag("error_log_search_input").performTextInput("Unhandled")
        composeRule.onNodeWithTag("error_log_card_err-crash").assertIsDisplayed()

        composeRule.onNodeWithTag("error_log_clear_button").performClick()
        composeRule.onNodeWithTag("error_log_clear_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("error_log_confirm_clear_all").performClick()
        assertTrue(clearedAll)
    }

    @Test
    fun settingsScreen_exposesErrorLogEntryPoint() {
        var openedFromSettings = false
        composeRule.setContent {
            FarTheme {
                SettingsScreen(
                    s = FarSettings(),
                    ocrCount = 0,
                    safeMode = false,
                    onLeaveSafeMode = {},
                    onChange = {},
                    onOpenSystemDefaults = {},
                    onFixDefault = { _, _ -> },
                    onClearCache = {},
                    onDeleteOcrIndex = {},
                    onManageAccess = {},
                    errorLogOpenCount = 3,
                    errorLogCrashCount = 1,
                    onOpenErrorLog = { openedFromSettings = true },
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_open_error_log"))
        composeRule.onNodeWithTag("settings_open_error_log").assertIsDisplayed().performClick()
        assertTrue(openedFromSettings)
    }

    @Test
    fun operationsScreen_exposesErrorLogEntryPoint() {
        var openedFromOperations = false
        composeRule.setContent {
            FarTheme {
                OperationsScreen(
                    operations = emptyList(),
                    ocrPercent = null,
                    onInspectOperation = {},
                    onCancelTransfer = {},
                    onDismissOperation = {},
                    onClearAll = {},
                    errorLogOpenCount = 2,
                    errorLogCrashCount = 1,
                    onOpenErrorLog = { openedFromOperations = true },
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("operations_open_error_log").assertIsDisplayed()
        composeRule.onNodeWithText("2 open", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("operations_open_error_log").performClick()
        assertTrue(openedFromOperations)
    }
}
