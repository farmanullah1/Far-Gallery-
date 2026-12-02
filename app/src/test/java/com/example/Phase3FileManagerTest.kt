package com.example

import android.provider.DocumentsContract
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.core.storage.BulkRenameMode
import com.example.core.storage.BulkRenamePlanner
import com.example.core.storage.DocEntry
import com.example.feature.files.FileEntry
import com.example.feature.files.FilesActions
import com.example.feature.files.FilesScreen
import com.example.feature.files.FilesUiState
import com.example.feature.files.Place
import com.example.feature.files.SortColumn
import com.example.feature.files.formatHexDump
import com.example.feature.files.isTextLikeFile
import com.example.feature.files.readBytePage
import com.example.feature.files.readTextPreviewBounded
import com.example.ui.feedback.EmptyReason
import com.example.ui.feedback.UiState
import com.example.ui.glass.rememberGlass
import com.example.ui.theme.FarTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3FileManagerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bulkRenamePlanner_numberedPrefixPreservesExtensionsAndDetectsSiblingCollisions() {
        val renameFlag = DocumentsContract.Document.FLAG_SUPPORTS_RENAME
        val docs = listOf(
            DocEntry("d1", "IMG_01.jpg", "image/jpeg", 100L, 1L, renameFlag),
            DocEntry("d2", "notes.txt", "text/plain", 50L, 2L, renameFlag),
            DocEntry("d3", "read_only.pdf", "application/pdf", 200L, 3L, 0),
        )
        val siblings = setOf("IMG_01.jpg", "notes.txt", "read_only.pdf", "vacation_01.jpg")
        val plan = BulkRenamePlanner.plan(
            items = docs,
            existingSiblingNames = siblings,
            mode = BulkRenameMode.NumberedPrefix,
            prefixOrFind = "vacation_",
            startIndex = 1,
            padDigits = 2,
        )

        assertEquals(3, plan.size)
        assertEquals("vacation_01.jpg", plan[0].newName)
        assertTrue(plan[0].conflict)
        assertEquals("vacation_02.txt", plan[1].newName)
        assertFalse(plan[1].conflict)
        assertEquals("read_only.pdf", plan[2].newName)
        assertFalse(plan[2].canRename)
    }

    @Test
    fun bulkRenamePlanner_findReplaceDetectsDuplicateTargetsAndValidChanges() {
        val renameFlag = DocumentsContract.Document.FLAG_SUPPORTS_RENAME
        val docs = listOf(
            DocEntry("d1", "draft_a.txt", "text/plain", 10L, 1L, renameFlag),
            DocEntry("d2", "final.txt", "text/plain", 10L, 2L, renameFlag),
        )
        val collidingPlan = BulkRenamePlanner.plan(
            items = docs,
            existingSiblingNames = setOf("draft_a.txt", "final.txt"),
            mode = BulkRenameMode.FindReplace,
            prefixOrFind = "draft_a",
            replaceWith = "final",
        )
        assertEquals("final.txt", collidingPlan[0].newName)
        assertTrue(collidingPlan[0].conflict)

        val cleanPlan = BulkRenamePlanner.plan(
            items = docs,
            existingSiblingNames = setOf("draft_a.txt", "final.txt"),
            mode = BulkRenameMode.FindReplace,
            prefixOrFind = "draft_a",
            replaceWith = "draft_v2",
        )
        assertEquals("draft_v2.txt", cleanPlan[0].newName)
        assertFalse(cleanPlan[0].conflict)
    }

    @Test
    fun filePreviewHelpers_boundedTextHexPagingAndTextLikeClassification() {
        val exact = ByteArrayInputStream("hello".toByteArray())
        val exactRes = readTextPreviewBounded(exact, maxBytes = 5)
        assertEquals("hello", exactRes.text)
        assertFalse(exactRes.truncated)

        val over = ByteArrayInputStream("hello world!".toByteArray())
        val overRes = readTextPreviewBounded(over, maxBytes = 5)
        assertEquals("hello", overRes.text)
        assertTrue(overRes.truncated)

        val bin = ByteArray(24) { (0x41 + it).toByte() }
        val p1 = readBytePage(ByteArrayInputStream(bin), offsetBytes = 0, pageSize = 16)
        assertEquals(16, p1.bytes.size)
        assertTrue(p1.hasMore)

        val p2 = readBytePage(ByteArrayInputStream(bin), offsetBytes = 16, pageSize = 16)
        assertEquals(8, p2.bytes.size)
        assertFalse(p2.hasMore)

        val rows = formatHexDump(p2.bytes, bytesPerRow = 8, startOffset = 16)
        assertEquals(1, rows.size)
        assertEquals("000010", rows[0].offsetHex)

        assertTrue(isTextLikeFile("application/octet-stream", "build.gradle"))
        assertTrue(isTextLikeFile("application/octet-stream", "README.md"))
        assertFalse(isTextLikeFile("application/octet-stream", "firmware.bin"))
    }

    @Test
    fun filesScreen_unavailableGrantActionsBreadcrumbsAndBatchRenameTrigger() {
        var regrantedId: String? = null
        var removedId: String? = null
        var clickedCrumb: Int? = null
        var lastBatchAction: String? = null
        var showFolder by mutableStateOf(false)

        val unavailablePlace = Place(
            id = "grant_1",
            label = "SD Docs",
            icon = Icons.Filled.Folder,
            available = false,
            isGrant = true,
            subtitle = "Folder unavailable or access revoked",
        )
        val entries = listOf(
            FileEntry("f1", "a.txt", false, 100, "Today", "Text", "text/plain", canRename = true, canDelete = true, canMove = true),
            FileEntry("f2", "b.txt", false, 200, "Today", "Text", "text/plain", canRename = true, canDelete = true, canMove = true),
        )

        val actions = object : FilesActions {
            override fun openPlace(id: String) {}
            override fun openEntry(e: FileEntry) {}
            override fun navigateToCrumb(index: Int) { clickedCrumb = index }
            override fun up() {}
            override fun setView(v: com.example.feature.files.FilesView) {}
            override fun sortBy(c: SortColumn) {}
            override fun toggleHidden() {}
            override fun toggleSelect(e: FileEntry) {}
            override fun setSearch(query: String) {}
            override fun selectAll() {}
            override fun clearSelection() {}
            override fun batchAction(action: String) { lastBatchAction = action }
            override fun newFolder() {}
            override fun contextAction(e: FileEntry, action: String) {}
            override fun retry() {}
            override fun paste() {}
            override fun regrantFolder(placeId: String) { regrantedId = placeId }
            override fun removeGrant(placeId: String) { removedId = placeId }
        }

        composeRule.setContent {
            FarTheme {
                val glass = rememberGlass()
                val state = remember(showFolder) {
                    if (!showFolder) {
                        FilesUiState(
                            places = listOf(unavailablePlace),
                            selectedPlaceId = null,
                            crumbs = emptyList(),
                            entries = UiState.Empty(EmptyReason.EmptyFolder),
                        )
                    } else {
                        FilesUiState(
                            places = listOf(unavailablePlace.copy(available = true, subtitle = null)),
                            selectedPlaceId = "grant_1",
                            crumbs = listOf("SD Docs", "2026", "Invoices"),
                            entries = UiState.Content(entries),
                            selection = setOf("f1", "f2"),
                        )
                    }
                }
                FilesScreen(state = state, actions = actions, glass = glass)
            }
        }

        composeRule.onNodeWithTag("place_regrant_grant_1").assertIsDisplayed().performClick()
        assertEquals("grant_1", regrantedId)

        composeRule.onNodeWithTag("place_remove_grant_1").assertIsDisplayed().performClick()
        assertEquals("grant_1", removedId)

        showFolder = true
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("files_phone_pathbar").assertIsDisplayed()
        composeRule.onNodeWithText("SD Docs").performClick()
        assertEquals(0, clickedCrumb)

        composeRule.onNodeWithTag("files_batch_rename").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("rename", lastBatchAction)
    }
}
