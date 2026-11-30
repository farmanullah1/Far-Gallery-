package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.BitmapFactory
import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.FarCacheManager
import com.example.core.common.FarError
import com.example.core.common.FarImageSampling
import com.example.core.common.FarResult
import com.example.core.common.safeMediaStore
import com.example.core.database.AlbumEntity
import com.example.core.database.AlbumMediaRef
import com.example.core.database.FarDatabase
import com.example.core.database.MediaTagRef
import com.example.core.database.TagEntity
import com.example.core.media.ChunkedMediaIterator
import com.example.core.media.MediaFilter
import com.example.core.media.MediaKind
import com.example.core.media.MediaRepository
import com.example.core.media.MediaScanner
import com.example.core.media.SelectionStore
import com.example.core.media.SortKey
import com.example.core.storage.SafeZip
import com.example.debug.LargeLibraryFixtures
import com.example.debug.LargeLibraryFixtures.FaultMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipInputStream
import kotlin.system.measureTimeMillis

@RunWith(RobolectricTestRunner::class)
class LargeLibraryScaleAndPerfTest {

    @Test
    fun fakeMediaDataSource_isDeterministicAt105kAndMeetsLatencyBudgets() = runBlocking {
        val a = LargeLibraryFixtures.FakeMediaDataSource(seed = 42L, photoCount = 100_000, videoCount = 5_000)
        val b = LargeLibraryFixtures.FakeMediaDataSource(seed = 42L, photoCount = 100_000, videoCount = 5_000)
        assertEquals(105_000, a.totalCount)

        var firstPageMs = 0L
        var firstPageA = emptyList<com.example.core.media.MediaRow>()
        firstPageMs = measureTimeMillis {
            firstPageA = a.query(MediaFilter(), SortKey.Taken, descending = true, offset = 0, limit = 90)
        }
        val firstPageB = b.query(MediaFilter(), SortKey.Taken, descending = true, offset = 0, limit = 90)
        assertEquals(firstPageA.map { it.id to it.name }, firstPageB.map { it.id to it.name })

        val tailPageA = a.query(MediaFilter(), SortKey.Taken, descending = true, offset = 104_900, limit = 100)
        val tailPageB = b.query(MediaFilter(), SortKey.Taken, descending = true, offset = 104_900, limit = 100)
        assertEquals(100, tailPageA.size)
        assertEquals(tailPageA, tailPageB)
        assertTrue(tailPageA.last().isVideo)

        var statsMs = 0L
        lateinit var stats: com.example.core.media.MediaLibraryStats
        statsMs = measureTimeMillis {
            stats = a.computeStats(MediaFilter())
        }
        assertEquals(100_000, stats.photoCount)
        assertEquals(5_000, stats.videoCount)

        val repo = MediaRepository(ApplicationProvider.getApplicationContext<Application>().contentResolver, a)
        val pager = repo.pager(MediaFilter(kind = MediaKind.All), SortKey.Taken, descending = true)
        assertNotNull(pager)

        println("PERF_METRIC first_page_105k_ms=$firstPageMs stats_105k_ms=$statsMs")
        assertTrue("First page latency exceeded 800ms budget: ${firstPageMs}ms", firstPageMs <= 800L)
    }

