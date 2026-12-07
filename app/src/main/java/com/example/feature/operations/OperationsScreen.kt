package com.example.feature.operations

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.database.OperationRecord
import com.example.core.integration.fargallery.FarGalleryIntegrationContract
import com.example.core.storage.FileTransferWorker
import com.example.ui.components.FarFilterPill
import com.example.ui.components.FarTopBar
import com.example.ui.feedback.EmptyState
import com.example.ui.glass.EditorialGlassCard
import com.example.ui.glass.GlassKind
import com.example.ui.glass.editorialBackdrop
import com.example.ui.glass.glass
import com.example.ui.glass.rememberGlass
import com.example.ui.theme.FarSpacing
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoFont
import java.text.DateFormat
import java.util.Date

enum class OperationsFilter {
    All,
    Active,
    NeedsAttention,
    Completed,
}

fun filterOperations(rows: List<OperationRecord>, filter: OperationsFilter): List<OperationRecord> =
    when (filter) {
        OperationsFilter.All -> rows
        OperationsFilter.Active -> rows.filter {
            it.status == FileTransferWorker.STATUS_OP_QUEUED ||
                it.status == FileTransferWorker.STATUS_OP_RUNNING ||
                it.status == FileTransferWorker.STATUS_OP_PAUSED
        }
        OperationsFilter.NeedsAttention -> rows.filter {
            it.status == FileTransferWorker.STATUS_OP_FAILED ||
                it.status == FileTransferWorker.STATUS_OP_INTERRUPTED ||
                it.status == FileTransferWorker.STATUS_OP_PARTIAL
        }
        OperationsFilter.Completed -> rows.filter {
            it.status == FileTransferWorker.STATUS_OP_COMPLETED ||
                it.status == FileTransferWorker.STATUS_OP_CANCELLED
        }
    }

