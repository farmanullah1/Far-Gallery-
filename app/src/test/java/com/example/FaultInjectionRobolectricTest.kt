package com.example

import android.app.Application
import android.content.Intent
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteFullException
import android.net.Uri
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.CrashLoopTracker
import com.example.core.common.FarError
import com.example.core.common.FarResult
import com.example.core.common.IncomingMediaResolver
import com.example.core.common.LocalDiagnostics
import com.example.core.common.RecoveryActionType
import com.example.core.common.batch
import com.example.core.common.farCatching
import com.example.core.common.isRetryable
import com.example.core.common.loggableCode
import com.example.core.common.recoveryAction
import com.example.core.common.resolveRecoveryAction
import com.example.core.common.safeCamera
import com.example.core.common.safeContentResolver
import com.example.core.common.safeDecode
import com.example.core.common.safeMedia3
import com.example.core.common.safeMediaStore
import com.example.core.common.safeMl
import com.example.core.common.safeRoom
import com.example.core.common.safeSaf
import com.example.feature.camera.CameraMode
import com.example.feature.settings.VideoPositionStore
import com.example.ui.feedback.ErrorCard
import com.example.ui.feedback.ErrorKindShowcase
import com.example.ui.feedback.allSampleFarErrors
import com.example.ui.feedback.toRecoverableErrorInfo
import com.example.ui.theme.FarTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.TimeoutException

