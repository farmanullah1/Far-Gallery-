package com.example.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.paging.compose.LazyPagingItems
import com.example.Access
import com.example.AppViewModel
import com.example.Permissions
import com.example.R
import com.example.core.common.AppLockStateHolder
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import com.example.core.common.safeParseMediaUri
import com.example.core.common.userSummary
import com.example.core.common.userTitle
import com.example.core.database.FarDatabase
import com.example.core.database.OperationItemEntity
import com.example.core.database.OperationRecord
import com.example.core.integration.fargallery.FarGalleryIntegrationContract
import com.example.core.integration.fargallery.FarGalleryTransferUseCase
import com.example.core.integration.fargallery.VaultDispatchResult
import com.example.core.integration.fargallery.VaultRemovalMode
import com.example.core.integration.simservice.SimServiceConnectionState
import com.example.core.integration.simservice.SimServiceGateway
import com.example.core.integration.simservice.SimServiceStatusSnapshot
import com.example.core.media.BatchMediaOps
import com.example.core.media.BatchResizeConfig
import com.example.core.media.ExifDateShifter
import com.example.core.media.GalleryViewModel
import com.example.core.media.MediaKind
import com.example.core.media.MediaRepository
import com.example.core.media.MediaRow
import com.example.core.media.MediaScanner
import com.example.core.media.QuickSharePreset
import com.example.core.storage.MediaBackup
import com.example.feature.albums.AlbumUi
import com.example.feature.albums.DateRangeFilter
import com.example.feature.albums.MemoryUi
import com.example.feature.albums.SearchScope
import com.example.feature.albums.SizeFilter
import com.example.feature.editor.CollageEngine
import com.example.feature.editor.CreationRequest
import com.example.feature.editor.EditState
import com.example.feature.editor.PdfExporter
import com.example.feature.gallery.GalleryItem
import com.example.feature.settings.FarSettings
import com.example.feature.video.VideoTrimmer
import com.example.feature.viewer.ViewerItem
import com.example.feature.viewer.pruneViewerItems
import com.example.ui.feedback.OperationUi
import com.example.ui.nav.FarTab
import com.example.ui.nav.PhotosSubTab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Coordinates shared navigation-shell state, MediaStore mutation Consent Launchers,
 * batch background operations, and Vault-Secure-App handoffs across all Far Gallery nav graphs.
 */