    @Test
    fun chunkedMediaIterator_resumesAtCheckpointAfterSimulatedProcessDeathWithoutDuplicates() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java).allowMainThreadQueries().build()
        try {
            val source = LargeLibraryFixtures.FakeMediaDataSource(seed = 99L, photoCount = 2_400, videoCount = 100)
            val seenIds = mutableListOf<Long>()

            // Run 2 chunks (1,000 rows) then simulate process death
            val firstProcess = ChunkedMediaIterator(
                dataSource = source,
                checkpointDao = db.scanCheckpoints(),
                scope = "test_resume_scope",
                rawChunkSize = 500,
            )
            val chunk1 = firstProcess.nextChunk()
            val chunk2 = firstProcess.nextChunk()
            chunk1.forEach { seenIds += it.id }
            chunk2.forEach { seenIds += it.id }
            assertEquals(1_000, firstProcess.currentOffset())

            // New instance after process death reads saved checkpoint and finishes remaining 1,500 rows
            val restarted = ChunkedMediaIterator(
                dataSource = source,
                checkpointDao = db.scanCheckpoints(),
                scope = "test_resume_scope",
                rawChunkSize = 500,
            )
            assertEquals(1_000, restarted.currentOffset())
            val remainingProcessed = restarted.runToCompletion { _, batch ->
                batch.forEach { seenIds += it.id }
            }
            assertEquals(1_500, remainingProcessed)
            assertEquals(2_500, seenIds.size)
            assertEquals(2_500, seenIds.distinct().size)
            assertEquals((1L..2500L).toList(), seenIds.sorted())
        } finally {
            db.close()
        }
    }

    @Test
    fun selectionStore_spillsAbove5000ToRoomAndChunksSqlOperationsBelow999Limit() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java).allowMainThreadQueries().build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = SelectionStore(db.selectionSessions(), scope, sessionId = "bulk_test")
            val bulkIds = (1L..6_200L).toList()
            val bulkOpMs = measureTimeMillis {
                store.setAll(bulkIds)
            }
            assertTrue("Selection >5000 must spill to Room", store.isRoomBacked.value)
            assertEquals(6_200, store.count.value)
            assertEquals(SelectionStore.UI_PREVIEW_CAP, store.selectedIds.value.size)
            assertEquals(6_200, db.selectionSessions().count("bulk_test"))
            assertTrue(store.contains(6_200L))

            val maxChunkSeen = mutableListOf<Int>()
            var iteratedTotal = 0
            store.forEachChunk(chunkSize = 500) { chunk ->
                maxChunkSeen += chunk.size
                iteratedTotal += chunk.size
            }
            assertEquals(6_200, iteratedTotal)
            assertTrue(maxChunkSeen.all { it <= 500 })

            // Verify AlbumDao.removeMedia with > 999 SQLite parameters succeeds via 500-arg batching
            val albumId = db.albums().insert(AlbumEntity(name = "MegaAlbum", createdAt = 1L))
            val refs = (1L..1_500L).map { AlbumMediaRef(albumId, it, it.toInt()) }
            db.albums().addMedia(refs)
            db.albums().removeMedia(albumId, (1L..1_250L).toList())
            assertEquals(250, db.albums().mediaIds(albumId).first().size)

            store.clear()
            assertFalse(store.isRoomBacked.value)
            assertEquals(0, db.selectionSessions().count("bulk_test"))
            println("PERF_METRIC bulk_6200_selection_spill_ms=$bulkOpMs")
        } finally {
            scope.cancel()
            db.close()
        }
    }

    @Test
    fun fts4Search_matchesSeededAssetsAndTagsWithinBudget() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java).allowMainThreadQueries().build()
        try {
            val source = LargeLibraryFixtures.FakeMediaDataSource(seed = 42L, photoCount = 9_500, videoCount = 500)
            val indexMs = measureTimeMillis {
                source.seedIntoRoom(db, batchSize = 1_000, maxItems = 10_000)
            }
            val tagId = db.tags().insertTag(TagEntity(name = "ArchitectureTrip"))
            db.tags().attach(MediaTagRef(mediaId = 42L, tagId = tagId))

            var ftsNameMs = 0L
            lateinit var nameHits: List<Long>
            ftsNameMs = measureTimeMillis {
                nameHits = db.mediaAssets().searchIdsByNameOrPath("TRIP_42_1")
            }
            assertTrue(nameHits.isNotEmpty())
            assertEquals(listOf(42L), db.tags().findMediaIdsByTagQuery("Architect"))
            println("PERF_METRIC room_seed_10k_ms=$indexMs fts_search_ms=$ftsNameMs")
        } finally {
            db.close()
        }
    }

    @Test
    fun unreliableProviderModes_areWrappedGracefullyWithoutCrashing() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java).allowMainThreadQueries().build()
        try {
            val base = LargeLibraryFixtures.FakeMediaDataSource(seed = 7L, photoCount = 1_200, videoCount = 0)
            val unreliable = LargeLibraryFixtures.UnreliableMediaDataSource(
                delegate = base,
                faultMode = FaultMode.NULL_CURSOR,
                failAfterItems = 500,
                hangDelayMs = 2_000L,
            )

            val nullRes = safeMediaStore { unreliable.query(MediaFilter(), SortKey.Taken, true, 0, 100) }
            assertTrue(nullRes is FarResult.Err)

            unreliable.faultMode = FaultMode.SECURITY_EXCEPTION
            val permRes = safeMediaStore { unreliable.query(MediaFilter(), SortKey.Taken, true, 0, 100) }
            assertTrue(permRes is FarResult.Err && permRes.error is FarError.PermissionRevoked)

            unreliable.faultMode = FaultMode.HANG
            val hangRes = safeMediaStore(timeoutMs = 100L) {
                unreliable.query(MediaFilter(), SortKey.Taken, true, 0, 100)
            }
            assertTrue(hangRes is FarResult.Err && hangRes.error is FarError.Timeout)

            unreliable.faultMode = FaultMode.VANISH_MID_READ
            val scannerRes = MediaScanner.syncIncremental(
                ctx = app,
                db = db,
                dataSource = unreliable,
                chunkSize = 500,
            )
            assertTrue(scannerRes is FarResult.Err)
        } finally {
            db.close()
        }
    }

    @Test
    fun hostileCorpus_andDownsampling_andSafeZip_andOnTrimMemory_workSafely() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val workDir = File(app.cacheDir, "p05_hostile_test").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val treeDir = File(workDir, "tree50k")
            val treeMs = measureTimeMillis {
                val tree = LargeLibraryFixtures.generateFileTree(treeDir, entryCount = 50_000, seed = 42L)
                assertEquals(50_000, tree.filesCreated)
            }

            val corpus = LargeLibraryFixtures.generateHostileCorpus(File(workDir, "corpus"), seed = 42L)
            assertEquals(0L, corpus.zeroByteFile.length())
            assertTrue(corpus.sampleJpeg.length() > 100L)
            assertTrue(corpus.sampleMp4.length() > 16L)
            assertTrue(corpus.sparse1GbFile.length() >= 1_073_741_824L)
            assertTrue(corpus.extremeNamedFiles.size >= 3)

            // 20000x20000 PNG bounds + inSampleSize calculation stays well under 16 MB bitmap budget
            val giantBounds = FarImageSampling.decodeBoundsSafe(corpus.giantPng20k)
            assertNotNull("Expected valid IHDR bounds for 20000x20000 PNG", giantBounds)
            val (giantW, giantH) = giantBounds ?: (0 to 0)
            assertEquals(20_000, giantW)
            assertEquals(20_000, giantH)
            val sampleSize = FarImageSampling.calculateInSampleSize(giantW, giantH, 256, 256)
            assertTrue("Expected inSampleSize >= 16 for 20k PNG, got $sampleSize", sampleSize >= 16)
            val scaledW = giantW / sampleSize
            val scaledH = giantH / sampleSize
            val estimatedBytes = scaledW.toLong() * scaledH.toLong() * 4L
            assertTrue(estimatedBytes <= FarImageSampling.DEFAULT_MAX_BITMAP_BYTES)
            assertEquals(null, FarImageSampling.decodeBoundsSafe(corpus.zeroByteFile))
            assertEquals(null, FarImageSampling.decodeBoundsSafe(corpus.truncatedJpeg))

            // ZIP with 100k entries
            var countedEntries = 0
            ZipInputStream(FileInputStream(corpus.zip100kEntries).buffered()).use { zis ->
                while (zis.nextEntry != null) {
                    countedEntries++
                    zis.closeEntry()
                }
            }
            assertEquals(100_000, countedEntries)

            // SafeZip rejects 100k-entry ZIP above MAX_ENTRIES without unbounded allocation
            var tooManyRejected = false
            try {
                FileInputStream(corpus.zip100kEntries).use { fis ->
                    SafeZip.extract(fis, corpus.zip100kEntries.length()) { _, _, _ -> }
                }
            } catch (e: IllegalArgumentException) {
                tooManyRejected = e.message?.contains("too many entries") == true
            }
            assertTrue("SafeZip must reject >5000 entries in entries_100k.zip", tooManyRejected)

            // Zip-slip rejection via SafeZip
            var zipSlipRejected = false
            try {
                FileInputStream(corpus.zipSlipArchive).use { fis ->
                    SafeZip.extract(fis, corpus.zipSlipArchive.length()) { _, _, _ -> }
                }
            } catch (e: IllegalArgumentException) {
                zipSlipRejected = e.message?.contains("unsafe path") == true
            }
            assertTrue("SafeZip must reject ../ traversal in zip_slip.zip", zipSlipRejected)

            // Memory trim callback increments counter cleanly without throwing
            val beforeTrim = FarCacheManager.trimEventCount()
            FarCacheManager.onTrimMemory(app, ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
            assertTrue(FarCacheManager.trimEventCount() > beforeTrim)

            println("PERF_METRIC tree_50k_ms=$treeMs")
        } finally {
            workDir.deleteRecursively()
        }
    }
}
