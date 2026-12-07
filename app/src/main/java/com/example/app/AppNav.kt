package com.example.app



import android.app.Activity

import android.content.Intent

import android.net.Uri

import android.provider.Settings

import androidx.activity.compose.BackHandler

import androidx.activity.compose.rememberLauncherForActivityResult

import androidx.activity.result.IntentSenderRequest

import androidx.activity.result.PickVisualMediaRequest

import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.animation.AnimatedContent

import androidx.compose.animation.fadeIn

import androidx.compose.animation.fadeOut

import androidx.compose.animation.togetherWith

import androidx.compose.foundation.background

import androidx.compose.foundation.border

import androidx.compose.foundation.layout.Arrangement

import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.layout.BoxWithConstraints

import androidx.compose.foundation.layout.Column

import androidx.compose.foundation.layout.Row

import androidx.compose.foundation.layout.defaultMinSize

import androidx.compose.foundation.layout.fillMaxHeight

import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.layout.fillMaxWidth

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

import androidx.compose.ui.Alignment

import androidx.compose.ui.Modifier

import androidx.compose.ui.platform.LocalContext

import androidx.compose.ui.res.stringResource

import androidx.compose.ui.unit.dp

import androidx.lifecycle.Lifecycle

import androidx.lifecycle.LifecycleEventObserver

import androidx.lifecycle.compose.LocalLifecycleOwner

import androidx.lifecycle.viewmodel.compose.viewModel

import androidx.navigation.compose.NavHost

import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState

import androidx.navigation.compose.rememberNavController

import androidx.paging.compose.collectAsLazyPagingItems

import androidx.compose.foundation.horizontalScroll

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.testTag
import androidx.fragment.app.FragmentActivity
import com.example.core.common.AppLockAuthenticator
import com.example.core.common.AppLockGateOverlay
import com.example.core.common.AppLockStateHolder
import com.example.core.common.SyncWindowSecureFlag
import com.example.core.database.OperationItemEntity
import com.example.core.storage.FileTransferWorker
import com.example.core.storage.TransferJobStore

import com.example.Access

import com.example.AppViewModel

import com.example.CameraHost

import com.example.Permissions

import com.example.R

import com.example.core.common.FarResult
import com.example.core.common.ErrorLogExporter
import com.example.core.common.ErrorStatus

import com.example.core.common.LocalDiagnostics

import com.example.core.common.safeParseMediaUri

import com.example.core.common.userSummary
import com.example.core.common.userTitle

import com.example.core.database.DbRecoveryEngine
import com.example.core.database.DbRecoveryPhase
import com.example.core.database.DbRecoveryStateBus
import com.example.core.database.EditRecipe
import com.example.core.database.ErrorLogRepository

import com.example.core.database.FarDatabase

import com.example.core.database.OperationRecord

import com.example.core.media.BatchMediaOps

import com.example.core.media.ExifScrubber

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

import com.example.core.media.SortKey

import androidx.work.WorkInfo

import androidx.work.WorkManager

import com.example.feature.albums.AlbumSort

import com.example.feature.albums.AlbumUi

import com.example.feature.albums.AlbumsScreen

import com.example.feature.albums.DateRangeFilter

import com.example.feature.albums.IndexStatus

import com.example.feature.albums.MemoryRules

import com.example.feature.albums.MemoryUi

import com.example.feature.albums.SearchQueryParser

import com.example.feature.albums.SearchScope

import com.example.feature.albums.SearchScreen

import com.example.feature.albums.SizeFilter

import com.example.feature.albums.SystemCollection

import com.example.feature.camera.CameraViewModel

import com.example.feature.duplicates.BlurCandidate

import com.example.feature.duplicates.BlurDetector

import com.example.feature.duplicates.BlurScan

import com.example.feature.duplicates.BurstDetector

import com.example.feature.duplicates.DupGroup

import com.example.feature.duplicates.DupScan

import com.example.feature.duplicates.DuplicateFinder

import com.example.feature.duplicates.DuplicatesScreen

import com.example.feature.editor.CollageEngine

import com.example.feature.editor.CreationRequest

import com.example.feature.editor.CreationStudioDialog

import com.example.feature.editor.EditorEngine

import com.example.feature.editor.EditorScreen

import com.example.feature.editor.EditState

import com.example.feature.editor.PdfExporter

import com.example.feature.gallery.GalleryItem

import com.example.feature.gallery.GalleryScreen

import com.example.feature.onboarding.OnboardingScreen
import com.example.feature.recovery.DbRecoveryHostScreen

import com.example.core.integration.fargallery.FarGalleryIntegrationContract
import com.example.core.integration.fargallery.FarGalleryTransferUseCase
import com.example.core.integration.fargallery.VaultDispatchResult
import com.example.core.integration.fargallery.VaultRemovalMode
import com.example.core.integration.simservice.SimServiceConnectionState
import com.example.core.integration.simservice.SimServiceGatewayImpl
import com.example.core.integration.simservice.SimServiceStatusSnapshot
import com.example.core.storage.MediaBackup
import com.example.feature.connections.ConnectionsScreen
import com.example.feature.connections.VaultHideConfirmDialog
import com.example.feature.connections.VaultUnavailableDialog
import com.example.feature.diagnostics.ErrorLogScreen
import com.example.feature.operations.OperationsScreen
import com.example.feature.settings.SettingsScreen

import com.example.feature.storage.StorageAnalyzerScreen

import com.example.feature.storage.TrashManagerScreen



import com.example.feature.video.FrameGrabber

import com.example.feature.video.TrimPanel

import com.example.feature.video.VideoPlayer

import com.example.feature.video.VideoTrimmer

import com.example.feature.viewer.CompareScreen

import com.example.feature.viewer.ViewerItem
import com.example.feature.viewer.pruneViewerItems

import com.example.feature.viewer.ViewerScreen

import com.example.ui.components.RecoveryBanner

import com.example.ui.feedback.FarErrorBoundary

import com.example.ui.feedback.GlassToast

import com.example.ui.feedback.OperationProgressSheet

import com.example.ui.feedback.OperationUi

import com.example.ui.glass.GlassKind

import com.example.ui.glass.glass

import com.example.ui.glass.rememberGlass

import com.example.ui.nav.FarTab

import com.example.ui.nav.GlassBottomBar

import com.example.ui.nav.GlassNavRail

import com.example.ui.nav.PhotosSubNavBar

import com.example.ui.nav.PhotosSubTab

import com.example.ui.theme.FarPalette

import com.example.ui.theme.FarSpacing

import com.example.ui.theme.FarTheme

import com.example.ui.theme.LocalSemanticColors

import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.Job

import kotlinx.coroutines.flow.catch

import kotlinx.coroutines.launch

import kotlinx.coroutines.withContext

import org.json.JSONObject

import java.io.File

import java.time.LocalDate

import java.time.ZoneId

