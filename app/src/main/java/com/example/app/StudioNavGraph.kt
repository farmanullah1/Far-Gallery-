package com.example.app

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.example.CameraHost
import com.example.R
import com.example.core.common.AppLockStateHolder
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import com.example.core.common.safeParseMediaUri
import com.example.core.common.userSummary
import com.example.core.common.userTitle
import com.example.core.database.EditRecipe
import com.example.core.media.ExifScrubber
import com.example.core.media.MediaRow
import com.example.core.media.OcrIndexer
import com.example.feature.camera.CameraViewModel
import com.example.feature.editor.EditState
import com.example.feature.editor.EditorEngine
import com.example.feature.editor.EditorScreen
import com.example.feature.editor.PdfExporter
import com.example.feature.settings.FarSettings
import com.example.feature.settings.VideoPositionStore
import com.example.feature.video.FrameGrabber
import com.example.feature.video.VideoPlayer
import com.example.feature.viewer.ViewerItem
import com.example.feature.viewer.ViewerScreen
import com.example.ui.feedback.FarErrorBoundary
import com.example.ui.glass.FarGlassState
import com.example.ui.nav.FarTab
import com.example.ui.nav.PhotosSubTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Registers full-screen media Studio destinations: Viewer, Camera, and Non-Destructive Editor.
 */
