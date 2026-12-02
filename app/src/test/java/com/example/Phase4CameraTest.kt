package com.example

import androidx.camera.video.Quality
import androidx.camera.view.LifecycleCameraController
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.feature.camera.CameraCapabilities
import com.example.feature.camera.CameraMode
import com.example.feature.camera.CameraScreen
import com.example.feature.camera.CameraUiState
import com.example.feature.camera.VideoQualityOption
import com.example.feature.camera.applyScanCapture
import com.example.feature.camera.mapQualityToOption
import com.example.feature.camera.moveScanPageList
import com.example.feature.camera.reconcileVideoQuality
import com.example.feature.camera.removeScanPageList
import com.example.ui.theme.FarTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase4CameraTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun videoQualityMapping_andReconcilePrefersSupportedOrFhd() {
        assertEquals(VideoQualityOption.UHD, mapQualityToOption(Quality.UHD))
        assertEquals(VideoQualityOption.FHD, mapQualityToOption(Quality.FHD))
        assertEquals(VideoQualityOption.HD, mapQualityToOption(Quality.HD))
        assertEquals(VideoQualityOption.SD, mapQualityToOption(Quality.SD))
        assertNull(mapQualityToOption(Quality.LOWEST))

        assertEquals(
            VideoQualityOption.FHD,
            reconcileVideoQuality(VideoQualityOption.UHD, listOf(VideoQualityOption.HD, VideoQualityOption.FHD)),
        )
        assertEquals(
            VideoQualityOption.HD,
            reconcileVideoQuality(VideoQualityOption.HD, listOf(VideoQualityOption.HD, VideoQualityOption.FHD)),
        )
    }

    @Test
    fun scanStackReducers_appendReorderRemoveAndRetakeReplace() {
        val step1 = applyScanCapture(emptyList(), "content://scan/1", retakeIndex = null)
        val step2 = applyScanCapture(step1, "content://scan/2", retakeIndex = null)
        val step3 = applyScanCapture(step2, "content://scan/3", retakeIndex = null)
        assertEquals(listOf("content://scan/1", "content://scan/2", "content://scan/3"), step3)

        val retaken = applyScanCapture(step3, "content://scan/2b", retakeIndex = 1)
        assertEquals(listOf("content://scan/1", "content://scan/2b", "content://scan/3"), retaken)

        val movedDown = moveScanPageList(retaken, index = 0, delta = 1)
        assertEquals(listOf("content://scan/2b", "content://scan/1", "content://scan/3"), movedDown)

        // Out-of-bounds move is a safe no-op
        assertEquals(movedDown, moveScanPageList(movedDown, index = 0, delta = -1))

        val removed = removeScanPageList(movedDown, index = 1)
        assertEquals(listOf("content://scan/2b", "content://scan/3"), removed)
    }

    @Test
    fun cameraScreen_capabilityGatesVideoQualityAndMicMuteControls() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val controller = LifecycleCameraController(ctx)
        var pickedQuality: VideoQualityOption? = null
        var audioToggled = false
        var showRich by mutableStateOf(false)

        composeRule.setContent {
            FarTheme(forceDarkSystemBars = true) {
                val caps = remember(showRich) {
                    if (!showRich) {
                        CameraCapabilities(
                            lensZoomStops = listOf(1f),
                            minZoom = 1f,
                            maxZoom = 1f,
                            hasFlash = false,
                            exposureRange = 0f..0f,
                            modes = listOf(CameraMode.Video, CameraMode.Photo, CameraMode.Square, CameraMode.Scan),
                            hasFrontCamera = false,
                            supportedVideoQualities = listOf(VideoQualityOption.FHD),
                            supportsAudio = false,
                        )
                    } else {
                        CameraCapabilities(
                            lensZoomStops = listOf(1f, 2f),
                            minZoom = 1f,
                            maxZoom = 4f,
                            hasFlash = true,
                            exposureRange = -2f..2f,
                            modes = listOf(CameraMode.Video, CameraMode.Photo, CameraMode.Square, CameraMode.Scan),
                            hasFrontCamera = true,
                            supportedVideoQualities = listOf(VideoQualityOption.UHD, VideoQualityOption.FHD, VideoQualityOption.HD),
                            supportsAudio = true,
                        )
                    }
                }
                CameraScreen(
                    controller = controller,
                    caps = caps,
                    state = CameraUiState(
                        mode = CameraMode.Video,
                        micPermissionGranted = true,
                        videoQuality = VideoQualityOption.FHD,
                    ),
                    onMode = {},
                    onZoom = {},
                    onFlash = {},
                    onExposure = {},
                    onCycleTimer = {},
                    onToggleGrid = {},
                    onToggleQr = {},
                    onDismissQr = {},
                    onShutter = {},
                    onFlip = {},
                    onOpenLast = {},
                    onClose = {},
                    onRequestPermission = {},
                    lastThumbnail = { Box(Modifier.fillMaxSize()) },
                    onVideoQuality = { pickedQuality = it },
                    onToggleAudioMute = { audioToggled = true },
                )
            }
        }

        composeRule.onNodeWithTag("camera_options_toggle").performClick()
        composeRule.onNodeWithTag("camera_quality_fhd").assertDoesNotExist()
        composeRule.onNodeWithTag("camera_audio_mute_chip").assertDoesNotExist()

        showRich = true
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("camera_quality_uhd").assertIsDisplayed().performClick()
        assertEquals(VideoQualityOption.UHD, pickedQuality)

        composeRule.onNodeWithTag("camera_audio_mute_chip").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(audioToggled)
    }

    @Test
    fun cameraScreen_scanStackDialog_reordersRetakesAndExportsMultiPagePdf() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val controller = LifecycleCameraController(ctx)
        var movedArgs: Pair<Int, Int>? = null
        var retakenIdx: Int? = null
        var exportedPages: List<String>? = null

        composeRule.setContent {
            FarTheme(forceDarkSystemBars = true) {
                CameraScreen(
                    controller = controller,
                    caps = CameraCapabilities(
                        lensZoomStops = listOf(1f),
                        minZoom = 1f,
                        maxZoom = 2f,
                        hasFlash = true,
                        exposureRange = -1f..1f,
                        modes = CameraMode.entries,
                        hasFrontCamera = true,
                    ),
                    state = CameraUiState(
                        mode = CameraMode.Scan,
                        lastCaptureUri = "content://scan/2",
                        lastCaptureWasScan = true,
                        scanPages = listOf("content://scan/1", "content://scan/2"),
                        qrResult = "http://example.com/menu",
                    ),
                    onMode = {},
                    onZoom = {},
                    onFlash = {},
                    onExposure = {},
                    onCycleTimer = {},
                    onToggleGrid = {},
                    onToggleQr = {},
                    onDismissQr = {},
                    onShutter = {},
                    onFlip = {},
                    onOpenLast = {},
                    onClose = {},
                    onRequestPermission = {},
                    lastThumbnail = { Box(Modifier.fillMaxSize()) },
                    onEditLastScan = {},
                    onMoveScanPage = { i, d -> movedArgs = i to d },
                    onRetakeScanPage = { retakenIdx = it },
                    onExportScanPagesPdf = { exportedPages = it },
                )
            }
        }

        // Http QR warning is visible without auto-opening
        composeRule.onNodeWithTag("camera_qr_http_warning").assertIsDisplayed()

        // Open multi-page Scan stack dialog
        composeRule.onNodeWithTag("camera_scan_stack_pill").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("scan_page_down_0").assertIsDisplayed().performClick()
        assertEquals(0 to 1, movedArgs)

        composeRule.onNodeWithTag("camera_scan_export_multipage_pdf").assertIsDisplayed().performClick()
        assertEquals(listOf("content://scan/1", "content://scan/2"), exportedPages)

        composeRule.onNodeWithTag("camera_scan_stack_pill").performClick()
        composeRule.onNodeWithTag("scan_page_retake_1").performClick()
        assertEquals(1, retakenIdx)
    }
}
