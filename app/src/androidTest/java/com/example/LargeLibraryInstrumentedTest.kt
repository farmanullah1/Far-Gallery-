package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.BitmapFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.core.common.FarCacheManager
import com.example.core.common.FarImageSampling
import com.example.core.database.FarDatabase
import com.example.core.media.ChunkedMediaIterator
import com.example.core.media.MediaFilter
import com.example.core.media.SelectionStore
import com.example.core.media.SortKey
import com.example.core.storage.SafeZip
import com.example.debug.LargeLibraryFixtures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipInputStream

@RunWith(AndroidJUnit4::class)
class LargeLibraryInstrumentedTest {

    @Test
    fun deterministic105kTimelineAndSelectionSpillAndHostileCorpus() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val source = LargeLibraryFixtures.FakeMediaDataSource(seed = 42L, photoCount = 100_000, videoCount = 5_000)
        val page = source.query(MediaFilter(), SortKey.Taken, descending = true, offset = 0, limit = 120)
        assertEquals(120, page.size)

        val db = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = SelectionStore(db.selectionSessions(), scope, sessionId = "inst_test")
            store.setAll((1L..5_500L).toList())
            assertEquals(5_500, store.count.value)
            assertTrue(store.isRoomBacked.value)

            val iter = ChunkedMediaIterator(source, db.scanCheckpoints(), scope = "inst_scan", rawChunkSize = 1000)
            val batch = iter.nextChunk()
            assertEquals(1000, batch.size)
            assertEquals(1000, iter.currentOffset())
        } finally {
            scope.cancel()
            db.close()
        }

        val dir = File(app.cacheDir, "inst_hostile").apply { deleteRecursively(); mkdirs() }
        try {
            val corpus = LargeLibraryFixtures.generateHostileCorpus(dir, seed = 42L)
            val (giantW, giantH) = FarImageSampling.decodeBoundsSafe(corpus.giantPng20k) ?: (0 to 0)
            assertEquals(20_000, giantW)
            assertEquals(20_000, giantH)
            val sample = FarImageSampling.calculateInSampleSize(giantW, giantH, 256, 256)
            assertTrue(sample >= 16)

            var zipCount = 0
            ZipInputStream(FileInputStream(corpus.zip100kEntries).buffered()).use { zis ->
                while (zis.nextEntry != null) {
                    zipCount++
                    zis.closeEntry()
                }
            }
            assertEquals(100_000, zipCount)

            var rejected = false
            try {
                FileInputStream(corpus.zipSlipArchive).use { fis ->
                    SafeZip.extract(fis, corpus.zipSlipArchive.length()) { _, _, _ -> }
                }
            } catch (_: IllegalArgumentException) {
                rejected = true
            }
            assertTrue(rejected)

            FarCacheManager.onTrimMemory(app, ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        } finally {
            dir.deleteRecursively()
        }
    }
}