import java.util.UUID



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
            com.example.core.common.FarCacheManager.applyDiskCacheSize(ctx, s.diskCacheMb)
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

        val videoPosStore = remember { com.example.feature.settings.VideoPositionStore(ctx) }

        val gvm: GalleryViewModel = viewModel(factory = GalleryViewModel.factory(ctx.contentResolver, db))

        val items = gvm.items.collectAsLazyPagingItems()

        val simGateway = remember(ctx) { SimServiceGatewayImpl(ctx) }
        val farGalleryTransferUseCase = remember(ctx, db, simGateway) {
            FarGalleryTransferUseCase(
                ctx = ctx,
                db = db,
                gateway = simGateway,
            )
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

        val selection by gvm.selection.collectAsState()
        val selectionCount by gvm.selectionCount.collectAsState()

        val zoom by gvm.zoom.collectAsState()

        val filter by gvm.filter.collectAsState()

        val gallerySort by gvm.sort.collectAsState()

        val galleryDesc by gvm.descending.collectAsState()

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

        val interruptedOps by remember(db) {

            db.operations().interrupted().catch { emit(emptyList()) }

        }.collectAsState(initial = emptyList())

        val recentOps by remember(db) {

            db.operations().recent().catch { emit(emptyList()) }

        }.collectAsState(initial = emptyList())

        val latestVaultOp by remember(db) {
            db.operations().latestOfType(FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE)
                .catch { emit(null) }
        }.collectAsState(initial = null)

        val errorLogRepo = remember(ctx, db) {
            ErrorLogRepository(ctx.applicationContext, db.errorLogs())
        }
        val errorLogs by remember(errorLogRepo) {
            errorLogRepo.logs.catch { emit(emptyList()) }
        }.collectAsState(initial = emptyList())
        val openErrorLogCount = remember(errorLogs) {
            errorLogs.count { it.status != ErrorStatus.Resolved }
        }
        val openErrorLogCrashCount = remember(errorLogs) {
            errorLogs.count { it.isFatal && it.status != ErrorStatus.Resolved }
        }

        LaunchedEffect(errorLogRepo) {
            withContext(Dispatchers.IO) {
                errorLogRepo.flushSpool()
            }
        }

        val currentBackStack by nav.currentBackStackEntryAsState()
        LaunchedEffect(currentBackStack?.destination?.route) {
            val route = currentBackStack?.destination?.route ?: return@LaunchedEffect
            withContext(Dispatchers.IO) {
                LocalDiagnostics.recordBreadcrumb(ctx, route, "navigate")
            }
        }



        var viewerList by remember { mutableStateOf<List<ViewerItem>>(emptyList()) }

        var viewerIndex by remember { mutableIntStateOf(0) }

        var tab by rememberSaveable { mutableStateOf(if (startOnFiles) FarTab.Files else FarTab.Photos) }

        var photosSubTab by rememberSaveable { mutableStateOf(PhotosSubTab.Library) }

        var toast by remember { mutableStateOf<String?>(null) }

        var favoritesFilter by rememberSaveable { mutableStateOf(false) }
        var libraryKind by rememberSaveable { mutableStateOf(MediaKind.All) }

        var albumPickerTargets by remember { mutableStateOf<List<Long>?>(null) }

        var coverPickerAlbum by remember { mutableStateOf<AlbumUi?>(null) }



        var searchQuery by rememberSaveable { mutableStateOf("") }

        var searchScope by remember { mutableStateOf(SearchScope.All) }

        var dateRange by remember { mutableStateOf(DateRangeFilter.Any) }

        var sizeFilter by remember { mutableStateOf(SizeFilter.Any) }
        var searchOrientation by remember { mutableStateOf<MediaOrientation?>(null) }

        var selectedSearchTag by rememberSaveable { mutableStateOf<String?>(null) }

        var ocrPercent by remember { mutableStateOf<Int?>(null) }

        var copiedEditRecipe by remember { mutableStateOf<EditState?>(null) }



        var trimTarget by remember { mutableStateOf<Pair<Uri, Long>?>(null) }

        var trimBusy by remember { mutableStateOf(false) }

        var trimProgress by remember { mutableStateOf<Float?>(null) }



        var trashedRefreshNonce by remember { mutableIntStateOf(0) }

        var batchResizeTargets by remember { mutableStateOf<List<MediaRow>?>(null) }

        var batchRenameTargets by remember { mutableStateOf<List<MediaRow>?>(null) }

        var creationTargets by remember { mutableStateOf<List<MediaRow>?>(null) }

        var batchProgress by remember { mutableStateOf<OperationUi?>(null) }

        var batchJob by remember { mutableStateOf<Job?>(null) }

        var comparePickerSourceId by remember { mutableStateOf<Long?>(null) }

        var quickShareTargets by remember { mutableStateOf<List<Uri>?>(null) }
        var transferDetailsOp by remember { mutableStateOf<OperationRecord?>(null) }
        var transferDetailsItems by remember { mutableStateOf<List<OperationItemEntity>>(emptyList()) }
        var transferDetailsHasSpec by remember { mutableStateOf(false) }
        var vaultConfirmTargets by remember { mutableStateOf<List<Uri>?>(null) }
        var vaultUnavailableSnapshot by remember { mutableStateOf<SimServiceStatusSnapshot?>(null) }
        var pendingVaultRemoval by remember { mutableStateOf<Pair<String, List<Uri>>?>(null) }



        LaunchedEffect(ctx) {
            val pendingReport = withContext(Dispatchers.IO) {
                DbRecoveryEngine.loadUnacknowledgedReport(ctx)
            }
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

                ocrPercent = null

            }

        }



        LaunchedEffect(ctx) {

            runCatching {

                WorkManager.getInstance(ctx.applicationContext)

                    .getWorkInfosForUniqueWorkFlow(OcrIndexWorker.WORK_NAME)

                    .collect { infos ->

                        val active = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }

                        ocrPercent = if (active != null) {

                            val done = active.progress.getInt("done", 0)

                            val total = active.progress.getInt("total", 0)

                            if (total > 0) ((done * 100f) / total).toInt().coerceIn(0, 99) else 0

                        } else {

                            null

                        }

                    }

            }

        }



        LaunchedEffect(libraryRows, favorites) {

            withContext(Dispatchers.IO) {

                LibraryStatsBridge.syncFromRows(ctx, libraryRows, favorites.size)

            }

        }



        val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {

            vm.refreshAccess()

            gvm.refreshAll()

            items.refresh()

        }

        val selectedOnlyPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->

            if (uris.isNotEmpty()) {

                viewerList = uris.mapIndexed { idx, uri ->

                    ViewerItem(id = -(idx + 1L), uri = uri.toString(), title = "Selected item", subtitle = null, isVideo = false, isFavorite = false)

                }

                viewerIndex = 0

                nav.navigate("viewer")

            }

        }

        var pendingTrashUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
        var pendingDeleteUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

        fun pruneViewerUris(removedUris: List<Uri>) {
            if (removedUris.isEmpty() || viewerList.isEmpty()) return
            val removedSet = removedUris.map { it.toString() }.toSet()
            val (remaining, nextIndex) = pruneViewerItems(viewerList, viewerIndex, removedSet)
            if (remaining.size != viewerList.size) {
                viewerList = remaining
                viewerIndex = nextIndex
                if (remaining.isEmpty() && nav.currentDestination?.route == "viewer") {
                    nav.popBackStack()
                }
            }
        }

        val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
            val vaultRemoval = pendingVaultRemoval
            val trashedAttempt = pendingTrashUris
            pendingVaultRemoval = null
            pendingTrashUris = emptyList()
            if (res.resultCode == Activity.RESULT_OK) {
                val removed = vaultRemoval?.second ?: trashedAttempt
                pruneViewerUris(removed)
                if (vaultRemoval != null) {
                    val (transferId, verifiedUris) = vaultRemoval
                    toast = ctx.getString(R.string.toast_hide_in_vault_done, verifiedUris.size)
                    scope.launch {
                        farGalleryTransferUseCase.recordSourceRemovalResult(
                            transferId = transferId,
                            uris = verifiedUris,
                            deleteResult = FarGalleryIntegrationContract.SOURCE_DELETE_TRASHED,
                        )
                        withContext(Dispatchers.IO) {
                            MediaScanner.notifyMediaChanged()
                            MediaScanner.syncIncremental(ctx, db)
                            LibraryStatsBridge.refreshFromSystem(ctx)
                        }
                    }
                } else {
                    toast = "Moved to Recently Deleted"
                }
                trashedRefreshNonce++
                gvm.clearSelection()
                gvm.refreshAll()
                items.refresh()
            } else {
                if (vaultRemoval != null) {
                    val (transferId, verifiedUris) = vaultRemoval
                    scope.launch {
                        farGalleryTransferUseCase.recordSourceRemovalResult(
                            transferId = transferId,
                            uris = verifiedUris,
                            deleteResult = FarGalleryIntegrationContract.SOURCE_DELETE_DECLINED,
                        )
                    }
                    gvm.clearSelection()
                    toast = ctx.getString(R.string.toast_hide_in_vault_declined_removal, verifiedUris.size)
                } else {
                    toast = "Nothing was deleted"
                }
            }
        }

        val exportBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->

            if (uri != null) {

                scope.launch {

                    val subset = mapOf(
                        "albumSort" to s.albumSort.name,
                        "gridColumns" to s.gridColumns,
                        "memoriesEnabled" to s.memoriesEnabled,
                        "ocrEnabled" to s.ocrEnabled,
                        "resumeVideo" to s.resumeVideo,
                        "stripLocationOnShare" to s.stripLocationOnShare,
                    )
                    toast = when (val res = com.example.core.database.MetadataBackup.exportToUri(ctx, db, uri, subset)) {

                        is FarResult.Ok -> ctx.getString(R.string.settings_backup_exported)

                        is FarResult.Err -> "${ctx.getString(R.string.settings_backup_failed)}. ${res.error.userSummary()}"

                    }

                }

            }

        }

        val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->

            if (uri != null) {

                scope.launch {

                    toast = when (val res = com.example.core.database.MetadataBackup.importFromUri(ctx, db, uri)) {

                        is FarResult.Ok -> {
                            val sum = res.value
                            if (sum.relinkedByFallback > 0 || sum.missingOrphans > 0) {
                                ctx.getString(
                                    R.string.settings_backup_imported_details,
                                    sum.albums,
                                    sum.favorites,
                                    sum.tags,
                                    sum.relinkedByFallback,
                                    sum.missingOrphans,
                                )
                            } else {
                                ctx.getString(R.string.settings_backup_imported, sum.albums, sum.favorites, sum.tags)
                            }
                        }











                        is FarResult.Err -> "${ctx.getString(R.string.settings_backup_failed)}. ${res.error.userSummary()}"

                    }

                }

            }

        }

        val backupMediaTreeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
            if (treeUri != null) {
                val targets = libraryRows.toList()
                if (targets.isEmpty()) {
                    toast = ctx.getString(R.string.media_backup_empty)
                } else {
                    batchJob?.cancel()
                    batchJob = scope.launch {
                        batchProgress = OperationUi(ctx.getString(R.string.media_backup_running), null, 0, targets.size)
                        try {
                            val summary = MediaBackup.backupToTree(ctx, db, targets, treeUri) { done, total, currentName ->
                                batchProgress = OperationUi(ctx.getString(R.string.media_backup_running), currentName, done, total)
                            }
                            toast = if (summary.failed == 0) {
                                ctx.getString(R.string.media_backup_done, summary.succeeded)
                            } else {
                                ctx.getString(R.string.media_backup_partial, summary.succeeded, summary.failed)
                            }
                        } finally {
                            batchProgress = null
                        }
                    }
                }
            }
        }
        val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->

            if (res.resultCode == Activity.RESULT_OK) {

                toast = "Restored to library"

                trashedRefreshNonce++

                gvm.refreshAll()

                items.refresh()

            }

        }

        val permanentDeleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
            val vaultRemoval = pendingVaultRemoval
            val deletedAttempt = pendingDeleteUris
            pendingVaultRemoval = null
            pendingDeleteUris = emptyList()
            if (res.resultCode == Activity.RESULT_OK) {
                val removed = vaultRemoval?.second ?: deletedAttempt
                pruneViewerUris(removed)
                if (vaultRemoval != null) {
                    val (transferId, verifiedUris) = vaultRemoval
                    toast = ctx.getString(R.string.toast_hide_in_vault_done, verifiedUris.size)
                    scope.launch {
                        farGalleryTransferUseCase.recordSourceRemovalResult(
                            transferId = transferId,
                            uris = verifiedUris,
                            deleteResult = FarGalleryIntegrationContract.SOURCE_DELETE_DELETED,
                        )
                        withContext(Dispatchers.IO) {
                            MediaScanner.notifyMediaChanged()
                            MediaScanner.syncIncremental(ctx, db)
                            LibraryStatsBridge.refreshFromSystem(ctx)
                        }
                    }
                } else {
                    toast = "Permanently deleted"
                }
                trashedRefreshNonce++
                gvm.clearSelection()
                gvm.refreshAll()
                items.refresh()
            } else {
                if (vaultRemoval != null) {
                    val (transferId, verifiedUris) = vaultRemoval
                    scope.launch {
                        farGalleryTransferUseCase.recordSourceRemovalResult(
                            transferId = transferId,
                            uris = verifiedUris,
                            deleteResult = FarGalleryIntegrationContract.SOURCE_DELETE_DECLINED,
                        )
                    }
                    gvm.clearSelection()
                    toast = ctx.getString(R.string.toast_hide_in_vault_declined_removal, verifiedUris.size)
                } else {
                    toast = "Nothing was deleted"
                }
            }
        }

        fun trash(uris: List<Uri>) {
            if (uris.isEmpty()) return
            pendingTrashUris = uris
            AppLockStateHolder.suppressNextBackgroundLock()
            runCatching { trashLauncher.launch(IntentSenderRequest.Builder(repo.trashRequest(uris, true)).build()) }
                .onFailure {
                    pendingVaultRemoval = null
                    pendingTrashUris = emptyList()
                    LocalDiagnostics.recordEvent(ctx, "FG-TRASH", "trash_request", it.javaClass.simpleName)
                    toast = "Couldn't open delete confirmation."
                }
        }

        fun permanentDelete(uris: List<Uri>) {
            if (uris.isEmpty()) return
            pendingDeleteUris = uris
            AppLockStateHolder.suppressNextBackgroundLock()
            runCatching { permanentDeleteLauncher.launch(IntentSenderRequest.Builder(repo.deleteRequest(uris)).build()) }
                .onFailure {
                    pendingVaultRemoval = null
                    pendingDeleteUris = emptyList()
                    LocalDiagnostics.recordEvent(ctx, "FG-DEL", "delete_request", it.javaClass.simpleName)
                    toast = "Couldn't open delete confirmation."
                }
        }

        val vaultResultLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            scope.launch {
                val outcome = farGalleryTransferUseCase.handleActivityResult(res.resultCode, res.data)
                when {
                    outcome.cancelled -> {
                        toast = ctx.getString(R.string.toast_hide_in_vault_cancelled)
                    }
                    outcome.protocolMismatch -> {
                        toast = ctx.getString(
                            R.string.toast_hide_in_vault_failed,
                            outcome.errorCode ?: FarGalleryIntegrationContract.ERROR_PROTOCOL_MISMATCH,
                        )
                    }
                    outcome.verifiedUris.isNotEmpty() -> {
                        if (outcome.failedItems.isNotEmpty()) {
                            toast = ctx.getString(
                                R.string.toast_hide_in_vault_partial,
                                outcome.verifiedUris.size,
                                outcome.totalCount,
                            )
                        }
                        val transferId = outcome.transferId.orEmpty()
                        pendingVaultRemoval = transferId to outcome.verifiedUris
                        when (outcome.removalMode) {
                            VaultRemovalMode.Trash -> trash(outcome.verifiedUris)
                            VaultRemovalMode.PermanentDelete -> permanentDelete(outcome.verifiedUris)
                        }
                    }
                    else -> {
                        toast = ctx.getString(
                            R.string.toast_hide_in_vault_failed,
                            outcome.errorCode ?: "${outcome.failedItems.size} item(s)",
                        )
                    }
                }
                gvm.refreshAll()
                items.refresh()
            }
        }

        fun requestHideInVault(rawUris: List<Uri>) {
            val contentUris = rawUris.distinct().filter { it.scheme.equals("content", ignoreCase = true) }
            if (contentUris.isEmpty()) {
                toast = ctx.getString(R.string.toast_hide_in_vault_no_valid_media)
                return
            }
            scope.launch {
                val snap = withContext(Dispatchers.IO) { simGateway.inspectStatus() }
                if (snap.state == SimServiceConnectionState.Ready) {
                    vaultConfirmTargets = contentUris
                } else {
                    vaultUnavailableSnapshot = snap
                }
            }
        }



        val pick = route as? IncomingRoute.Pick



        // Handle launch intents (VIEW/SEND/EDIT/OpenFolder/Shortcuts)

        LaunchedEffect(route, incoming) {

            when (val r = route) {

                IncomingRoute.None, is IncomingRoute.Pick -> Unit

                IncomingRoute.ShortcutCamera -> {

                    vm.consumeRoute()

                    tab = FarTab.Camera

                }

                IncomingRoute.ShortcutFavorites -> {

                    vm.consumeRoute()

                    nav.navigate("collection/favorites")

                }

                IncomingRoute.ShortcutSearch -> {

                    vm.consumeRoute()

                    tab = FarTab.Photos

                    photosSubTab = PhotosSubTab.Search

                }

                is IncomingRoute.OpenFolder -> {

                    vm.consumeRoute()

                    tab = FarTab.Files

                }

                is IncomingRoute.Edit -> {

                    vm.consumeRoute()

                    nav.navigate("editor/${Uri.encode(r.uri.toString())}")

                }

                is IncomingRoute.ViewOrReceive -> {

                    val res = incoming ?: return@LaunchedEffect

                    if (res.accepted.isNotEmpty()) {

                        viewerList = res.accepted.mapIndexed { idx, item ->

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

                        viewerIndex = 0

                        if (r.shared && res.accepted.size == 1) {

                            val first = res.accepted.first()

                            toast = "Opened shared item. Tap Share or save a copy."

                        }

                        nav.navigate("viewer")

                    } else if (res.rejected.isNotEmpty()) {

                        toast = res.rejected.first().second.userTitle()

                    }

                    vm.consumeRoute()

                }

                is IncomingRoute.Capture -> Unit

            }

        }



        // Update gallery filter when Search sub-tab, Pick MIME filter, or Favorites filter is active

        LaunchedEffect(tab, photosSubTab, libraryKind, searchQuery, searchScope, dateRange, sizeFilter, searchOrientation, selectedSearchTag, favoritesFilter, favorites, farCapturedIds, libraryRows, pick) {

            when {

                tab == FarTab.Photos && photosSubTab == PhotosSubTab.Search -> {

                    val parsed = SearchQueryParser.parse(searchQuery)

                    val effectiveScope = if (searchScope != SearchScope.All) searchScope else (parsed.inferredScope ?: SearchScope.All)

                    val effectiveDateRange = if (dateRange != DateRangeFilter.Any) dateRange else (parsed.inferredDateRange ?: DateRangeFilter.Any)

                    val effectiveSizeFilter = if (sizeFilter != SizeFilter.Any) sizeFilter else (parsed.inferredSizeFilter ?: SizeFilter.Any)
                    val effectiveOrientation = searchOrientation ?: parsed.inferredOrientation



                    val (finalIds, hasTextOrTagCriteria) = withContext(Dispatchers.IO) {
                        val termSets: List<Set<Long>> = parsed.textTerms.map { term ->
                            val nameMatches = if (db.mediaAssets().count() > 0) db.mediaAssets().searchIdsByNameOrPath(term)
                            else libraryRows.filter { it.name.contains(term, ignoreCase = true) }.map { it.id }
                            val tagMatches = db.tags().findMediaIdsByTagQuery(term)
                            val ocrMatches = if (s.ocrEnabled) db.ocr().searchIds(term) else emptyList()
                            (nameMatches + tagMatches + ocrMatches).toSet()
                        }
                        val matchedTextIds: Set<Long>? = termSets.reduceOrNull { acc, next -> acc.intersect(next) }

                        val inlineTagSets: List<Set<Long>> = parsed.tags.map { tg ->
                            db.tags().findMediaIdsByTagQuery(tg).toSet()
                        }
                        val inlineTagIds: Set<Long>? = inlineTagSets.reduceOrNull { acc, next -> acc.intersect(next) }

                        val exactTagIds: Set<Long>? = selectedSearchTag?.let { gvm.findMediaIdsForTag(it) }
                        val favIntersection = if (effectiveScope == SearchScope.Favorites) favorites else null
                        val editedIntersection = if (parsed.editedOnly) db.editRecipes().allSnapshot().map { it.mediaId }.toSet() else null
                        val cameraIntersection = if (parsed.farCapturedOnly) (farCapturedIds + libraryRows.filter { it.relativePath?.contains("DCIM/Camera", ignoreCase = true) == true }.map { it.id }).toSet() else null

                        val computedIds = listOfNotNull(matchedTextIds, inlineTagIds, exactTagIds, favIntersection, editedIntersection, cameraIntersection)
                            .reduceOrNull { acc, next -> acc.intersect(next) }
                        val hasCriteria = parsed.textTerms.isNotEmpty() || parsed.tags.isNotEmpty() || selectedSearchTag != null || parsed.editedOnly || parsed.farCapturedOnly
                        computedIds to hasCriteria
                    }



                    val now = System.currentTimeMillis()

                    val zone = ZoneId.systemDefault()

                    val startOfYearMs = LocalDate.now().withDayOfYear(1)

                        .atStartOfDay(zone).toInstant().toEpochMilli()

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

                tab == FarTab.Photos && photosSubTab == PhotosSubTab.Library -> {

                    val pickForcedKind = when (pick?.mediaKindHint()) {

                        "image" -> MediaKind.Photos

                        "video" -> MediaKind.Videos

                        else -> null

                    }

                    gvm.filter.value = MediaFilter(

                        kind = pickForcedKind ?: libraryKind,

                        onlyIds = if (favoritesFilter) favorites else null,

                        forceEmpty = favoritesFilter && favorites.isEmpty(),

                    )

                }

                else -> Unit

            }

        }



        // Compute live AlbumUi cards & MemoryUi cards off the Main thread
        val rowById by produceState<Map<Long, MediaRow>>(initialValue = emptyMap(), libraryRows) {
            value = withContext(Dispatchers.Default) { libraryRows.associateBy { it.id } }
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



        suspend fun resolveAllSelectedMediaUris(fallbackUriStrings: List<String> = emptyList()): List<Uri> {
            val allIds = withContext(Dispatchers.IO) { gvm.snapshotSelectedIds() }
            val fromIds = allIds.mapNotNull { rowById[it]?.uri }
            val fromFallback = fallbackUriStrings.mapNotNull { safeParseMediaUri(it) }
            val idSet = allIds.toHashSet()
            val fromSnapshot = items.itemSnapshotList.items
                .filterIsInstance<GalleryItem.Media>()
                .filter { it.id in idSet }
                .mapNotNull { safeParseMediaUri(it.uri) }
            return (fromIds + fromSnapshot + fromFallback).distinct()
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
        NavHost(nav, startDestination = if (s.onboardingDone || pick != null) "main" else "onboarding") {

                composable("onboarding") {

                    OnboardingScreen(

                        onFullAccess = {

                            AppLockStateHolder.suppressNextBackgroundLock()
                            permLauncher.launch(Permissions.mediaPermissions())

                            vm.update { it.copy(onboardingDone = true) }

                            nav.navigate("main") { popUpTo("onboarding") { inclusive = true } }

                        },

                        onSelectedOnly = {

                            if (android.os.Build.VERSION.SDK_INT >= 34) {

                                AppLockStateHolder.suppressNextBackgroundLock()
                                permLauncher.launch(Permissions.mediaPermissions())

                            } else {

                                selectedOnlyPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))

                            }

                            vm.update { it.copy(onboardingDone = true) }

                            nav.navigate("main") { popUpTo("onboarding") { inclusive = true } }

                        },

                        onSkip = {

                            vm.update { it.copy(onboardingDone = true) }

                            nav.navigate("main") { popUpTo("onboarding") { inclusive = true } }

                        },

                    )

                }



                composable("main") {

                    val semantic = LocalSemanticColors.current

                    val activeGlass = when {

                        tab == FarTab.Files -> filesGlass

                        tab == FarTab.Camera -> subGlass

                        photosSubTab == PhotosSubTab.Albums -> albumsGlass

                        photosSubTab == PhotosSubTab.Search -> searchGlass

                        else -> photosGlass

                    }

                    val hasActiveSearch = tab == FarTab.Photos && photosSubTab == PhotosSubTab.Search && (

                        searchQuery.isNotBlank() ||

                            searchScope != SearchScope.All ||

                            dateRange != DateRangeFilter.Any ||

                            sizeFilter != SizeFilter.Any ||

                            selectedSearchTag != null

                        )

                    BackHandler(

                        enabled = selection.isNotEmpty() ||

                            hasActiveSearch ||

                            (tab == FarTab.Photos && photosSubTab != PhotosSubTab.Library) ||

                            (tab == FarTab.Photos && favoritesFilter) ||

                            tab == FarTab.Camera,

                    ) {

                        when {

                            selection.isNotEmpty() -> gvm.clearSelection()

                            hasActiveSearch -> {

                                searchQuery = ""

                                searchScope = SearchScope.All

                                dateRange = DateRangeFilter.Any

                                sizeFilter = SizeFilter.Any

                                selectedSearchTag = null

                            }

                            tab == FarTab.Photos && photosSubTab != PhotosSubTab.Library -> photosSubTab = PhotosSubTab.Library

                            tab == FarTab.Photos && favoritesFilter -> favoritesFilter = false

                            tab == FarTab.Camera -> tab = FarTab.Photos

                        }

                    }

                    BackHandler(enabled = pick != null && selection.isEmpty()) {

                        IntentResults.cancel(activity)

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

                                        selected = tab,

                                        onSelect = { tab = it },

                                    )

                                }

                                Box(Modifier.weight(1f).fillMaxHeight()) {

                                    AnimatedContent(tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tabs") { t ->

                                        when (t) {

                                            FarTab.Photos -> AnimatedContent(

                                                photosSubTab,

                                                transitionSpec = { fadeIn() togetherWith fadeOut() },

                                                label = "photosSubTabs",

                                            ) { sub ->

                                                val subBar: @Composable () -> Unit = {

                                                    PhotosSubNavBar(

                                                        glass = activeGlass,

                                                        selected = photosSubTab,

                                                        onSelect = {

                                                            gvm.clearSelection()

                                                            photosSubTab = it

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

                                                                        IntentResults.pick(activity, listOf(uri))

                                                                    }

                                                                } else {

                                                                    gvm.toggleSelect(m.id)

                                                                }

                                                            } else {

                                                                val snap = items.itemSnapshotList.items.filterIsInstance<GalleryItem.Media>()

                                                                viewerList = snap.map {
                                                                    ViewerItem(it.id, it.uri, it.description, null, it.isVideo, it.id in favorites)
                                                                }

                                                                viewerIndex = snap.indexOfFirst { it.id == m.id }.coerceAtLeast(0)

                                                                nav.navigate("viewer")

                                                            }

                                                        },

                                                        onToggleSelect = { gvm.toggleSelect(it.id) },

                                                        onRetry = { items.retry() },

                                                        onRequestAccess = {

                                                            AppLockStateHolder.suppressNextBackgroundLock()
                                                            if (access == Access.None) permLauncher.launch(Permissions.mediaPermissions())

                                                            else {

                                                                runCatching {

                                                                    activity.startActivity(

                                                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                                                                    )

                                                                }.onFailure { err ->

                                                                    LocalDiagnostics.recordEvent(ctx, "FG-SETTINGS", "app_details", err.javaClass.simpleName)

                                                                    toast = "Open Android Settings to manage photo access."

                                                                }

                                                            }

                                                        },

                                                        initialColumns = s.gridColumns,

                                                        access = access,

                                                        favoriteIds = favorites,

                                                        activeKind = if (pick != null) filter.kind else libraryKind,

                                                        favoritesOnly = favoritesFilter,

                                                        activeSort = gallerySort,

                                                        ascending = !galleryDesc,

                                                        onKindChange = { k ->
                                                            libraryKind = k
                                                            gvm.setKind(k)
                                                        },

                                                        onToggleFavoritesOnly = { favoritesFilter = !favoritesFilter },

                                                        onSortChange = { gvm.setSort(it) },

                                                        onToggleSortDirection = { gvm.toggleSortDirection() },

                                                        onCycleTheme = {

                                                            val next = s.theme.next()

                                                            vm.update { it.copy(theme = next) }

                                                            ThemeTileService.syncTile(ctx)

                                                            toast = ctx.getString(R.string.theme_switched, ctx.getString(next.labelRes()))

                                                        },

                                                        onPullRefresh = {

                                                            gvm.refreshAll()

                                                            items.refresh()

                                                            scope.launch(Dispatchers.IO) {

                                                                LibraryStatsBridge.refreshFromSystem(ctx)

                                                            }

                                                        },

                                                        onOpenSettings = { nav.navigate("settings") },

                                                        onClearSelection = { gvm.clearSelection() },

                                                        onHideInVault = { uriStrings ->
                                                            scope.launch {
                                                                requestHideInVault(resolveAllSelectedMediaUris(uriStrings))
                                                            }
                                                        },

                                                        onToggleGroupSelect = { groupIds ->

                                                            val allInGroup = groupIds.all { it in selection }

                                                            gvm.setSelected(if (allInGroup) selection - groupIds else selection + groupIds)

                                                        },

                                                        subNav = subBar,
                                                        gridState = libraryGridState,

                                                    )



                                                    PhotosSubTab.Albums -> AlbumsScreen(

                                                        albums = albumUis,

                                                        memories = memories,

                                                        albumSort = s.albumSort,

                                                        onAlbumSortChange = { sort -> vm.update { it.copy(albumSort = sort) } },

                                                        glass = albumsGlass,

                                                        onOpenAlbum = { nav.navigate("album/${it.id}") },

                                                        onOpenMemory = { nav.navigate("collection/memory_${it.id}") },

                                                        onOpenCollection = { col ->

                                                            when (col) {

                                                                SystemCollection.Favorites -> nav.navigate("collection/favorites")

                                                                SystemCollection.RecentlyViewed -> nav.navigate("collection/recent")

                                                                SystemCollection.Videos -> nav.navigate("collection/videos")

                                                                SystemCollection.Screenshots -> nav.navigate("collection/screenshots")

                                                                SystemCollection.Camera -> nav.navigate("collection/camera")

                                                                SystemCollection.StorageCleanup -> nav.navigate("storage")

                                                                SystemCollection.Duplicates -> nav.navigate("duplicates")

                                                                SystemCollection.RecentlyDeleted -> nav.navigate("collection/trash")

                                                                SystemCollection.ExcludedFolders -> nav.navigate("excluded")



                                                            }

                                                        },

                                                        onCreateAlbum = { name -> gvm.createAlbum(name) },

                                                        onRenameAlbum = { album, name -> gvm.renameAlbum(album.id, name) },

                                                        onTogglePin = { album -> gvm.togglePinAlbum(album.id, album.pinned) },

                                                        onPickCover = { album -> coverPickerAlbum = album },

                                                        onDeleteAlbum = { album -> gvm.deleteAlbum(album.id) },

                                                        subNav = subBar,

                                                    )



                                                    PhotosSubTab.Search -> SearchScreen(

                                                        query = searchQuery,

                                                        onQuery = { searchQuery = it },

                                                        onSubmitQuery = { q -> gvm.addSearchHistory(q) },

                                                        scope = searchScope,

                                                        onScope = { searchScope = it },

                                                        dateRange = dateRange,

                                                        onDateRange = { dateRange = it },

                                                        sizeFilter = sizeFilter,

                                                        onSizeFilter = { sizeFilter = it },

                                                        recent = recentSearches,

                                                        onClearRecent = { gvm.clearSearchHistory() },

                                                        onRemoveRecent = { q -> gvm.removeSearchHistory(q) },

                                                        allTags = allTags.map { it.name },

                                                        selectedTag = selectedSearchTag,

                                                        onSelectTag = { selectedSearchTag = it },

                                                        savedSearches = savedSearches,

                                                        onSaveSearch = { name ->

                                                            val json = serializeSavedSearch(

                                                                query = searchQuery,

                                                                scope = searchScope,

                                                                dateRange = dateRange,

                                                                sizeFilter = sizeFilter,

                                                                tag = selectedSearchTag,
                                                                orientation = searchOrientation,
                                                            )

                                                            gvm.saveSearch(name, json)

                                                            toast = "Saved \"$name\""

                                                        },

                                                        onApplySavedSearch = { saved ->

                                                            applySavedSearch(saved.queryJson) { q, sc, dr, sf, tg, ori ->

                                                                searchQuery = q

                                                                searchScope = sc

                                                                dateRange = dr

                                                                sizeFilter = sf

                                                                selectedSearchTag = tg
                                                                searchOrientation = ori

                                                            }

                                                        },

                                                        onDeleteSavedSearch = { id -> gvm.deleteSavedSearch(id) },
                                                        orientation = searchOrientation,
                                                        onOrientation = { searchOrientation = it },

                                                        index = when {

                                                            !s.ocrEnabled -> IndexStatus.Disabled

                                                            ocrPercent != null -> IndexStatus.Indexing(ocrPercent ?: 0)

                                                            access == Access.Selected -> IndexStatus.LimitedAccess

                                                            else -> IndexStatus.Ready

                                                        },

                                                        ocrCount = ocrCount,

                                                        onRunOcrScan = {

                                                            OcrScheduler.enqueue(ctx, immediate = true)

                                                            toast = "OCR background scan started"

                                                        },

                                                        resultCount = if (

                                                            searchQuery.isBlank() &&

                                                            searchScope == SearchScope.All &&

                                                            dateRange == DateRangeFilter.Any &&

                                                            sizeFilter == SizeFilter.Any &&
                                                            searchOrientation == null &&

                                                            selectedSearchTag == null

                                                        ) null else items.itemCount,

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

                                                                                IntentResults.pick(activity, listOf(uri))

                                                                            }

                                                                        } else {

                                                                            gvm.toggleSelect(m.id)

                                                                        }

                                                                    } else {

                                                                        val snap = items.itemSnapshotList.items.filterIsInstance<GalleryItem.Media>()

                                                                        viewerList = snap.map {

                                                                            ViewerItem(it.id, it.uri, it.description, null, it.isVideo, it.id in favorites)

                                                                        }

                                                                        viewerIndex = snap.indexOfFirst { it.id == m.id }.coerceAtLeast(0)

                                                                        if (searchQuery.isNotBlank()) gvm.addSearchHistory(searchQuery)

                                                                        nav.navigate("viewer")

                                                                    }

                                                                },

                                                                onToggleSelect = { gvm.toggleSelect(it.id) },

                                                                onToggleGroupSelect = { groupIds ->

                                                                    val allInGroup = groupIds.all { it in selection }

                                                                    gvm.setSelected(if (allInGroup) selection - groupIds else selection + groupIds)

                                                                },

                                                                onRetry = { items.retry() },

                                                                onRequestAccess = {
                                                                    AppLockStateHolder.suppressNextBackgroundLock()
                                                                    permLauncher.launch(Permissions.mediaPermissions())
                                                                },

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
                                                    vm.volumeShutterHandler = handler
                                                    cvm.onHostEnter()

                                                    onDispose {

                                                        if (vm.volumeShutterHandler === handler) {
                                                            vm.volumeShutterHandler = null
                                                        }

                                                        cvm.onTabHidden()

                                                    }

                                                }

                                                CameraHost(

                                                    vm = cvm,

                                                    onClose = { tab = FarTab.Photos },

                                                    onOpenLast = { capturedUri, isVideo ->
                                                        viewerList = listOf(
                                                            ViewerItem(
                                                                id = -1L,
                                                                uri = capturedUri.toString(),
                                                                title = if (isVideo) "Recent video" else "Recent capture",
                                                                subtitle = null,
                                                                isVideo = isVideo,
                                                                isFavorite = false,
                                                            )
                                                        )

                                                        viewerIndex = 0

                                                        nav.navigate("viewer")

                                                    },

                                                    onEditLastScan = { scanUri ->

                                                        nav.navigate("editor/${Uri.encode(scanUri.toString())}")

                                                    },

                                                    onScanPdfSaved = {

                                                        gvm.refreshAll()

                                                        items.refresh()

                                                    },

                                                )

                                            }



                                            FarTab.Files -> FilesTab(

                                                glass = filesGlass,

                                                onOpenMedia = { uri, name, isVideo ->

                                                    viewerList = listOf(

                                                        ViewerItem(

                                                            id = -200L,

                                                            uri = uri.toString(),

                                                            title = name,

                                                            subtitle = null,

                                                            isVideo = isVideo,

                                                            isFavorite = false,

                                                        )

                                                    )

                                                    viewerIndex = 0

                                                    nav.navigate("viewer")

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

                                                onClick = { IntentResults.cancel(activity) },

                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("picker_cancel_button"),

                                            ) {

                                                Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.error)

                                            }

                                        }

                                    }



                                    if (!wide && tab != FarTab.Camera) {

                                        Box(Modifier.align(Alignment.BottomCenter)) {

                                            GlassBottomBar(

                                                glass = activeGlass,

                                                selected = tab,

                                                onSelect = { tab = it },

                                                visible = selection.isEmpty(),

                                            )

                                        }

                                    }



                                    if (selection.isNotEmpty()) {

                                        Row(

                                            Modifier

                                                .align(Alignment.BottomCenter)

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

                                                    scope.launch {
                                                        val uris = resolveAllSelectedMediaUris()
                                                        IntentResults.pick(activity, uris.take(pick.maxItems))
                                                    }

                                                },

                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),

                                            ) { Text("Return $selectionCount") }

                                        } else {

                                            TextButton(

                                                onClick = {

                                                    val allIds = items.itemSnapshotList.items

                                                        .filterIsInstance<GalleryItem.Media>()

                                                        .map { it.id }

                                                        .toSet()

                                                    gvm.setSelected(allIds)

                                                },

                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),

                                            ) { Text(stringResource(R.string.batch_all)) }

                                            val allFav = selection.all { it in favorites }

                                            TextButton(

                                                onClick = {

                                                    scope.launch {
                                                        val allIds = withContext(Dispatchers.IO) { gvm.snapshotSelectedIds() }
                                                        gvm.setFavorites(allIds, !allFav)
                                                        toast = if (!allFav) "Added ${allIds.size} to Favorites" else "Removed from Favorites"
                                                    }

                                                },

                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),

                                            ) { Text(stringResource(if (allFav) R.string.batch_unfav else R.string.batch_fav)) }

                                            TextButton(

                                                onClick = {
                                                    scope.launch {
                                                        albumPickerTargets = withContext(Dispatchers.IO) { gvm.snapshotSelectedIds() }
                                                    }
                                                },

                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),

                                            ) {

                                                Text(stringResource(R.string.batch_album))

                                            }

                                            if (selectionCount == 2) {

                                                val pair = selection.toList()

                                                if (pair.all { rowById[it] != null }) {

                                                    TextButton(

                                                        onClick = {

                                                            gvm.clearSelection()

                                                            nav.navigate("compare/${pair[0]}/${pair[1]}")

                                                        },

                                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_compare_button"),

                                                    ) { Text(stringResource(R.string.batch_compare)) }

                                                }

                                            }

                                            val selectedRows = selection.mapNotNull { rowById[it] }

                                            val selectedPhotos = selectedRows.filter { !it.isVideo }

                                            if (selectedPhotos.size >= 2) {

                                                TextButton(

                                                    onClick = { creationTargets = selectedPhotos },

                                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_create_button"),

                                                ) { Text(stringResource(R.string.batch_create)) }

                                            }

                                            if (selectedPhotos.isNotEmpty()) {

                                                TextButton(

                                                    onClick = {
                                                        if (selectionCount > selection.size) {
                                                            scope.launch {
                                                                val allIds = withContext(Dispatchers.IO) { gvm.snapshotSelectedIds() }
                                                                batchResizeTargets = allIds.mapNotNull { rowById[it] }
                                                            }
                                                        } else {
                                                            batchResizeTargets = selectedRows
                                                        }
                                                    },

                                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_resize_button"),

                                                ) { Text(stringResource(R.string.batch_resize)) }

                                            }

                                            if (selectedRows.isNotEmpty()) {

                                                TextButton(

                                                    onClick = {
                                                        if (selectionCount > selection.size) {
                                                            scope.launch {
                                                                val allIds = withContext(Dispatchers.IO) { gvm.snapshotSelectedIds() }
                                                                batchRenameTargets = allIds.mapNotNull { rowById[it] }
                                                            }
                                                        } else {
                                                            batchRenameTargets = selectedRows
                                                        }
                                                    },

                                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_rename_button"),

                                                ) { Text(stringResource(R.string.batch_rename)) }

                                            }

                                            TextButton(

                                                onClick = {

                                                    scope.launch {
                                                        val rawUris = resolveAllSelectedMediaUris()
                                                        if (rawUris.isNotEmpty()) {
                                                            quickShareTargets = rawUris
                                                        }
                                                    }

                                                },

                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_share_button"),

                                            ) { Text(stringResource(R.string.action_share)) }

                                            TextButton(
                                                onClick = {
                                                    scope.launch {
                                                        requestHideInVault(resolveAllSelectedMediaUris())
                                                    }
                                                },
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("batch_hide_in_vault_button"),
                                            ) { Text(stringResource(R.string.action_hide_in_vault)) }

                                            TextButton(

                                                onClick = {

                                                    scope.launch {
                                                        trash(resolveAllSelectedMediaUris())
                                                    }

                                                },

                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),

                                            ) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }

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

                                    batchProgress?.let { op ->

                                        OperationProgressSheet(

                                            glass = activeGlass,

                                            op = op,

                                            onCancel = {

                                                batchJob?.cancel()

                                                batchProgress = null

                                                toast = "Batch operation cancelled"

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
                                                scope.launch {
                                                    when {
                                                        isVaultHide -> {
                                                            val retryUris = farGalleryTransferUseCase.retryableUrisForOperation(firstOp.id)
                                                            if (retryUris.isNotEmpty()) {
                                                                requestHideInVault(retryUris)
                                                            } else {
                                                                transferDetailsItems = withContext(Dispatchers.IO) {
                                                                    db.operationItems().forOperation(firstOp.id)
                                                                }
                                                                transferDetailsHasSpec = false
                                                                transferDetailsOp = firstOp
                                                            }
                                                        }
                                                        !isTransfer -> {
                                                            db.operations().dismiss(firstOp.id)
                                                            db.operationItems().clearForOperation(firstOp.id)
                                                        }
                                                        else -> {
                                                            val resumedId = withContext(Dispatchers.IO) {
                                                                FileTransferWorker.resumeOrRetry(ctx, db, firstOp.id, retryFailed = true)
                                                            }
                                                            if (resumedId != null) {
                                                                toast = ctx.getString(R.string.transfer_resumed_toast)
                                                            } else {
                                                                transferDetailsItems = withContext(Dispatchers.IO) {
                                                                    db.operationItems().forOperation(firstOp.id)
                                                                }
                                                                transferDetailsHasSpec = false
                                                                transferDetailsOp = firstOp
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                            secondaryActionLabel = if (isTransfer || isVaultHide) stringResource(R.string.transfer_details) else null,
                                            onSecondaryAction = if (isTransfer || isVaultHide) {
                                                {
                                                    scope.launch {
                                                        transferDetailsItems = withContext(Dispatchers.IO) {
                                                            db.operationItems().forOperation(firstOp.id)
                                                        }
                                                        transferDetailsHasSpec = if (isVaultHide) {
                                                            farGalleryTransferUseCase.retryableUrisForOperation(firstOp.id).isNotEmpty()
                                                        } else {
                                                            withContext(Dispatchers.IO) {
                                                                TransferJobStore.get(ctx, firstOp.id) != null
                                                            }
                                                        }
                                                        transferDetailsOp = firstOp
                                                    }
                                                }
                                            } else null,
                                            onDismiss = {
                                                scope.launch {
                                                    db.operations().dismiss(firstOp.id)
                                                    db.operationItems().clearForOperation(firstOp.id)
                                                    TransferJobStore.remove(ctx, firstOp.id)
                                                }
                                            },







                                            modifier = Modifier.padding(horizontal = FarSpacing.screenPadding),

                                        )

                                    }



                                    toast?.let { t ->

                                        GlassToast(activeGlass, t, stringResource(R.string.action_ok), onAction = { toast = null })

                                    }

                                }

                            }

                        }

                    }

                    }

                }



                composable("album/{albumId}") { entry ->

                    val albumId = entry.arguments?.getString("albumId")?.toLongOrNull() ?: 0L

                    val album = albums.firstOrNull { it.id == albumId }

                    val ids = remember(albumRefs, albumId) {

                        albumRefs.filter { it.albumId == albumId }.map { it.mediaId }.toSet()

                    }

                    FarErrorBoundary(

                        faultCode = if (albumId <= 0L) "FG-INP-ALBUM" else null,

                        onRecover = { gvm.refreshAll() },

                        onBack = { nav.popBackStack() },

                    ) {

                        val subGvm: GalleryViewModel = viewModel(

                            key = "album_$albumId",

                            factory = GalleryViewModel.factory(

                                ctx.contentResolver,

                                db,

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

                        BackHandler { nav.popBackStack() }

                        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {

                            SubCollectionHeader(

                                title = album?.name ?: stringResource(R.string.albums_title),

                                subtitle = "${ids.size} items",

                                onBack = { nav.popBackStack() },

                                actionLabel = if (albumPhotoRows.size >= 2) stringResource(R.string.batch_create) else null,

                                onAction = if (albumPhotoRows.size >= 2) {

                                    { creationTargets = albumPhotoRows }

                                } else null,

                                secondaryActionLabel = if (ids.isNotEmpty() && album != null) "Cover" else null,

                                onSecondaryAction = if (ids.isNotEmpty() && album != null) {

                                    {

                                        coverPickerAlbum = AlbumUi(album.id, album.name, ids.size, null, album.pinned, album.createdAt)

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

                                    viewerList = snap.map { ViewerItem(it.id, it.uri, it.description, null, it.isVideo, it.id in favorites) }

                                    viewerIndex = snap.indexOfFirst { it.id == m.id }.coerceAtLeast(0)

                                    nav.navigate("viewer")

                                },

                                onToggleSelect = { subGvm.toggleSelect(it.id) },

                                onRetry = { subItems.retry() },

                                onRequestAccess = { permLauncher.launch(Permissions.mediaPermissions()) },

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



                composable("collection/{kind}") { entry ->

                    val kind = entry.arguments?.getString("kind").orEmpty()

                    FarErrorBoundary(

                        faultCode = if (kind.isBlank()) "FG-INP-COL" else null,

                        onRecover = {

                            gvm.refreshAll()

                            trashedRefreshNonce++

                        },

                        onBack = { nav.popBackStack() },

                    ) {

                        if (kind == "trash") {

                            var trashedRows by remember { mutableStateOf<List<MediaRow>>(emptyList()) }

                            var trashLoading by remember { mutableStateOf(true) }

                            LaunchedEffect(trashedRefreshNonce) {

                                trashLoading = true

                                val res = repo.queryAll(MediaFilter(trashedOnly = true), SortKey.Modified, descending = true)

                                trashedRows = (res as? FarResult.Ok)?.value ?: emptyList()

                                trashLoading = false

                            }

                            TrashManagerScreen(

                                rows = trashedRows,

                                loading = trashLoading,

                                onOpen = { row ->

                                    viewerList = listOf(

                                        ViewerItem(row.id, row.uri.toString(), row.name, null, row.isVideo, row.id in favorites)

                                    )

                                    viewerIndex = 0

                                    nav.navigate("viewer")

                                },

                                onRestore = { uris ->

                                    runCatching {

                                        restoreLauncher.launch(IntentSenderRequest.Builder(repo.trashRequest(uris, false)).build())

                                    }.onFailure {

                                        LocalDiagnostics.recordEvent(ctx, "FG-RESTORE", "trash_restore", it.javaClass.simpleName)

                                        toast = "Couldn't open restore confirmation."

                                    }

                                },

                                onPermanentDelete = { uris ->

                                    runCatching {

                                        permanentDeleteLauncher.launch(IntentSenderRequest.Builder(repo.deleteRequest(uris)).build())

                                    }.onFailure {

                                        LocalDiagnostics.recordEvent(ctx, "FG-DEL-PERM", "trash_empty", it.javaClass.simpleName)

                                        toast = "Couldn't open delete confirmation."

                                    }

                                },

                                onBack = { nav.popBackStack() },

                            )

                        } else {

                            val mem = if (kind.startsWith("memory_")) memories.firstOrNull { it.id == kind.removePrefix("memory_") } else null

                            val colFilter = when (kind) {

                                "favorites" -> MediaFilter(onlyIds = favorites, forceEmpty = favorites.isEmpty())

                                "recent" -> MediaFilter(onlyIds = recentViewIds.toSet(), forceEmpty = recentViewIds.isEmpty())

                                "videos" -> MediaFilter(kind = MediaKind.Videos)

                                "screenshots" -> MediaFilter(pathContains = "Screenshots")

                                "camera" -> MediaFilter(pathContains = "DCIM/Camera", pathOrIds = farCapturedIds)

                                else -> if (mem != null) MediaFilter(onlyIds = mem.mediaIds, forceEmpty = mem.mediaIds.isEmpty()) else MediaFilter()

                            }

                            val subGvm: GalleryViewModel = viewModel(

                                key = "col_$kind",

                                factory = GalleryViewModel.factory(ctx.contentResolver, db, colFilter),

                            )

                            LaunchedEffect(colFilter) { subGvm.filter.value = colFilter }

                            val subItems = subGvm.items.collectAsLazyPagingItems()

                            val subSel by subGvm.selection.collectAsState()

                            val subZoom by subGvm.zoom.collectAsState()

                            val subSort by subGvm.sort.collectAsState()

                            val subDesc by subGvm.descending.collectAsState()

                            val title = when (kind) {

                                "favorites" -> stringResource(R.string.collection_favorites)

                                "recent" -> stringResource(R.string.collection_recent)

                                "videos" -> stringResource(R.string.collection_videos)

                                "screenshots" -> stringResource(R.string.collection_screenshots)

                                "camera" -> stringResource(R.string.collection_camera)

                                else -> mem?.title ?: stringResource(R.string.collections_title)

                            }



                            BackHandler { nav.popBackStack() }

                            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {

                                SubCollectionHeader(

                                    title = title,

                                    subtitle = mem?.subtitle,

                                    onBack = { nav.popBackStack() },

                                )

                                GalleryScreen(

                                    items = subItems,

                                    glass = subGlass,

                                    zoom = subZoom,

                                    onZoomChange = { subGvm.zoom.value = it },

                                    selection = subSel,

                                    onOpen = { m ->

                                        val snap = subItems.itemSnapshotList.items.filterIsInstance<GalleryItem.Media>()

                                        viewerList = snap.map { ViewerItem(it.id, it.uri, it.description, null, it.isVideo, it.id in favorites) }

                                        viewerIndex = snap.indexOfFirst { it.id == m.id }.coerceAtLeast(0)

                                        nav.navigate("viewer")

                                    },

                                    onToggleSelect = { subGvm.toggleSelect(it.id) },

                                    onRetry = { subItems.retry() },

                                    onRequestAccess = { permLauncher.launch(Permissions.mediaPermissions()) },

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



                composable("compare/{leftId}/{rightId}") { entry ->

                    val leftId = entry.arguments?.getString("leftId")?.toLongOrNull() ?: 0L

                    val rightId = entry.arguments?.getString("rightId")?.toLongOrNull() ?: 0L

                    FarErrorBoundary(

                        faultCode = if (leftId <= 0L || rightId <= 0L) "FG-INP-CMP" else null,

                        onRecover = { gvm.refreshAll() },

                        onBack = { nav.popBackStack() },

                    ) {

                        CompareScreen(

                            left = rowById[leftId],

                            right = rowById[rightId],

                            glass = subGlass,

                            onTrash = { row ->

                                trash(listOf(row.uri))

                                nav.popBackStack()

                            },

                            onBack = { nav.popBackStack() },

                        )

                    }

                }



                composable("duplicates") {

                    BackHandler { nav.popBackStack() }

                    FarErrorBoundary(

                        faultCode = null,

                        onRecover = { gvm.refreshAll() },

                        onBack = { nav.popBackStack() },

                    ) {

                        var scanning by remember { mutableStateOf<DupScan.Progress?>(DupScan.Progress(0, 0)) }

                        var groups by remember { mutableStateOf<List<DupGroup>>(emptyList()) }

                        var blurScanRequested by remember { mutableStateOf(false) }

                        var blurScanning by remember { mutableStateOf<BlurScan.Progress?>(null) }

                        var blurryItems by remember { mutableStateOf<List<BlurCandidate>>(emptyList()) }

                        val inAlbumIds = remember(albumRefs) { albumRefs.map { it.mediaId }.toSet() }

                        val burstGroups = remember(libraryRows, favorites, inAlbumIds) {

                            BurstDetector.findBursts(libraryRows, favorites, inAlbumIds)

                        }

                        LaunchedEffect(libraryRows, favorites, inAlbumIds) {

                            DuplicateFinder(ctx.contentResolver, db).scan(libraryRows, favorites, inAlbumIds).collect { ev ->

                                when (ev) {

                                    is DupScan.Progress -> scanning = ev

                                    is DupScan.Done -> {

                                        scanning = null

                                        groups = ev.groups

                                    }

                                }

                            }

                        }

                        LaunchedEffect(blurScanRequested, libraryRows, favorites, inAlbumIds) {

                            if (blurScanRequested) {

                                BlurDetector.scanPhotos(ctx.contentResolver, libraryRows, favorites, inAlbumIds, ctx = ctx).collect { ev ->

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

                            onBack = { nav.popBackStack() },

                            onTrash = { trash(it) },

                            blurScanning = blurScanning,

                            blurryItems = blurryItems,

                            burstGroups = burstGroups,

                            onStartBlurScan = { blurScanRequested = true },

                            onPreview = { row ->

                                viewerList = listOf(

                                    ViewerItem(

                                        id = row.id,

                                        uri = row.uri.toString(),

                                        title = row.name,

                                        subtitle = null,

                                        isVideo = row.isVideo,

                                        isFavorite = row.id in favorites,

                                    )

                                )

                                viewerIndex = 0

                                nav.navigate("viewer")

                            },

                        )

                    }

                }



                composable("excluded") {

                    FarErrorBoundary(

                        faultCode = null,

                        onRecover = { gvm.refreshAll() },

                        onBack = { nav.popBackStack() },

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

                            onUpdateRule = { path, hidden, timeline, ocr ->

                                gvm.updateFolderRule(path, hidden, timeline, ocr)

                            },

                            onToggleExclude = { path, ex ->

                                if (ex) gvm.excludeFolder(path) else gvm.includeFolder(path)

                            },

                            onBack = { nav.popBackStack() },

                        )

                    }

                }



                composable("viewer") {

                    FarErrorBoundary(

                        faultCode = null,

                        onRecover = { gvm.refreshAll() },

                        onBack = { nav.popBackStack() },

                    ) {

                        val liveList = remember(viewerList, favorites) {

                            viewerList.map { it.copy(isFavorite = it.id in favorites) }

                        }

                        ViewerScreen(

                            items = liveList,

                            startIndex = viewerIndex,

                            glass = subGlass,

                            onClose = { nav.popBackStack() },

                            onFavorite = { item -> if (item.id > 0) gvm.toggleFavorite(item.id) },

                            onShare = { item ->

                                val raw = safeParseMediaUri(item.uri) ?: return@ViewerScreen

                                if (!item.isVideo) {

                                    quickShareTargets = listOf(raw)

                                } else {

                                    runCatching {

                                        activity.startActivity(

                                            Intent.createChooser(

                                                Intent(Intent.ACTION_SEND)

                                                    .setType("video/*")

                                                    .putExtra(Intent.EXTRA_STREAM, raw)

                                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),

                                                null,

                                            )

                                        )

                                    }.onFailure { err ->

                                        LocalDiagnostics.recordEvent(ctx, "FG-SHARE", "viewer_share", err.javaClass.simpleName)

                                        toast = "No app found to share"

                                    }

                                }

                            },

                            onEdit = { nav.navigate("editor/${Uri.encode(it.uri)}?mediaId=${it.id}") },

                            onDelete = { safeParseMediaUri(it.uri)?.let { uri -> trash(listOf(uri)) } },
                            onHideInVault = { item ->
                                val uri = safeParseMediaUri(item.uri) ?: return@ViewerScreen
                                requestHideInVault(listOf(uri))
                            },

                            onAddToAlbum = { item -> if (item.id > 0) albumPickerTargets = listOf(item.id) },

                            onCompare = { item -> comparePickerSourceId = item.id },

                            onOpenWith = { item ->

                                val uri = safeParseMediaUri(item.uri) ?: return@ViewerScreen

                                runCatching {

                                    activity.startActivity(

                                        Intent.createChooser(

                                            Intent(Intent.ACTION_VIEW)

                                                .setDataAndType(uri, if (item.isVideo) "video/*" else "image/*")

                                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),

                                            null,

                                        )

                                    )

                                }.onFailure { err ->

                                    LocalDiagnostics.recordEvent(ctx, "FG-OPEN", "viewer_open_with", err.javaClass.simpleName)

                                    toast = "No app found to open this item"

                                }

                            },

                            onPageChanged = { item ->

                                if (item.id > 0L) gvm.recordRecentView(item.id)

                            },

                            detailsContent = { item ->

                                val tags by remember(db, item.id) {

                                    db.tags().tagsForMedia(item.id).catch { emit(emptyList()) }

                                }.collectAsState(initial = emptyList())

                                var ocrText by remember(item.id) { mutableStateOf<String?>(null) }

                                var ocrBusy by remember(item.id) { mutableStateOf(false) }

                                LaunchedEffect(item.id) {

                                    if (item.id > 0) ocrText = db.ocr().get(item.id)?.extractedText

                                }

                                MediaDetailsSheetContent(

                                    item = item,

                                    row = rowById[item.id],

                                    tags = tags,

                                    ocrText = ocrText,

                                    ocrLoading = ocrBusy,

                                    onAddTag = { tagName -> if (item.id > 0) gvm.addTag(item.id, tagName) },

                                    onRemoveTag = { tagId -> if (item.id > 0) gvm.removeTag(item.id, tagId) },

                                    onTagClick = { tagName ->

                                        nav.popBackStack()

                                        tab = FarTab.Photos

                                        photosSubTab = PhotosSubTab.Search

                                        selectedSearchTag = tagName

                                    },

                                    onScanOcr = {

                                        val uri = safeParseMediaUri(item.uri) ?: return@MediaDetailsSheetContent

                                        scope.launch {

                                            ocrBusy = true

                                            val res = ocrIndexer.extractAndIndex(item.id, uri)

                                            ocrText = (res as? FarResult.Ok)?.value ?: ""

                                            ocrBusy = false

                                        }

                                    },

                                    onShareClean = {

                                        val uri = safeParseMediaUri(item.uri) ?: return@MediaDetailsSheetContent

                                        scope.launch {

                                            val clean = ExifScrubber.createStrippedShareCopies(ctx, listOf(uri)).firstOrNull() ?: uri

                                            runCatching {

                                                activity.startActivity(

                                                    Intent.createChooser(

                                                        Intent(Intent.ACTION_SEND)

                                                            .setType("image/*")

                                                            .putExtra(Intent.EXTRA_STREAM, clean)

                                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),

                                                        null,

                                                    )

                                                )

                                            }.onFailure { err ->

                                                LocalDiagnostics.recordEvent(ctx, "FG-SHARE", "viewer_share_clean", err.javaClass.simpleName)

                                                toast = "No app found to share"

                                            }

                                        }

                                    },

                                    onSaveCleanCopy = {

                                        val uri = safeParseMediaUri(item.uri) ?: return@MediaDetailsSheetContent

                                        scope.launch {

                                            when (ExifScrubber.saveCleanCopyToGallery(ctx, uri, item.title)) {

                                                is FarResult.Ok -> {

                                                    toast = "Saved clean copy without GPS/EXIF"

                                                    gvm.refreshAll()

                                                    items.refresh()

                                                }

                                                is FarResult.Err -> toast = "Couldn't save clean copy"

                                            }

                                        }

                                    },

                                    onExportPdf = if (!item.isVideo) {

                                        {

                                            val uri = safeParseMediaUri(item.uri) ?: return@MediaDetailsSheetContent

                                            scope.launch {

                                                when (val res = PdfExporter.exportImageToPdf(ctx, uri, item.title)) {

                                                    is FarResult.Ok -> toast = ctx.getString(R.string.viewer_pdf_saved)

                                                    is FarResult.Err -> {

                                                        LocalDiagnostics.recordEvent(ctx, res.error.code, "viewer_pdf", res.error.userTitle())

                                                        toast = ctx.getString(R.string.viewer_pdf_failed)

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

                                            scope.launch(Dispatchers.IO) { videoPosStore.save(item.uri, ms) }

                                        }

                                    },

                                    onFrameGrab = { ms ->

                                        val uri = safeParseMediaUri(item.uri) ?: return@VideoPlayer

                                        scope.launch {

                                            when (FrameGrabber.grab(ctx, uri, ms)) {

                                                is FarResult.Ok -> {
                                                    toast = "Saved frame to Pictures/Far Gallery"
                                                    gvm.refreshAll()
                                                    items.refresh()
                                                }

                                                is FarResult.Err -> toast = "Couldn't capture frame"

                                            }

                                        }

                                    },

                                    onTrim = { dur -> safeParseMediaUri(item.uri)?.let { trimTarget = it to dur } },

                                    onOpenWith = {

                                        val uri = safeParseMediaUri(item.uri) ?: return@VideoPlayer

                                        runCatching {

                                            activity.startActivity(

                                                Intent.createChooser(

                                                    Intent(Intent.ACTION_VIEW)

                                                        .setDataAndType(uri, "video/*")

                                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),

                                                    null,

                                                )

                                            )

                                        }.onFailure { err ->

                                            LocalDiagnostics.recordEvent(ctx, "FG-OPEN", "video_open_with", err.javaClass.simpleName)

                                            toast = "No app found to open this video"

                                        }

                                    },

                                )

                            },

                        )

                    }

                }



                composable("camera") {

                    BackHandler { nav.popBackStack() }

                    FarErrorBoundary(

                        faultCode = null,

                        onRecover = { nav.popBackStack() },

                        onBack = { nav.popBackStack() },

                    ) {

                        val cvm: CameraViewModel = viewModel()

                        LaunchedEffect(s.cameraGrid) { cvm.setGridInitial(s.cameraGrid) }

                        DisposableEffect(cvm) {

                            val handler: () -> Unit = { cvm.shutter() }
                            vm.volumeShutterHandler = handler
                            cvm.onHostEnter()

                            onDispose {

                                if (vm.volumeShutterHandler === handler) {
                                    vm.volumeShutterHandler = null
                                }

                                cvm.onTabHidden()

                            }

                        }

                        CameraHost(

                            vm = cvm,

                            onClose = { nav.popBackStack() },

                            onOpenLast = { capturedUri, isVideo ->

                                viewerList = listOf(

                                    ViewerItem(

                                        id = -1L,

                                        uri = capturedUri.toString(),

                                        title = if (isVideo) "Recent video" else "Recent capture",

                                        subtitle = null,

                                        isVideo = isVideo,

                                        isFavorite = false,

                                    )

                                )

                                viewerIndex = 0

                                nav.navigate("viewer")

                            },

                            onEditLastScan = { scanUri ->

                                nav.navigate("editor/${Uri.encode(scanUri.toString())}")

                            },

                            onScanPdfSaved = {

                                gvm.refreshAll()

                                items.refresh()

                            },

                        )

                    }

                }



                composable("editor/{uri}?mediaId={mediaId}") { entry ->

                    val rawArg = entry.arguments?.getString("uri").orEmpty()

                    val parsedUri = remember(rawArg) { safeParseMediaUri(Uri.decode(rawArg)) }

                    val mediaId = entry.arguments?.getString("mediaId")?.toLongOrNull() ?: 0L

                    FarErrorBoundary(

                        faultCode = if (rawArg.isBlank()) "FG-INP-EDIT" else null,

                        onRecover = { gvm.refreshAll() },

                        onBack = { nav.popBackStack() },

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

                                LocalDiagnostics.recordEvent(ctx, "FG-INP", "editor_route", "invalid uri")

                                err = "This image link is invalid. The original is untouched."

                                return@LaunchedEffect

                            }

                            if (mediaId > 0L) {

                                initialRecipe = EditState.fromJson(db.editRecipes().latestForMedia(mediaId)?.operationsJson)

                                recipeReady = true

                            }

                            when (val loaded = EditorEngine.load(ctx, parsedUri, 1440)) {

                                is FarResult.Ok -> bmp = loaded.value

                                is FarResult.Err -> {

                                    LocalDiagnostics.recordEvent(ctx, loaded.error.code, "editor_load", loaded.error.userTitle())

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

                            onCancel = { nav.popBackStack() },

                            copiedRecipe = copiedEditRecipe,

                            onCopyRecipe = { recipe ->

                                copiedEditRecipe = recipe

                                toast = ctx.getString(R.string.editor_edits_copied)

                            },

                            onPasteRecipe = { copiedEditRecipe },

                            onSaveSplit = { st, stripExif ->

                                val targetUri = parsedUri ?: return@EditorScreen

                                val b = bmp ?: return@EditorScreen

                                saving = true

                                scope.launch {

                                    when (val res = EditorEngine.saveBeforeAfterSplitCopy(ctx, targetUri, b, st, 94, stripExif)) {

                                        is FarResult.Ok -> {

                                            saving = false

                                            toast = ctx.getString(R.string.editor_split_saved)

                                            gvm.refreshAll()

                                            items.refresh()

                                        }

                                        is FarResult.Err -> {

                                            saving = false

                                            LocalDiagnostics.recordEvent(ctx, res.error.code, "editor_save_split", res.error.userTitle())

                                            toast = "Couldn't save. ${res.error.userSummary()}"

                                        }

                                    }

                                }

                            },

                            onSave = { st, stripExif ->

                                val targetUri = parsedUri ?: return@EditorScreen

                                val b = bmp ?: return@EditorScreen

                                saving = true

                                scope.launch {

                                    when (val res = EditorEngine.saveCopy(ctx, targetUri, b, st, 94, stripExif)) {

                                        is FarResult.Ok -> {

                                            if (mediaId > 0) {

                                                db.editRecipes().upsert(

                                                    EditRecipe(

                                                        mediaId = mediaId,

                                                        sourceSize = rowById[mediaId]?.sizeBytes ?: 0L,

                                                        operationsJson = st.toJson(),

                                                        outputUri = res.value.toString(),

                                                        updatedAt = System.currentTimeMillis(),

                                                    )

                                                )

                                            }

                                            toast = if (stripExif) "Saved clean copy" else "Saved a copy"

                                            gvm.refreshAll()

                                            items.refresh()

                                            nav.popBackStack()

                                        }

                                        is FarResult.Err -> {

                                            saving = false

                                            LocalDiagnostics.recordEvent(ctx, res.error.code, "editor_save", res.error.userTitle())

                                            toast = "Couldn't save. ${res.error.userSummary()}"

                                        }

                                    }

                                }

                            },

                        )

                    }

                }



                composable("storage") {

                    FarErrorBoundary(

                        faultCode = null,

                        onRecover = { gvm.refreshAll() },

                        onBack = { nav.popBackStack() },

                    ) {

                        StorageAnalyzerScreen(

                            rows = libraryRows,

                            onBack = { nav.popBackStack() },

                            onPreview = { row ->

                                viewerList = listOf(

                                    ViewerItem(

                                        id = row.id,

                                        uri = row.uri.toString(),

                                        title = row.name,

                                        subtitle = null,

                                        isVideo = row.isVideo,

                                        isFavorite = row.id in favorites,

                                    )

                                )

                                viewerIndex = 0

                                nav.navigate("viewer")

                            },

                            onTrash = { trash(it) },

                        )

                    }

                }



                composable("settings") {

                    FarErrorBoundary(

                        faultCode = null,

                        onRecover = { nav.popBackStack() },

                        onBack = { nav.popBackStack() },

                    ) {

                        SettingsScreen(

                            s = s,

                            ocrCount = ocrCount,

                            safeMode = safeMode,

                            onLeaveSafeMode = { vm.leaveSafeMode() },

                            onChange = { t -> vm.update(t) },

                            onOpenSystemDefaults = {
                                runCatching { activity.startActivity(DefaultApps.systemDefaults()) }
                                    .onFailure { toast = ctx.getString(R.string.settings_defaults_fallback_toast) }
                            },
                            onOpenAppDefaults = {
                                runCatching { activity.startActivity(DefaultApps.farAppDefaultsSettings(ctx)) }
                                    .recoverCatching { activity.startActivity(DefaultApps.appDetails(ctx.packageName)) }
                                    .onFailure { toast = ctx.getString(R.string.settings_defaults_fallback_toast) }
                            },
                            onFixDefault = { role, st ->
                                when (st) {
                                    is DefaultStatus.Other -> {
                                        toast = ctx.getString(R.string.settings_defaults_clear_other_toast, st.label)
                                        runCatching { activity.startActivity(DefaultApps.appDetails(st.packageName)) }
                                            .onFailure { toast = ctx.getString(R.string.settings_defaults_fallback_toast) }
                                    }
                                    DefaultStatus.AskEveryTime, DefaultStatus.Mine -> {
                                        if (role == com.example.app.DefaultRole.Camera) {
                                            runCatching { activity.startActivity(DefaultApps.systemDefaults()) }
                                                .recoverCatching { activity.startActivity(DefaultApps.farAppDefaultsSettings(ctx)) }
                                                .recoverCatching { activity.startActivity(DefaultApps.appDetails(ctx.packageName)) }
                                                .onFailure { toast = ctx.getString(R.string.settings_defaults_fallback_toast) }
                                        } else {
                                            runCatching { activity.startActivity(DefaultApps.farAppDefaultsSettings(ctx)) }
                                                .recoverCatching { activity.startActivity(DefaultApps.appDetails(ctx.packageName)) }
                                                .onFailure { toast = ctx.getString(R.string.settings_defaults_fallback_toast) }
                                        }
                                    }
                                    DefaultStatus.NoHandler -> {
                                        runCatching { activity.startActivity(DefaultApps.systemDefaults()) }
                                            .onFailure { toast = ctx.getString(R.string.settings_defaults_fallback_toast) }
                                    }
                                }
                            },

                            onClearCache = {

                                scope.launch(Dispatchers.IO) {

                                    com.example.core.common.FarCacheManager.clearAll(ctx)
                                    val cutoff = System.currentTimeMillis() - 5 * 60_000L
                                    runCatching { File(ctx.cacheDir, "share").deleteRecursively() }
                                    runCatching { File(ctx.cacheDir, "stripped_shares").deleteRecursively() }
                                    runCatching {
                                        ctx.cacheDir.listFiles { f ->
                                            f.isFile && f.name.startsWith("trim_") && f.name.endsWith(".mp4") && f.lastModified() < cutoff
                                        }?.forEach { it.delete() }
                                    }

                                    videoPosStore.clear()

                                    withContext(Dispatchers.Main) {

                                        toast = "Thumbnail cache cleared"

                                    }

                                }

                            },

                            onDeleteOcrIndex = {

                                scope.launch {

                                    db.ocr().clearAll()

                                    toast = "Text index deleted"

                                }

                            },

                            onManageAccess = {
                                AppLockStateHolder.suppressNextBackgroundLock()
                                permLauncher.launch(Permissions.mediaPermissions())
                            },

                            onOpenStorage = { nav.navigate("storage") },



                            onExportMetadataBackup = {

                                AppLockStateHolder.suppressNextBackgroundLock()
                                exportBackupLauncher.launch("far-gallery-metadata-${System.currentTimeMillis()}.json")

                            },

                            onImportMetadataBackup = {

                                AppLockStateHolder.suppressNextBackgroundLock()
                                importBackupLauncher.launch(arrayOf("application/json", "text/plain"))

                            },

                            quarantineItems = quarantineItems,

                            onDismissQuarantine = { uri -> gvm.dismissQuarantine(uri) },

                            onClearQuarantine = { gvm.clearQuarantine() },

                            recentOperations = recentOps,

                            onDismissOperation = { opId ->
                                scope.launch {
                                    db.operations().dismiss(opId)
                                    db.operationItems().clearForOperation(opId)
                                    TransferJobStore.remove(ctx, opId)
                                }
                            },

                            onClearOperations = {
                                scope.launch {
                                    db.operations().clearAll()
                                    db.operationItems().clearAll()
                                    TransferJobStore.clearAll(ctx)
                                }
                            },
                            onOpenOperations = { nav.navigate("operations") },
                            simSnapshot = produceState(
                                initialValue = com.example.core.integration.simservice.UnavailableSimServiceGateway.inspectStatus(),
                                simGateway,
                            ) {
                                value = withContext(Dispatchers.IO) { simGateway.inspectStatus() }
                            }.value,
                            onOpenConnections = { nav.navigate("connections") },
                            errorLogOpenCount = openErrorLogCount,
                            errorLogCrashCount = openErrorLogCrashCount,
                            onOpenErrorLog = { nav.navigate("error_log") },
                            onBackupMediaToFolder = {
                                AppLockStateHolder.suppressNextBackgroundLock()
                                backupMediaTreeLauncher.launch(null)
                            },
                            onOpenDebugTools = if (com.example.debug.DebugToolsProvider.isEnabled) ({ nav.navigate("debug_fixtures") }) else null,

                            onBack = { nav.popBackStack() },

                        )

                    }

                }
                if (com.example.debug.DebugToolsProvider.isEnabled) {
                    composable("debug_fixtures") {
                        com.example.debug.DebugToolsProvider.DebugScreen(onBack = { nav.popBackStack() })
                    }
                }
                composable("connections") {
                    FarErrorBoundary(
                        faultCode = null,
                        onRecover = { nav.popBackStack() },
                        onBack = { nav.popBackStack() },
                    ) {
                        ConnectionsScreen(
                            gateway = simGateway,
                            latestVaultOperation = latestVaultOp,
                            onOpenOperations = { nav.navigate("operations") },
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable("operations") {
                    FarErrorBoundary(
                        faultCode = null,
                        onRecover = { nav.popBackStack() },
                        onBack = { nav.popBackStack() },
                    ) {
                        OperationsScreen(
                            operations = recentOps,
                            ocrPercent = ocrPercent,
                            onInspectOperation = { op ->
                                scope.launch {
                                    transferDetailsItems = withContext(Dispatchers.IO) {
                                        db.operationItems().forOperation(op.id)
                                    }
                                    transferDetailsHasSpec = if (op.type == FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE) {
                                        farGalleryTransferUseCase.retryableUrisForOperation(op.id).isNotEmpty()
                                    } else {
                                        withContext(Dispatchers.IO) {
                                            TransferJobStore.get(ctx, op.id) != null
                                        }
                                    }
                                    transferDetailsOp = op
                                }
                            },
                            onCancelTransfer = { opId ->
                                FileTransferWorker.cancel(ctx, opId)
                            },
                            onDismissOperation = { opId ->
                                scope.launch {
                                    db.operations().dismiss(opId)
                                    db.operationItems().clearForOperation(opId)
                                    TransferJobStore.remove(ctx, opId)
                                }
                            },
                            onClearAll = {
                                scope.launch {
                                    db.operations().clearAll()
                                    db.operationItems().clearAll()
                                    TransferJobStore.clearAll(ctx)
                                }
                            },
                            errorLogOpenCount = openErrorLogCount,
                            errorLogCrashCount = openErrorLogCrashCount,
                            onOpenErrorLog = { nav.navigate("error_log") },
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable("error_log") {
                    FarErrorBoundary(
                        faultCode = null,
                        onRecover = { nav.popBackStack() },
                        onBack = { nav.popBackStack() },
                    ) {
                        ErrorLogScreen(
                            logs = errorLogs,
                            onUpdateStatus = { id, status ->
                                scope.launch(Dispatchers.IO) {
                                    errorLogRepo.updateStatus(id, status)
                                }
                            },
                            onDeleteEntry = { id ->
                                scope.launch(Dispatchers.IO) {
                                    errorLogRepo.deleteEntry(id)
                                }
                            },
                            onClearResolved = {
                                scope.launch(Dispatchers.IO) {
                                    errorLogRepo.clearResolved()
                                }
                            },
                            onClearAll = {
                                scope.launch(Dispatchers.IO) {
                                    errorLogRepo.clearAll()
                                    LocalDiagnostics.clearAll(ctx)
                                }
                            },
                            onExportDownloads = { records, format ->
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        ErrorLogExporter.exportToDownloads(ctx, records, format)
                                    }
                                    toast = if (res is FarResult.Ok) {
                                        ctx.getString(R.string.error_log_export_saved)
                                    } else {
                                        ctx.getString(R.string.error_log_export_failed)
                                    }
                                }
                            },
                            onShareBundle = { records, format ->
                                scope.launch {
                                    val chooserTitle = ctx.getString(R.string.error_log_share_action)
                                    val res = withContext(Dispatchers.IO) {
                                        ErrorLogExporter.prepareShareIntent(ctx, records, format, chooserTitle)
                                    }
                                    when (res) {
                                        is FarResult.Ok -> {
                                            AppLockStateHolder.suppressNextBackgroundLock()
                                            runCatching { activity.startActivity(res.value) }
                                                .onFailure { toast = ctx.getString(R.string.error_log_share_failed) }
                                        }
                                        is FarResult.Err -> {
                                            toast = ctx.getString(R.string.error_log_share_failed)
                                        }
                                    }
                                }
                            },
                            onBack = { nav.popBackStack() },
                        )
                    }
                }









































            }



        albumPickerTargets?.let { targetIds ->

            AlbumPickerDialog(

                albums = albums,

                onPickAlbum = { a ->

                    gvm.addMediaToAlbum(a.id, targetIds)

                    gvm.clearSelection()

                    albumPickerTargets = null

                    toast = "Added ${targetIds.size} item(s) to ${a.name}"

                },

                onCreateAlbum = { name -> gvm.createAlbum(name) },

                onDismiss = { albumPickerTargets = null },

            )

        }



        coverPickerAlbum?.let { album ->

            val candidates = remember(albumRefs, rowById, album.id) {

                albumRefs.filter { it.albumId == album.id }.mapNotNull { rowById[it.mediaId] }

            }

            AlbumCoverPickerDialog(

                albumName = album.name,

                candidates = candidates,

                onPickCover = { mediaId ->

                    gvm.setAlbumCover(album.id, mediaId)

                    toast = if (mediaId == null) "Reset cover to auto" else "Album cover updated"

                },

                onDismiss = { coverPickerAlbum = null },

            )

        }



        trimTarget?.let { (uri, durMs) ->

            ModalBottomSheet(onDismissRequest = { if (!trimBusy) trimTarget = null }) {

                TrimPanel(

                    durationMs = durMs,

                    busy = trimBusy,

                    progress = trimProgress,

                    onSave = { startMs, endMs, speed, muteAudio ->

                        trimBusy = true

                        scope.launch {

                            when (val res = VideoTrimmer.trim(ctx, uri, startMs, endMs, speed, muteAudio) { trimProgress = it }) {

                                is FarResult.Ok -> {

                                    toast = "Trimmed copy saved to Movies/Far Gallery"

                                    gvm.refreshAll()

                                    items.refresh()

                                }

                                is FarResult.Err -> {

                                    LocalDiagnostics.recordEvent(ctx, res.error.code, "video_trim", res.error.userTitle())

                                    toast = "Couldn't trim video. ${res.error.userSummary()}"

                                }

                            }

                            trimBusy = false

                            trimProgress = null

                            trimTarget = null

                        }

                    },

                    onCancel = { trimTarget = null },

                )

            }

        }



        batchResizeTargets?.let { targets ->

            BatchResizeDialog(

                count = targets.size,

                stripExifDefault = s.stripLocationOnShare,

                onConfirm = { config ->

                    batchResizeTargets = null

                    gvm.clearSelection()

                    batchJob?.cancel()

                    batchJob = scope.launch {

                        val opId = UUID.randomUUID().toString()

                        batchProgress = OperationUi("Resizing copies", null, 0, targets.size)

                        try {

                            val summary = BatchMediaOps.resizeBatch(ctx, targets, config) { done, total, name ->

                                batchProgress = OperationUi("Resizing copies", name, done, total)

                            }

                            db.operations().upsert(

                                OperationRecord(

                                    id = opId,

                                    type = "Batch resize",

                                    status = when {
                                        summary.failed > 0 && summary.succeeded > 0 -> "Partial"
                                        summary.failed > 0 -> "Failed"
                                        else -> "Completed"
                                    },

                                    done = summary.succeeded,

                                    total = targets.size,

                                    errorCode = summary.firstError?.code,

                                    updatedAt = System.currentTimeMillis(),

                                )

                            )

                            toast = buildString {

                                append("Saved ${summary.succeeded} resized copy(ies)")

                                if (summary.skipped > 0) append(", ${summary.skipped} video(s) skipped")

                                if (summary.failed > 0) {
                                    append(", ${summary.failed} failed")
                                    summary.firstError?.userSummary()?.takeIf { it.isNotBlank() }?.let { append(" ($it)") }
                                }

                            }

                            gvm.refreshAll()

                            items.refresh()

                        } finally {

                            batchProgress = null

                        }

                    }

                },

                onDismiss = { batchResizeTargets = null },

            )

        }



        batchRenameTargets?.let { targets ->

            BatchRenameDialog(

                sampleNames = targets.map { it.name },

                onConfirm = { prefix, startNumber ->

                    batchRenameTargets = null

                    gvm.clearSelection()

                    batchJob?.cancel()

                    batchJob = scope.launch {

                        val opId = UUID.randomUUID().toString()

                        batchProgress = OperationUi("Renaming items", null, 0, targets.size)

                        try {

                            val summary = BatchMediaOps.renameBatch(ctx, targets, prefix, startNumber) { done, total, name ->

                                batchProgress = OperationUi("Renaming items", name, done, total)

                            }

                            db.operations().upsert(

                                OperationRecord(

                                    id = opId,

                                    type = "Batch rename",

                                    status = when {
                                        summary.failed > 0 && summary.succeeded > 0 -> "Partial"
                                        summary.failed > 0 -> "Failed"
                                        else -> "Completed"
                                    },

                                    done = summary.succeeded,

                                    total = targets.size,

                                    errorCode = summary.firstError?.code,

                                    updatedAt = System.currentTimeMillis(),

                                )

                            )

                            toast = buildString {

                                append("Renamed ${summary.succeeded} item(s)")

                                if (summary.failed > 0) {
                                    append(", ${summary.failed} blocked by Android")
                                    summary.firstError?.userSummary()?.takeIf { it.isNotBlank() }?.let { append(" ($it)") }
                                }

                            }

                            gvm.refreshAll()

                            items.refresh()

                        } finally {

                            batchProgress = null

                        }

                    }

                },

                onDismiss = { batchRenameTargets = null },

            )

        }



        creationTargets?.let { targets ->

            CreationStudioDialog(

                photoCount = targets.size,

                onCreate = { req ->

                    creationTargets = null

                    gvm.clearSelection()

                    batchJob?.cancel()

                    batchJob = scope.launch {

                        val opId = UUID.randomUUID().toString()

                        when (req) {

                            is CreationRequest.Collage -> {

                                val uris = targets.take(CollageEngine.MAX_PHOTOS).map { it.uri }

                                batchProgress = OperationUi("Creating collage", null, 0, uris.size)

                                try {

                                    when (val res = CollageEngine.createAndSaveCollage(ctx, uris, req.config)) {

                                        is FarResult.Ok -> {

                                            db.operations().upsert(

                                                OperationRecord(opId, "Photo collage", "Completed", uris.size, uris.size, null, System.currentTimeMillis())

                                            )

                                            toast = ctx.getString(R.string.creation_collage_saved)

                                            gvm.refreshAll()

                                            items.refresh()

                                        }

                                        is FarResult.Err -> {

                                            db.operations().upsert(

                                                OperationRecord(opId, "Photo collage", "Failed", 0, uris.size, res.error.code, System.currentTimeMillis())

                                            )

                                            LocalDiagnostics.recordEvent(ctx, res.error.code, "create_collage", res.error.userTitle())

                                            toast = "Couldn't create collage. ${res.error.userSummary()}"

                                        }

                                    }

                                } finally {

                                    batchProgress = null

                                }

                            }

                            is CreationRequest.MultiPagePdf -> {

                                val uris = targets.take(24).map { it.uri }

                                val opLabel = if (req.mode == PdfExporter.PdfLayoutMode.ContactSheet) "Contact sheet PDF" else "Photo book PDF"

                                batchProgress = OperationUi("Exporting PDF", null, 0, uris.size)

                                try {

                                    val res = PdfExporter.exportMultiPagePdf(ctx, uris, req.mode) { done, total ->

                                        batchProgress = OperationUi("Exporting PDF", "$done/$total", done, total)

                                    }

                                    when (res) {

                                        is FarResult.Ok -> {

                                            db.operations().upsert(

                                                OperationRecord(opId, opLabel, "Completed", uris.size, uris.size, null, System.currentTimeMillis())

                                            )

                                            toast = ctx.getString(R.string.creation_pdf_saved)

                                            gvm.refreshAll()

                                            items.refresh()

                                        }

                                        is FarResult.Err -> {

                                            db.operations().upsert(

                                                OperationRecord(opId, opLabel, "Failed", 0, uris.size, res.error.code, System.currentTimeMillis())

                                            )

                                            LocalDiagnostics.recordEvent(ctx, res.error.code, "create_pdf", res.error.userTitle())

                                            toast = ctx.getString(R.string.viewer_pdf_failed)

                                        }

                                    }

                                } finally {

                                    batchProgress = null

                                }

                            }

                        }

                    }

                },

                onDismiss = { creationTargets = null },

            )

        }



        comparePickerSourceId?.let { srcId ->

            CompareSecondPickerDialog(

                excludeId = srcId,

                candidates = libraryRows,

                onPick = { second ->

                    comparePickerSourceId = null

                    nav.navigate("compare/$srcId/${second.id}")

                },

                onDismiss = { comparePickerSourceId = null },

            )

        }



        quickShareTargets?.let { rawUris ->

            val defaultPreset = if (s.stripLocationOnShare) QuickSharePreset.PrivacyClean else QuickSharePreset.Original

            QuickSharePresetDialog(

                count = rawUris.size,

                defaultPreset = defaultPreset,

                onPickPreset = { preset ->

                    quickShareTargets = null

                    scope.launch {

                        val prepared = BatchMediaOps.prepareShareUris(ctx, rawUris, preset)

                        runCatching {

                            val shareIntent = if (prepared.size == 1) {

                                val first = prepared.first()

                                val mime = ctx.contentResolver.getType(first) ?: "image/*"

                                Intent(Intent.ACTION_SEND)

                                    .setType(mime)

                                    .putExtra(Intent.EXTRA_STREAM, first)

                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

                            } else {

                                Intent(Intent.ACTION_SEND_MULTIPLE)

                                    .setType("*/*")

                                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(prepared))

                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

                            }

                            activity.startActivity(Intent.createChooser(shareIntent, null))

                        }.onFailure { err ->

                            LocalDiagnostics.recordEvent(ctx, "FG-SHARE", "quick_share", err.javaClass.simpleName)

                            toast = "No app found to share"

                        }

                    }

                },

                onDismiss = { quickShareTargets = null },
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

        transferDetailsOp?.let { op ->
            val isVaultOp = op.type == FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE
            val issueRows = remember(transferDetailsItems, isVaultOp) {
                if (isVaultOp) {
                    transferDetailsItems
                } else {
                    transferDetailsItems.filter {
                        it.status == FileTransferWorker.STATUS_FAILED || it.status == FileTransferWorker.STATUS_PENDING
                    }
                }
            }
            AlertDialog(
                onDismissRequest = { transferDetailsOp = null },
                modifier = Modifier.testTag("transfer_details_dialog"),
                title = { Text(stringResource(R.string.transfer_details_title, op.type)) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.transfer_attention_body, op.done, op.total),
                            style = MaterialTheme.typography.bodyMedium,
                        )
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
                                Text(
                                    "• $itemName ($detail)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    val hasRetryTargets = if (isVaultOp) {
                        transferDetailsHasSpec
                    } else {
                        transferDetailsHasSpec && issueRows.isNotEmpty()
                    }
                    if (hasRetryTargets) {
                        TextButton(
                            onClick = {
                                val targetId = op.id
                                transferDetailsOp = null
                                scope.launch {
                                    if (isVaultOp) {
                                        val retryUris = farGalleryTransferUseCase.retryableUrisForOperation(targetId)
                                        if (retryUris.isNotEmpty()) {
                                            requestHideInVault(retryUris)
                                        } else {
                                            toast = ctx.getString(R.string.transfer_resume_unavailable)
                                        }
                                    } else {
                                        val resumedId = withContext(Dispatchers.IO) {
                                            FileTransferWorker.resumeOrRetry(ctx, db, targetId, retryFailed = true)
                                        }
                                        toast = ctx.getString(
                                            if (resumedId != null) R.string.transfer_resumed_toast
                                            else R.string.transfer_resume_unavailable,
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
                                transferDetailsOp = null
                                scope.launch {
                                    db.operations().dismiss(targetId)
                                    db.operationItems().clearForOperation(targetId)
                                    TransferJobStore.remove(ctx, targetId)
                                }
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text(stringResource(R.string.action_dismiss)) }
                        TextButton(
                            onClick = { transferDetailsOp = null },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text(stringResource(R.string.action_close)) }
                    }
                },
            )
        }

        vaultConfirmTargets?.let { targets ->
            VaultHideConfirmDialog(
                itemCount = targets.size,
                onConfirm = { removalMode ->
                    vaultConfirmTargets = null
                    scope.launch {
                        when (val dispatch = farGalleryTransferUseCase.prepareAndRecordTransfer(targets, removalMode)) {
                            is VaultDispatchResult.ReadyToLaunch -> {
                                AppLockStateHolder.suppressNextBackgroundLock()
                                toast = ctx.getString(R.string.toast_hide_in_vault_sent)
                                runCatching {
                                    vaultResultLauncher.launch(dispatch.intent)
                                }.onFailure { err ->
                                    farGalleryTransferUseCase.onLaunchFailed(dispatch.transferId, err)
                                    toast = ctx.getString(
                                        R.string.toast_hide_in_vault_failed,
                                        err.javaClass.simpleName,
                                    )
                                }
                            }
                            is VaultDispatchResult.CompanionNotReady -> {
                                vaultUnavailableSnapshot = dispatch.snapshot
                            }
                            VaultDispatchResult.NoValidContentUris -> {
                                toast = ctx.getString(R.string.toast_hide_in_vault_no_valid_media)
                            }
                        }
                    }
                },
                onDismiss = { vaultConfirmTargets = null },
            )
        }

        vaultUnavailableSnapshot?.let { snap ->
            VaultUnavailableDialog(
                snapshot = snap,
                onOpenConnections = {
                    vaultUnavailableSnapshot = null
                    nav.navigate("connections")
                },
                onDismiss = { vaultUnavailableSnapshot = null },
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

