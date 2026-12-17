package com.example.app

import androidx.compose.runtime.produceState
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.example.R
import com.example.core.common.AppLockStateHolder
import com.example.core.common.ErrorLogExporter
import com.example.core.common.ErrorLogRecord
import com.example.core.common.ErrorStatus
import com.example.core.common.FarCacheManager
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import com.example.core.database.ErrorLogRepository
import com.example.core.database.OperationRecord
import com.example.core.database.QuarantineItemEntity
import com.example.core.integration.fargallery.FarGalleryIntegrationContract
import com.example.core.integration.simservice.UnavailableSimServiceGateway
import com.example.core.media.MediaRow
import com.example.core.storage.FileTransferWorker
import com.example.core.storage.TransferJobStore
import com.example.feature.connections.ConnectionsScreen
import com.example.feature.diagnostics.ErrorLogScreen
import com.example.feature.operations.OperationsScreen
import com.example.feature.settings.FarSettings
import com.example.feature.settings.SettingsScreen
import com.example.feature.settings.VideoPositionStore
import com.example.feature.storage.StorageAnalyzerScreen
import com.example.ui.feedback.FarErrorBoundary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Registers Storage, Settings, Connections, Operations, Error Log, and Debug utility routes.
 */
fun NavGraphBuilder.utilityNavGraph(
    shell: FarShellCoordinator,
    errorLogRepo: ErrorLogRepository,
    videoPosStore: VideoPositionStore,
    settingsProvider: () -> FarSettings,
    safeModeProvider: () -> Boolean,
    ocrCountProvider: () -> Int,
    quarantineProvider: () -> List<QuarantineItemEntity>,
    recentOpsProvider: () -> List<OperationRecord>,
    latestVaultOpProvider: () -> OperationRecord?,
    errorLogsProvider: () -> List<ErrorLogRecord>,
    openErrorLogCountProvider: () -> Int,
    openErrorLogCrashCountProvider: () -> Int,
    libraryRowsProvider: () -> List<MediaRow>,
) {
    composable<StorageRoute> {
        FarErrorBoundary(
            faultCode = null,
            onRecover = { shell.gvm.refreshAll() },
            onBack = { shell.nav.popBackStack() },
        ) {
            StorageAnalyzerScreen(
                rows = libraryRowsProvider(),
                onBack = { shell.nav.popBackStack() },
                onPreview = { row -> shell.openViewerForRow(row) },
                onTrash = { shell.trash(it) },
            )
        }
    }

    composable<SettingsRoute> {
        val s = settingsProvider()
        val safeMode = safeModeProvider()
        val ocrCount = ocrCountProvider()
        val quarantineItems = quarantineProvider()
        val recentOps = recentOpsProvider()
        val openErrorLogCount = openErrorLogCountProvider()
        val openErrorLogCrashCount = openErrorLogCrashCountProvider()

        FarErrorBoundary(
            faultCode = null,
            onRecover = { shell.nav.popBackStack() },
            onBack = { shell.nav.popBackStack() },
        ) {
            SettingsScreen(
                s = s,
                ocrCount = ocrCount,
                safeMode = safeMode,
                onLeaveSafeMode = { shell.vm.leaveSafeMode() },
                onChange = { t -> shell.vm.update(t) },
                onOpenSystemDefaults = {
                    runCatching { shell.activity.startActivity(DefaultApps.systemDefaults()) }
                        .onFailure { shell.toast = shell.ctx.getString(R.string.settings_defaults_fallback_toast) }
                },
                onOpenAppDefaults = {
                    runCatching { shell.activity.startActivity(DefaultApps.farAppDefaultsSettings(shell.ctx)) }
                        .recoverCatching { shell.activity.startActivity(DefaultApps.appDetails(shell.ctx.packageName)) }
                        .onFailure { shell.toast = shell.ctx.getString(R.string.settings_defaults_fallback_toast) }
                },
                onFixDefault = { role, st ->
                    when (st) {
                        is DefaultStatus.Other -> {
                            shell.toast = shell.ctx.getString(R.string.settings_defaults_clear_other_toast, st.label)
                            runCatching { shell.activity.startActivity(DefaultApps.appDetails(st.packageName)) }
                                .onFailure { shell.toast = shell.ctx.getString(R.string.settings_defaults_fallback_toast) }
                        }
                        DefaultStatus.AskEveryTime, DefaultStatus.Mine -> {
                            if (role == DefaultRole.Camera) {
                                runCatching { shell.activity.startActivity(DefaultApps.systemDefaults()) }
                                    .recoverCatching { shell.activity.startActivity(DefaultApps.farAppDefaultsSettings(shell.ctx)) }
                                    .recoverCatching { shell.activity.startActivity(DefaultApps.appDetails(shell.ctx.packageName)) }
                                    .onFailure { shell.toast = shell.ctx.getString(R.string.settings_defaults_fallback_toast) }
                            } else {
                                runCatching { shell.activity.startActivity(DefaultApps.farAppDefaultsSettings(shell.ctx)) }
                                    .recoverCatching { shell.activity.startActivity(DefaultApps.appDetails(shell.ctx.packageName)) }
                                    .onFailure { shell.toast = shell.ctx.getString(R.string.settings_defaults_fallback_toast) }
                            }
                        }
                        DefaultStatus.NoHandler -> {
                            runCatching { shell.activity.startActivity(DefaultApps.systemDefaults()) }
                                .onFailure { shell.toast = shell.ctx.getString(R.string.settings_defaults_fallback_toast) }
                        }
                    }
                },
                onClearCache = {
                    shell.scope.launch(Dispatchers.IO) {
                        FarCacheManager.clearAll(shell.ctx)
                        val cutoff = System.currentTimeMillis() - 5 * 60_000L
                        runCatching { File(shell.ctx.cacheDir, "share").deleteRecursively() }
                        runCatching { File(shell.ctx.cacheDir, "stripped_shares").deleteRecursively() }
                        runCatching {
                            shell.ctx.cacheDir.listFiles { f ->
                                f.isFile && f.name.startsWith("trim_") && f.name.endsWith(".mp4") && f.lastModified() < cutoff
                            }?.forEach { it.delete() }
                        }
                        videoPosStore.clear()
                        withContext(Dispatchers.Main) {
                            shell.toast = "Thumbnail cache cleared"
                        }
                    }
                },
                onDeleteOcrIndex = {
                    shell.scope.launch {
                        shell.db.ocr().clearAll()
                        shell.toast = "Text index deleted"
                    }
                },
                onManageAccess = { shell.launchMediaPermissions() },
                onOpenStorage = { shell.nav.navigate(StorageRoute) },
                onExportMetadataBackup = {
                    shell.launchExportBackup("far-gallery-metadata-${System.currentTimeMillis()}.json")
                },
                onImportMetadataBackup = { shell.launchImportBackup() },
                quarantineItems = quarantineItems,
                onDismissQuarantine = { uri -> shell.gvm.dismissQuarantine(uri) },
                onClearQuarantine = { shell.gvm.clearQuarantine() },
                recentOperations = recentOps,
                onDismissOperation = { opId ->
                    shell.scope.launch {
                        shell.db.operations().dismiss(opId)
                        shell.db.operationItems().clearForOperation(opId)
                        TransferJobStore.remove(shell.ctx, opId)
                    }
                },
                onClearOperations = {
                    shell.scope.launch {
                        shell.db.operations().clearAll()
                        shell.db.operationItems().clearAll()
                        TransferJobStore.clearAll(shell.ctx)
                    }
                },
                onOpenOperations = { shell.nav.navigate(OperationsRoute) },
                simSnapshot = produceState(
                    initialValue = UnavailableSimServiceGateway.inspectStatus(),
                    shell.simGateway,
                ) {
                    value = withContext(Dispatchers.IO) { shell.simGateway.inspectStatus() }
                }.value,
                onOpenConnections = { shell.nav.navigate(ConnectionsRoute) },
                errorLogOpenCount = openErrorLogCount,
                errorLogCrashCount = openErrorLogCrashCount,
                onOpenErrorLog = { shell.nav.navigate(ErrorLogRoute) },
                onBackupMediaToFolder = { shell.launchBackupMediaTree() },
                onOpenDebugTools = if (com.example.debug.DebugToolsProvider.isEnabled) {
                    { shell.nav.navigate(DebugFixturesRoute) }
                } else null,
                onBack = { shell.nav.popBackStack() },
            )
        }
    }

    if (com.example.debug.DebugToolsProvider.isEnabled) {
        composable<DebugFixturesRoute> {
            com.example.debug.DebugToolsProvider.DebugScreen(onBack = { shell.nav.popBackStack() })
        }
    }

    composable<ConnectionsRoute> {
        FarErrorBoundary(
            faultCode = null,
            onRecover = { shell.nav.popBackStack() },
            onBack = { shell.nav.popBackStack() },
        ) {
            ConnectionsScreen(
                gateway = shell.simGateway,
                latestVaultOperation = latestVaultOpProvider(),
                onOpenOperations = { shell.nav.navigate(OperationsRoute) },
                onBack = { shell.nav.popBackStack() },
            )
        }
    }

    composable<OperationsRoute> {
        val recentOps = recentOpsProvider()
        val openErrorLogCount = openErrorLogCountProvider()
        val openErrorLogCrashCount = openErrorLogCrashCountProvider()

        FarErrorBoundary(
            faultCode = null,
            onRecover = { shell.nav.popBackStack() },
            onBack = { shell.nav.popBackStack() },
        ) {
            OperationsScreen(
                operations = recentOps,
                ocrPercent = shell.ocrPercent,
                onInspectOperation = { op ->
                    shell.scope.launch {
                        shell.transferDetailsItems = withContext(Dispatchers.IO) {
                            shell.db.operationItems().forOperation(op.id)
                        }
                        shell.transferDetailsHasSpec = if (op.type == FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE) {
                            shell.farGalleryTransferUseCase.retryableUrisForOperation(op.id).isNotEmpty()
                        } else {
                            withContext(Dispatchers.IO) {
                                TransferJobStore.get(shell.ctx, op.id) != null
                            }
                        }
                        shell.transferDetailsOp = op
                    }
                },
                onCancelTransfer = { opId -> FileTransferWorker.cancel(shell.ctx, opId) },
                onDismissOperation = { opId ->
                    shell.scope.launch {
                        shell.db.operations().dismiss(opId)
                        shell.db.operationItems().clearForOperation(opId)
                        TransferJobStore.remove(shell.ctx, opId)
                    }
                },
                onClearAll = {
                    shell.scope.launch {
                        shell.db.operations().clearAll()
                        shell.db.operationItems().clearAll()
                        TransferJobStore.clearAll(shell.ctx)
                    }
                },
                errorLogOpenCount = openErrorLogCount,
                errorLogCrashCount = openErrorLogCrashCount,
                onOpenErrorLog = { shell.nav.navigate(ErrorLogRoute) },
                onBack = { shell.nav.popBackStack() },
            )
        }
    }

    composable<ErrorLogRoute> {
        val errorLogs = errorLogsProvider()
        FarErrorBoundary(
            faultCode = null,
            onRecover = { shell.nav.popBackStack() },
            onBack = { shell.nav.popBackStack() },
        ) {
            ErrorLogScreen(
                logs = errorLogs,
                onUpdateStatus = { id, status ->
                    shell.scope.launch(Dispatchers.IO) {
                        errorLogRepo.updateStatus(id, status)
                    }
                },
                onDeleteEntry = { id ->
                    shell.scope.launch(Dispatchers.IO) {
                        errorLogRepo.deleteEntry(id)
                    }
                },
                onClearResolved = {
                    shell.scope.launch(Dispatchers.IO) {
                        errorLogRepo.clearResolved()
                    }
                },
                onClearAll = {
                    shell.scope.launch(Dispatchers.IO) {
                        errorLogRepo.clearAll()
                        LocalDiagnostics.clearAll(shell.ctx)
                    }
                },
                onExportDownloads = { records, format ->
                    shell.scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            ErrorLogExporter.exportToDownloads(shell.ctx, records, format)
                        }
                        shell.toast = if (res is FarResult.Ok) {
                            shell.ctx.getString(R.string.error_log_export_saved)
                        } else {
                            shell.ctx.getString(R.string.error_log_export_failed)
                        }
                    }
                },
                onShareBundle = { records, format ->
                    shell.scope.launch {
                        val chooserTitle = shell.ctx.getString(R.string.error_log_share_action)
                        val res = withContext(Dispatchers.IO) {
                            ErrorLogExporter.prepareShareIntent(shell.ctx, records, format, chooserTitle)
                        }
                        when (res) {
                            is FarResult.Ok -> {
                                AppLockStateHolder.suppressNextBackgroundLock()
                                runCatching { shell.activity.startActivity(res.value) }
                                    .onFailure { shell.toast = shell.ctx.getString(R.string.error_log_share_failed) }
                            }
                            is FarResult.Err -> {
                                shell.toast = shell.ctx.getString(R.string.error_log_share_failed)
                            }
                        }
                    }
                },
                onBack = { shell.nav.popBackStack() },
            )
        }
    }
}
