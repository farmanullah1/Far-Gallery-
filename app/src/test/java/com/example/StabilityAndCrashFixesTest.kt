package com.example

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.ErrorCause
import com.example.core.common.ErrorLogEngine
import com.example.core.common.ErrorLogRecord
import com.example.core.common.ErrorSeverity
import com.example.core.common.ErrorStatus
import com.example.core.common.LocalDiagnostics
import com.example.core.database.ErrorLogRepository
import com.example.core.database.FarDatabase
import com.example.core.media.GalleryViewModel
import com.example.core.media.MediaDataSource
import com.example.core.media.MediaFilter
import com.example.core.media.MediaLibraryStats
import com.example.core.media.MediaPagingSource
import com.example.core.media.MediaRepository
import com.example.core.media.MediaRow
import com.example.core.media.SortKey
import com.example.core.common.FarResult
import com.example.core.vault.IdentityDocType
import com.example.core.vault.VaultCrypto
import com.example.core.vault.VaultKeyProvider
import com.example.core.vault.VaultRepository
import com.example.feature.camera.CameraMode
import com.example.feature.camera.CameraViewModel
import com.example.feature.editor.EditState
import com.example.feature.editor.EditorEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import com.example.feature.files.PdfBackend
import com.example.feature.files.PdfDocumentSession
import com.example.feature.files.computeBoundedPdfBitmapSize
import com.example.feature.viewer.ViewerItem
import com.example.feature.viewer.pruneViewerItems
import java.io.ByteArrayOutputStream
import java.io.File
import javax.crypto.KeyGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StabilityAndCrashFixesTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        ErrorLogEngine.bindApplicationContext(app)
        ErrorLogEngine.onRecordHook = null
        ErrorLogEngine.resetBoundaryCooldownForTests()
        LocalDiagnostics.clearAll(app)
    }

    @After
    fun tearDown() {
        ErrorLogEngine.onRecordHook = null
        LocalDiagnostics.clearAll(app)
        FarDatabase.resetForTests()
    }

    @Test
    fun mediaPagingSource_deduplicatesOverlappingPagesWithoutDroppingRetainedIds() = runBlocking {
        fun row(id: Long): MediaRow = MediaRow(
            id = id,
            uri = Uri.parse("content://media/external/images/media/$id"),
            name = "IMG_$id.jpg",
            mime = "image/jpeg",
            isVideo = false,
            sizeBytes = 1024L,
            takenMs = id * 1000L,
            durationMs = 0L,
            width = 100,
            height = 100,
            relativePath = "DCIM/Camera/",
        )

        val pagesByOffset = linkedMapOf(
            0 to listOf(row(1), row(2), row(3)),
            3 to listOf(row(3), row(4), row(5)), // row(3) overlaps with offset 0
        )
        val dataSource = object : MediaDataSource {
            override suspend fun query(
                filter: MediaFilter,
                sort: SortKey,
                descending: Boolean,
                offset: Int,
                limit: Int,
            ): List<MediaRow> = pagesByOffset[offset].orEmpty()

            override suspend fun computeStats(filter: MediaFilter, chunkSize: Int) = MediaLibraryStats(0, 0, 0L)
            override suspend fun exists(uri: Uri): Boolean = true
        }

        val source = MediaPagingSource(dataSource, MediaFilter(), SortKey.Taken, desc = true)
        val first = source.load(PagingSource.LoadParams.Refresh(key = null, loadSize = 3, placeholdersEnabled = false))
            as PagingSource.LoadResult.Page
        assertEquals(listOf(1L, 2L, 3L), first.data.map { it.id })

        val second = source.load(PagingSource.LoadParams.Append(key = 3, loadSize = 3, placeholdersEnabled = false))
            as PagingSource.LoadResult.Page
        assertEquals(listOf(4L, 5L), second.data.map { it.id })

        // Re-loading offset 3 should retain row(4) and row(5) without self-deduplicating its own prior IDs.
        val reloadSecond = source.load(PagingSource.LoadParams.Refresh(key = 3, loadSize = 3, placeholdersEnabled = false))
            as PagingSource.LoadResult.Page
        assertEquals(listOf(4L, 5L), reloadSecond.data.map { it.id })

        // Refreshing from offset 0 resets seen IDs cleanly.
        val freshRoot = source.load(PagingSource.LoadParams.Refresh(key = 0, loadSize = 3, placeholdersEnabled = false))
            as PagingSource.LoadResult.Page
        assertEquals(listOf(1L, 2L, 3L), freshRoot.data.map { it.id })
    }

    @Test
    fun errorLogRepository_concurrentFlushSpoolSerializesWithoutDuplicateInserts() = runBlocking {
        repeat(6) { idx ->
            ErrorLogEngine.appendToSpoolSync(
                app,
                ErrorLogRecord(
                    id = "err_$idx",
                    timestampMs = 1_000L + idx,
                    appVersion = "1.0",
                    deviceModel = "Pixel",
                    osVersion = "Android 15",
                    errorCode = "FG-TEST-$idx",
                    errorMessage = "Synthetic error $idx",
                    stackTrace = "Stack $idx",
                    contextSummary = "test",
                    cause = ErrorCause.App,
                    severity = ErrorSeverity.Error,
                    status = ErrorStatus.Open,
                    isFatal = false,
                    stepsToReproduce = listOf("step1"),
                ),
            )
        }
        val db = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = ErrorLogRepository(app, db.errorLogs())
            val counts = (1..4).map {
                async(Dispatchers.Default) { repo.flushSpool() }
            }.awaitAll()

            assertEquals(6, counts.sum())
            assertEquals(6, repo.allSnapshot().size)
            assertTrue(ErrorLogEngine.readSpool(app).isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun pruneViewerItems_removesDeletedUrisAndClampsIndexSafely() {
        val items = listOf(
            ViewerItem(1L, "content://media/1", "One", null, isVideo = false, isFavorite = false),
            ViewerItem(2L, "content://media/2", "Two", null, isVideo = true, isFavorite = false),
            ViewerItem(3L, "content://media/3", "Three", null, isVideo = false, isFavorite = true),
        )

        val (afterEndRemoved, clampedIndex) = pruneViewerItems(items, currentIndex = 2, removedUris = setOf("content://media/3"))
        assertEquals(listOf(1L, 2L), afterEndRemoved.map { it.id })
        assertEquals(1, clampedIndex)

        val (afterAllRemoved, emptyIndex) = pruneViewerItems(
            items,
            currentIndex = 1,
            removedUris = setOf("content://media/1", "content://media/2", "content://media/3"),
        )
        assertTrue(afterAllRemoved.isEmpty())
        assertEquals(0, emptyIndex)
    }

    @Test
    fun editorEngine_identityGeometryFastPathsAndRotationsCleanUpSafely() {
        val src = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        try {
            val identityOut = EditorEngine.renderGeometryOnly(src, EditState(), applyCrop = true)
            assertSame(src, identityOut)

            val rotated = EditorEngine.renderGeometryOnly(
                src,
                EditState(rotationQuarter = 1, flipH = true, straightenDeg = 6f, cropRatio = 1f),
                applyCrop = true,
            )
            assertNotSame(src, rotated)
            assertFalse(rotated.isRecycled)
            assertFalse(src.isRecycled)
            assertEquals(rotated.width, rotated.height)
            rotated.recycle()

            val rendered = EditorEngine.render(src, EditState(brightness = 0.2f, vignette = 0.4f))
            assertNotSame(src, rendered)
            assertFalse(rendered.isRecycled)
            assertFalse(src.isRecycled)
            rendered.recycle()
        } finally {
            if (!src.isRecycled) src.recycle()
        }
    }

    @Test
    fun pdfDocumentSession_closePreventsPostCloseRendersAndIsIdempotent() {
        var closeCalls = 0
        val backend = object : PdfBackend {
            override val pageCount: Int = 3

            override fun renderPage(index: Int, widthPx: Int): Bitmap {
                return Bitmap.createBitmap(widthPx, widthPx, Bitmap.Config.ARGB_8888)
            }

            override fun close() {
                closeCalls++
            }
        }
        val session = PdfDocumentSession(backend)
        assertEquals(3, session.pageCount)
        assertFalse(session.isClosed)

        val firstPage = session.renderPage(0, 200)
        assertNotNull(firstPage)
        firstPage?.recycle()

        assertNull(session.renderPage(-1, 200))
        assertNull(session.renderPage(3, 200))

        session.close()
        session.close()
        assertTrue(session.isClosed)
        assertEquals(1, closeCalls)
        assertNull(session.renderPage(0, 200))
    }

    @Test
    fun cameraViewModel_onTabHiddenCancelsInitAndResetsCapabilitiesSafely() {
        val vm = CameraViewModel(app)
        assertNull(vm.caps.value)
        vm.onTabHidden()
        assertNull(vm.caps.value)
        assertFalse(vm.state.value.recording)
        assertNull(vm.state.value.countdown)
        assertNull(vm.state.value.burstCount)
    }

    @Test
    fun computeBoundedPdfBitmapSize_clampsTallAndWidePagesWithoutOom() {
        val (wideW, wideH) = computeBoundedPdfBitmapSize(pageWidth = 792, pageHeight = 612, targetWidthPx = 8000)
        assertEquals(4096, wideW)
        assertTrue(wideH in 1..4096)

        val (portraitW, portraitH) = computeBoundedPdfBitmapSize(pageWidth = 612, pageHeight = 792, targetWidthPx = 8000)
        assertEquals(4096, portraitH)
        assertTrue(portraitW in 3160..3170)

        val (tallW, tallH) = computeBoundedPdfBitmapSize(pageWidth = 100, pageHeight = 1000, targetWidthPx = 1200)
        assertEquals(4096, tallH)
        assertTrue(tallW in 400..415)
        assertTrue(tallW * tallH <= 4096 * 4096)

        val (minW, minH) = computeBoundedPdfBitmapSize(pageWidth = 0, pageHeight = 0, targetWidthPx = 0)
        assertEquals(1, minW)
        assertEquals(1, minH)
    }

    @Test
    fun vaultRepository_saveIdentityDocPreservesExistingAttachmentWhenNewUriFails() = runBlocking {
        val gen = KeyGenerator.getInstance("AES").apply { init(256) }
        val key = gen.generateKey()
        val crypto = VaultCrypto(VaultKeyProvider { key })
        val repo = VaultRepository(crypto)
        val db = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val sampleFile = File.createTempFile("vault_id_front_", ".bin", app.cacheDir)
        try {
            val expectedBytes = "ORIGINAL_FRONT_IMAGE".toByteArray()
            sampleFile.writeBytes(expectedBytes)

            val initialResult = repo.saveIdentityDoc(
                ctx = app,
                db = db,
                existingId = null,
                docType = IdentityDocType.Passport,
                title = "Passport",
                holderName = "Alice",
                docNumber = "P123456",
                issuer = "US",
                issuedDateMs = null,
                expiryDateMs = null,
                notes = "",
                newFrontUri = Uri.fromFile(sampleFile),
                newBackUri = null,
            )
            assertTrue(initialResult is FarResult.Ok)
            val saved = (initialResult as FarResult.Ok).value
            val origFrontName = saved.frontFileName!!
            val origFrontIv = saved.frontIvHex!!
            val vaultFile = File(VaultRepository.vaultDir(app), origFrontName)
            assertTrue(vaultFile.exists())

            val badUri = Uri.fromFile(File(app.cacheDir, "does_not_exist_${System.nanoTime()}.bin"))
            val failedUpdate = repo.saveIdentityDoc(
                ctx = app,
                db = db,
                existingId = saved.id,
                docType = IdentityDocType.Passport,
                title = "Passport",
                holderName = "Alice",
                docNumber = "P123456",
                issuer = "US",
                issuedDateMs = null,
                expiryDateMs = null,
                notes = "",
                newFrontUri = badUri,
                newBackUri = null,
            )
            assertTrue(failedUpdate is FarResult.Err)
            assertTrue("Old encrypted attachment must stay intact on failure", vaultFile.exists())
            val out = ByteArrayOutputStream()
            crypto.decryptFileToStream(vaultFile, origFrontIv, out)
            assertEquals("ORIGINAL_FRONT_IMAGE", out.toString(Charsets.UTF_8.name()))

            repo.deleteIdentityDoc(app, db, saved)
        } finally {
            sampleFile.delete()
            db.close()
        }
    }

    @Test
    fun galleryViewModel_itemsFlowHandlesFavoriteMutationsWithoutDoubleCollection() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val gvm = GalleryViewModel(MediaRepository(app.contentResolver), db)
            kotlinx.coroutines.withTimeout(15_000L) {
                val firstJob = async(Dispatchers.Default) { gvm.items.first() }
                while (!firstJob.isCompleted) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    kotlinx.coroutines.delay(15)
                }
                assertNotNull(firstJob.await())

                gvm.toggleFavorite(42L)
                repeat(40) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    if (42L in gvm.favoriteIds.value) return@repeat
                    kotlinx.coroutines.delay(20)
                }
                assertTrue(42L in gvm.favoriteIds.value)

                // Re-collecting cached items after favoriteIds mutates must not throw IllegalStateException.
                val secondJob = async(Dispatchers.Default) { gvm.items.take(1).toList() }
                while (!secondJob.isCompleted) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    kotlinx.coroutines.delay(15)
                }
                assertEquals(1, secondJob.await().size)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun cameraViewModel_hostRefCountingAndModeSwitchResetCleanly() {
        val vm = CameraViewModel(app)
        vm.onHostEnter()
        vm.onHostEnter()
        // First onTabHidden corresponds to an overlapping AnimatedContent exit and must not crash.
        vm.onTabHidden()
        // Mode transitions must clear QR state cleanly even when camera hardware is unbound in JVM tests.
        vm.setMode(CameraMode.Scan)
        assertEquals(CameraMode.Scan, vm.state.value.mode)
        assertFalse(vm.state.value.qrEnabled)

        vm.setMode(CameraMode.Photo)
        assertEquals(CameraMode.Photo, vm.state.value.mode)
        assertFalse(vm.state.value.qrEnabled)

        vm.onTabHidden()
        assertNull(vm.caps.value)
    }

    @Test
    fun editorEngine_renderGeometryOnlyHandlesRecycledBitmapSafely() {
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bmp.recycle()
        val out = EditorEngine.renderGeometryOnly(
            bmp,
            EditState(rotationQuarter = 1, flipH = true, straightenDeg = 4f),
            applyCrop = true,
        )
        assertSame(bmp, out)
    }
}
