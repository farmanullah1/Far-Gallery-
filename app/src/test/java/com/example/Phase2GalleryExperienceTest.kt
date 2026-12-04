package com.example

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.FarDatabase
import com.example.core.media.MediaFilter
import com.example.core.media.MediaKind
import com.example.core.media.MediaOrientation
import com.example.core.media.MediaRow
import com.example.core.media.SortKey
import com.example.debug.LargeLibraryFixtures
import com.example.feature.albums.DateRangeFilter
import com.example.feature.albums.IndexStatus
import com.example.feature.albums.SearchQueryParser
import com.example.feature.albums.SearchScope
import com.example.feature.albums.SearchScreen
import com.example.feature.albums.SizeFilter
import com.example.feature.duplicates.BlurScoreCache
import com.example.feature.duplicates.DupScan
import com.example.feature.duplicates.DuplicateFinder
import com.example.feature.editor.EditState
import com.example.feature.editor.EditorScreen
import com.example.feature.video.VideoPlayer
import com.example.feature.viewer.ViewerItem
import com.example.feature.viewer.ViewerScreen
import com.example.ui.glass.rememberGlass
import com.example.ui.theme.FarTheme
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2GalleryExperienceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var ctx: Application
    private lateinit var db: FarDatabase
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(ctx, FarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempDir = File(ctx.cacheDir, "phase2_test_${System.nanoTime()}").apply { mkdirs() }
        BlurScoreCache.clear(ctx)
    }

    @After
    fun tearDown() {
        db.close()
        BlurScoreCache.clear(ctx)
        tempDir.deleteRecursively()
    }

    @Test
    fun searchQueryParser_parsesOrientationSizePhrasesProvenanceAndRemovesTokensCleanly() {
        val q = "receipts portrait larger than 25 mb edited camera last month #tax"
        val parsed = SearchQueryParser.parse(q, currentYear = 2026)

        assertEquals(listOf("receipts"), parsed.textTerms)
        assertEquals(MediaOrientation.Portrait, parsed.inferredOrientation)
        assertEquals(SizeFilter.Over25Mb, parsed.inferredSizeFilter)
        assertEquals(DateRangeFilter.Last30Days, parsed.inferredDateRange)
        assertTrue(parsed.editedOnly)
        assertTrue(parsed.farCapturedOnly)
        assertEquals(listOf("tax"), parsed.tags)
        assertTrue(parsed.hasStructuredFilters)

        val noOri = SearchQueryParser.removeOrientationTokens(q)
        assertFalse(noOri.contains("portrait"))
        assertEquals(MediaOrientation.Landscape, SearchQueryParser.parse("landscape").inferredOrientation)
        assertEquals(MediaOrientation.Square, SearchQueryParser.parse("square").inferredOrientation)

        val noSize = SearchQueryParser.removeSizeTokens(q)
        assertNull(SearchQueryParser.parse(noSize).inferredSizeFilter)
        assertEquals(SizeFilter.Over100Mb, SearchQueryParser.parse("over 100 mb").inferredSizeFilter)

        val noEdited = SearchQueryParser.removeEditedTokens(q)
        assertFalse(SearchQueryParser.parse(noEdited).editedOnly)

        val noCamera = SearchQueryParser.removeCameraTokens(q)
        assertFalse(SearchQueryParser.parse(noCamera).farCapturedOnly)

        val noTax = SearchQueryParser.removeTag(q, "tax")
        assertTrue(SearchQueryParser.parse(noTax).tags.isEmpty())
        assertTrue(SearchQueryParser.parse(noTax).textTerms.contains("receipts"))
    }

    @Test
    fun searchScreen_rendersEditableParsedChipsAndClearsTokenOnTap() {
        var latestQuery = "receipts portrait >25mb #tax"
        composeRule.setContent {
            var currentQuery by remember { mutableStateOf(latestQuery) }
            FarTheme {
                SearchScreen(
                    query = currentQuery,
                    onQuery = {
                        currentQuery = it
                        latestQuery = it
                    },
                    onSubmitQuery = {},
                    scope = SearchScope.All,
                    onScope = {},
                    dateRange = DateRangeFilter.Any,
                    onDateRange = {},
                    sizeFilter = SizeFilter.Any,
                    onSizeFilter = {},
                    recent = emptyList(),
                    onClearRecent = {},
                    index = IndexStatus.Ready,
                    ocrCount = 0,
                    onRunOcrScan = {},
                    resultCount = 1,
                    glass = rememberGlass(),
                    results = {},
                    orientation = null,
                    onOrientation = {},
                )
            }
        }

        composeRule.onNodeWithTag("search_parsed_chips").assertIsDisplayed()
        composeRule.onNodeWithTag("search_parsed_chip_orientation").assertIsDisplayed()
        composeRule.onNodeWithTag("search_parsed_chip_size").assertIsDisplayed()
        composeRule.onNodeWithTag("search_parsed_chip_tag_tax").assertIsDisplayed()

        composeRule.onNodeWithTag("search_parsed_chip_orientation").performClick()
        assertEquals("receipts >25mb #tax", latestQuery)
    }

    @Test
    fun fakeMediaDataSource_filtersByOrientation() = runBlocking {
        val src = LargeLibraryFixtures.FakeMediaDataSource(seed = 7L, photoCount = 100, videoCount = 20)
        val landscape = src.query(
            filter = MediaFilter(kind = MediaKind.All, orientation = MediaOrientation.Landscape),
            sort = SortKey.Taken,
            descending = true,
            offset = 0,
            limit = 50,
        )
        assertTrue(landscape.isNotEmpty())
        assertTrue(landscape.all { it.width > it.height })

        val portrait = src.query(
            filter = MediaFilter(kind = MediaKind.All, orientation = MediaOrientation.Portrait),
            sort = SortKey.Taken,
            descending = true,
            offset = 0,
            limit = 50,
        )
        assertTrue(portrait.isEmpty())
    }

    @Test
    fun duplicateFinder_persistsSha256CacheAndInvalidatesOnMtimeOrSizeChange() = runBlocking {
        val bytes = "duplicate-payload-12345".toByteArray()
        val file1 = File(tempDir, "copy1.jpg").apply { writeBytes(bytes) }
        val file2 = File(tempDir, "copy2.jpg").apply { writeBytes(bytes) }
        val modSec = 1_700_000_500L

        val rows = listOf(
            MediaRow(
                id = 101L,
                uri = Uri.fromFile(file1),
                name = file1.name,
                mime = "image/jpeg",
                isVideo = false,
                sizeBytes = bytes.size.toLong(),
                takenMs = 1_700_000_500_000L,
                durationMs = 0L,
                width = 100,
                height = 100,
                relativePath = "Pictures/",
                dateModifiedSec = modSec,
            ),
            MediaRow(
                id = 102L,
                uri = Uri.fromFile(file2),
                name = file2.name,
                mime = "image/jpeg",
                isVideo = false,
                sizeBytes = bytes.size.toLong(),
                takenMs = 1_700_000_500_000L,
                durationMs = 0L,
                width = 100,
                height = 100,
                relativePath = "Pictures/",
                dateModifiedSec = modSec,
            ),
        )

        val firstEvents = DuplicateFinder(ctx.contentResolver, db).scan(rows, emptySet(), emptySet()).toList()
        val firstDone = firstEvents.filterIsInstance<DupScan.Done>().single()
        assertEquals(1, firstDone.groups.size)

        val cached = db.mediaAssets().withSha256()
        assertEquals(2, cached.size)
        assertTrue(cached.all { !it.sha256.isNullOrBlank() })

        // Even after deleting the underlying files, matching size + mtime hits the Room sha256 cache cleanly
        file1.delete()
        file2.delete()
        val secondEvents = DuplicateFinder(ctx.contentResolver, db).scan(rows, emptySet(), emptySet()).toList()
        val secondDone = secondEvents.filterIsInstance<DupScan.Done>().single()
        assertEquals(1, secondDone.groups.size)

        // Changing modified timestamp invalidates cache and forces re-hash (returns 0 groups when file is gone)
        val staleRows = rows.map { it.copy(dateModifiedSec = modSec + 10L) }
        val staleEvents = DuplicateFinder(ctx.contentResolver, db).scan(staleRows, emptySet(), emptySet()).toList()
        val staleDone = staleEvents.filterIsInstance<DupScan.Done>().single()
        assertTrue(staleDone.groups.isEmpty())
    }

    @Test
    fun blurScoreCache_hitsWhenUnchangedAndInvalidatesOnMetadataChange() {
        BlurScoreCache.put(ctx, mediaId = 55L, sizeBytes = 4096L, modifiedSec = 1000L, score = 74.5)
        val hit = BlurScoreCache.get(ctx, mediaId = 55L, sizeBytes = 4096L, modifiedSec = 1000L)
        assertNotNull(hit)
        assertEquals(74.5, hit!!, 0.01)

        assertNull(BlurScoreCache.get(ctx, mediaId = 55L, sizeBytes = 4097L, modifiedSec = 1000L))
        assertNull(BlurScoreCache.get(ctx, mediaId = 55L, sizeBytes = 4096L, modifiedSec = 1001L))
    }

    @Test
    fun editorScreen_restoredRecipeExitsCleanlyWithoutDiscardDialogUntilEdited() {
        val restored = EditState(brightness = 0.25f, warmth = 0.15f)
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        var cancelled = false

        composeRule.setContent {
            FarTheme {
                EditorScreen(
                    source = bmp,
                    loading = false,
                    errorText = null,
                    glass = rememberGlass(),
                    saving = false,
                    onCancel = { cancelled = true },
                    onSave = { _, _ -> },
                    initialState = restored,
                )
            }
        }

        composeRule.onNodeWithTag("editor_recipe_restored_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_reset_button").assertIsDisplayed()

        // Cancel immediately when no new modifications were made -> exits cleanly without discard dialog
        composeRule.onNodeWithTag("editor_cancel_button").performClick()
        assertTrue(cancelled)
    }

    @Test
    fun viewerScreen_threeAdjacentVideosOnlyActivateOpenedVideo() {
        val activeStateById = mutableMapOf<Long, Boolean>()
        val items = listOf(
            ViewerItem(1L, "content://media/external/video/media/1", "Clip 1", null, isVideo = true, isFavorite = false),
            ViewerItem(2L, "content://media/external/video/media/2", "Clip 2", null, isVideo = true, isFavorite = false),
            ViewerItem(3L, "content://media/external/video/media/3", "Clip 3", null, isVideo = true, isFavorite = false),
        )

        composeRule.setContent {
            FarTheme {
                ViewerScreen(
                    items = items,
                    startIndex = 1,
                    glass = rememberGlass(),
                    onClose = {},
                    onFavorite = {},
                    onShare = {},
                    onEdit = {},
                    onDelete = {},
                    detailsContent = {},
                    videoContent = { item, isActive ->
                        activeStateById[item.id] = isActive
                    },
                )
            }
        }

        composeRule.waitForIdle()
        assertEquals(false, activeStateById[1L])
        assertEquals(true, activeStateById[2L])
        assertEquals(false, activeStateById[3L])

        composeRule.onNodeWithTag("viewer_back_button").assertIsDisplayed()
        composeRule.onRoot().performTouchInput { swipeLeft() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            activeStateById[3L] == true
        }
        assertEquals(false, activeStateById[1L] ?: false)
        assertEquals(false, activeStateById[2L])
        assertEquals(true, activeStateById[3L])
    }

    @Test
    fun videoPlayer_inactivePageShowsPreviewWithoutActivePlayerControls() {
        composeRule.setContent {
            FarTheme {
                VideoPlayer(
                    uri = "content://media/external/video/media/99",
                    glass = rememberGlass(),
                    resumeMs = null,
                    onPosition = {},
                    onFrameGrab = {},
                    onTrim = {},
                    onOpenWith = {},
                    isActive = false,
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_inactive_preview").assertIsDisplayed()
        composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("video_play_pause")).let { nodes ->
            assertEquals(0, nodes.fetchSemanticsNodes().size)
        }
    }
}
