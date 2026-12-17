package com.example.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.R
import com.example.core.common.FarResult
import com.example.core.database.AlbumEntity
import com.example.core.database.AlbumMediaRef
import com.example.core.database.FolderRuleEntity
import com.example.core.media.GalleryViewModel
import com.example.core.media.MediaFilter
import com.example.core.media.MediaKind
import com.example.core.media.MediaRow
import android.net.Uri
import com.example.core.media.PerceptualHashEngine
import com.example.core.media.SimilarScan
import com.example.core.media.SortKey
import com.example.feature.albums.AlbumUi
import com.example.feature.albums.MemoryUi
import com.example.feature.duplicates.BlurCandidate
import com.example.feature.duplicates.BlurDetector
import com.example.feature.duplicates.BlurScan
import com.example.feature.duplicates.BurstDetector
import com.example.feature.duplicates.DupGroup
import com.example.feature.duplicates.DupItem
import com.example.feature.duplicates.DupScan
import com.example.feature.duplicates.DuplicateFinder
import com.example.feature.duplicates.DuplicatesScreen
import com.example.feature.gallery.GalleryItem
import com.example.feature.gallery.GalleryScreen
import com.example.feature.settings.FarSettings
import com.example.feature.storage.TrashManagerScreen
import com.example.feature.viewer.CompareScreen
import com.example.feature.viewer.ViewerItem
import com.example.ui.feedback.FarErrorBoundary
import com.example.ui.glass.FarGlassState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Registers album, system collection, side-by-side comparison, duplicate cleanup,
 * and excluded/hidden folder destinations using type-safe Navigation routes.
 */