@Composable
fun OperationsScreen(
    operations: List<OperationRecord>,
    ocrPercent: Int?,
    onInspectOperation: (OperationRecord) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onDismissOperation: (String) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit,
    errorLogOpenCount: Int = 0,
    errorLogCrashCount: Int = 0,
    onOpenErrorLog: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val semantic = LocalSemanticColors.current
    var filter by remember { mutableStateOf(OperationsFilter.All) }
    val filtered = remember(operations, filter) { filterOperations(operations, filter) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val glass = rememberGlass()

    Column(
        modifier
            .fillMaxSize()
            .editorialBackdrop()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FarTopBar(
            title = stringResource(R.string.operations_title),
            onBack = onBack,
            backTestTag = "operations_back_button",
            actions = {
                if (operations.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("operations_clear_all"),
                    ) { Text(stringResource(R.string.settings_activity_clear)) }
                }
            },
        )
        LazyRow(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = FarSpacing.screenPadding, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FarFilterPill(
                    label = stringResource(R.string.operations_filter_all),
                    selected = filter == OperationsFilter.All,
                    onClick = { filter = OperationsFilter.All },
                    modifier = Modifier.testTag("operations_filter_all"),
                )
            }
            item {
                FarFilterPill(
                    label = stringResource(R.string.operations_filter_active),
                    selected = filter == OperationsFilter.Active,
                    onClick = { filter = OperationsFilter.Active },
                    modifier = Modifier.testTag("operations_filter_active"),
                )
            }
            item {
                FarFilterPill(
                    label = stringResource(R.string.operations_filter_attention),
                    selected = filter == OperationsFilter.NeedsAttention,
                    onClick = { filter = OperationsFilter.NeedsAttention },
                    modifier = Modifier.testTag("operations_filter_attention"),
                )
            }
            item {
                FarFilterPill(
                    label = stringResource(R.string.operations_filter_completed),
                    selected = filter == OperationsFilter.Completed,
                    onClick = { filter = OperationsFilter.Completed },
                    modifier = Modifier.testTag("operations_filter_completed"),
                )
            }
        }

        Row(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = FarSpacing.screenPadding, vertical = 4.dp)
                .defaultMinSize(minHeight = 48.dp)
                .glass(glass, RoundedCornerShape(18.dp), GlassKind.Chip, elevated = false)
                .clickable(onClick = onOpenErrorLog)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("operations_open_error_log"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Filled.BugReport,
                contentDescription = stringResource(R.string.error_log_title),
                tint = when {
                    errorLogCrashCount > 0 -> MaterialTheme.colorScheme.error
                    errorLogOpenCount > 0 -> semantic.warning
                    else -> MaterialTheme.colorScheme.primary
                },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.error_log_operations_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    if (errorLogOpenCount == 0 && errorLogCrashCount == 0) {
                        stringResource(R.string.error_log_operations_banner_empty)
                    } else {
                        stringResource(R.string.error_log_summary_badge, errorLogOpenCount, errorLogCrashCount)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                stringResource(R.string.error_log_open_button),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = FarSpacing.screenPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (ocrPercent != null && (filter == OperationsFilter.All || filter == OperationsFilter.Active)) {
                item {
                    EditorialGlassCard(
                        glass = glass,
                        kind = GlassKind.Chip,
                        elevated = false,
                        contentPadding = PaddingValues(14.dp),
                        verticalSpacing = 8.dp,
                        modifier = Modifier.testTag("operations_ocr_card"),
                    ) {
                        Text(
                            stringResource(R.string.operations_ocr_running, ocrPercent),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        LinearProgressIndicator(
                            progress = { (ocrPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (filtered.isEmpty() && (ocrPercent == null || (filter != OperationsFilter.All && filter != OperationsFilter.Active))) {
                item {
                    EmptyState(
                        icon = Icons.Filled.Build,
                        title = stringResource(R.string.operations_empty_title),
                        body = stringResource(R.string.operations_empty_body),
                    )
                }
            } else {
                items(filtered, key = { it.id }) { op ->
                    val isActive = op.status == FileTransferWorker.STATUS_OP_QUEUED ||
                        op.status == FileTransferWorker.STATUS_OP_RUNNING ||
                        op.status == FileTransferWorker.STATUS_OP_PAUSED
                    val needsAttention = op.status == FileTransferWorker.STATUS_OP_FAILED ||
                        op.status == FileTransferWorker.STATUS_OP_INTERRUPTED ||
                        op.status == FileTransferWorker.STATUS_OP_PARTIAL
                    val isTransfer = op.type == FileTransferWorker.TYPE_COPY ||
                        op.type == FileTransferWorker.TYPE_MOVE
                    val statusColor = when (op.status) {
                        FileTransferWorker.STATUS_OP_COMPLETED -> semantic.success
                        FileTransferWorker.STATUS_OP_FAILED,
                        FileTransferWorker.STATUS_OP_INTERRUPTED -> MaterialTheme.colorScheme.error
                        FileTransferWorker.STATUS_OP_PARTIAL,
                        FileTransferWorker.STATUS_OP_PAUSED -> semantic.warning
                        else -> semantic.info
                    }
                    EditorialGlassCard(
                        glass = glass,
                        kind = GlassKind.Chip,
                        elevated = false,
                        contentPadding = PaddingValues(14.dp),
                        verticalSpacing = 6.dp,
                        modifier = Modifier.testTag("operation_card_${op.id}"),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${op.type} · ${op.status}",
                                style = MaterialTheme.typography.titleSmall,
                                color = statusColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${op.done}/${op.total}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (op.total > 0 && (isActive || needsAttention)) {
                            LinearProgressIndicator(
                                progress = { (op.done.toFloat() / op.total.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Text(
                            fmt.format(Date(op.updatedAt)) + (op.errorCode?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (isActive && isTransfer) {
                                TextButton(
                                    onClick = { onCancelTransfer(op.id) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                ) { Text(stringResource(R.string.operations_cancel_transfer), maxLines = 1, softWrap = false) }
                            }
                            if (needsAttention) {
                                TextButton(
                                    onClick = { onInspectOperation(op) },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("operation_retry_${op.id}"),
                                ) { Text(stringResource(R.string.operations_details_retry), maxLines = 1, softWrap = false) }
                            } else if (op.type == FarGalleryIntegrationContract.OP_TYPE_VAULT_HIDE) {
                                TextButton(
                                    onClick = { onInspectOperation(op) },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("operation_details_${op.id}"),
                                ) { Text(stringResource(R.string.transfer_details), maxLines = 1, softWrap = false) }
                            }
                            TextButton(
                                onClick = { onDismissOperation(op.id) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("operation_dismiss_${op.id}"),
                            ) { Text(stringResource(R.string.action_dismiss), maxLines = 1, softWrap = false) }
                        }
                    }
                }
            }
        }
    }
}
