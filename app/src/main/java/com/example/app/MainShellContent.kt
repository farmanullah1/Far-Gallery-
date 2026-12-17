package com.example.app

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.Access
import com.example.CameraHost
import com.example.R
import com.example.core.common.AppLockStateHolder
import com.example.core.common.LocalDiagnostics
import com.example.core.common.safeParseMediaUri
import com.example.core.database.OperationRecord
import com.example.core.database.SavedSearch
import com.example.core.database.TagEntity
import com.example.core.integration.fargallery.FarGalleryIntegrationContract
import com.example.core.media.MediaFilter
import com.example.core.media.MediaRow
import com.example.core.media.OcrScheduler
import com.example.core.storage.FileTransferWorker
import com.example.core.storage.TransferJobStore
import com.example.feature.albums.AlbumUi
import com.example.feature.albums.AlbumsScreen
import com.example.feature.albums.DateRangeFilter
import com.example.feature.albums.DeviceFolderUi
import com.example.feature.albums.IndexStatus
import com.example.feature.albums.MemoryUi
import com.example.feature.albums.SearchScope
import com.example.feature.albums.SearchScreen
import com.example.feature.albums.SizeFilter
import com.example.feature.albums.SystemCollection
import com.example.feature.camera.CameraViewModel
import com.example.feature.editor.CollageEngine
import com.example.feature.gallery.GalleryItem
import com.example.feature.gallery.GalleryScreen
import com.example.feature.settings.FarSettings
import com.example.feature.viewer.ViewerItem
import com.example.ui.components.RecoveryBanner
import com.example.ui.feedback.FarErrorBoundary
import com.example.ui.feedback.GlassToast
import com.example.ui.feedback.OperationProgressSheet
import com.example.ui.glass.FarGlassState
import com.example.ui.glass.GlassKind
import com.example.ui.glass.glass
import com.example.ui.nav.FarTab
import com.example.ui.nav.GlassBottomBar
import com.example.ui.nav.GlassNavRail
import com.example.ui.nav.PhotosSubNavBar
import com.example.ui.nav.PhotosSubTab
import com.example.ui.theme.FarSpacing
import com.example.ui.theme.LocalSemanticColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MainShellContent(
    shell: FarShellCoordinator,
    s: FarSettings,
    access: Access,
    pick: IncomingRoute.Pick?,
    photosGlass: FarGlassState,
    albumsGlass: FarGlassState,
    searchGlass: FarGlassState,
    filesGlass: FarGlassState,
    subGlass: FarGlassState,
    libraryGridState: LazyGridState,
    searchGridState: LazyGridState,
    albumUis: List<AlbumUi>,
    deviceFolders: List<DeviceFolderUi>,
    memories: List<MemoryUi>,
    rowById: Map<Long, MediaRow>,
    favorites: Set<Long>,
    recentSearches: List<String>,
    allTags: List<TagEntity>,
    savedSearches: List<SavedSearch>,
    ocrCount: Int,
    opsNeedingAttention: List<OperationRecord>,
    serializeSavedSearch: () -> String,
    onApplySavedSearch: (SavedSearch) -> Unit,
) {
    val gvm = shell.gvm
    val items = shell.items
    val selection by gvm.selection.collectAsState()
    val selectionCount by gvm.selectionCount.collectAsState()
    val zoom by gvm.zoom.collectAsState()
    val filter by gvm.filter.collectAsState()
    val gallerySort by gvm.sort.collectAsState()
    val galleryDesc by gvm.descending.collectAsState()

    val semantic = LocalSemanticColors.current
    val activeGlass = when {
        shell.tab == FarTab.Files -> filesGlass
        shell.tab == FarTab.Camera -> subGlass
        shell.photosSubTab == PhotosSubTab.Albums -> albumsGlass
        shell.photosSubTab == PhotosSubTab.Search -> searchGlass
        else -> photosGlass
    }

    val hasActiveSearch = shell.tab == FarTab.Photos && shell.photosSubTab == PhotosSubTab.Search && (
        shell.searchQuery.isNotBlank() ||
            shell.searchScope != SearchScope.All ||
            shell.dateRange != DateRangeFilter.Any ||
            shell.sizeFilter != SizeFilter.Any ||
            shell.searchOrientation != null ||
            shell.selectedSearchTag != null
        )

    BackHandler(
        enabled = selection.isNotEmpty() ||
            hasActiveSearch ||
            (shell.tab == FarTab.Photos && shell.photosSubTab != PhotosSubTab.Library) ||
            (shell.tab == FarTab.Photos && shell.favoritesFilter) ||
            shell.tab == FarTab.Camera,
    ) {
        when {
            selection.isNotEmpty() -> gvm.clearSelection()
            hasActiveSearch -> {
                shell.searchQuery = ""
                shell.searchScope = SearchScope.All
                shell.dateRange = DateRangeFilter.Any
                shell.sizeFilter = SizeFilter.Any
                shell.searchOrientation = null
                shell.selectedSearchTag = null
            }
            shell.tab == FarTab.Photos && shell.photosSubTab != PhotosSubTab.Library -> {
                shell.photosSubTab = PhotosSubTab.Library
            }
            shell.tab == FarTab.Photos && shell.favoritesFilter -> shell.favoritesFilter = false
            shell.tab == FarTab.Camera -> shell.tab = FarTab.Photos
        }
    }

    BackHandler(enabled = pick != null && selection.isEmpty()) {
        IntentResults.cancel(shell.activity)
    }

    FarErrorBoundary(
        faultCode = null,
        onRecover = {
            gvm.refreshAll()
            items.refresh()
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            Row(Modifier.fillMaxSize()) {
                if (wide && selection.isEmpty()) {
                    GlassNavRail(
                        glass = activeGlass,
                        selected = shell.tab,
                        onSelect = { shell.tab = it },
                    )
                }

                Box(Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(shell.tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tabs") { t ->
                        when (t) {
                            FarTab.Photos -> AnimatedContent(
                                shell.photosSubTab,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "photosSubTabs",
                            ) { sub ->
                                val subBar: @Composable () -> Unit = {
                                    PhotosSubNavBar(
                                        glass = activeGlass,
                                        selected = shell.photosSubTab,
                                        onSelect = {
                                            gvm.clearSelection()
                                            shell.photosSubTab = it
                                        },
                                    )
                                }
                                when (sub) {
                                    PhotosSubTab.Library -> GalleryScreen(
                                        items = items,
                                        glass = photosGlass,
                                        zoom = zoom,
                                        onZoomChange = { gvm.zoom.value = it },
                                        selection = selection,
                                        selectedCountOverride = selectionCount,
                                        onOpen = { m ->
                                            if (pick != null) {
                                                if (!pick.multiple) {
                                                    safeParseMediaUri(m.uri)?.let { uri ->
                                                        IntentResults.pick(shell.activity, listOf(uri))
                                                    }
                                                } else {
                                                    gvm.toggleSelect(m.id)
                                                }
                                            } else {
                                                val snap = items.itemSnapshotList.items.filterIsInstance<GalleryItem.Media>()
                                                val mapped = snap.map {
                                                    ViewerItem(it.id, it.uri, it.description, null, it.isVideo, it.id in favorites)
                                                }
                                                shell.openViewer(mapped, snap.indexOfFirst { it.id == m.id }.coerceAtLeast(0))
                                            }
                                        },
                                        onToggleSelect = { gvm.toggleSelect(it.id) },
                                        onRetry = { items.retry() },
                                        onRequestAccess = {
                                            AppLockStateHolder.suppressNextBackgroundLock()
                                            if (access == Access.None) {
                                                shell.launchMediaPermissions()
                                            } else {
                                                runCatching {
                                                    shell.activity.startActivity(
                                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${shell.ctx.packageName}"))
                                                    )
                                                }.onFailure { err ->
                                                    LocalDiagnostics.recordEvent(shell.ctx, "FG-SETTINGS", "app_details", err.javaClass.simpleName)
                                                    shell.toast = "Open Android Settings to manage photo access."
                                                }
                                            }
                                        },
                                        initialColumns = s.gridColumns,
                                        access = access,
                                        favoriteIds = favorites,
                                        activeKind = if (pick != null) filter.kind else shell.libraryKind,
                                        favoritesOnly = shell.favoritesFilter,
                                        activeSort = gallerySort,
                                        ascending = !galleryDesc,
                                        onKindChange = { k ->
                                            shell.libraryKind = k
                                            gvm.setKind(k)
                                        },
                                        onToggleFavoritesOnly = { shell.favoritesFilter = !shell.favoritesFilter },
                                        onSortChange = { gvm.setSort(it) },
                                        onToggleSortDirection = { gvm.toggleSortDirection() },
                                        onCycleTheme = {
                                            val next = s.theme.next()
                                            shell.vm.update { it.copy(theme = next) }
                                            ThemeTileService.syncTile(shell.ctx)
                                            shell.toast = shell.ctx.getString(R.string.theme_switched, shell.ctx.getString(next.labelRes()))
                                        },
                                        onPullRefresh = {
                                            gvm.refreshAll()
                                            items.refresh()
                                            shell.scope.launch(Dispatchers.IO) {
                                                LibraryStatsBridge.refreshFromSystem(shell.ctx)
                                            }
                                        },
                                        onOpenSettings = { shell.nav.navigate(SettingsRoute) },
                                        onClearSelection = { gvm.clearSelection() },
                                        onHideInVault = { uriStrings ->
                                            shell.scope.launch {
                                                shell.requestHideInVault(shell.resolveAllSelectedMediaUris(uriStrings))
                                            }
                                        },
                                        onToggleGroupSelect = { groupIds ->
                                            val allInGroup = groupIds.all { it in selection }
                                            gvm.setSelected(if (allInGroup) selection - groupIds else selection + groupIds)
                                        },
                                        subNav = subBar,
                                        gridState = libraryGridState,
                                        onLockNow = if (s.appLockEnabled) { { AppLockStateHolder.lockNow() } } else null,
                                    )

                                    PhotosSubTab.Albums -> AlbumsScreen(
                                        albums = albumUis,
                                        memories = memories,
                                        albumSort = s.albumSort,
                                        onAlbumSortChange = { sort -> shell.vm.update { it.copy(albumSort = sort) } },
                                        glass = albumsGlass,
                                        onOpenAlbum = { shell.nav.navigate(AlbumRoute(it.id)) },
                                        onOpenMemory = { shell.nav.navigate(CollectionRoute("memory_${it.id}")) },
                                        onOpenCollection = { col ->
                                            when (col) {
                                                SystemCollection.Favorites -> shell.nav.navigate(CollectionRoute("favorites"))
                                                SystemCollection.RecentlyViewed -> shell.nav.navigate(CollectionRoute("recent"))
                                                SystemCollection.Videos -> shell.nav.navigate(CollectionRoute("videos"))
                                                SystemCollection.Screenshots -> shell.nav.navigate(CollectionRoute("screenshots"))
                                                SystemCollection.Camera -> shell.nav.navigate(CollectionRoute("camera"))
                                                SystemCollection.StorageCleanup -> shell.nav.navigate(StorageRoute)
                                                SystemCollection.Duplicates -> shell.nav.navigate(DuplicatesRoute)
                                                SystemCollection.RecentlyDeleted -> shell.nav.navigate(CollectionRoute("trash"))
                                                SystemCollection.ExcludedFolders -> shell.nav.navigate(ExcludedFoldersRoute)
                                            }
                                        },
                                        onCreateAlbum = { name -> gvm.createAlbum(name) },
                                        onRenameAlbum = { album, name -> gvm.renameAlbum(album.id, name) },
                                        onTogglePin = { album -> gvm.togglePinAlbum(album.id, album.pinned) },
                                        onPickCover = { album -> shell.coverPickerAlbum = album },
                                        onDeleteAlbum = { album -> gvm.deleteAlbum(album.id) },
                                        deviceFolders = deviceFolders,
                                        onOpenDeviceFolder = { folder ->
                                            shell.nav.navigate(CollectionRoute("folder_${Uri.encode(folder.relativePath)}"))
                                        },
                                        subNav = subBar,
                                    )

                                    PhotosSubTab.Search -> SearchScreen(
                                        query = shell.searchQuery,
                                        onQuery = { shell.searchQuery = it },
                                        onSubmitQuery = { q -> gvm.addSearchHistory(q) },
                                        scope = shell.searchScope,
                                        onScope = { shell.searchScope = it },
                                        dateRange = shell.dateRange,
                                        onDateRange = { shell.dateRange = it },
                                        sizeFilter = shell.sizeFilter,
                                        onSizeFilter = { shell.sizeFilter = it },
                                        recent = recentSearches,
                                        onClearRecent = { gvm.clearSearchHistory() },
                                        onRemoveRecent = { q -> gvm.removeSearchHistory(q) },
                                        allTags = allTags.map { it.name },
                                        selectedTag = shell.selectedSearchTag,
                                        onSelectTag = { shell.selectedSearchTag = it },
                                        savedSearches = savedSearches,
                                        onSaveSearch = { name ->
                                            gvm.saveSearch(name, serializeSavedSearch())
                                            shell.toast = "Saved \"$name\""
                                        },
                                        onApplySavedSearch = onApplySavedSearch,
                                        onDeleteSavedSearch = { id -> gvm.deleteSavedSearch(id) },
                                        orientation = shell.searchOrientation,
                                        onOrientation = { shell.searchOrientation = it },
                                        index = when {
                                            !s.ocrEnabled -> IndexStatus.Disabled
                                            shell.ocrPercent != null -> IndexStatus.Indexing(shell.ocrPercent ?: 0)
                                            access == Access.Selected -> IndexStatus.LimitedAccess
                                            else -> IndexStatus.Ready
                                        },
                                        ocrCount = ocrCount,
                                        onRunOcrScan = {
                                            OcrScheduler.enqueue(shell.ctx, immediate = true)
                                            shell.toast = "OCR background scan started"
                                        },
                                        resultCount = if (!hasActiveSearch) null else items.itemCount,
                                        glass = searchGlass,
                                        subNav = subBar,
                                        results = {
                                            GalleryScreen(
                                                items = items,
                                                glass = searchGlass,
                                                zoom = zoom,
                                                onZoomChange = { gvm.zoom.value = it },
                                                selection = selection,
                                                onOpen = { m ->
                                                    if (pick != null) {
                                                        if (!pick.multiple) {
                                                            safeParseMediaUri(m.uri)?.let { uri ->
                                                                IntentResults.pick(shell.activity, listOf(uri))
                                                            }
                                                        } else {
                                                            gvm.toggleSelect(m.id)
                                                        }
                                                    } else {
                                                        val snap = items.itemSnapshotList.items.filterIsInstance<GalleryItem.Media>()
                                                        val mapped = snap.map {
                                                            ViewerItem(it.id, it.uri, it.description, null, it.isVideo, it.id in favorites)
                                                        }
                                                        if (shell.searchQuery.isNotBlank()) gvm.addSearchHistory(shell.searchQuery)
                                                        shell.openViewer(mapped, snap.indexOfFirst { it.id == m.id }.coerceAtLeast(0))
                                                    }
                                                },
                                                onToggleSelect = { gvm.toggleSelect(it.id) },
                                                onToggleGroupSelect = { groupIds ->
                                                    val allInGroup = groupIds.all { it in selection }
                                                    gvm.setSelected(if (allInGroup) selection - groupIds else selection + groupIds)
                                                },
                                                onRetry = { items.retry() },
                                                onRequestAccess = { shell.launchMediaPermissions() },
                                                showTopBar = false,
                                                favoriteIds = favorites,
                                                gridState = searchGridState,
                                            )
                                        },
                                    )
                                }
                            }

                            FarTab.Camera -> {
                                val cvm: CameraViewModel = viewModel(key = "main_camera_tab")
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
                                    onClose = { shell.tab = FarTab.Photos },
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
                                        gvm.refreshAll()
                                        items.refresh()
                                    },
                                )
                            }

                            FarTab.Files -> FilesTab(
                                glass = filesGlass,
                                onLockNow = if (s.appLockEnabled) { { AppLockStateHolder.lockNow() } } else null,
                                onOpenMedia = { uri, name, isVideo ->
                                    shell.openViewer(
                                        listOf(
                                            ViewerItem(
                                                id = -200L,
                                                uri = uri.toString(),
                                                title = name,
                                                subtitle = null,
                                                isVideo = isVideo,
                                                isFavorite = false,
                                            )
                                        ),
                                        0,
                                    )
                                },
                            )
                        }
                    }

                    if (pick != null && selection.isEmpty()) {
                        Row(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(horizontal = FarSpacing.screenPadding, vertical = if (wide) 16.dp else 82.dp)
                                .glass(activeGlass, RoundedCornerShape(24.dp), GlassKind.Bar)
                                .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(24.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .testTag("picker_banner"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = if (pick.multiple) {
                                    stringResource(R.string.picker_choose_multi, pick.maxItems)
                                } else {
                                    stringResource(R.string.picker_choose_single)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            TextButton(
                                onClick = { IntentResults.cancel(shell.activity) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("picker_cancel_button"),
                            ) {
                                Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    if (!wide && shell.tab != FarTab.Camera) {
                        Box(Modifier.align(Alignment.BottomCenter)) {
                            GlassBottomBar(
                                glass = activeGlass,
                                selected = shell.tab,
                                onSelect = { shell.tab = it },
                                visible = selection.isEmpty(),
                            )
                        }
                    }

                    if (selection.isNotEmpty()) {
                        BatchSelectionBar(
                            shell = shell,
                            pick = pick,
                            selection = selection,
                            selectionCount = selectionCount,
                            rowById = rowById,
                            favorites = favorites,
                            activeGlass = activeGlass,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }

            val bottomOverlayClearance = when {
                    selection.isNotEmpty() -> 80.dp
                    !wide -> 84.dp
                    else -> 20.dp
                }
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = bottomOverlayClearance),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    shell.batchProgress?.let { op ->
                        OperationProgressSheet(
                            glass = activeGlass,
                            op = op,
                            onCancel = {
                                shell.batchJob?.cancel()
                                shell.batchProgress = null
                                shell.toast = "Batch operation cancelled"
                            },
                        )
                    }

                    if (opsNeedingAttention.isNotEmpty()) {
                        val firstOp = opsNeedingAttention.first()
                        val isTransfer = firstOp.type == FileTransferWorker.TYPE_COPY ||
                            firstOp.type == FileTransferWorker.TYPE_MOVE
                        val isVaultHide = firstOp.type == FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE

                        val bannerTitle = when (firstOp.status) {
                            FileTransferWorker.STATUS_OP_PARTIAL ->
                                stringResource(R.string.transfer_partial_title, firstOp.type)
                            FileTransferWorker.STATUS_OP_FAILED ->
                                stringResource(R.string.transfer_failed_title, firstOp.type)
                            else ->
                                stringResource(R.string.transfer_interrupted_title, firstOp.type)
                        }
                        val bannerBody = stringResource(
                            R.string.transfer_attention_body,
                            firstOp.done,
                            firstOp.total,
                        )
                        val actionText = when {
                            isTransfer && firstOp.status == FileTransferWorker.STATUS_OP_INTERRUPTED ->
                                stringResource(R.string.transfer_resume)
                            isTransfer || isVaultHide ->
                                stringResource(R.string.transfer_retry_failed)
                            else ->
                                stringResource(R.string.action_dismiss)
                        }

                        RecoveryBanner(
                            glass = activeGlass,
                            icon = Icons.Outlined.WarningAmber,
                            title = bannerTitle,
                            body = bannerBody,
                            actionLabel = actionText,
                            onAction = {
                                shell.scope.launch {
                                    when {
                                        isVaultHide -> {
                                            val retryUris = shell.farGalleryTransferUseCase.retryableUrisForOperation(firstOp.id)
                                            if (retryUris.isNotEmpty()) {
                                                shell.requestHideInVault(retryUris)
                                            } else {
                                                shell.transferDetailsItems = withContext(Dispatchers.IO) {
                                                    shell.db.operationItems().forOperation(firstOp.id)
                                                }
                                                shell.transferDetailsHasSpec = false
                                                shell.transferDetailsOp = firstOp
                                            }
                                        }
                                        !isTransfer -> {
                                            shell.db.operations().dismiss(firstOp.id)
                                            shell.db.operationItems().clearForOperation(firstOp.id)
                                        }
                                        else -> {
                                            val resumedId = withContext(Dispatchers.IO) {
                                                FileTransferWorker.resumeOrRetry(shell.ctx, shell.db, firstOp.id, retryFailed = true)
                                            }
                                            if (resumedId != null) {
                                                shell.toast = shell.ctx.getString(R.string.transfer_resumed_toast)
                                            } else {
                                                shell.transferDetailsItems = withContext(Dispatchers.IO) {
                                                    shell.db.operationItems().forOperation(firstOp.id)
                                                }
                                                shell.transferDetailsHasSpec = false
                                                shell.transferDetailsOp = firstOp
                                            }
                                        }
                                    }
                                }
                            },
                            secondaryActionLabel = if (isTransfer || isVaultHide) stringResource(R.string.transfer_details) else null,
                            onSecondaryAction = if (isTransfer || isVaultHide) {
                                {
                                    shell.scope.launch {
                                        shell.transferDetailsItems = withContext(Dispatchers.IO) {
                                            shell.db.operationItems().forOperation(firstOp.id)
                                        }
                                        shell.transferDetailsHasSpec = if (isVaultHide) {
                                            shell.farGalleryTransferUseCase.retryableUrisForOperation(firstOp.id).isNotEmpty()
                                        } else {
                                            withContext(Dispatchers.IO) {
                                                TransferJobStore.get(shell.ctx, firstOp.id) != null
                                            }
                                        }
                                        shell.transferDetailsOp = firstOp
                                    }
                                }
                            } else null,
                            onDismiss = {
                                shell.scope.launch {
                                    shell.db.operations().dismiss(firstOp.id)
                                    shell.db.operationItems().clearForOperation(firstOp.id)
                                    TransferJobStore.remove(shell.ctx, firstOp.id)
                                }
                            },
                            modifier = Modifier.padding(horizontal = FarSpacing.screenPadding),
                        )
                    }

                    shell.toast?.let { t ->
                        GlassToast(activeGlass, t, stringResource(R.string.action_ok), onAction = { shell.toast = null })
                    }
                }
        }
    }
}

@Composable
private fun BatchSelectionBar(
    shell: FarShellCoordinator,
    pick: IncomingRoute.Pick?,
    selection: Set<Long>,
    selectionCount: Int,
    rowById: Map<Long, MediaRow>,
    favorites: Set<Long>,
    activeGlass: FarGlassState,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    Row(
        modifier
            .navigationBarsPadding()
            .padding(horizontal = FarSpacing.screenPadding, vertical = 12.dp)
            .glass(activeGlass, RoundedCornerShape(28.dp), GlassKind.Bar)
            .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(28.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$selectionCount",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        if (pick != null) {
            TextButton(
                onClick = {
                    shell.scope.launch {
                        val uris = shell.resolveAllSelectedMediaUris()
                        IntentResults.pick(shell.activity, uris.take(pick.maxItems))
                    }
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text("Return $selectionCount") }
        } else {
            TextButton(
                onClick = {
                    val allIds = shell.items.itemSnapshotList.items
                        .filterIsInstance<GalleryItem.Media>()
                        .map { it.id }
                        .toSet()
                    shell.gvm.setSelected(allIds)
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text(stringResource(R.string.batch_all)) }
            val allFav = selection.all { it in favorites }
            TextButton(
                onClick = {
                    shell.scope.launch {
                        val allIds = withContext(Dispatchers.IO) { shell.gvm.snapshotSelectedIds() }
                        shell.gvm.setFavorites(allIds, !allFav)
                        shell.toast = if (!allFav) "Added ${allIds.size} to Favorites" else "Removed from Favorites"
                    }
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text(stringResource(if (allFav) R.string.batch_unfav else R.string.batch_fav)) }
            TextButton(
                onClick = {
                    shell.scope.launch {
                        shell.albumPickerTargets = withContext(Dispatchers.IO) { shell.gvm.snapshotSelectedIds() }
                    }
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text(stringResource(R.string.batch_album)) }
            if (selectionCount == 2) {
                val pair = selection.toList()
                if (pair.all { rowById[it] != null }) {
                    TextButton(
                        onClick = {
                            shell.gvm.clearSelection()
                            shell.nav.navigate(CompareRoute(pair[0], pair[1]))
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_compare_button"),
                    ) { Text(stringResource(R.string.batch_compare)) }
                }
            }
            val selectedRows = selection.mapNotNull { rowById[it] }
            val selectedPhotos = selectedRows.filter { !it.isVideo }
            if (selectedPhotos.size >= 2) {
                TextButton(
                    onClick = { shell.creationTargets = selectedPhotos },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_create_button"),
                ) { Text(stringResource(R.string.batch_create)) }
            }
            if (selectedPhotos.isNotEmpty()) {
                TextButton(
                    onClick = {
                        if (selectionCount > selection.size) {
                            shell.scope.launch {
                                val allIds = withContext(Dispatchers.IO) { shell.gvm.snapshotSelectedIds() }
                                shell.batchResizeTargets = allIds.mapNotNull { rowById[it] }
                            }
                        } else {
                            shell.batchResizeTargets = selectedRows
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_resize_button"),
                ) { Text(stringResource(R.string.batch_resize)) }
                shell.copiedEditRecipe?.let { copied ->
                    TextButton(
                        onClick = {
                            val stripExif = shell.settingsProvider().stripLocationOnShare
                            if (selectionCount > selection.size) {
                                shell.scope.launch {
                                    val allIds = withContext(Dispatchers.IO) { shell.gvm.snapshotSelectedIds() }
                                    val photos = allIds.mapNotNull { rowById[it] }.filter { !it.isVideo }
                                    shell.runBatchApplyRecipe(photos, copied, stripExif)
                                }
                            } else {
                                shell.runBatchApplyRecipe(selectedPhotos, copied, stripExif)
                            }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_apply_recipe_button"),
                    ) { Text(stringResource(R.string.batch_apply_recipe)) }
                }
            }
            if (selectedRows.isNotEmpty()) {
                TextButton(
                    onClick = {
                        if (selectionCount > selection.size) {
                            shell.scope.launch {
                                val allIds = withContext(Dispatchers.IO) { shell.gvm.snapshotSelectedIds() }
                                shell.batchRenameTargets = allIds.mapNotNull { rowById[it] }
                            }
                        } else {
                            shell.batchRenameTargets = selectedRows
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_rename_button"),
                ) { Text(stringResource(R.string.batch_rename)) }
                TextButton(
                    onClick = {
                        if (selectionCount > selection.size) {
                            shell.scope.launch {
                                val allIds = withContext(Dispatchers.IO) { shell.gvm.snapshotSelectedIds() }
                                shell.batchDateShiftTargets = allIds.mapNotNull { rowById[it] }
                            }
                        } else {
                            shell.batchDateShiftTargets = selectedRows
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_shift_date_button"),
                ) { Text(stringResource(R.string.batch_shift_date)) }
            }
            TextButton(
                onClick = {
                    shell.scope.launch {
                        val rawUris = shell.resolveAllSelectedMediaUris()
                        if (rawUris.isNotEmpty()) {
                            shell.quickShareTargets = rawUris
                        }
                    }
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_share_button"),
            ) { Text(stringResource(R.string.action_share)) }
            TextButton(
                onClick = {
                    shell.scope.launch {
                        shell.requestHideInVault(shell.resolveAllSelectedMediaUris())
                    }
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_hide_in_vault_button"),
            ) { Text(stringResource(R.string.action_hide_in_vault)) }
            TextButton(
                onClick = {
                    shell.scope.launch {
                        shell.trash(shell.resolveAllSelectedMediaUris())
                    }
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
        }
    }
}