fun NavGraphBuilder.libraryNavGraph(
    shell: FarShellCoordinator,
    subGlass: FarGlassState,
    albumsProvider: () -> List<AlbumEntity>,
    albumRefsProvider: () -> List<AlbumMediaRef>,
    memoriesProvider: () -> List<MemoryUi>,
    libraryRowsProvider: () -> List<MediaRow>,
    rowByIdProvider: () -> Map<Long, MediaRow>,
    favoritesProvider: () -> Set<Long>,
    recentViewIdsProvider: () -> List<Long>,
    farCapturedIdsProvider: () -> Set<Long>,
    excludedFoldersProvider: () -> List<String>,
    folderRulesProvider: () -> List<FolderRuleEntity>,
    settingsProvider: () -> FarSettings = { FarSettings() },
) {
    composable<AlbumRoute> { entry ->
        val route = entry.toRoute<AlbumRoute>()
        val albumId = route.albumId
        val albums = albumsProvider()
        val albumRefs = albumRefsProvider()
        val rowById = rowByIdProvider()
        val favorites = favoritesProvider()

        val album = albums.firstOrNull { it.id == albumId }
        val ids = remember(albumRefs, albumId) {
            albumRefs.filter { it.albumId == albumId }.map { it.mediaId }.toSet()
        }

        FarErrorBoundary(
            faultCode = if (albumId <= 0L) "FG-INP-ALBUM" else null,
            onRecover = { shell.gvm.refreshAll() },
            onBack = { shell.nav.popBackStack() },
        ) {
            val subGvm: GalleryViewModel = viewModel(
                key = "album_$albumId",
                factory = GalleryViewModel.factory(
                    shell.ctx.contentResolver,
                    shell.db,
                    MediaFilter(onlyIds = ids, forceEmpty = ids.isEmpty()),
                ),
            )
            LaunchedEffect(ids) {
                subGvm.filter.value = MediaFilter(onlyIds = ids, forceEmpty = ids.isEmpty())
            }
            val subItems = subGvm.items.collectAsLazyPagingItems()
            val subSel by subGvm.selection.collectAsState()
            val subZoom by subGvm.zoom.collectAsState()
            val subSort by subGvm.sort.collectAsState()
            val subDesc by subGvm.descending.collectAsState()

            val albumPhotoRows = remember(ids, subSel, rowById) {
                val pool = if (subSel.isNotEmpty()) subSel else ids
                pool.mapNotNull { rowById[it] }.filter { !it.isVideo }
            }

            BackHandler { shell.nav.popBackStack() }
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                SubCollectionHeader(
                    title = album?.name ?: stringResource(R.string.albums_title),
                    subtitle = "${ids.size} items",
                    onBack = { shell.nav.popBackStack() },
                    actionLabel = if (albumPhotoRows.size >= 2) stringResource(R.string.batch_create) else null,
                    onAction = if (albumPhotoRows.size >= 2) {
                        { shell.creationTargets = albumPhotoRows }
                    } else null,
                    secondaryActionLabel = if (ids.isNotEmpty() && album != null) "Cover" else null,
                    onSecondaryAction = if (ids.isNotEmpty() && album != null) {
                        {
                            shell.coverPickerAlbum = AlbumUi(album.id, album.name, ids.size, null, album.pinned, album.createdAt)
                        }
                    } else null,
                )
                GalleryScreen(
                    items = subItems,
                    glass = subGlass,
                    zoom = subZoom,
                    onZoomChange = { subGvm.zoom.value = it },
                    selection = subSel,
                    onOpen = { m ->
                        val snap = subItems.itemSnapshotList.items.filterIsInstance<GalleryItem.Media>()
                        val mapped = snap.map { ViewerItem(it.id, it.uri, it.description, null, it.isVideo, it.id in favorites) }
                        shell.openViewer(mapped, snap.indexOfFirst { it.id == m.id }.coerceAtLeast(0))
                    },
                    onToggleSelect = { subGvm.toggleSelect(it.id) },
                    onRetry = { subItems.retry() },
                    onRequestAccess = { shell.launchMediaPermissions() },
                    showTopBar = false,
                    favoriteIds = favorites,
                    activeSort = subSort,
                    ascending = !subDesc,
                    onSortChange = { subGvm.setSort(it) },
                    onToggleSortDirection = { subGvm.toggleSortDirection() },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    composable<CollectionRoute> { entry ->
        val kind = entry.toRoute<CollectionRoute>().kind
        val favorites = favoritesProvider()
        val recentViewIds = recentViewIdsProvider()
        val farCapturedIds = farCapturedIdsProvider()
        val memories = memoriesProvider()

        FarErrorBoundary(
            faultCode = if (kind.isBlank()) "FG-INP-COL" else null,
            onRecover = {
                shell.gvm.refreshAll()
                shell.trashedRefreshNonce++
            },
            onBack = { shell.nav.popBackStack() },
        ) {
            if (kind == "trash") {
                var trashedRows by remember { mutableStateOf<List<MediaRow>>(emptyList()) }
                var trashLoading by remember { mutableStateOf(true) }
                LaunchedEffect(shell.trashedRefreshNonce) {
                    trashLoading = true
                    val res = shell.repo.queryAll(MediaFilter(trashedOnly = true), SortKey.Modified, descending = true)
                    trashedRows = (res as? FarResult.Ok)?.value ?: emptyList()
                    trashLoading = false
                }
                TrashManagerScreen(
                    rows = trashedRows,
                    loading = trashLoading,
                    onOpen = { row -> shell.openViewerForRow(row) },
                    onRestore = { uris -> shell.restore(uris) },
                    onPermanentDelete = { uris -> shell.permanentDelete(uris) },
                    onBack = { shell.nav.popBackStack() },
                )
            } else {
                val mem = if (kind.startsWith("memory_")) memories.firstOrNull { it.id == kind.removePrefix("memory_") } else null
                val folderPath = if (kind.startsWith("folder_")) {
                    Uri.decode(kind.removePrefix("folder_")).trimEnd('/').takeIf { it.isNotBlank() }
                } else null
                val colFilter = when {
                    kind == "favorites" -> MediaFilter(onlyIds = favorites, forceEmpty = favorites.isEmpty())
                    kind == "recent" -> MediaFilter(onlyIds = recentViewIds.toSet(), forceEmpty = recentViewIds.isEmpty())
                    kind == "videos" -> MediaFilter(kind = MediaKind.Videos)
                    kind == "screenshots" -> MediaFilter(pathContains = "Screenshots")
                    kind == "camera" -> MediaFilter(pathContains = "DCIM/Camera", pathOrIds = farCapturedIds)
                    folderPath != null -> MediaFilter(pathContains = "$folderPath/")
                    mem != null -> MediaFilter(onlyIds = mem.mediaIds, forceEmpty = mem.mediaIds.isEmpty())
                    else -> MediaFilter()
                }
                val subGvm: GalleryViewModel = viewModel(
                    key = "col_$kind",
                    factory = GalleryViewModel.factory(shell.ctx.contentResolver, shell.db, colFilter),
                )
                LaunchedEffect(colFilter) { subGvm.filter.value = colFilter }
                val subItems = subGvm.items.collectAsLazyPagingItems()
                val subSel by subGvm.selection.collectAsState()
                val subZoom by subGvm.zoom.collectAsState()
                val subSort by subGvm.sort.collectAsState()
                val subDesc by subGvm.descending.collectAsState()
                val title = when {
                    kind == "favorites" -> stringResource(R.string.collection_favorites)
                    kind == "recent" -> stringResource(R.string.collection_recent)
                    kind == "videos" -> stringResource(R.string.collection_videos)
                    kind == "screenshots" -> stringResource(R.string.collection_screenshots)
                    kind == "camera" -> stringResource(R.string.collection_camera)
                    folderPath != null -> folderPath.substringAfterLast('/').ifBlank { folderPath }
                    else -> mem?.title ?: stringResource(R.string.collections_title)
                }

                BackHandler { shell.nav.popBackStack() }
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    SubCollectionHeader(
                        title = title,
                        subtitle = mem?.subtitle,
                        onBack = { shell.nav.popBackStack() },
                    )
                    GalleryScreen(
                        items = subItems,
                        glass = subGlass,
                        zoom = subZoom,
                        onZoomChange = { subGvm.zoom.value = it },
                        selection = subSel,
                        onOpen = { m ->
                            val snap = subItems.itemSnapshotList.items.filterIsInstance<GalleryItem.Media>()
                            val mapped = snap.map { ViewerItem(it.id, it.uri, it.description, null, it.isVideo, it.id in favorites) }
                            shell.openViewer(mapped, snap.indexOfFirst { it.id == m.id }.coerceAtLeast(0))
                        },
                        onToggleSelect = { subGvm.toggleSelect(it.id) },
                        onRetry = { subItems.retry() },
                        onRequestAccess = { shell.launchMediaPermissions() },
                        showTopBar = false,
                        favoriteIds = favorites,
                        activeSort = subSort,
                        ascending = !subDesc,
                        onSortChange = { subGvm.setSort(it) },
                        onToggleSortDirection = { subGvm.toggleSortDirection() },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    composable<CompareRoute> { entry ->
        val route = entry.toRoute<CompareRoute>()
        val rowById = rowByIdProvider()

        FarErrorBoundary(
            faultCode = if (route.leftId <= 0L || route.rightId <= 0L) "FG-INP-CMP" else null,
            onRecover = { shell.gvm.refreshAll() },
            onBack = { shell.nav.popBackStack() },
        ) {
            CompareScreen(
                left = rowById[route.leftId],
                right = rowById[route.rightId],
                glass = subGlass,
                onTrash = { row ->
                    shell.trash(listOf(row.uri))
                    shell.nav.popBackStack()
                },
                onBack = { shell.nav.popBackStack() },
            )
        }
    }

    composable<DuplicatesRoute> {
        BackHandler { shell.nav.popBackStack() }
        val libraryRows = libraryRowsProvider()
        val favorites = favoritesProvider()
        val albumRefs = albumRefsProvider()

        FarErrorBoundary(
            faultCode = null,
            onRecover = { shell.gvm.refreshAll() },
            onBack = { shell.nav.popBackStack() },
        ) {
            var scanning by remember { mutableStateOf<DupScan.Progress?>(DupScan.Progress(0, 0)) }
            var groups by remember { mutableStateOf<List<DupGroup>>(emptyList()) }
            var similarScanRequested by remember { mutableStateOf(false) }
            var similarScanning by remember { mutableStateOf<SimilarScan.Progress?>(null) }
            var hashedSimilarPool by remember { mutableStateOf<List<Pair<DupItem, Long>>>(emptyList()) }
            var blurScanRequested by remember { mutableStateOf(false) }
            var blurScanning by remember { mutableStateOf<BlurScan.Progress?>(null) }
            var blurryItems by remember { mutableStateOf<List<BlurCandidate>>(emptyList()) }
            val inAlbumIds = remember(albumRefs) { albumRefs.map { it.mediaId }.toSet() }
            val burstGroups = remember(libraryRows, favorites, inAlbumIds) {
                BurstDetector.findBursts(libraryRows, favorites, inAlbumIds)
            }

            LaunchedEffect(libraryRows, favorites, inAlbumIds) {
                DuplicateFinder(shell.ctx.contentResolver, shell.db).scan(libraryRows, favorites, inAlbumIds).collect { ev ->
                    when (ev) {
                        is DupScan.Progress -> scanning = ev
                        is DupScan.Done -> {
                            scanning = null
                            groups = ev.groups
                        }
                    }
                }
            }

            LaunchedEffect(similarScanRequested, libraryRows, favorites, inAlbumIds) {
                if (similarScanRequested) {
                    PerceptualHashEngine.scanAndHash(
                        resolver = shell.ctx.contentResolver,
                        db = shell.db,
                        rows = libraryRows,
                        favorites = favorites,
                        inAlbums = inAlbumIds,
                    ).collect { ev ->
                        when (ev) {
                            is SimilarScan.Progress -> similarScanning = ev
                            is SimilarScan.Done -> {
                                similarScanning = null
                                hashedSimilarPool = ev.hashedPhotos
                            }
                        }
                    }
                }
            }

            LaunchedEffect(blurScanRequested, libraryRows, favorites, inAlbumIds) {
                if (blurScanRequested) {
                    BlurDetector.scanPhotos(shell.ctx.contentResolver, libraryRows, favorites, inAlbumIds, ctx = shell.ctx).collect { ev ->
                        when (ev) {
                            is BlurScan.Progress -> blurScanning = ev
                            is BlurScan.Done -> {
                                blurScanning = null
                                blurryItems = ev.blurry
                            }
                        }
                    }
                }
            }

            DuplicatesScreen(
                scanning = scanning,
                groups = groups,
                onBack = { shell.nav.popBackStack() },
                onTrash = { shell.trash(it) },
                blurScanning = blurScanning,
                blurryItems = blurryItems,
                burstGroups = burstGroups,
                similarScanning = similarScanning,
                hashedSimilarPool = hashedSimilarPool,
                onStartSimilarScan = { similarScanRequested = true },
                onStartBlurScan = { blurScanRequested = true },
                onPreview = { row -> shell.openViewerForRow(row) },
            )
        }
    }

    composable<ExcludedFoldersRoute> {
        val libraryRows = libraryRowsProvider()
        val excludedFolders = excludedFoldersProvider()
        val folderRules = folderRulesProvider()

        FarErrorBoundary(
            faultCode = null,
            onRecover = { shell.gvm.refreshAll() },
            onBack = { shell.nav.popBackStack() },
        ) {
            val folders by produceState<List<String>>(initialValue = emptyList(), libraryRows) {
                value = withContext(Dispatchers.Default) {
                    libraryRows.mapNotNull { it.relativePath?.trimEnd('/') }.distinct().sorted()
                }
            }
            ExcludedFoldersScreen(
                allFolders = folders,
                excluded = excludedFolders.toSet(),
                rules = folderRules,
                requireLockAuth = settingsProvider().appLockEnabled,
                onUpdateRule = { path, hidden, timeline, ocr ->
                    shell.gvm.updateFolderRule(path, hidden, timeline, ocr)
                },
                onToggleExclude = { path, ex ->
                    if (ex) shell.gvm.excludeFolder(path) else shell.gvm.includeFolder(path)
                },
                onBack = { shell.nav.popBackStack() },
            )
        }
    }
}