@RunWith(RobolectricTestRunner::class)
class FaultInjectionRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test(expected = CancellationException::class)
    fun farCatching_alwaysRethrowsCancellationException() {
        farCatching<Unit> { throw CancellationException("cancelled") }
    }

    @Test(expected = CancellationException::class)
    fun safeWrappers_rethrowCancellationException() = runBlocking {
        safeContentResolver { throw CancellationException("job cancelled") }
        Unit
    }

    @Test
    fun farCatching_mapsTypedErrorsAccurately() {
        assertTrue((farCatching<Unit> { throw TimeoutException("slow") } as FarResult.Err).error is FarError.Timeout)
        assertTrue((farCatching<Unit> { throw FileNotFoundException("gone") } as FarResult.Err).error is FarError.Missing)
        assertTrue((farCatching<Unit> { throw SecurityException("denied") } as FarResult.Err).error is FarError.PermissionRevoked)
        assertTrue((farCatching<Unit> { throw IOException("write failed: ENOSPC") } as FarResult.Err).error is FarError.StorageFull)
        assertTrue((farCatching<Unit> { throw OutOfMemoryError("oom") } as FarResult.Err).error is FarError.OutOfMemory)
        assertTrue((farCatching<Unit> { throw SQLiteFullException("full") } as FarResult.Err).error is FarError.StorageFull)
        assertTrue((farCatching<Unit> { throw SQLiteDatabaseCorruptException("bad") } as FarResult.Err).error is FarError.Corrupt)
    }

    @Test
    fun safeDomainWrappers_mapFaultsAndTimeoutsCorrectly() = runBlocking {
        // Null cursor / provider fault
        val nullCursor = safeContentResolver<String> { null }
        assertTrue(nullCursor is FarResult.Err && nullCursor.error is FarError.ProviderUnavailable)

        // Hanging provider call -> Timeout (must NOT rethrow TimeoutCancellationException as CancellationException)
        val timedOut = safeSaf(timeoutMs = 30L) {
            delay(500L)
            "never"
        }
        assertTrue(timedOut is FarResult.Err && timedOut.error is FarError.Timeout)

        // MediaStore SecurityException -> PermissionRevoked
        val revoked = safeMediaStore<Unit> { throw SecurityException("revoked grant") }
        assertTrue(revoked is FarResult.Err && revoked.error is FarError.PermissionRevoked)

        // Room SQLiteFullException -> StorageFull
        val roomFull = safeRoom<Unit> { throw SQLiteFullException("disk full") }
        assertTrue(roomFull is FarResult.Err && roomFull.error is FarError.StorageFull)

        // Decoder OOM & corrupt bytes
        val decodeOom = safeDecode<ByteArray> { throw OutOfMemoryError("bitmap too large") }
        assertTrue(decodeOom is FarResult.Err && decodeOom.error is FarError.OutOfMemory)
        val decodeNull = safeDecode<ByteArray> { null }
        assertTrue(decodeNull is FarResult.Err && decodeNull.error is FarError.Corrupt)

        // Camera & Media3 & ML wrappers
        val camErr = safeCamera<Unit> { throw IllegalStateException("camera busy") }
        assertTrue(camErr is FarResult.Err && camErr.error is FarError.Hardware)
        val m3Err = safeMedia3<Unit> { throw IllegalArgumentException("unsupported codec") }
        assertTrue(m3Err is FarResult.Err && m3Err.error is FarError.Unsupported)
        val mlErr = safeMl<Unit> { throw IllegalStateException("model unavailable") }
        assertTrue(mlErr is FarResult.Err && mlErr.error is FarError.Model)
    }

    @Test
    fun batchIsolation_oneFailureInTwentyLetsNineteenSucceed() = runBlocking {
        val items = (1..20).toList()
        val result = batch(items, idSelector = { it }) { id ->
            if (id == 7) throw IOException("write failed: ENOSPC")
            "ok-$id"
        }
        assertEquals(19, result.successes.size)
        assertEquals(1, result.failures.size)
        assertEquals(7, result.failures.first().first)
        assertTrue(result.failures.first().second is FarError.StorageFull)
        assertEquals("19 done · 1 failed", result.formatToastSummary())
    }

    @Test
    fun farError_recoveryActionsAndRetryabilityCoverAllKinds() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val samples = allSampleFarErrors()
        assertTrue(samples.any { it is FarError.Conflict })
        samples.forEach { err ->
            assertTrue(err.loggableCode.startsWith("FG-"))
            val action = err.resolveRecoveryAction(app)
            assertTrue(action.label.isNotBlank())
        }
        assertEquals(RecoveryActionType.OpenSettings, FarError.PermissionRevoked("media").recoveryAction().type)
        assertEquals(RecoveryActionType.ResolveConflict, FarError.Conflict("dup.jpg").recoveryAction().type)
        assertTrue(FarError.Timeout().isRetryable)
        assertFalse(FarError.Corrupt().isRetryable)
    }

    @Test
    fun localDiagnostics_breadcrumbsCapAt200AndSanitizePaths() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        LocalDiagnostics.clearAll(app)
        repeat(225) { idx ->
            LocalDiagnostics.recordBreadcrumb(app, "gallery/$idx", "open_item\n", if (idx == 224) "FG-IO" else null)
        }
        val crumbs = LocalDiagnostics.readBreadcrumbs(app)
        assertEquals(200, crumbs.size)
        assertTrue(crumbs.first().contains("gallery_224"))
        assertFalse(crumbs.first().contains("/"))
        LocalDiagnostics.clearAll(app)
    }

    @Test
    fun crashLoopTracker_triggersAfterThreeCrashesWithinWindow() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        CrashLoopTracker.clearCrashLoop(app)
        val t0 = 1_000_000L
        CrashLoopTracker.recordCrash(app, IllegalStateException("c1"), startMs = t0, nowMs = t0 + 1_000L)
        CrashLoopTracker.recordCrash(app, IllegalStateException("c2"), startMs = t0, nowMs = t0 + 2_000L)
        assertFalse(CrashLoopTracker.isCrashLoopActive(app, nowMs = t0 + 3_000L))
        CrashLoopTracker.recordCrash(app, IllegalStateException("c3"), startMs = t0, nowMs = t0 + 3_000L)
        assertTrue(CrashLoopTracker.isCrashLoopActive(app, nowMs = t0 + 4_000L))
        assertFalse(CrashLoopTracker.isCrashLoopActive(app, nowMs = t0 + 200_000L))
        CrashLoopTracker.clearCrashLoop(app)
        assertFalse(CrashLoopTracker.isCrashLoopActive(app, nowMs = t0 + 4_000L))
    }

    @Test
    fun errorCard_neverExposesRawErrorCodesToUser() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        composeRule.setContent {
            FarTheme {
                ErrorCard(
                    error = FarError.Corrupt().toRecoverableErrorInfo(app) {},
                    modifier = androidx.compose.ui.Modifier.testTag("single_error_card"),
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("single_error_card").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("FG-COR", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun errorKindShowcase_rendersAllErrorKinds() {
        composeRule.setContent {
            FarTheme {
                ErrorKindShowcase()
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("error_kind_showcase").assertExists()
        allSampleFarErrors().forEach { err ->
            composeRule.onNodeWithTag("error_showcase_${err.code}").assertExists()
        }
    }

    @Test
    fun incomingMediaResolver_rejectsNonMediaAndReadsSafeFileUri() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val resolver = IncomingMediaResolver(app.contentResolver)

        // Unsupported scheme / missing file
        val missingIntent = Intent(Intent.ACTION_VIEW).setData(Uri.fromFile(File(app.cacheDir, "does_not_exist.jpg")))
        val missingRes = resolver.resolve(missingIntent)
        assertTrue(missingRes.accepted.isEmpty())
        assertEquals(1, missingRes.rejected.size)

        // Non-media text masquerading as an image
        val fakeImg = File(app.cacheDir, "not_an_image.jpg").apply { writeText("hello plain text") }
        val fakeIntent = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Uri.fromFile(fakeImg))
        val fakeRes = resolver.resolve(fakeIntent)
        assertTrue(fakeRes.accepted.isEmpty())
        assertEquals(1, fakeRes.rejected.size)

        // Real JPEG header via read-only file://
        val realJpg = File(app.cacheDir, "valid_header.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16))
        }
        val okIntent = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Uri.fromFile(realJpg))
        val okRes = resolver.resolve(okIntent)
        assertEquals(1, okRes.accepted.size)
        assertEquals("image/jpeg", okRes.accepted.first().sniffedMime)
    }

    @Test
    fun videoPositionStore_persistsAndClearsPositions() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = VideoPositionStore(app)
        val uri = "content://media/external/video/media/42"
        store.save(uri, 12_500L)
        assertEquals(12_500L, store.get(uri))
        store.clear()
        assertNull(store.get(uri))
    }

    @Test
    fun cameraModes_containOnlyBackedModes() {
        val names = CameraMode.entries.map { it.name }.toSet()
        assertFalse("SloMo" in names)
        assertFalse("Portrait" in names)
        assertTrue("Photo" in names && "Video" in names && "Square" in names && "Scan" in names)
    }
}