fun NavGraphBuilder.studioNavGraph(
    shell: FarShellCoordinator,
    subGlass: FarGlassState,
    ocrIndexer: OcrIndexer,
    videoPosStore: VideoPositionStore,
    settingsProvider: () -> FarSettings,
    appLockedProvider: () -> Boolean,
    rowByIdProvider: () -> Map<Long, MediaRow>,
    favoritesProvider: () -> Set<Long>,
) {
    composable<ViewerRoute> {
        val s = settingsProvider()
        val appLocked = appLockedProvider()
        val rowById = rowByIdProvider()
        val favorites = favoritesProvider()

        FarErrorBoundary(
            faultCode = null,
            onRecover = { shell.gvm.refreshAll() },
            onBack = { shell.nav.popBackStack() },
        ) {
            val liveList = remember(shell.viewerList, favorites) {
                shell.viewerList.map { it.copy(isFavorite = it.id in favorites) }
            }
            ViewerScreen(
                items = liveList,
                startIndex = shell.viewerIndex,
                glass = subGlass,
                onClose = { shell.nav.popBackStack() },
                onFavorite = { item -> if (item.id > 0) shell.gvm.toggleFavorite(item.id) },
                onShare = { item ->
                    val raw = safeParseMediaUri(item.uri) ?: return@ViewerScreen
                    if (!item.isVideo) {
                        shell.quickShareTargets = listOf(raw)
                    } else {
                        runCatching {
                            AppLockStateHolder.suppressNextBackgroundLock()
                            shell.activity.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND)
                                        .setType("video/*")
                                        .putExtra(Intent.EXTRA_STREAM, raw)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                    null,
                                )
                            )
                        }.onFailure { err ->
                            LocalDiagnostics.recordEvent(shell.ctx, "FG-SHARE", "viewer_share", err.javaClass.simpleName)
                            shell.toast = "No app found to share"
                        }
                    }
                },
                onEdit = { shell.nav.navigate(EditorRoute(uri = it.uri, mediaId = it.id)) },
                onDelete = { safeParseMediaUri(it.uri)?.let { uri -> shell.trash(listOf(uri)) } },
                onHideInVault = { item ->
                    val uri = safeParseMediaUri(item.uri) ?: return@ViewerScreen
                    shell.requestHideInVault(listOf(uri))
                },
                onAddToAlbum = { item -> if (item.id > 0) shell.albumPickerTargets = listOf(item.id) },
                onCompare = { item -> shell.comparePickerSourceId = item.id },
                onOpenWith = { item ->
                    val uri = safeParseMediaUri(item.uri) ?: return@ViewerScreen
                    runCatching {
                        AppLockStateHolder.suppressNextBackgroundLock()
                        shell.activity.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(uri, if (item.isVideo) "video/*" else "image/*")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                null,
                            )
                        )
                    }.onFailure { err ->
                        LocalDiagnostics.recordEvent(shell.ctx, "FG-OPEN", "viewer_open_with", err.javaClass.simpleName)
                        shell.toast = "No app found to open this item"
                    }
                },
                onPageChanged = { item ->
                    if (item.id > 0L) shell.gvm.recordRecentView(item.id)
                },
                detailsContent = { item ->
                    val tags by remember(shell.db, item.id) {
                        shell.db.tags().tagsForMedia(item.id).catch { emit(emptyList()) }
                    }.collectAsState(initial = emptyList())
                    var ocrText by remember(item.id) { mutableStateOf<String?>(null) }
                    var ocrBusy by remember(item.id) { mutableStateOf(false) }
                    LaunchedEffect(item.id) {
                        if (item.id > 0) ocrText = shell.db.ocr().get(item.id)?.extractedText
                    }
                    MediaDetailsSheetContent(
                        item = item,
                        row = rowById[item.id],
                        tags = tags,
                        ocrText = ocrText,
                        ocrLoading = ocrBusy,
                        onAddTag = { tagName -> if (item.id > 0) shell.gvm.addTag(item.id, tagName) },
                        onRemoveTag = { tagId -> if (item.id > 0) shell.gvm.removeTag(item.id, tagId) },
                        onTagClick = { tagName ->
                            shell.nav.popBackStack()
                            shell.tab = FarTab.Photos
                            shell.photosSubTab = PhotosSubTab.Search
                            shell.selectedSearchTag = tagName
                        },
                        onScanOcr = {
                            val uri = safeParseMediaUri(item.uri) ?: return@MediaDetailsSheetContent
                            shell.scope.launch {
                                ocrBusy = true
                                val res = ocrIndexer.extractAndIndex(item.id, uri)
                                ocrText = (res as? FarResult.Ok)?.value ?: ""
                                ocrBusy = false
                            }
                        },
                        onShareClean = {
                            val uri = safeParseMediaUri(item.uri) ?: return@MediaDetailsSheetContent
                            shell.scope.launch {
                                val clean = ExifScrubber.createStrippedShareCopies(shell.ctx, listOf(uri)).firstOrNull() ?: uri
                                runCatching {
                                    AppLockStateHolder.suppressNextBackgroundLock()
                                    shell.activity.startActivity(
                                        Intent.createChooser(
                                            Intent(Intent.ACTION_SEND)
                                                .setType("image/*")
                                                .putExtra(Intent.EXTRA_STREAM, clean)
                                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                            null,
                                        )
                                    )
                                }.onFailure { err ->
                                    LocalDiagnostics.recordEvent(shell.ctx, "FG-SHARE", "viewer_share_clean", err.javaClass.simpleName)
                                    shell.toast = "No app found to share"
                                }
                            }
                        },
                        onSaveCleanCopy = {
                            val uri = safeParseMediaUri(item.uri) ?: return@MediaDetailsSheetContent
                            shell.scope.launch {
                                when (ExifScrubber.saveCleanCopyToGallery(shell.ctx, uri, item.title)) {
                                    is FarResult.Ok -> {
                                        shell.toast = "Saved clean copy without GPS/EXIF"
                                        shell.gvm.refreshAll()
                                        shell.items.refresh()
                                    }
                                    is FarResult.Err -> shell.toast = "Couldn't save clean copy"
                                }
                            }
                        },
                        onExportPdf = if (!item.isVideo) {
                            {
                                val uri = safeParseMediaUri(item.uri) ?: return@MediaDetailsSheetContent
                                shell.scope.launch {
                                    when (val res = PdfExporter.exportImageToPdf(shell.ctx, uri, item.title)) {
                                        is FarResult.Ok -> shell.toast = shell.ctx.getString(R.string.viewer_pdf_saved)
                                        is FarResult.Err -> {
                                            LocalDiagnostics.recordEvent(shell.ctx, res.error.code, "viewer_pdf", res.error.userTitle())
                                            shell.toast = shell.ctx.getString(R.string.viewer_pdf_failed)
                                        }
                                    }
                                }
                            }
                        } else null,
                    )
                },
                videoContent = { item, isPageActive ->
                    var resumePos by remember(item.uri, s.resumeVideo) { mutableStateOf<Long?>(null) }
                    LaunchedEffect(item.uri, s.resumeVideo) {
                        resumePos = if (s.resumeVideo) videoPosStore.get(item.uri) else null
                    }
                    VideoPlayer(
                        uri = item.uri,
                        glass = subGlass,
                        resumeMs = resumePos,
                        isActive = isPageActive && !appLocked,
                        onPosition = { ms ->
                            if (s.resumeVideo) {
                                shell.scope.launch(Dispatchers.IO) { videoPosStore.save(item.uri, ms) }
                            }
                        },
                        onFrameGrab = { ms ->
                            val uri = safeParseMediaUri(item.uri) ?: return@VideoPlayer
                            shell.scope.launch {
                                when (FrameGrabber.grab(shell.ctx, uri, ms)) {
                                    is FarResult.Ok -> {
                                        shell.toast = "Saved frame to Pictures/Far Gallery"
                                        shell.gvm.refreshAll()
                                        shell.items.refresh()
                                    }
                                    is FarResult.Err -> shell.toast = "Couldn't capture frame"
                                }
                            }
                        },
                        onTrim = { dur -> safeParseMediaUri(item.uri)?.let { shell.trimTarget = it to dur } },
                        onOpenWith = {
                            val uri = safeParseMediaUri(item.uri) ?: return@VideoPlayer
                            runCatching {
                                AppLockStateHolder.suppressNextBackgroundLock()
                                shell.activity.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_VIEW)
                                            .setDataAndType(uri, "video/*")
                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                        null,
                                    )
                                )
                            }.onFailure { err ->
                                LocalDiagnostics.recordEvent(shell.ctx, "FG-OPEN", "video_open_with", err.javaClass.simpleName)
                                shell.toast = "No app found to open this video"
                            }
                        },
                    )
                },
            )
        }
    }

    composable<CameraRoute> {
        BackHandler { shell.nav.popBackStack() }
        val s = settingsProvider()
        FarErrorBoundary(
            faultCode = null,
            onRecover = { shell.nav.popBackStack() },
            onBack = { shell.nav.popBackStack() },
        ) {
            val cvm: CameraViewModel = viewModel()
            LaunchedEffect(s.cameraGrid) { cvm.setGridInitial(s.cameraGrid) }
            DisposableEffect(cvm) {
                val handler: () -> Unit = { cvm.shutter() }
                shell.vm.volumeShutterHandler = handler
                cvm.onHostEnter()
                onDispose {
                    if (shell.vm.volumeShutterHandler === handler) {
                        shell.vm.volumeShutterHandler = null
                    }
                    cvm.onTabHidden()
                }
            }
            CameraHost(
                vm = cvm,
                onClose = { shell.nav.popBackStack() },
                onOpenLast = { capturedUri, isVideo ->
                    shell.openViewer(
                        listOf(
                            ViewerItem(
                                id = -1L,
                                uri = capturedUri.toString(),
                                title = if (isVideo) "Recent video" else "Recent capture",
                                subtitle = null,
                                isVideo = isVideo,
                                isFavorite = false,
                            )
                        ),
                        0,
                    )
                },
                onEditLastScan = { scanUri ->
                    shell.nav.navigate(EditorRoute(uri = scanUri.toString()))
                },
                onScanPdfSaved = {
                    shell.gvm.refreshAll()
                    shell.items.refresh()
                },
            )
        }
    }

    composable<EditorRoute> { entry ->
        val route = entry.toRoute<EditorRoute>()
        val rawUri = route.uri
        val parsedUri = remember(rawUri) { safeParseMediaUri(rawUri) }
        val mediaId = route.mediaId
        val s = settingsProvider()
        val rowById = rowByIdProvider()

        FarErrorBoundary(
            faultCode = if (rawUri.isBlank()) "FG-INP-EDIT" else null,
            onRecover = { shell.gvm.refreshAll() },
            onBack = { shell.nav.popBackStack() },
        ) {
            var bmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
            var err by remember { mutableStateOf<String?>(null) }
            var saving by remember { mutableStateOf(false) }
            var initialRecipe by remember(mediaId) { mutableStateOf<EditState?>(null) }
            var recipeReady by remember(parsedUri, mediaId) { mutableStateOf(mediaId <= 0L) }
            var editorRetryNonce by remember { mutableIntStateOf(0) }

            LaunchedEffect(parsedUri, mediaId, editorRetryNonce) {
                err = null
                if (parsedUri == null) {
                    LocalDiagnostics.recordEvent(shell.ctx, "FG-INP", "editor_route", "invalid uri")
                    err = "This image link is invalid. The original is untouched."
                    return@LaunchedEffect
                }
                if (mediaId > 0L) {
                    initialRecipe = EditState.fromJson(shell.db.editRecipes().latestForMedia(mediaId)?.operationsJson)
                    recipeReady = true
                }
                when (val loaded = EditorEngine.load(shell.ctx, parsedUri, 1440)) {
                    is FarResult.Ok -> bmp = loaded.value
                    is FarResult.Err -> {
                        LocalDiagnostics.recordEvent(shell.ctx, loaded.error.code, "editor_load", loaded.error.userTitle())
                        err = "This image can't be edited here. The original is untouched."
                    }
                }
            }

            EditorScreen(
                source = if (recipeReady) bmp else null,
                loading = (!recipeReady || bmp == null) && err == null,
                errorText = err,
                glass = subGlass,
                saving = saving,
                initialState = initialRecipe,
                stripExifDefault = s.stripLocationOnShare,
                onRetry = { err = null; bmp = null; editorRetryNonce++ },
                onCancel = { shell.nav.popBackStack() },
                copiedRecipe = shell.copiedEditRecipe,
                onCopyRecipe = { recipe ->
                    shell.copiedEditRecipe = recipe
                    shell.toast = shell.ctx.getString(R.string.editor_edits_copied)
                },
                onPasteRecipe = { shell.copiedEditRecipe },
                onSaveSplit = { st, stripExif ->
                    val targetUri = parsedUri ?: return@EditorScreen
                    val b = bmp ?: return@EditorScreen
                    saving = true
                    shell.scope.launch {
                        when (val res = EditorEngine.saveBeforeAfterSplitCopy(shell.ctx, targetUri, b, st, 94, stripExif)) {
                            is FarResult.Ok -> {
                                saving = false
                                shell.toast = shell.ctx.getString(R.string.editor_split_saved)
                                shell.gvm.refreshAll()
                                shell.items.refresh()
                            }
                            is FarResult.Err -> {
                                saving = false
                                LocalDiagnostics.recordEvent(shell.ctx, res.error.code, "editor_save_split", res.error.userTitle())
                                shell.toast = "Couldn't save. ${res.error.userSummary()}"
                            }
                        }
                    }
                },
                onSave = { st, stripExif ->
                    val targetUri = parsedUri ?: return@EditorScreen
                    val b = bmp ?: return@EditorScreen
                    saving = true
                    shell.scope.launch {
                        when (val res = EditorEngine.saveCopy(shell.ctx, targetUri, b, st, 94, stripExif)) {
                            is FarResult.Ok -> {
                                if (mediaId > 0) {
                                    shell.db.editRecipes().upsert(
                                        EditRecipe(
                                            mediaId = mediaId,
                                            sourceSize = rowById[mediaId]?.sizeBytes ?: 0L,
                                            operationsJson = st.toJson(),
                                            outputUri = res.value.toString(),
                                            updatedAt = System.currentTimeMillis(),
                                        )
                                    )
                                }
                                shell.toast = if (stripExif) "Saved clean copy" else "Saved a copy"
                                shell.gvm.refreshAll()
                                shell.items.refresh()
                                shell.nav.popBackStack()
                            }
                            is FarResult.Err -> {
                                saving = false
                                LocalDiagnostics.recordEvent(shell.ctx, res.error.code, "editor_save", res.error.userTitle())
                                shell.toast = "Couldn't save. ${res.error.userSummary()}"
                            }
                        }
                    }
                },
            )
        }
    }
}
