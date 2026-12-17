package com.example

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.core.common.FarError
import com.example.core.common.FarResult
import com.example.core.database.AlbumEntity
import com.example.core.database.AlbumMediaRef
import com.example.core.database.AssetAvailability
import com.example.core.database.DbRecoveryEngine
import com.example.core.database.DbRecoveryPhase
import com.example.core.database.DbRecoveryStateBus
import com.example.core.database.DbSnapshotManager
import com.example.core.database.DowngradeRefusedException
import com.example.core.database.EditRecipe
import com.example.core.database.FarDatabase
import com.example.core.database.FavoriteEntity
import com.example.core.database.FolderRuleEntity
import com.example.core.database.MediaAssetEntity
import com.example.core.database.MediaTagRef
import com.example.core.database.MetadataBackup
import com.example.core.database.OcrIndexEntity
import com.example.core.database.RecoveryReport
import com.example.core.database.SavedSearch
import com.example.core.database.TableRecoveryCount
import com.example.core.database.TagEntity
import com.example.feature.recovery.DbRecoveryHostScreen
import com.example.ui.theme.FarTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DatabaseMigrationAndRecoveryTest {

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FarDatabase::class.java,
    )

    @After
    fun tearDown() {
        DbRecoveryStateBus.reset()
        FarDatabase.resetForTests()
    }

    @Test
    fun migrationHelper_verifiesEveryVersionPair() {
        val pairs = listOf(
            1 to 2,
            1 to 3,
            1 to 4,
            1 to 5,
            1 to 6,
            1 to 7,
            1 to 8,
            2 to 3,
            2 to 4,
            2 to 5,
            2 to 6,
            2 to 7,
            2 to 8,
            3 to 4,
            3 to 5,
            3 to 6,
            3 to 7,
            3 to 8,
            4 to 5,
            4 to 6,
            4 to 7,
            4 to 8,
            5 to 6,
            5 to 7,
            5 to 8,
            6 to 7,
            6 to 8,
            7 to 8,
        )

        for ((from, to) in pairs) {
            val dbName = "migration-pair-$from-to-$to.db"
            ApplicationProvider.getApplicationContext<Application>().getDatabasePath(dbName).delete()

            val db = migrationHelper.createDatabase(dbName, from)
            db.execSQL("INSERT INTO album (id, name, createdAt, pinned, sortOrder) VALUES (1, 'Trips', 1000, 1, 0)")
            db.execSQL("INSERT INTO album_media (albumId, mediaId, position) VALUES (1, 101, 0)")
            db.execSQL("INSERT INTO favorite (mediaId, addedAt) VALUES (101, 1000)")
            db.execSQL("INSERT INTO tag (id, name, color) VALUES (1, 'passport', -16744193)")
            db.execSQL("INSERT INTO media_tag (mediaId, tagId) VALUES (101, 1)")
            db.execSQL("INSERT INTO ocr_index (mediaId, mediaUri, extractedText, indexedAt) VALUES (101, 'content://media/101', 'Boarding Pass Tokyo', 1000)")
            db.execSQL("INSERT INTO edit_recipe (id, mediaId, sourceSize, operationsJson, outputUri, version, updatedAt) VALUES (1, 101, 2048, '{\"brightness\":0.2}', NULL, 1, 1000)")
            if (from in 2..3) {
                db.execSQL(
                    """
                    INSERT INTO media_asset (
                        mediaStoreId, contentUri, displayName, relativePath, mimeType,
                        sizeBytes, width, height, durationMs, sha256, capturedByFar,
                        isTrashed, dateTakenMs, dateModifiedSec, lastSeenAt
                    ) VALUES (101, 'content://media/101', 'IMG_101.jpg', 'DCIM/Camera/', 'image/jpeg', 2048, 1000, 800, 0, NULL, 1, 0, 1000, 1, 1000)
                    """.trimIndent()
                )
            } else if (from >= 4) {
                db.execSQL(
                    """
                    INSERT INTO media_asset (
                        mediaStoreId, contentUri, displayName, relativePath, mimeType,
                        sizeBytes, width, height, durationMs, sha256, capturedByFar,
                        isTrashed, dateTakenMs, dateModifiedSec, lastSeenAt, availability
                    ) VALUES (101, 'content://media/101', 'IMG_101.jpg', 'DCIM/Camera/', 'image/jpeg', 2048, 1000, 800, 0, NULL, 1, 0, 1000, 1, 1000, 'PRESENT')
                    """.trimIndent()
                )
            }
            if (from >= 3) {
                db.execSQL("INSERT INTO vault_item (id, encryptedFileName, ivHex, originalName, mimeType, sizeBytes, isVideo, width, height, createdAt, originalUri) VALUES ('v1', 'v1.bin', 'aabb', 's.jpg', 'image/jpeg', 100, 0, 10, 10, 1000, NULL)")
            }
            db.close()

            val migrated = migrationHelper.runMigrationsAndValidate(
                dbName,
                to,
                true,
                *FarDatabase.ALL_MIGRATIONS,
            )
            migrated.query("SELECT name FROM album WHERE id = 1").use { c ->
                assertTrue("Album missing after $from->$to", c.moveToFirst())
                assertEquals("Trips", c.getString(0))
            }
            if (to >= 4) {
                migrated.query("SELECT availability FROM media_asset WHERE mediaStoreId = 101").use { c ->
                    if (from >= 2) {
                        assertTrue("Media asset missing after $from->$to", c.moveToFirst())
                        assertEquals(AssetAvailability.PRESENT, c.getString(0))
                    }
                }
            }
            if (to >= 5) {
                migrated.query("SELECT COUNT(*) FROM selection_session").use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(0, c.getInt(0))
                }
                migrated.query("SELECT docid FROM tag_fts WHERE tag_fts MATCH 'passport*'").use { c ->
                    assertTrue("tag_fts rebuild missing migrated tag on $from->$to", c.moveToFirst())
                }
            }
            if (to >= 6) {
                migrated.query("SELECT COUNT(*) FROM error_log").use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(0, c.getInt(0))
                }
            }
            if (to >= 7) {
                migrated.query(
                    "SELECT vaultTransferId, vaultStatus, sourceDeleteResult, contentSha256 FROM operation_item"
                ).use { c ->
                    assertEquals(4, c.columnCount)
                }
            }
            if (to >= 8) {
                migrated.query("SELECT perceptualHash FROM media_asset").use { c ->
                    assertEquals(1, c.columnCount)
                }
            }
            migrated.close()
        }
    }

    @Test
    fun migrate1To5_preservesExistingUserDataAndRebuildsFtsTables() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbName = "migration-test-1-5-room.db"
        app.getDatabasePath(dbName).delete()

        val initial = migrationHelper.createDatabase(dbName, 1)
        initial.execSQL("INSERT INTO album (id, name, createdAt, pinned, sortOrder) VALUES (1, 'Trips', 1000, 1, 0)")
        initial.execSQL("INSERT INTO favorite (mediaId, addedAt) VALUES (101, 1000)")
        initial.execSQL("INSERT INTO tag (id, name, color) VALUES (1, 'receipts', -16744193)")
        initial.execSQL("INSERT INTO media_tag (mediaId, tagId) VALUES (101, 1)")
        initial.execSQL("INSERT INTO ocr_index (mediaId, mediaUri, extractedText, indexedAt) VALUES (101, 'content://media/101', 'Boarding Pass Tokyo', 1000)")
        initial.close()

        val migratedDb = Room.databaseBuilder(app, FarDatabase::class.java, dbName)
            .addMigrations(*FarDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val albums = migratedDb.albums().albums().first()
            assertEquals(1, albums.size)
            assertEquals("Trips", albums.first().name)
            assertTrue(101L in migratedDb.favorites().ids().first())
            assertEquals(listOf(101L), migratedDb.ocr().searchIds("Tokyo"))
            assertEquals(listOf(101L), migratedDb.tags().findMediaIdsByTagQuery("receipt"))
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun salvageRecovery_backsUpIncompatibleDbWritesRecoveryReportAndSidecar() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        FarDatabase.resetForTests()
        DbRecoveryStateBus.reset()
        val dbName = "far.db"
        val dbFile = app.getDatabasePath(dbName).apply {
            parentFile?.mkdirs()
            delete()
        }
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
        File(app.filesDir, "db_corrupt").deleteRecursively()
        File(app.filesDir, DbSnapshotManager.SNAPSHOTS_FOLDER).deleteRecursively()
        File(app.filesDir, DbRecoveryEngine.RECOVERY_REPORT_FILE).delete()
        File(app.filesDir, DbRecoveryEngine.LEGACY_RECOVERY_NOTE_FILE).delete()

        // Incompatible / malformed DB (no room_master_table) with surviving rows
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { raw ->
            raw.execSQL("CREATE TABLE album (id INTEGER PRIMARY KEY, name TEXT NOT NULL, description TEXT, createdAt INTEGER NOT NULL, pinned INTEGER NOT NULL, sortOrder INTEGER NOT NULL, coverMediaId INTEGER)")
            raw.execSQL("CREATE TABLE favorite (mediaId INTEGER PRIMARY KEY, addedAt INTEGER NOT NULL)")
            raw.execSQL("CREATE TABLE tag (id INTEGER PRIMARY KEY, name TEXT NOT NULL, color INTEGER NOT NULL)")
            raw.execSQL("CREATE TABLE edit_recipe (id INTEGER PRIMARY KEY, mediaId INTEGER NOT NULL, sourceSize INTEGER NOT NULL, operationsJson TEXT NOT NULL, outputUri TEXT, version INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
            raw.execSQL("INSERT INTO album (id, name, description, createdAt, pinned, sortOrder, coverMediaId) VALUES (7, 'Salvaged', NULL, 1234, 1, 0, NULL)")
            raw.execSQL("INSERT INTO favorite (mediaId, addedAt) VALUES (777, 1234)")
            raw.execSQL("INSERT INTO tag (id, name, color) VALUES (3, 'travel', -16744193)")
            raw.execSQL("INSERT INTO edit_recipe (id, mediaId, sourceSize, operationsJson, outputUri, version, updatedAt) VALUES (2, 777, 500, '{}', NULL, 1, 1234)")
            raw.version = 99
        }

        val recovered = FarDatabase.get(app)
        val albums = recovered.albums().albums().first()
        val favs = recovered.favorites().ids().first()
        assertTrue(albums.any { it.name == "Salvaged" })
        assertTrue(777L in favs)

        val backups = File(app.filesDir, "db_corrupt").listFiles().orEmpty()
        assertTrue("Expected corrupt backup file in db_corrupt/", backups.any { it.name.endsWith("_far.db") })
        assertTrue(File(app.filesDir, DbRecoveryEngine.LEGACY_RECOVERY_NOTE_FILE).exists())

        val snapshots = DbSnapshotManager.listCompletedSnapshots(app)
        assertTrue("Expected snapshot directory under snapshots/", snapshots.isNotEmpty())
        val latestSnapDir = File(DbSnapshotManager.snapshotsRoot(app), snapshots.first().dirName)
        assertTrue("Expected JSON salvage sidecar", File(latestSnapDir, DbRecoveryEngine.SALVAGE_JSON_FILE).exists())

        val report = DbRecoveryEngine.loadLastReport(app)
        assertNotNull("Expected persisted RecoveryReport", report)
        assertEquals(1, report!!.albumsRecovered)
        assertEquals(1, report.tagsRecovered)
        assertEquals(1, report.editsRecovered)
        assertEquals(1, report.favoritesRecovered)
        assertEquals(0, report.totalLost)
        assertFalse(report.acknowledged)
        assertTrue(DbRecoveryStateBus.phase.value is DbRecoveryPhase.Completed)

        DbRecoveryEngine.acknowledgeReport(app)
        assertTrue(DbRecoveryEngine.loadLastReport(app)!!.acknowledged)
        assertTrue(DbRecoveryStateBus.phase.value is DbRecoveryPhase.Idle)
    }

    @Test
    fun salvageRecovery_handlesTruncatedCorruptBytesWithoutDeleteDatabaseCrash() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        FarDatabase.resetForTests()
        DbRecoveryStateBus.reset()
        val dbFile = app.getDatabasePath("far.db").apply {
            parentFile?.mkdirs()
            delete()
        }
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
        File(app.filesDir, DbSnapshotManager.SNAPSHOTS_FOLDER).deleteRecursively()

        // Deliberately write garbage bytes pretending to be a corrupt DB header
        dbFile.writeBytes("NOT_A_VALID_SQLITE_HEADER_CORRUPTED_BYTES_0123456789".toByteArray())

        val fresh = FarDatabase.get(app)
        fresh.albums().insert(AlbumEntity(name = "AfterCorrupt", createdAt = 2000L))
        assertTrue(fresh.albums().albums().first().any { it.name == "AfterCorrupt" })

        val snapshots = DbSnapshotManager.listCompletedSnapshots(app)
        assertTrue(snapshots.isNotEmpty())
        assertNotNull(DbRecoveryEngine.loadLastReport(app))
    }

    @Test
    fun downgradeGuard_refusesNewerRoomSchemaWithoutModifyingDb() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        FarDatabase.resetForTests()
        DbRecoveryStateBus.reset()
        val dbFile = app.getDatabasePath("far.db").apply {
            parentFile?.mkdirs()
            delete()
        }
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()

        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { raw ->
            raw.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            raw.execSQL("INSERT INTO room_master_table (id, identity_hash) VALUES (42, 'future-hash')")
            raw.execSQL("CREATE TABLE album (id INTEGER PRIMARY KEY, name TEXT NOT NULL)")
            raw.execSQL("INSERT INTO album (id, name) VALUES (1, 'FutureAlbum')")
            raw.version = FarDatabase.CURRENT_VERSION + 10
        }

        val sizeBefore = dbFile.length()
        var threwDowngrade = false
        try {
            FarDatabase.get(app).openHelper.writableDatabase
        } catch (_: DowngradeRefusedException) {
            threwDowngrade = true
        }
        assertTrue("Expected DowngradeRefusedException for newer Room schema", threwDowngrade)
        assertTrue(DbRecoveryStateBus.phase.value is DbRecoveryPhase.DowngradeBlocked)
        assertEquals("Database file size must remain untouched on downgrade refusal", sizeBefore, dbFile.length())
        assertEquals(FarDatabase.CURRENT_VERSION + 10, DbRecoveryEngine.readSqliteHeaderVersion(dbFile))
    }

    @Test
    fun snapshotRotation_keepsLast3AndRespects24HourSuccessRuleAndLowSpaceAbort() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        File(app.filesDir, DbSnapshotManager.SNAPSHOTS_FOLDER).deleteRecursively()
        val sampleDb = app.getDatabasePath("snap-test.db").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(4096) { 7 })
        }

        // Low disk aborts cleanly before copying and leaves zero incomplete directories
        val lowSpace = DbSnapshotManager.createSnapshot(
            ctx = app,
            dbFile = sampleDb,
            fromVersion = 2,
            toVersion = 4,
            reason = "migration_2_to_4",
            nowMs = 1_000_000L,
            availableBytesProvider = { 1024L },
        )
        assertTrue(lowSpace is FarResult.Err)
        assertTrue((lowSpace as FarResult.Err).error is FarError.StorageFull)
        assertEquals(0, DbSnapshotManager.listCompletedSnapshots(app).size)

        // Create 5 snapshots at 1h intervals; none pruned while migrationSucceeded == false or < 24h
        val base = 10_000_000_000L
        lateinit var latestDir: File
        for (i in 0 until 5) {
            val res = DbSnapshotManager.createSnapshot(
                ctx = app,
                dbFile = sampleDb,
                fromVersion = 3,
                toVersion = 4,
                reason = "migration_3_to_4",
                nowMs = base + i * 3_600_000L,
            )
            assertTrue(res is FarResult.Ok)
            latestDir = (res as FarResult.Ok).value.snapshotDir
        }
        assertEquals(5, DbSnapshotManager.listCompletedSnapshots(app).size)

        // Marking succeeded at latest timestamp still retains all 5 immediately (< 24h elapsed)
        val completionMs = base + 5 * 3_600_000L
        DbSnapshotManager.markMigrationSucceeded(app, latestDir, 4, nowMs = completionMs)
        assertEquals(5, DbSnapshotManager.listCompletedSnapshots(app).size)

        // Once >= 24h passed after latest successful migration, older snapshots beyond 3 are pruned
        val deleted = DbSnapshotManager.pruneOldSnapshots(
            app,
            nowMs = completionMs + DbSnapshotManager.ONE_DAY_MS + 1L,
        )
        assertEquals(2, deleted)
        assertEquals(3, DbSnapshotManager.listCompletedSnapshots(app).size)
    }

    @Test
    fun metadataBackup_roundTripsAndRelinksFallbackKeysAndMarksOrphansMissing() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val sourceDb = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val targetDb = Room.inMemoryDatabaseBuilder(app, FarDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        // Asset 55 will relink to ID 999 on target via fallback key (name + size + dateTaken)
        // Asset 66 is missing on target and must be recorded with availability = MISSING
        sourceDb.mediaAssets().upsertAll(
            listOf(
                MediaAssetEntity(55L, "content://src/55", "IMG_TRIP.jpg", "DCIM/Camera/", "image/jpeg", 4096L, dateTakenMs = 1_700_000_000L),
                MediaAssetEntity(66L, "content://src/66", "GONE_PHOTO.jpg", "DCIM/Camera/", "image/jpeg", 8192L, dateTakenMs = 1_700_000_500L),
            )
        )
        targetDb.mediaAssets().upsertAll(
            listOf(
                MediaAssetEntity(999L, "content://dst/999", "IMG_TRIP.jpg", "DCIM/Camera/", "image/jpeg", 4096L, dateTakenMs = 1_700_000_000L),
            )
        )

        val albumId = sourceDb.albums().insert(AlbumEntity(id = 1, name = "Family", createdAt = 100L, pinned = true))
        sourceDb.albums().addMedia(
            listOf(
                AlbumMediaRef(albumId, 55L, 0),
                AlbumMediaRef(albumId, 66L, 1),
            )
        )
        sourceDb.favorites().add(FavoriteEntity(mediaId = 55L, addedAt = 100L))
        val tagId = sourceDb.tags().insertTag(TagEntity(id = 1, name = "receipts"))
        sourceDb.tags().attach(MediaTagRef(55L, tagId))
        sourceDb.editRecipes().upsert(EditRecipe(mediaId = 55L, sourceSize = 4096L, operationsJson = "{\"warmth\":0.3}", outputUri = null, updatedAt = 100L))
        sourceDb.folderRules().upsert(FolderRuleEntity(relativePath = "Pictures/Work/", hidden = true, excludedFromTimeline = true))
        sourceDb.savedSearches().upsert(SavedSearch(name = "Receipts 2026", queryJson = "{\"q\":\"receipt\"}"))
        sourceDb.ocr().upsert(OcrIndexEntity(55L, "content://55", "Invoice 2026", 100L))

        val exported = MetadataBackup.exportJson(sourceDb, settingsSubset = mapOf("gridColumns" to 4))
        assertTrue(exported is FarResult.Ok)
        val json = (exported as FarResult.Ok).value

        val imported = MetadataBackup.importJson(targetDb, json)
        assertTrue(imported is FarResult.Ok)
        val summary = (imported as FarResult.Ok).value
        assertEquals(1, summary.albums)
        assertEquals(1, summary.favorites)
        assertEquals(1, summary.tags)
        assertEquals(1, summary.folderRules)
        assertEquals(1, summary.savedSearches)
        assertEquals(1, summary.editRecipes)
        assertEquals(1, summary.relinkedByFallback)
        assertEquals(1, summary.missingOrphans)

        // Relinked ID 999 present across album, favorites, tags, and edit recipes
        assertTrue(999L in targetDb.favorites().ids().first())
        assertTrue(999L in targetDb.albums().allRefsSnapshot().map { it.mediaId })
        assertNotNull(targetDb.editRecipes().latestForMedia(999L))

        // Orphan ID 66 marked MISSING without creating any phantom contentUri
        val missing = targetDb.mediaAssets().missingAssets()
        assertEquals(1, missing.size)
        assertEquals(66L, missing.first().mediaStoreId)
        assertEquals(AssetAvailability.MISSING, missing.first().availability)
        assertEquals("", missing.first().contentUri)

        // Unsupported backup schema version must fail validation cleanly
        val badVer = MetadataBackup.importJson(targetDb, "{\"formatVersion\": 999}")
        assertTrue(badVer is FarResult.Err)

        assertEquals(listOf(55L), sourceDb.ocr().searchIds("invoice"))
        sourceDb.close()
        targetDb.close()
    }

    @Test
    fun recoverySummaryUi_displaysProgressThenCalmSummaryAndDetails() {
        var continued = false
        val report = RecoveryReport(
            timestampMs = 1_700_000_000_000L,
            reason = "SQLiteDatabaseCorruptException",
            integrityCheckPassed = false,
            integrityMessages = listOf("corrupt index"),
            snapshotDirName = "far-20261128-005500",
            salvageFileName = "salvage.json",
            perTable = listOf(
                TableRecoveryCount("album", recovered = 412, lost = 0),
                TableRecoveryCount("tag", recovered = 9031, lost = 1),
                TableRecoveryCount("edit_recipe", recovered = 1204, lost = 2),
            ),
        )

        composeRule.setContent {
            FarTheme {
                DbRecoveryHostScreen(
                    phase = DbRecoveryPhase.Completed(report),
                    onContinueAfterRecovery = { continued = true },
                    onDismissBlocked = {},
                )
            }
        }

        composeRule.onNodeWithTag("db_recovery_summary_card").assertIsDisplayed()
        composeRule.onNodeWithTag("db_recovery_summary_text").assertIsDisplayed()
        composeRule.onNodeWithText("couldn’t be recovered", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("db_recovery_view_details").performClick()
        composeRule.onNodeWithTag("db_recovery_details_panel").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("album: 412 restored", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("db_recovery_continue").assertIsDisplayed().performClick()
        assertTrue(continued)
    }
}