@Stable
class FarShellCoordinator(
    val ctx: Context,
    val activity: Activity,
    val vm: AppViewModel,
    val db: FarDatabase,
    val repo: MediaRepository,
    val gvm: GalleryViewModel,
    val items: LazyPagingItems<GalleryItem>,
    val nav: NavHostController,
    val scope: CoroutineScope,
    val simGateway: SimServiceGateway,
    val farGalleryTransferUseCase: FarGalleryTransferUseCase,
    val settingsProvider: () -> FarSettings,
    val libraryRowsProvider: () -> List<MediaRow>,
    val rowByIdProvider: () -> Map<Long, MediaRow>,
    val favoritesProvider: () -> Set<Long>,
    startOnFiles: Boolean,
) {
    var tab by mutableStateOf(if (startOnFiles) FarTab.Files else FarTab.Photos)
    var photosSubTab by mutableStateOf(PhotosSubTab.Library)
    var favoritesFilter by mutableStateOf(false)
    var libraryKind by mutableStateOf(MediaKind.All)

    var searchQuery by mutableStateOf("")
    var searchScope by mutableStateOf(SearchScope.All)
    var dateRange by mutableStateOf(DateRangeFilter.Any)
    var sizeFilter by mutableStateOf(SizeFilter.Any)
    var searchOrientation by mutableStateOf<com.example.core.media.MediaOrientation?>(null)
    var selectedSearchTag by mutableStateOf<String?>(null)
    var ocrPercent by mutableStateOf<Int?>(null)

    var viewerList by mutableStateOf<List<ViewerItem>>(emptyList())
    var viewerIndex by mutableIntStateOf(0)
    var toast by mutableStateOf<String?>(null)

    var albumPickerTargets by mutableStateOf<List<Long>?>(null)
    var coverPickerAlbum by mutableStateOf<AlbumUi?>(null)
    var copiedEditRecipe by mutableStateOf<EditState?>(null)

    var trimTarget by mutableStateOf<Pair<Uri, Long>?>(null)
    var trimBusy by mutableStateOf(false)
    var trimProgress by mutableStateOf<Float?>(null)

    var trashedRefreshNonce by mutableIntStateOf(0)
    var batchResizeTargets by mutableStateOf<List<MediaRow>?>(null)
    var batchRenameTargets by mutableStateOf<List<MediaRow>?>(null)
    var batchDateShiftTargets by mutableStateOf<List<MediaRow>?>(null)
    var pendingDateShiftRequest by mutableStateOf<Pair<List<MediaRow>, Long>?>(null)
    var creationTargets by mutableStateOf<List<MediaRow>?>(null)
    var batchProgress by mutableStateOf<OperationUi?>(null)
    var batchJob by mutableStateOf<Job?>(null)
    var comparePickerSourceId by mutableStateOf<Long?>(null)
    var quickShareTargets by mutableStateOf<List<Uri>?>(null)

    var transferDetailsOp by mutableStateOf<OperationRecord?>(null)
    var transferDetailsItems by mutableStateOf<List<OperationItemEntity>>(emptyList())
    var transferDetailsHasSpec by mutableStateOf(false)
    var vaultConfirmTargets by mutableStateOf<List<Uri>?>(null)
    var vaultUnavailableSnapshot by mutableStateOf<SimServiceStatusSnapshot?>(null)
    var pendingVaultRemoval by mutableStateOf<Pair<String, List<Uri>>?>(null)

    var pendingTrashUris by mutableStateOf<List<Uri>>(emptyList())
    var pendingDeleteUris by mutableStateOf<List<Uri>>(emptyList())

    internal var onLaunchPermissions: (Array<String>) -> Unit = {}
    internal var onLaunchSelectedOnlyPicker: (PickVisualMediaRequest) -> Unit = {}
    internal var onLaunchTrash: (IntentSenderRequest) -> Unit = {}
    internal var onLaunchRestore: (IntentSenderRequest) -> Unit = {}
    internal var onLaunchPermanentDelete: (IntentSenderRequest) -> Unit = {}
    internal var onLaunchWriteConsent: (IntentSenderRequest) -> Unit = {}
    internal var onLaunchVaultResult: (Intent) -> Unit = {}
    internal var onLaunchExportBackup: (String) -> Unit = {}
    internal var onLaunchImportBackup: (Array<String>) -> Unit = {}
    internal var onLaunchBackupMediaTree: () -> Unit = {}

    fun openViewer(list: List<ViewerItem>, startIndex: Int) {
        if (list.isEmpty()) return
        viewerList = list
        viewerIndex = startIndex.coerceIn(0, list.lastIndex)
        nav.navigate(ViewerRoute)
    }

    fun openViewerForRow(row: MediaRow) {
        val favs = favoritesProvider()
        openViewer(
            listOf(ViewerItem(row.id, row.uri.toString(), row.name, null, row.isVideo, row.id in favs)),
            0,
        )
    }

    fun pruneViewerUris(removedUris: List<Uri>) {
        if (removedUris.isEmpty() || viewerList.isEmpty()) return
        val removedSet = removedUris.map { it.toString() }.toSet()
        val (remaining, nextIndex) = pruneViewerItems(viewerList, viewerIndex, removedSet)
        if (remaining.size != viewerList.size) {
            viewerList = remaining
            viewerIndex = nextIndex
            if (remaining.isEmpty() && nav.currentDestination?.hasRoute<ViewerRoute>() == true) {
                nav.popBackStack()
            }
        }
    }

    suspend fun resolveAllSelectedMediaUris(fallbackUriStrings: List<String> = emptyList()): List<Uri> {
        val allIds = withContext(Dispatchers.IO) { gvm.snapshotSelectedIds() }
        val rowMap = rowByIdProvider()
        val fromIds = allIds.mapNotNull { rowMap[it]?.uri }
        val fromFallback = fallbackUriStrings.mapNotNull { safeParseMediaUri(it) }
        val idSet = allIds.toHashSet()
        val fromSnapshot = items.itemSnapshotList.items
            .filterIsInstance<GalleryItem.Media>()
            .filter { it.id in idSet }
            .mapNotNull { safeParseMediaUri(it.uri) }
        return (fromIds + fromSnapshot + fromFallback).distinct()
    }

    fun launchMediaPermissions() {
        AppLockStateHolder.suppressNextBackgroundLock()
        onLaunchPermissions(Permissions.mediaPermissions())
    }

    fun launchSelectedOnlyPicker() {
        AppLockStateHolder.suppressNextBackgroundLock()
        onLaunchSelectedOnlyPicker(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    }

    fun launchExportBackup(suggestedName: String) {
        AppLockStateHolder.suppressNextBackgroundLock()
        onLaunchExportBackup(suggestedName)
    }

    fun launchImportBackup() {
        AppLockStateHolder.suppressNextBackgroundLock()
        onLaunchImportBackup(arrayOf("application/json", "text/plain"))
    }

    fun launchBackupMediaTree() {
        AppLockStateHolder.suppressNextBackgroundLock()
        onLaunchBackupMediaTree()
    }

    fun trash(uris: List<Uri>) {
        if (uris.isEmpty()) return
        pendingTrashUris = uris
        AppLockStateHolder.suppressNextBackgroundLock()
        runCatching { onLaunchTrash(IntentSenderRequest.Builder(repo.trashRequest(uris, true)).build()) }
            .onFailure {
                pendingVaultRemoval = null
                pendingTrashUris = emptyList()
                LocalDiagnostics.recordEvent(ctx, "FG-TRASH", "trash_request", it.javaClass.simpleName)
                toast = "Couldn't open delete confirmation."
            }
    }

    fun restore(uris: List<Uri>) {
        if (uris.isEmpty()) return
        AppLockStateHolder.suppressNextBackgroundLock()
        runCatching { onLaunchRestore(IntentSenderRequest.Builder(repo.trashRequest(uris, false)).build()) }
            .onFailure {
                LocalDiagnostics.recordEvent(ctx, "FG-RESTORE", "trash_restore", it.javaClass.simpleName)
                toast = "Couldn't open restore confirmation."
            }
    }

    fun permanentDelete(uris: List<Uri>) {
        if (uris.isEmpty()) return
        pendingDeleteUris = uris
        AppLockStateHolder.suppressNextBackgroundLock()
        runCatching { onLaunchPermanentDelete(IntentSenderRequest.Builder(repo.deleteRequest(uris)).build()) }
            .onFailure {
                pendingVaultRemoval = null
                pendingDeleteUris = emptyList()
                LocalDiagnostics.recordEvent(ctx, "FG-DEL", "delete_request", it.javaClass.simpleName)
                toast = "Couldn't open delete confirmation."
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

    fun launchVaultTransfer(targets: List<Uri>, removalMode: VaultRemovalMode) {
        scope.launch {
            when (val dispatch = farGalleryTransferUseCase.prepareAndRecordTransfer(targets, removalMode)) {
                is VaultDispatchResult.ReadyToLaunch -> {
                    AppLockStateHolder.suppressNextBackgroundLock()
                    toast = ctx.getString(R.string.toast_hide_in_vault_sent)
                    runCatching {
                        onLaunchVaultResult(dispatch.intent)
                    }.onFailure { err ->
                        farGalleryTransferUseCase.onLaunchFailed(dispatch.transferId, err)
                        toast = ctx.getString(R.string.toast_hide_in_vault_failed, err.javaClass.simpleName)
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
    }

    fun runBatchResize(targets: List<MediaRow>, config: BatchResizeConfig) {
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
    }

    fun runBatchRename(targets: List<MediaRow>, prefix: String, startNumber: Int) {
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
    }

    fun requestBatchDateShift(targets: List<MediaRow>, deltaMs: Long) {
        if (targets.isEmpty() || deltaMs == 0L) return
        pendingDateShiftRequest = targets to deltaMs
        AppLockStateHolder.suppressNextBackgroundLock()
        runCatching {
            val writeSender = MediaStore.createWriteRequest(ctx.contentResolver, targets.map { it.uri }).intentSender
            onLaunchWriteConsent(IntentSenderRequest.Builder(writeSender).build())
        }.onFailure {
            pendingDateShiftRequest = null
            runBatchDateShift(targets, deltaMs)
        }
    }

    fun runBatchDateShift(targets: List<MediaRow>, deltaMs: Long) {
        gvm.clearSelection()
        batchJob?.cancel()
        batchJob = scope.launch {
            val opId = UUID.randomUUID().toString()
            batchProgress = OperationUi("Shifting dates", null, 0, targets.size)
            try {
                val summary = ExifDateShifter.shiftBatch(ctx, targets, deltaMs) { done, total, name ->
                    batchProgress = OperationUi("Shifting dates", name, done, total)
                }
                db.operations().upsert(
                    OperationRecord(
                        id = opId,
                        type = "Batch date shift",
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
                toast = if (summary.failed == 0) {
                    ctx.getString(R.string.batch_shift_done, summary.succeeded)
                } else {
                    ctx.getString(R.string.batch_shift_partial, summary.succeeded, summary.failed)
                }
                gvm.refreshAll()
                items.refresh()
            } finally {
                batchProgress = null
            }
        }
    }

    fun runBatchApplyRecipe(targets: List<MediaRow>, recipe: EditState, stripExif: Boolean) {
        if (targets.isEmpty()) return
        gvm.clearSelection()
        batchJob?.cancel()
        batchJob = scope.launch {
            val opId = UUID.randomUUID().toString()
            val title = ctx.getString(R.string.batch_apply_recipe_running)
            batchProgress = OperationUi(title, null, 0, targets.size)
            try {
                val summary = BatchMediaOps.applyRecipeBatch(ctx, targets, recipe, stripExif) { done, total, name ->
                    batchProgress = OperationUi(title, name, done, total)
                }
                db.operations().upsert(
                    OperationRecord(
                        id = opId,
                        type = "Batch apply look",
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
                toast = if (summary.failed == 0) {
                    ctx.getString(R.string.batch_apply_recipe_done, summary.succeeded)
                } else {
                    ctx.getString(R.string.batch_apply_recipe_partial, summary.succeeded, summary.failed)
                }
                gvm.refreshAll()
                items.refresh()
            } finally {
                batchProgress = null
            }
        }
    }

    fun runCreation(targets: List<MediaRow>, req: CreationRequest) {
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
                                db.operations().upsert(OperationRecord(opId, "Photo collage", "Completed", uris.size, uris.size, null, System.currentTimeMillis()))
                                toast = ctx.getString(R.string.creation_collage_saved)
                                gvm.refreshAll()
                                items.refresh()
                            }
                            is FarResult.Err -> {
                                db.operations().upsert(OperationRecord(opId, "Photo collage", "Failed", 0, uris.size, res.error.code, System.currentTimeMillis()))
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
                                db.operations().upsert(OperationRecord(opId, opLabel, "Completed", uris.size, uris.size, null, System.currentTimeMillis()))
                                toast = ctx.getString(R.string.creation_pdf_saved)
                                gvm.refreshAll()
                                items.refresh()
                            }
                            is FarResult.Err -> {
                                db.operations().upsert(OperationRecord(opId, opLabel, "Failed", 0, uris.size, res.error.code, System.currentTimeMillis()))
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
    }

    fun runVideoTrim(uri: Uri, startMs: Long, endMs: Long, speed: Float, muteAudio: Boolean) {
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
    }

    fun runQuickShare(rawUris: List<Uri>, preset: QuickSharePreset) {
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
                AppLockStateHolder.suppressNextBackgroundLock()
                activity.startActivity(Intent.createChooser(shareIntent, null))
            }.onFailure { err ->
                LocalDiagnostics.recordEvent(ctx, "FG-SHARE", "quick_share", err.javaClass.simpleName)
                toast = "No app found to share"
            }
        }
    }
}

@Composable
fun rememberFarShellCoordinator(
    ctx: Context,
    activity: Activity,
    vm: AppViewModel,
    db: FarDatabase,
    repo: MediaRepository,
    gvm: GalleryViewModel,
    items: LazyPagingItems<GalleryItem>,
    nav: NavHostController,
    scope: CoroutineScope,
    simGateway: SimServiceGateway,
    farGalleryTransferUseCase: FarGalleryTransferUseCase,
    settingsProvider: () -> FarSettings,
    libraryRowsProvider: () -> List<MediaRow>,
    rowByIdProvider: () -> Map<Long, MediaRow>,
    favoritesProvider: () -> Set<Long>,
    startOnFiles: Boolean,
): FarShellCoordinator {
    val coord = remember(db, gvm, nav) {
        FarShellCoordinator(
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
            settingsProvider = settingsProvider,
            libraryRowsProvider = libraryRowsProvider,
            rowByIdProvider = rowByIdProvider,
            favoritesProvider = favoritesProvider,
            startOnFiles = startOnFiles,
        )
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.refreshAccess()
        gvm.refreshAll()
        items.refresh()
    }
    coord.onLaunchPermissions = { permLauncher.launch(it) }

    val selectedOnlyPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isNotEmpty()) {
            val mapped = uris.mapIndexed { idx, uri ->
                ViewerItem(id = -(idx + 1L), uri = uri.toString(), title = "Selected item", subtitle = null, isVideo = false, isFavorite = false)
            }
            coord.openViewer(mapped, 0)
        }
    }
    coord.onLaunchSelectedOnlyPicker = { selectedOnlyPicker.launch(it) }

    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val vaultRemoval = coord.pendingVaultRemoval
        val trashedAttempt = coord.pendingTrashUris
        coord.pendingVaultRemoval = null
        coord.pendingTrashUris = emptyList()
        if (res.resultCode == Activity.RESULT_OK) {
            val removed = vaultRemoval?.second ?: trashedAttempt
            coord.pruneViewerUris(removed)
            if (vaultRemoval != null) {
                val (transferId, verifiedUris) = vaultRemoval
                coord.toast = ctx.getString(R.string.toast_hide_in_vault_done, verifiedUris.size)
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
                coord.toast = "Moved to Recently Deleted"
            }
            coord.trashedRefreshNonce++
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
                coord.toast = ctx.getString(R.string.toast_hide_in_vault_declined_removal, verifiedUris.size)
            } else {
                coord.toast = "Nothing was deleted"
            }
        }
    }
    coord.onLaunchTrash = { trashLauncher.launch(it) }

    val exportBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val s = settingsProvider()
            scope.launch {
                val subset = mapOf(
                    "albumSort" to s.albumSort.name,
                    "gridColumns" to s.gridColumns,
                    "memoriesEnabled" to s.memoriesEnabled,
                    "ocrEnabled" to s.ocrEnabled,
                    "resumeVideo" to s.resumeVideo,
                    "stripLocationOnShare" to s.stripLocationOnShare,
                )
                coord.toast = when (val res = com.example.core.database.MetadataBackup.exportToUri(ctx, db, uri, subset)) {
                    is FarResult.Ok -> ctx.getString(R.string.settings_backup_exported)
                    is FarResult.Err -> "${ctx.getString(R.string.settings_backup_failed)}. ${res.error.userSummary()}"
                }
            }
        }
    }
    coord.onLaunchExportBackup = { exportBackupLauncher.launch(it) }

    val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                coord.toast = when (val res = com.example.core.database.MetadataBackup.importFromUri(ctx, db, uri)) {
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
    coord.onLaunchImportBackup = { importBackupLauncher.launch(it) }

    val backupMediaTreeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri != null) {
            val targets = libraryRowsProvider().toList()
            if (targets.isEmpty()) {
                coord.toast = ctx.getString(R.string.media_backup_empty)
            } else {
                coord.batchJob?.cancel()
                coord.batchJob = scope.launch {
                    coord.batchProgress = OperationUi(ctx.getString(R.string.media_backup_running), null, 0, targets.size)
                    try {
                        val summary = MediaBackup.backupToTree(ctx, db, targets, treeUri) { done, total, currentName ->
                            coord.batchProgress = OperationUi(ctx.getString(R.string.media_backup_running), currentName, done, total)
                        }
                        coord.toast = if (summary.failed == 0) {
                            ctx.getString(R.string.media_backup_done, summary.succeeded)
                        } else {
                            ctx.getString(R.string.media_backup_partial, summary.succeeded, summary.failed)
                        }
                    } finally {
                        coord.batchProgress = null
                    }
                }
            }
        }
    }
    coord.onLaunchBackupMediaTree = { backupMediaTreeLauncher.launch(null) }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            coord.toast = "Restored to library"
            coord.trashedRefreshNonce++
            gvm.refreshAll()
            items.refresh()
        }
    }
    coord.onLaunchRestore = { restoreLauncher.launch(it) }

    val permanentDeleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val vaultRemoval = coord.pendingVaultRemoval
        val deletedAttempt = coord.pendingDeleteUris
        coord.pendingVaultRemoval = null
        coord.pendingDeleteUris = emptyList()
        if (res.resultCode == Activity.RESULT_OK) {
            val removed = vaultRemoval?.second ?: deletedAttempt
            coord.pruneViewerUris(removed)
            if (vaultRemoval != null) {
                val (transferId, verifiedUris) = vaultRemoval
                coord.toast = ctx.getString(R.string.toast_hide_in_vault_done, verifiedUris.size)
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
                coord.toast = "Permanently deleted"
            }
            coord.trashedRefreshNonce++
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
                coord.toast = ctx.getString(R.string.toast_hide_in_vault_declined_removal, verifiedUris.size)
            } else {
                coord.toast = "Nothing was deleted"
            }
        }
    }
    coord.onLaunchPermanentDelete = { permanentDeleteLauncher.launch(it) }

    val vaultResultLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        scope.launch {
            val outcome = farGalleryTransferUseCase.handleActivityResult(res.resultCode, res.data)
            when {
                outcome.cancelled -> {
                    coord.toast = ctx.getString(R.string.toast_hide_in_vault_cancelled)
                }
                outcome.protocolMismatch -> {
                    coord.toast = ctx.getString(
                        R.string.toast_hide_in_vault_failed,
                        outcome.errorCode ?: FarGalleryIntegrationContract.ERROR_PROTOCOL_MISMATCH,
                    )
                }
                outcome.verifiedUris.isNotEmpty() -> {
                    if (outcome.failedItems.isNotEmpty()) {
                        coord.toast = ctx.getString(
                            R.string.toast_hide_in_vault_partial,
                            outcome.verifiedUris.size,
                            outcome.totalCount,
                        )
                    }
                    val transferId = outcome.transferId.orEmpty()
                    coord.pendingVaultRemoval = transferId to outcome.verifiedUris
                    when (outcome.removalMode) {
                        VaultRemovalMode.Trash -> coord.trash(outcome.verifiedUris)
                        VaultRemovalMode.PermanentDelete -> coord.permanentDelete(outcome.verifiedUris)
                    }
                }
                else -> {
                    coord.toast = ctx.getString(
                        R.string.toast_hide_in_vault_failed,
                        outcome.errorCode ?: "${outcome.failedItems.size} item(s)",
                    )
                }
            }
            gvm.refreshAll()
            items.refresh()
        }
    }
    coord.onLaunchVaultResult = { vaultResultLauncher.launch(it) }

    val writeConsentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val pending = coord.pendingDateShiftRequest
        coord.pendingDateShiftRequest = null
        if (pending != null) {
            if (res.resultCode == Activity.RESULT_OK) {
                coord.runBatchDateShift(pending.first, pending.second)
            } else {
                coord.toast = ctx.getString(R.string.batch_shift_denied)
            }
        }
    }
    coord.onLaunchWriteConsent = { writeConsentLauncher.launch(it) }

    return coord
}
