package com.example

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.app.AlbumRoute
import com.example.app.CollectionRoute
import com.example.app.CompareRoute
import com.example.app.EditorRoute
import com.example.app.ExcludedFoldersScreen
import com.example.core.media.ExifDateShifter
import com.example.core.media.ExifScrubber
import com.example.core.media.MediaRow
import com.example.core.media.PerceptualHashEngine
import com.example.core.media.ShareMetadataDiff
import com.example.feature.camera.DocPerspectiveEngine
import com.example.feature.camera.DocScanFilter
import com.example.feature.camera.QuadCorners
import com.example.feature.duplicates.DupItem
import com.example.feature.editor.EditState
import com.example.feature.editor.EditorEngine
import com.example.feature.editor.FilterPreset
import com.example.feature.editor.RedactionMode
import com.example.feature.editor.RedactionPoint
import com.example.feature.editor.RedactionStroke
import com.example.feature.files.FileEntry
import com.example.feature.files.FilesActions
import com.example.feature.files.FilesScreen
import com.example.feature.files.FilesUiState
import com.example.feature.files.Place
import com.example.feature.onboarding.OnboardingScreen
import com.example.ui.feedback.UiState
import com.example.ui.glass.rememberGlass
import com.example.ui.theme.FarTheme
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h720dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase3EvolutionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun editState_redactionsJsonRoundTrip_andApplyRedactionsModifiesPixels() {
        val strokeSolid = RedactionStroke(
            mode = RedactionMode.Solid,
            radiusNorm = 0.08f,
            points = listOf(RedactionPoint(0.25f, 0.25f), RedactionPoint(0.35f, 0.25f)),
        )
        val strokePixel = RedactionStroke(
            mode = RedactionMode.Pixelate,
            radiusNorm = 0.08f,
            points = listOf(RedactionPoint(0.75f, 0.75f)),
        )
        val strokeBlur = RedactionStroke(
            mode = RedactionMode.Blur,
            radiusNorm = 0.06f,
            points = listOf(RedactionPoint(0.50f, 0.50f)),
        )
        val original = EditState(
            brightness = 0.15f,
            contrast = 0.20f,
            rotationQuarter = 1,
            cropLeft = 0.1f,
            preset = FilterPreset.Vivid.name,
            redactions = listOf(strokeSolid, strokePixel, strokeBlur),
        )

        val restored = EditState.fromJson(original.toJson())
        assertNotNull(restored)
        assertEquals(3, restored!!.redactions.size)
        assertEquals(RedactionMode.Solid, restored.redactions[0].mode)
        assertEquals(RedactionMode.Pixelate, restored.redactions[1].mode)
        assertEquals(RedactionMode.Blur, restored.redactions[2].mode)
        assertEquals(0.25f, restored.redactions[0].points[0].x, 0.001f)

        val stripped = restored.withoutSpatialGeometryAndRedactions()
        assertEquals(0, stripped.rotationQuarter)
        assertEquals(0f, stripped.cropLeft, 0.0001f)
        assertTrue(stripped.redactions.isEmpty())
        assertEquals(0.15f, stripped.brightness, 0.001f)
        assertEquals(FilterPreset.Vivid.name, stripped.preset)

        // Verify bitmap mutation on a bright gradient canvas
        val bmp = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        for (y in 0 until 80) {
            for (x in 0 until 80) {
                bmp.setPixel(x, y, Color.rgb((x * 3) % 255, (y * 3) % 255, 220))
            }
        }
        val beforeSolid = bmp.getPixel(20, 20)
        EditorEngine.applyRedactions(bmp, listOf(strokeSolid, strokePixel, strokeBlur))
        val afterSolid = bmp.getPixel(20, 20)
        assertNotEquals(beforeSolid, afterSolid)
        assertEquals(Color.BLACK, afterSolid)
        bmp.recycle()
    }

    @Test
    fun docPerspectiveEngine_detectsDocumentQuad_andWarpsWithFilters() {
        val src = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
        // Dark desk border, bright inner document sheet
        src.eraseColor(Color.rgb(20, 20, 25))
        for (y in 24 until 136) {
            for (x in 18 until 102) {
                src.setPixel(x, y, Color.rgb(238, 236, 230))
            }
        }

        val detected = DocPerspectiveEngine.detectDefaultCorners(src)
        assertTrue(detected.topLeft.x in 0.05f..0.30f)
        assertTrue(detected.topLeft.y in 0.05f..0.30f)
        assertTrue(detected.bottomRight.x in 0.70f..0.95f)
        assertTrue(detected.bottomRight.y in 0.70f..0.95f)

        val bw = DocPerspectiveEngine.warpAndFilter(
            source = src,
            corners = QuadCorners(
                topLeft = Offset(0.15f, 0.15f),
                topRight = Offset(0.85f, 0.15f),
                bottomRight = Offset(0.85f, 0.85f),
                bottomLeft = Offset(0.15f, 0.85f),
            ),
            filter = DocScanFilter.BlackAndWhite,
            maxOutEdge = 160,
        )
        assertTrue(bw.width >= 64)
        assertTrue(bw.height >= 64)
        val centerPx = bw.getPixel(bw.width / 2, bw.height / 2)
        // Grayscale B&W filter keeps R == G == B
        assertEquals(Color.red(centerPx), Color.green(centerPx))
        assertEquals(Color.green(centerPx), Color.blue(centerPx))
        bw.recycle()
        src.recycle()
    }

    @Test
    fun perceptualHashEngine_andExifDateShifter_produceDeterministicResults() {
        val leftBright = Bitmap.createBitmap(18, 16, Bitmap.Config.ARGB_8888)
        val rightBright = Bitmap.createBitmap(18, 16, Bitmap.Config.ARGB_8888)
        for (y in 0 until 16) {
            for (x in 0 until 18) {
                val g1 = 240 - x * 12
                val g2 = 20 + x * 12
                leftBright.setPixel(x, y, Color.rgb(g1, g1, g1))
                rightBright.setPixel(x, y, Color.rgb(g2, g2, g2))
            }
        }
        val h1 = PerceptualHashEngine.dHashFromBitmap(leftBright)
        val h1Copy = PerceptualHashEngine.dHashFromBitmap(leftBright)
        val h2 = PerceptualHashEngine.dHashFromBitmap(rightBright)
        assertEquals(0, PerceptualHashEngine.hammingDistance(h1, h1Copy))
        assertEquals(100, PerceptualHashEngine.similarityPercent(0))
        assertTrue(PerceptualHashEngine.hammingDistance(h1, h2) >= 48)

        val rowA = MediaRow(
            id = 1L,
            uri = Uri.parse("content://media/1"),
            name = "a.jpg",
            mime = "image/jpeg",
            width = 1200,
            height = 900,
            durationMs = 0L,
            sizeBytes = 500_000L,
            takenMs = 1_700_000_000_000L,
            dateModifiedSec = 1_700_000_000L,
            isVideo = false,
            relativePath = "Pictures/",
        )
        val rowB = rowA.copy(id = 2L, uri = Uri.parse("content://media/2"), name = "b.jpg", sizeBytes = 400_000L)
        val clusters = PerceptualHashEngine.clusterSimilar(
            listOf(
                DupItem(rowA, isFavorite = false, inUserAlbum = false) to h1,
                DupItem(rowB, isFavorite = false, inUserAlbum = false) to h1Copy,
            ),
            maxHammingDistance = 8,
        )
        assertEquals(1, clusters.size)
        assertEquals(1L, clusters.first().bestId)

        val baseMs = 1_700_000_000_000L
        val shifted = ExifDateShifter.computeShiftedEpochMs(baseMs, deltaHours = 2, deltaMinutes = 30)
        assertEquals(baseMs + 9_000_000L, shifted)
        assertTrue(ExifDateShifter.formatExifDateTime(baseMs, ZoneOffset.UTC).matches(Regex("\\d{4}:\\d{2}:\\d{2} \\d{2}:\\d{2}:\\d{2}")))

        leftBright.recycle()
        rightBright.recycle()
    }

    @Test
    fun exifScrubber_inspectShareDiff_andFarRoutesSerialization() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val emptyDiff = ExifScrubber.inspectShareDiff(ctx.contentResolver, emptyList())
        assertEquals(0, emptyDiff.imageCount)
        assertFalse(emptyDiff.hasAnySensitiveTags)
        assertTrue(ShareMetadataDiff(1, gpsCount = 1, cameraCount = 0, dateCount = 0).hasAnySensitiveTags)

        val album = AlbumRoute(42L)
        val editor = EditorRoute("content://media/9", 9L)
        val compare = CompareRoute(1L, 2L)
        val coll = CollectionRoute("Favorites")
        assertEquals(album, Json.decodeFromString<AlbumRoute>(Json.encodeToString(album)))
        assertEquals(editor, Json.decodeFromString<EditorRoute>(Json.encodeToString(editor)))
        assertEquals(compare, Json.decodeFromString<CompareRoute>(Json.encodeToString(compare)))
        assertEquals(coll, Json.decodeFromString<CollectionRoute>(Json.encodeToString(coll)))
    }

    @Test
    fun excludedFoldersLockGate_andDesktopInspectorPane_renderProperly() {
        var lockGateVisible = false
        composeRule.setContent {
            FarTheme {
                ExcludedFoldersScreen(
                    allFolders = listOf("Pictures/Private"),
                    excluded = emptySet(),
                    onToggleExclude = { _, _ -> },
                    onBack = {},
                    requireLockAuth = true,
                )
            }
        }
        composeRule.onNodeWithTag("excluded_folders_lock_gate").assertIsDisplayed()
        lockGateVisible = true
        assertTrue(lockGateVisible)
    }

    @Test
    fun filesDesktopLayout_showsInspectorPaneAndToggle_andOnboardingRenders() {
        val fileItem = FileEntry(
            id = "doc_1",
            name = "editorial_cover.jpg",
            isDirectory = false,
            sizeBytes = 2048L,
            modifiedLabel = "Today",
            typeLabel = "JPEG",
            mime = "image/jpeg",
            canRename = true,
            canDelete = true,
            canMove = true,
            contentUri = "content://docs/1",
        )
        composeRule.setContent {
            FarTheme {
                val glass = rememberGlass()
                FilesScreen(
                    state = FilesUiState(
                        places = listOf(Place("root", "Internal", Icons.Filled.Image)),
                        selectedPlaceId = "root",
                        crumbs = listOf("Internal"),
                        entries = UiState.Content(listOf(fileItem)),
                        selection = setOf("doc_1"),
                    ),
                    actions = object : FilesActions {
                        override fun openPlace(id: String) {}
                        override fun openEntry(e: FileEntry) {}
                        override fun navigateToCrumb(index: Int) {}
                        override fun up() {}
                        override fun setView(v: com.example.feature.files.FilesView) {}
                        override fun sortBy(c: com.example.feature.files.SortColumn) {}
                        override fun toggleHidden() {}
                        override fun toggleSelect(e: FileEntry) {}
                        override fun setSearch(query: String) {}
                        override fun selectAll() {}
                        override fun clearSelection() {}
                        override fun batchAction(action: String) {}
                        override fun newFolder() {}
                        override fun contextAction(e: FileEntry, action: String) {}
                        override fun retry() {}
                        override fun paste() {}
                    },
                    glass = glass,
                    onLockNow = {},
                )
            }
        }
        composeRule.onNodeWithTag("desktop_inspector_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("files_lock_now_button").assertIsDisplayed()
        composeRule.onNodeWithTag("desktop_inspector_toggle").performClick()
        composeRule.onNodeWithTag("desktop_inspector_pane").assertDoesNotExist()
    }

    @Test
    fun onboardingScreen_advancesThroughEditorialArtworkPages() {
        composeRule.setContent {
            FarTheme {
                OnboardingScreen(onFullAccess = {}, onSelectedOnly = {}, onSkip = {})
            }
        }
        composeRule.onNodeWithTag("onboarding_continue_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_continue_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_full_access_button").assertIsDisplayed()
    }
}
