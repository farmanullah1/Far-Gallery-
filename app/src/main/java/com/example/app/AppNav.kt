package com.example.app

import android.app.Activity
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.Access
import com.example.AppViewModel
import com.example.R
import com.example.core.common.AppLockAuthenticator
import com.example.core.common.AppLockGateOverlay
import com.example.core.common.AppLockStateHolder
import com.example.core.common.ErrorStatus
import com.example.core.common.FarCacheManager
import com.example.core.common.LocalDiagnostics
import com.example.core.common.SyncWindowSecureFlag
import com.example.core.common.userTitle
import com.example.core.database.DbRecoveryEngine
import com.example.core.database.DbRecoveryPhase
import com.example.core.database.DbRecoveryStateBus
import com.example.core.database.ErrorLogRepository
import com.example.core.database.FarDatabase
import com.example.core.integration.fargallery.FarGalleryIntegrationContract
import com.example.core.integration.fargallery.FarGalleryTransferUseCase
import com.example.core.integration.simservice.SimServiceGatewayImpl
import com.example.core.media.GalleryViewModel
import com.example.core.media.MediaFilter
import com.example.core.media.MediaKind
import com.example.core.media.MediaOrientation
import com.example.core.media.MediaRepository
import com.example.core.media.MediaRow
import com.example.core.media.MediaScanner
import com.example.core.media.OcrIndexWorker
import com.example.core.media.OcrIndexer
import com.example.core.media.OcrScheduler
import com.example.core.media.QuickSharePreset
import com.example.core.storage.FileTransferWorker
import com.example.core.storage.TransferJobStore
import com.example.feature.albums.AlbumUi
import com.example.feature.albums.DateRangeFilter
import com.example.feature.albums.DeviceFolderUi
import com.example.feature.albums.MemoryRules
import com.example.feature.albums.MemoryUi
import com.example.feature.albums.SearchQueryParser
import com.example.feature.albums.SearchScope
import com.example.feature.albums.SizeFilter
import com.example.feature.connections.VaultHideConfirmDialog
import com.example.feature.connections.VaultUnavailableDialog
import com.example.feature.editor.CreationStudioDialog
import com.example.feature.onboarding.OnboardingScreen
import com.example.feature.recovery.DbRecoveryHostScreen
import com.example.feature.settings.VideoPositionStore
import com.example.feature.video.TrimPanel
import com.example.feature.viewer.ViewerItem
import com.example.ui.glass.rememberGlass
import com.example.ui.nav.FarTab
import com.example.ui.nav.PhotosSubTab
import com.example.ui.theme.FarPalette
import com.example.ui.theme.FarSpacing
import com.example.ui.theme.FarTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

@Composable
private fun StartupLoadingSurface() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(FarSpacing.screenPadding)
            .testTag("startup_loading_surface"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Text(
                text = stringResource(R.string.startup_preparing_library),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FarApp(vm: AppViewModel, activity: Activity, startOnFiles: Boolean) {
    val settings by vm.settings.collectAsState()
    val s = settings
    if (s == null) {
        FarTheme { StartupLoadingSurface() }
        return
    }

    val access by vm.access.collectAsState()
    val safeMode by vm.safeMode.collectAsState()
    val dbRecoveryPhase by DbRecoveryStateBus.phase.collectAsState()
    val route by vm.route.collectAsState()
    val incoming by vm.incoming.collectAsState()
    val appLocked by AppLockStateHolder.locked.collectAsState()
    val lockAuthMessage by AppLockStateHolder.authMessage.collectAsState()
    val lockNoCredential by AppLockStateHolder.noCredential.collectAsState()

    LaunchedEffect(s.appLockEnabled) {
        AppLockStateHolder.syncSettingsLoaded(s.appLockEnabled)
    }
    SyncWindowSecureFlag(
        activity = activity,
        secure = s.appLockEnabled && (appLocked || s.lockHideRecents),
    )

    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current

    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.refreshAccess() }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }

    LaunchedEffect(s.diskCacheMb) {
        withContext(Dispatchers.IO) {
            FarCacheManager.applyDiskCacheSize(ctx, s.diskCacheMb)
        }
    }

    FarTheme(
        mode = s.theme,
        accent = FarPalette.curated.getOrElse(s.accentIndex) { FarPalette.Slate },
        useDynamicColor = s.dynamicColor,
        reduceMotion = s.reduceMotion,
        reduceTransparency = s.reduceTransparency,
        hapticsEnabled = s.haptics,
    ) {
        val nav = rememberNavController()
        val libraryGridState = rememberLazyGridState()
        val searchGridState = rememberLazyGridState()
        val photosGlass = rememberGlass()
        val albumsGlass = rememberGlass()
        val searchGlass = rememberGlass()
        val filesGlass = rememberGlass()
        val subGlass = rememberGlass()
        val scope = rememberCoroutineScope()

        val dbState by produceState<FarDatabase?>(initialValue = null, ctx) {
            value = withContext(Dispatchers.IO) { FarDatabase.get(ctx) }
        }
        val db = dbState
        if (db == null) {
            StartupLoadingSurface()
            return@FarTheme
        }

        val repo = remember { MediaRepository(ctx.contentResolver) }
        val ocrIndexer = remember { OcrIndexer(ctx) }
        val videoPosStore = remember { VideoPositionStore(ctx) }
        val gvm: GalleryViewModel = viewModel(factory = GalleryViewModel.factory(ctx.contentResolver, db))
        val items = gvm.items.collectAsLazyPagingItems()
        val simGateway = remember(ctx) { SimServiceGatewayImpl(ctx) }
        val farGalleryTransferUseCase = remember(ctx, db, simGateway) {
            FarGalleryTransferUseCase(ctx = ctx, db = db, gateway = simGateway)
        }

        DisposableEffect(owner, gvm, items) {
            val o = LifecycleEventObserver { _, e ->
                if (e == Lifecycle.Event.ON_RESUME && MediaScanner.consumePendingRefresh()) {
                    gvm.refreshAll()
                    items.refresh()
                }
            }
            owner.lifecycle.addObserver(o)
            onDispose { owner.lifecycle.removeObserver(o) }
        }

        val favorites by gvm.favoriteIds.collectAsState()
        val albums by gvm.albums.collectAsState()
        val albumRefs by gvm.albumRefs.collectAsState()
        val libraryRows by gvm.libraryRows.collectAsState()
        val recentSearches by gvm.recentSearches.collectAsState()
        val ocrCount by gvm.ocrCount.collectAsState()
        val excludedFolders by gvm.excludedFolders.collectAsState()
        val allTags by gvm.allTags.collectAsState()
        val savedSearches by gvm.savedSearches.collectAsState()
        val recentViewIds by gvm.recentViewIds.collectAsState()
        val folderRules by gvm.folderRules.collectAsState()
        val quarantineItems by gvm.quarantineItems.collectAsState()
        val farCapturedIds by gvm.farCapturedIds.collectAsState()

        val rowById by produceState<Map<Long, MediaRow>>(initialValue = emptyMap(), libraryRows) {
            value = withContext(Dispatchers.Default) { libraryRows.associateBy { it.id } }
        }

        val shell = rememberFarShellCoordinator(
            ctx = ctx,
            activity = activity,
            vm = vm,
            db = db,
            repo = repo,
            gvm = gvm,
            items = items,
            nav = nav,
            scope = scope,
            simGateway = simGateway,
            farGalleryTransferUseCase = farGalleryTransferUseCase,
            settingsProvider = { s },
            libraryRowsProvider = { libraryRows },
            rowByIdProvider = { rowById },
            favoritesProvider = { favorites },
            startOnFiles = startOnFiles,
        )

        val interruptedOps by remember(db) {
            db.operations().interrupted().catch { emit(emptyList()) }
        }.collectAsState(initial = emptyList())
        val recentOps by remember(db) {
            db.operations().recent().catch { emit(emptyList()) }
        }.collectAsState(initial = emptyList())
        val latestVaultOp by remember(db) {
            db.operations().latestOfType(FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE).catch { emit(null) }
        }.collectAsState(initial = null)
        val errorLogRepo = remember(ctx, db) { ErrorLogRepository(ctx.applicationContext, db.errorLogs()) }
        val errorLogs by remember(errorLogRepo) {
            errorLogRepo.logs.catch { emit(emptyList()) }
        }.collectAsState(initial = emptyList())
        val openErrorLogCount = remember(errorLogs) { errorLogs.count { it.status != ErrorStatus.Resolved } }
        val openErrorLogCrashCount = remember(errorLogs) { errorLogs.count { it.isFatal && it.status != ErrorStatus.Resolved } }

        LaunchedEffect(errorLogRepo) {
            withContext(Dispatchers.IO) { errorLogRepo.flushSpool() }
        }

        val currentBackStack by nav.currentBackStackEntryAsState()
        LaunchedEffect(currentBackStack?.destination?.route) {
            val destRoute = currentBackStack?.destination?.route ?: return@LaunchedEffect
            withContext(Dispatchers.IO) { LocalDiagnostics.recordBreadcrumb(ctx, destRoute, "navigate") }
        }

        LaunchedEffect(ctx) {
            val pendingReport = withContext(Dispatchers.IO) { DbRecoveryEngine.loadUnacknowledgedReport(ctx) }
            if (pendingReport != null && DbRecoveryStateBus.phase.value is DbRecoveryPhase.Idle) {
                DbRecoveryStateBus.publish(DbRecoveryPhase.Completed(pendingReport))
            }
        }

        LaunchedEffect(access, safeMode) {
            if (access != Access.None && !safeMode) {
                withContext(Dispatchers.IO) {
                    MediaScanner.syncIncremental(ctx, db)
                    LibraryStatsBridge.refreshFromSystem(ctx)
                }
            }
        }

        LaunchedEffect(access, safeMode, s.ocrEnabled) {
            if (access != Access.None && !safeMode && s.ocrEnabled) {
                OcrScheduler.enqueue(ctx, immediate = false)
            } else {
                OcrScheduler.cancel(ctx)
                shell.ocrPercent = null
            }
        }

        LaunchedEffect(ctx) {
            runCatching {
                WorkManager.getInstance(ctx.applicationContext)
                    .getWorkInfosForUniqueWorkFlow(OcrIndexWorker.WORK_NAME)
                    .collect { infos ->
                        val active = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
                        shell.ocrPercent = if (active != null) {
                            val done = active.progress.getInt("done", 0)
                            val total = active.progress.getInt("total", 0)
                            if (total > 0) ((done * 100f) / total).toInt().coerceIn(0, 99) else 0
                        } else null
                    }
            }
        }

        LaunchedEffect(libraryRows, favorites) {
            withContext(Dispatchers.IO) { LibraryStatsBridge.syncFromRows(ctx, libraryRows, favorites.size) }
        }

        val pick = route as? IncomingRoute.Pick

        LaunchedEffect(route, incoming) {
            when (val r = route) {
                IncomingRoute.None, is IncomingRoute.Pick -> Unit
                IncomingRoute.ShortcutCamera -> {
                    vm.consumeRoute()
                    shell.tab = FarTab.Camera
                }
                IncomingRoute.ShortcutFavorites -> {
                    vm.consumeRoute()
                    nav.navigate(CollectionRoute("favorites"))
                }
                IncomingRoute.ShortcutSearch -> {
                    vm.consumeRoute()
                    shell.tab = FarTab.Photos
                    shell.photosSubTab = PhotosSubTab.Search
                }
                is IncomingRoute.OpenFolder -> {
                    vm.consumeRoute()
                    shell.tab = FarTab.Files
                }
                is IncomingRoute.Edit -> {
                    vm.consumeRoute()
                    nav.navigate(EditorRoute(uri = r.uri.toString()))
                }
                is IncomingRoute.ViewOrReceive -> {
                    val res = incoming ?: return@LaunchedEffect
                    if (res.accepted.isNotEmpty()) {
                        val mapped = res.accepted.mapIndexed { idx, item ->
                            val isVid = (item.sniffedMime ?: item.declaredMime).orEmpty().startsWith("video/")
                            ViewerItem(
                                id = -(idx + 100L),
                                uri = item.uri.toString(),
                                title = item.displayName ?: "Shared media",
                                subtitle = if (item.mimeMismatch) "File extension differs from contents" else null,
                                isVideo = isVid,
                                isFavorite = false,
                            )
                        }
                        if (r.shared && res.accepted.size == 1) {
                            shell.toast = "Opened shared item. Tap Share or save a copy."
                        }
                        shell.openViewer(mapped, 0)
                    } else if (res.rejected.isNotEmpty()) {
                        shell.toast = res.rejected.first().second.userTitle()
                    }
                    vm.consumeRoute()
                }
                is IncomingRoute.Capture -> Unit
            }
        }

        LaunchedEffect(
            shell.tab,
            shell.photosSubTab,
            shell.libraryKind,
            shell.searchQuery,
            shell.searchScope,
            shell.dateRange,
            shell.sizeFilter,
            shell.searchOrientation,
            shell.selectedSearchTag,
            shell.favoritesFilter,
            favorites,
            farCapturedIds,
            libraryRows,
            pick,
        ) {
            when {
                shell.tab == FarTab.Photos && shell.photosSubTab == PhotosSubTab.Search -> {
                    val parsed = SearchQueryParser.parse(shell.searchQuery)
                    val effectiveScope = if (shell.searchScope != SearchScope.All) shell.searchScope else (parsed.inferredScope ?: SearchScope.All)
                    val effectiveDateRange = if (shell.dateRange != DateRangeFilter.Any) shell.dateRange else (parsed.inferredDateRange ?: DateRangeFilter.Any)
                    val effectiveSizeFilter = if (shell.sizeFilter != SizeFilter.Any) shell.sizeFilter else (parsed.inferredSizeFilter ?: SizeFilter.Any)
                    val effectiveOrientation = shell.searchOrientation ?: parsed.inferredOrientation

                    val (finalIds, hasTextOrTagCriteria) = withContext(Dispatchers.IO) {
                        val termSets: List<Set<Long>> = parsed.textTerms.map { term ->
                            val nameMatches = if (db.mediaAssets().count() > 0) db.mediaAssets().searchIdsByNameOrPath(term)
                            else libraryRows.filter { it.name.contains(term, ignoreCase = true) }.map { it.id }
                            val tagMatches = db.tags().findMediaIdsByTagQuery(term)
                            val ocrMatches = if (s.ocrEnabled) db.ocr().searchIds(term) else emptyList()
                            (nameMatches + tagMatches + ocrMatches).toSet()
                        }
                        val matchedTextIds: Set<Long>? = termSets.reduceOrNull { acc, next -> acc.intersect(next) }
                        val inlineTagSets: List<Set<Long>> = parsed.tags.map { tg -> db.tags().findMediaIdsByTagQuery(tg).toSet() }
                        val inlineTagIds: Set<Long>? = inlineTagSets.reduceOrNull { acc, next -> acc.intersect(next) }
                        val exactTagIds: Set<Long>? = shell.selectedSearchTag?.let { gvm.findMediaIdsForTag(it) }
                        val favIntersection = if (effectiveScope == SearchScope.Favorites) favorites else null
                        val editedIntersection = if (parsed.editedOnly) db.editRecipes().allSnapshot().map { it.mediaId }.toSet() else null
                        val cameraIntersection = if (parsed.farCapturedOnly) (farCapturedIds + libraryRows.filter { it.relativePath?.contains("DCIM/Camera", ignoreCase = true) == true }.map { it.id }).toSet() else null
                        val computedIds = listOfNotNull(matchedTextIds, inlineTagIds, exactTagIds, favIntersection, editedIntersection, cameraIntersection)
                            .reduceOrNull { acc, next -> acc.intersect(next) }
                        val hasCriteria = parsed.textTerms.isNotEmpty() || parsed.tags.isNotEmpty() || shell.selectedSearchTag != null || parsed.editedOnly || parsed.farCapturedOnly
                        computedIds to hasCriteria
                    }

                    val now = System.currentTimeMillis()
                    val zone = ZoneId.systemDefault()
                    val startOfYearMs = LocalDate.now().withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    val (minDateMs, maxDateMs) = when {
                        effectiveDateRange != DateRangeFilter.Any -> when (effectiveDateRange) {
                            DateRangeFilter.Any -> null to null
                            DateRangeFilter.Last7Days -> (now - 7L * 86_400_000L) to null
                            DateRangeFilter.Last30Days -> (now - 30L * 86_400_000L) to null
                            DateRangeFilter.ThisYear -> startOfYearMs to null
                            DateRangeFilter.Older -> null to (startOfYearMs - 1L)
                        }
                        parsed.yearFilter != null -> {
                            val yStart = LocalDate.of(parsed.yearFilter, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
                            val yEnd = LocalDate.of(parsed.yearFilter + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
                            yStart to yEnd
                        }
                        else -> null to null
                    }
                    val pickForcedKind = when (pick?.mediaKindHint()) {
                        "image" -> MediaKind.Photos
                        "video" -> MediaKind.Videos
                        else -> null
                    }
                    gvm.filter.value = MediaFilter(
                        kind = pickForcedKind ?: when (effectiveScope) {
                            SearchScope.Photos -> MediaKind.Photos
                            SearchScope.Videos -> MediaKind.Videos
                            else -> MediaKind.All
                        },
                        pathContains = if (effectiveScope == SearchScope.Screenshots) "Screenshots" else null,
                        minSizeBytes = effectiveSizeFilter.minBytes,
                        minDateMs = minDateMs,
                        maxDateMs = maxDateMs,
                        onlyIds = finalIds,
                        orientation = effectiveOrientation,
                        forceEmpty = (hasTextOrTagCriteria && (finalIds == null || finalIds.isEmpty())) ||
                            (effectiveScope == SearchScope.Favorites && favorites.isEmpty()),
                    )
                }
                shell.tab == FarTab.Photos && shell.photosSubTab == PhotosSubTab.Library -> {
                    val pickForcedKind = when (pick?.mediaKindHint()) {
                        "image" -> MediaKind.Photos
                        "video" -> MediaKind.Videos
                        else -> null
                    }
                    gvm.filter.value = MediaFilter(
                        kind = pickForcedKind ?: shell.libraryKind,
                        onlyIds = if (shell.favoritesFilter) favorites else null,
                        forceEmpty = shell.favoritesFilter && favorites.isEmpty(),
                    )
                }
                else -> Unit
            }
        }

        val albumUis by produceState<List<AlbumUi>>(initialValue = emptyList(), albums, albumRefs, rowById) {
            value = withContext(Dispatchers.Default) {
                val refsByAlbum = albumRefs.groupBy({ it.albumId }, { it.mediaId })
                albums.map { a ->
                    val mediaIds = refsByAlbum[a.id].orEmpty()
                    val coverRow = a.coverMediaId?.let { rowById[it] } ?: mediaIds.firstNotNullOfOrNull { rowById[it] }
                    AlbumUi(
                        id = a.id,
                        name = a.name,
                        count = mediaIds.size,
                        coverUri = coverRow?.uri?.toString(),
                        pinned = a.pinned,
                        createdAt = a.createdAt,
                    )
                }
            }
        }

        val memories by produceState<List<MemoryUi>>(initialValue = emptyList(), libraryRows, rowById, s.memoriesEnabled) {
            value = withContext(Dispatchers.Default) {
                if (!s.memoriesEnabled || libraryRows.isEmpty()) emptyList()
                else {
                    val onThisDay = MemoryRules.onThisDay(libraryRows.map { it.id to it.takenMs })
                    val dayMemories = onThisDay.entries.sortedByDescending { it.key }.map { (year, ids) ->
                        MemoryUi(
                            id = "year_$year",
                            title = "On this day ($year)",
                            subtitle = "${ids.size} moments",
                            coverUri = ids.firstNotNullOfOrNull { rowById[it]?.uri?.toString() },
                            mediaIds = ids.toSet(),
                        )
                    }
                    if (dayMemories.isNotEmpty()) dayMemories
                    else {
                        val recent = libraryRows.take(12)
                        if (recent.size >= 3) listOf(
                            MemoryUi(
                                id = "recent_highlights",
                                title = "Recent highlights",
                                subtitle = "${recent.size} latest photos & videos",
                                coverUri = recent.firstOrNull()?.uri?.toString(),
                                mediaIds = recent.map { it.id }.toSet(),
                            )
                        ) else emptyList()
                    }
                }
            }
        }

        val deviceFolders by produceState<List<DeviceFolderUi>>(initialValue = emptyList(), libraryRows) {
            value = withContext(Dispatchers.Default) {
                libraryRows
                    .filter { !it.relativePath.isNullOrBlank() }
                    .groupBy { it.relativePath!!.trimEnd('/') }
                    .map { (path, groupRows) ->
                        DeviceFolderUi(
                            relativePath = path,
                            displayName = path.substringAfterLast('/').ifBlank { path },
                            count = groupRows.size,
                            coverUri = groupRows.firstOrNull()?.uri?.toString(),
                        )
                    }
                    .sortedByDescending { it.count }
                    .take(40)
            }
        }

        val opsNeedingAttention = remember(interruptedOps, recentOps) {
            val transferFailures = recentOps.filter { op ->
                (op.type == FileTransferWorker.TYPE_COPY ||
                    op.type == FileTransferWorker.TYPE_MOVE ||
                    op.type == FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE) &&
                    (op.status == FileTransferWorker.STATUS_OP_PARTIAL || op.status == FileTransferWorker.STATUS_OP_FAILED)
            }
            (interruptedOps + transferFailures)
                .distinctBy { it.id }
                .sortedByDescending { it.updatedAt }
        }

        Box(Modifier.fillMaxSize()) {
            NavHost(nav, startDestination = if (s.onboardingDone || pick != null) MainRoute else OnboardingRoute) {
                composable<OnboardingRoute> {
                    OnboardingScreen(
                        onFullAccess = {
                            shell.launchMediaPermissions()
                            vm.update { it.copy(onboardingDone = true) }
                            nav.navigate(MainRoute) { popUpTo<OnboardingRoute> { inclusive = true } }
                        },
                        onSelectedOnly = {
                            if (Build.VERSION.SDK_INT >= 34) {
                                shell.launchMediaPermissions()
                            } else {
                                shell.launchSelectedOnlyPicker()
                            }
                            vm.update { it.copy(onboardingDone = true) }
                            nav.navigate(MainRoute) { popUpTo<OnboardingRoute> { inclusive = true } }
                        },
                        onSkip = {
                            vm.update { it.copy(onboardingDone = true) }
                            nav.navigate(MainRoute) { popUpTo<OnboardingRoute> { inclusive = true } }
                        },
                    )
                }

                composable<MainRoute> {
                    MainShellContent(
                        shell = shell,
                        s = s,
                        access = access,
                        pick = pick,
                        photosGlass = photosGlass,
                        albumsGlass = albumsGlass,
                        searchGlass = searchGlass,
                        filesGlass = filesGlass,
                        subGlass = subGlass,
                        libraryGridState = libraryGridState,
                        searchGridState = searchGridState,
                        albumUis = albumUis,
                        deviceFolders = deviceFolders,
                        memories = memories,
                        rowById = rowById,
                        favorites = favorites,
                        recentSearches = recentSearches,
                        allTags = allTags,
                        savedSearches = savedSearches,
                        ocrCount = ocrCount,
                        opsNeedingAttention = opsNeedingAttention,
                        serializeSavedSearch = {
                            serializeSavedSearch(
                                query = shell.searchQuery,
                                scope = shell.searchScope,
                                dateRange = shell.dateRange,
                                sizeFilter = shell.sizeFilter,
                                tag = shell.selectedSearchTag,
                                orientation = shell.searchOrientation,
                            )
                        },
                        onApplySavedSearch = { saved ->
                            applySavedSearch(saved.queryJson) { q, sc, dr, sf, tg, ori ->
                                shell.searchQuery = q
                                shell.searchScope = sc
                                shell.dateRange = dr
                                shell.sizeFilter = sf
                                shell.selectedSearchTag = tg
                                shell.searchOrientation = ori
                            }
                        },
                    )
                }

                libraryNavGraph(
                    shell = shell,
                    subGlass = subGlass,
                    albumsProvider = { albums },
                    albumRefsProvider = { albumRefs },
                    memoriesProvider = { memories },
                    libraryRowsProvider = { libraryRows },
                    rowByIdProvider = { rowById },
                    favoritesProvider = { favorites },
                    recentViewIdsProvider = { recentViewIds },
                    farCapturedIdsProvider = { farCapturedIds },
                    excludedFoldersProvider = { excludedFolders },
                    folderRulesProvider = { folderRules },
                    settingsProvider = { s },
                )

                studioNavGraph(
                    shell = shell,
                    subGlass = subGlass,
                    ocrIndexer = ocrIndexer,
                    videoPosStore = videoPosStore,
                    settingsProvider = { s },
                    appLockedProvider = { appLocked },
                    rowByIdProvider = { rowById },
                    favoritesProvider = { favorites },
                )

                utilityNavGraph(
                    shell = shell,
                    errorLogRepo = errorLogRepo,
                    videoPosStore = videoPosStore,
                    settingsProvider = { s },
                    safeModeProvider = { safeMode },
                    ocrCountProvider = { ocrCount },
                    quarantineProvider = { quarantineItems },
                    recentOpsProvider = { recentOps },
                    latestVaultOpProvider = { latestVaultOp },
                    errorLogsProvider = { errorLogs },
                    openErrorLogCountProvider = { openErrorLogCount },
                    openErrorLogCrashCountProvider = { openErrorLogCrashCount },
                    libraryRowsProvider = { libraryRows },
                )
            }

            shell.albumPickerTargets?.let { targetIds ->
                AlbumPickerDialog(
                    albums = albums,
                    onPickAlbum = { a ->
                        gvm.addMediaToAlbum(a.id, targetIds)
                        gvm.clearSelection()
                        shell.albumPickerTargets = null
                        shell.toast = "Added ${targetIds.size} item(s) to ${a.name}"
                    },
                    onCreateAlbum = { name -> gvm.createAlbum(name) },
                    onDismiss = { shell.albumPickerTargets = null },
                )
            }

            shell.coverPickerAlbum?.let { album ->
                val candidates = remember(albumRefs, rowById, album.id) {
                    albumRefs.filter { it.albumId == album.id }.mapNotNull { rowById[it.mediaId] }
                }
                AlbumCoverPickerDialog(
                    albumName = album.name,
                    candidates = candidates,
                    onPickCover = { mediaId ->
                        gvm.setAlbumCover(album.id, mediaId)
                        shell.toast = if (mediaId == null) "Reset cover to auto" else "Album cover updated"
                    },
                    onDismiss = { shell.coverPickerAlbum = null },
                )
            }

            shell.trimTarget?.let { (uri, durMs) ->
                ModalBottomSheet(onDismissRequest = { if (!shell.trimBusy) shell.trimTarget = null }) {
                    TrimPanel(
                        durationMs = durMs,
                        busy = shell.trimBusy,
                        progress = shell.trimProgress,
                        onSave = { startMs, endMs, speed, muteAudio ->
                            shell.runVideoTrim(uri, startMs, endMs, speed, muteAudio)
                        },
                        onCancel = { shell.trimTarget = null },
                        videoUri = uri,
                    )
                }
            }

            shell.batchResizeTargets?.let { targets ->
                BatchResizeDialog(
                    count = targets.size,
                    stripExifDefault = s.stripLocationOnShare,
                    onConfirm = { config ->
                        shell.batchResizeTargets = null
                        shell.runBatchResize(targets, config)
                    },
                    onDismiss = { shell.batchResizeTargets = null },
                )
            }

            shell.batchRenameTargets?.let { targets ->
                BatchRenameDialog(
                    sampleNames = targets.map { it.name },
                    onConfirm = { prefix, startNumber ->
                        shell.batchRenameTargets = null
                        shell.runBatchRename(targets, prefix, startNumber)
                    },
                    onDismiss = { shell.batchRenameTargets = null },
                )
            }

            shell.batchDateShiftTargets?.let { targets ->
                BatchDateShiftDialog(
                    targets = targets,
                    onConfirm = { deltaMs ->
                        shell.batchDateShiftTargets = null
                        shell.requestBatchDateShift(targets, deltaMs)
                    },
                    onDismiss = { shell.batchDateShiftTargets = null },
                )
            }

            shell.creationTargets?.let { targets ->
                CreationStudioDialog(
                    photoCount = targets.size,
                    onCreate = { req ->
                        shell.creationTargets = null
                        shell.runCreation(targets, req)
                    },
                    onDismiss = { shell.creationTargets = null },
                )
            }

            shell.comparePickerSourceId?.let { srcId ->
                CompareSecondPickerDialog(
                    excludeId = srcId,
                    candidates = libraryRows,
                    onPick = { second ->
                        shell.comparePickerSourceId = null
                        nav.navigate(CompareRoute(srcId, second.id))
                    },
                    onDismiss = { shell.comparePickerSourceId = null },
                )
            }

            shell.quickShareTargets?.let { rawUris ->
                val defaultPreset = if (s.stripLocationOnShare) QuickSharePreset.PrivacyClean else QuickSharePreset.Original
                QuickSharePresetDialog(
                    count = rawUris.size,
                    defaultPreset = defaultPreset,
                    uris = rawUris,
                    onPickPreset = { preset ->
                        shell.quickShareTargets = null
                        shell.runQuickShare(rawUris, preset)
                    },
                    onDismiss = { shell.quickShareTargets = null },
                )
            }

            if (dbRecoveryPhase !is DbRecoveryPhase.Idle) {
                DbRecoveryHostScreen(
                    phase = dbRecoveryPhase,
                    onContinueAfterRecovery = {
                        scope.launch {
                            withContext(Dispatchers.IO) { DbRecoveryEngine.acknowledgeReport(ctx) }
                            gvm.refreshAll()
                            items.refresh()
                        }
                    },
                    onDismissBlocked = { DbRecoveryStateBus.reset() },
                )
            }

            shell.transferDetailsOp?.let { op ->
                val isVaultOp = op.type == FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE
                val issueRows = remember(shell.transferDetailsItems, isVaultOp) {
                    if (isVaultOp) shell.transferDetailsItems
                    else shell.transferDetailsItems.filter {
                        it.status == FileTransferWorker.STATUS_FAILED || it.status == FileTransferWorker.STATUS_PENDING
                    }
                }
                AlertDialog(
                    onDismissRequest = { shell.transferDetailsOp = null },
                    modifier = Modifier.testTag("transfer_details_dialog"),
                    title = { Text(stringResource(R.string.transfer_details_title, op.type)) },
                    text = {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(stringResource(R.string.transfer_attention_body, op.done, op.total), style = MaterialTheme.typography.bodyMedium)
                            if (issueRows.isEmpty()) {
                                Text(
                                    stringResource(R.string.transfer_no_failed_items),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                issueRows.take(20).forEach { row ->
                                    val itemName = Uri.parse(row.sourceUri).lastPathSegment ?: row.sourceUri
                                    val detail = if (isVaultOp) {
                                        listOfNotNull(
                                            row.vaultStatus ?: row.status,
                                            row.errorCode?.takeIf { it != row.vaultStatus },
                                            row.sourceDeleteResult,
                                        ).joinToString(" · ")
                                    } else {
                                        row.errorCode ?: row.status
                                    }
                                    Text("• $itemName ($detail)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    },
                    confirmButton = {
                        val hasRetryTargets = if (isVaultOp) shell.transferDetailsHasSpec else shell.transferDetailsHasSpec && issueRows.isNotEmpty()
                        if (hasRetryTargets) {
                            TextButton(
                                onClick = {
                                    val targetId = op.id
                                    shell.transferDetailsOp = null
                                    scope.launch {
                                        if (isVaultOp) {
                                            val retryUris = farGalleryTransferUseCase.retryableUrisForOperation(targetId)
                                            if (retryUris.isNotEmpty()) shell.requestHideInVault(retryUris)
                                            else shell.toast = ctx.getString(R.string.transfer_resume_unavailable)
                                        } else {
                                            val resumedId = withContext(Dispatchers.IO) {
                                                FileTransferWorker.resumeOrRetry(ctx, db, targetId, retryFailed = true)
                                            }
                                            shell.toast = ctx.getString(
                                                if (resumedId != null) R.string.transfer_resumed_toast else R.string.transfer_resume_unavailable,
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) { Text(stringResource(R.string.transfer_retry_failed)) }
                        }
                    },
                    dismissButton = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(
                                onClick = {
                                    val targetId = op.id
                                    shell.transferDetailsOp = null
                                    scope.launch {
                                        db.operations().dismiss(targetId)
                                        db.operationItems().clearForOperation(targetId)
                                        TransferJobStore.remove(ctx, targetId)
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) { Text(stringResource(R.string.action_dismiss)) }
                            TextButton(
                                onClick = { shell.transferDetailsOp = null },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) { Text(stringResource(R.string.action_close)) }
                        }
                    },
                )
            }

            shell.vaultConfirmTargets?.let { targets ->
                VaultHideConfirmDialog(
                    itemCount = targets.size,
                    onConfirm = { removalMode ->
                        shell.vaultConfirmTargets = null
                        shell.launchVaultTransfer(targets, removalMode)
                    },
                    onDismiss = { shell.vaultConfirmTargets = null },
                )
            }

            shell.vaultUnavailableSnapshot?.let { snap ->
                VaultUnavailableDialog(
                    snapshot = snap,
                    onOpenConnections = {
                        shell.vaultUnavailableSnapshot = null
                        nav.navigate(ConnectionsRoute)
                    },
                    onDismiss = { shell.vaultUnavailableSnapshot = null },
                )
            }

            AppLockGateOverlay(
                enabled = s.appLockEnabled,
                locked = appLocked,
                authMessage = lockAuthMessage,
                noCredential = lockNoCredential,
                onUnlockRequested = {
                    val hostActivity = activity as? FragmentActivity
                    if (hostActivity == null) {
                        AppLockStateHolder.setAuthFailure(ctx.getString(R.string.app_lock_unavailable), false)
                    } else {
                        AppLockAuthenticator.authenticate(
                            activity = hostActivity,
                            title = ctx.getString(R.string.app_lock_prompt_title),
                            subtitle = ctx.getString(R.string.app_lock_prompt_subtitle),
                            onSuccess = { AppLockStateHolder.onUnlocked() },
                            onError = { _, msg, noCred ->
                                AppLockStateHolder.setAuthFailure(msg, noCred)
                            },
                        )
                    }
                },
                onOpenSecuritySettings = {
                    AppLockAuthenticator.openDeviceSecuritySettings(ctx)
                },
            )
        }
    }
}

private fun serializeSavedSearch(
    query: String,
    scope: SearchScope,
    dateRange: DateRangeFilter,
    sizeFilter: SizeFilter,
    tag: String?,
    orientation: MediaOrientation? = null,
): String = JSONObject().apply {
    put("q", query)
    put("scope", scope.name)
    put("date", dateRange.name)
    put("size", sizeFilter.name)
    if (!tag.isNullOrBlank()) put("tag", tag)
    if (orientation != null) put("orientation", orientation.name)
}.toString()

private fun applySavedSearch(
    json: String,
    onApply: (String, SearchScope, DateRangeFilter, SizeFilter, String?, MediaOrientation?) -> Unit,
) {
    runCatching {
        val o = JSONObject(json)
        val q = o.optString("q", "")
        val scope = SearchScope.entries.firstOrNull { it.name == o.optString("scope") } ?: SearchScope.All
        val date = DateRangeFilter.entries.firstOrNull { it.name == o.optString("date") } ?: DateRangeFilter.Any
        val size = SizeFilter.entries.firstOrNull { it.name == o.optString("size") } ?: SizeFilter.Any
        val tag = if (o.has("tag") && !o.isNull("tag")) o.optString("tag").takeIf { it.isNotBlank() } else null
        val ori = if (o.has("orientation") && !o.isNull("orientation")) MediaOrientation.entries.firstOrNull { it.name == o.optString("orientation") } else null
        onApply(q, scope, date, size, tag, ori)
    }
}
