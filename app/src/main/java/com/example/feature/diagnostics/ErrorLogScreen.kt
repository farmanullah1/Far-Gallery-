@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.example.feature.diagnostics

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.app.copyPlainTextToClipboard
import com.example.core.common.ErrorCause
import com.example.core.common.ErrorLogExporter
import com.example.core.common.ErrorLogExportFormat
import com.example.core.common.ErrorLogRecord
import com.example.core.common.ErrorSeverity
import com.example.core.common.ErrorStatus
import com.example.ui.components.FarFilterPill
import com.example.ui.components.FarTopBar
import com.example.ui.feedback.EmptyState
import com.example.ui.feedback.ErrorAction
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

@Composable
fun ErrorLogScreen(
    logs: List<ErrorLogRecord>,
    onUpdateStatus: (String, ErrorStatus) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onClearResolved: () -> Unit,
    onClearAll: () -> Unit,
    onExportDownloads: (List<ErrorLogRecord>, ErrorLogExportFormat) -> Unit,
    onShareBundle: (List<ErrorLogRecord>, ErrorLogExportFormat) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val semantic = LocalSemanticColors.current
    var filter by remember { mutableStateOf(ErrorLogFilterState()) }
    var selectedEntryId by remember { mutableStateOf<String?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    val summary = remember(logs) { computeErrorLogSummary(logs) }
    val filtered = remember(logs, filter) { filterErrorLogs(logs, filter) }
    val selectedEntry = remember(logs, selectedEntryId) {
        selectedEntryId?.let { id -> logs.firstOrNull { it.id == id } }
    }
    val dateFmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val glass = rememberGlass()

    Column(
        modifier
            .fillMaxSize()
            .editorialBackdrop()
            .navigationBarsPadding()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FarTopBar(
            title = stringResource(R.string.error_log_title),
            onBack = onBack,
            backTestTag = "error_log_back_button",
            actions = {
                if (logs.isNotEmpty()) {
                    IconButton(
                        onClick = { showExportDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("error_log_export_share_button"),
                    ) {
                        Icon(
                            Icons.Filled.Share,
                            contentDescription = stringResource(R.string.error_log_export_action),
                        )
                    }
                    IconButton(
                        onClick = { showClearDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("error_log_clear_button"),
                    ) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.error_log_clear_action),
                        )
                    }
                }
            },
        )

        // Summary + Privacy banner
        EditorialGlassCard(
            glass = glass,
            kind = GlassKind.Chip,
            elevated = false,
            contentPadding = PaddingValues(12.dp),
            verticalSpacing = 6.dp,
            modifier = Modifier
                .widthIn(max = 720.dp)
                .padding(horizontal = FarSpacing.screenPadding, vertical = 4.dp)
                .testTag("error_log_summary_strip"),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MetricChip(
                    label = stringResource(R.string.error_log_summary_total, summary.total),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                MetricChip(
                    label = stringResource(R.string.error_log_summary_open, summary.openCount),
                    color = if (summary.openCount > 0) semantic.warning else semantic.success,
                )
                MetricChip(
                    label = stringResource(R.string.error_log_summary_crashes, summary.crashCount),
                    color = if (summary.crashCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MetricChip(
                    label = stringResource(R.string.error_log_summary_resolved, summary.resolvedCount),
                    color = semantic.success,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Filled.Shield,
                    contentDescription = null,
                    tint = semantic.success,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    stringResource(R.string.error_log_privacy_banner),
                    style = MaterialTheme.typography.labelMedium,
                    color = semantic.success,
                )
            }
        }

        feedbackMessage?.let { msg ->
            Text(
                msg,
                style = MaterialTheme.typography.labelMedium,
                color = semantic.info,
                modifier = Modifier.padding(horizontal = FarSpacing.screenPadding, vertical = 4.dp),
            )
        }

        // Search box
        OutlinedTextField(
            value = filter.query,
            onValueChange = { filter = filter.copy(query = it) },
            placeholder = { Text(stringResource(R.string.error_log_search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (filter.query.isNotEmpty()) {
                    IconButton(onClick = { filter = filter.copy(query = "") }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.Close, stringResource(R.string.files_clear_search))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = FarSpacing.screenPadding, vertical = 6.dp)
                .testTag("error_log_search_input"),
        )

        // Filter Strip 1: Fatal/Non-Fatal + Status
        LazyRow(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = FarSpacing.screenPadding, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "fatal_all") {
                FarFilterPill(
                    label = stringResource(R.string.error_log_filter_all),
                    selected = filter.fatalFilter == ErrorFatalFilter.All && filter.status == null,
                    onClick = { filter = filter.copy(fatalFilter = ErrorFatalFilter.All, status = null) },
                    modifier = Modifier.testTag("error_log_filter_all"),
                )
            }
            item(key = "fatal_crashes") {
                FarFilterPill(
                    label = stringResource(R.string.error_log_filter_crashes),
                    selected = filter.fatalFilter == ErrorFatalFilter.CrashesOnly,
                    onClick = {
                        filter = filter.copy(
                            fatalFilter = if (filter.fatalFilter == ErrorFatalFilter.CrashesOnly) ErrorFatalFilter.All else ErrorFatalFilter.CrashesOnly
                        )
                    },
                    modifier = Modifier.testTag("error_log_filter_crashes"),
                )
            }
            item(key = "fatal_non_fatal") {
                FarFilterPill(
                    label = stringResource(R.string.error_log_filter_non_fatal),
                    selected = filter.fatalFilter == ErrorFatalFilter.NonFatalOnly,
                    onClick = {
                        filter = filter.copy(
                            fatalFilter = if (filter.fatalFilter == ErrorFatalFilter.NonFatalOnly) ErrorFatalFilter.All else ErrorFatalFilter.NonFatalOnly
                        )
                    },
                    modifier = Modifier.testTag("error_log_filter_non_fatal"),
                )
            }
            items(ErrorStatus.entries, key = { it.name }) { status ->
                FarFilterPill(
                    label = stringResource(status.labelRes()),
                    selected = filter.status == status,
                    onClick = { filter = filter.copy(status = if (filter.status == status) null else status) },
                    modifier = Modifier.testTag("error_log_filter_status_${status.name}"),
                )
            }
        }

        // Filter Strip 2: Severity + Cause
        LazyRow(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = FarSpacing.screenPadding, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(ErrorSeverity.entries, key = { it.name }) { sev ->
                FarFilterPill(
                    label = stringResource(sev.labelRes()),
                    selected = filter.severity == sev,
                    onClick = { filter = filter.copy(severity = if (filter.severity == sev) null else sev) },
                    modifier = Modifier.testTag("error_log_filter_severity_${sev.name}"),
                )
            }
            items(ErrorCause.entries, key = { it.name }) { cause ->
                FarFilterPill(
                    label = stringResource(cause.labelRes()),
                    selected = filter.cause == cause,
                    onClick = { filter = filter.copy(cause = if (filter.cause == cause) null else cause) },
                    modifier = Modifier.testTag("error_log_filter_cause_${cause.name}"),
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .testTag("error_log_list"),
            contentPadding = PaddingValues(horizontal = FarSpacing.screenPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (filtered.isEmpty()) {
                item {
                    if (logs.isEmpty()) {
                        EmptyState(
                            icon = Icons.Filled.BugReport,
                            title = stringResource(R.string.error_log_empty_title),
                            body = stringResource(R.string.error_log_empty_body),
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Filled.Search,
                            title = stringResource(R.string.error_log_empty_filtered_title),
                            body = stringResource(R.string.error_log_empty_filtered_body),
                            primary = ErrorAction(stringResource(R.string.error_log_reset_filters), true) {
                                filter = ErrorLogFilterState()
                            },
                        )
                    }
                }
            } else {
                items(filtered, key = { it.id }) { entry ->
                    ErrorLogEntryCard(
                        entry = entry,
                        formattedDate = dateFmt.format(Date(entry.timestampMs)),
                        onClick = { selectedEntryId = entry.id },
                    )
                }
            }
        }
    }

    if (selectedEntry != null) {
        val copiedMsg = stringResource(R.string.error_log_copied_toast)
        ModalBottomSheet(
            onDismissRequest = { selectedEntryId = null },
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("error_log_detail_sheet"),
        ) {
            ErrorLogDetailSheetContent(
                entry = selectedEntry,
                formattedDate = dateFmt.format(Date(selectedEntry.timestampMs)),
                onClose = { selectedEntryId = null },
                onUpdateStatus = { newStatus -> onUpdateStatus(selectedEntry.id, newStatus) },
                onCopy = {
                    copyPlainTextToClipboard(ctx, "Far Error Report", ErrorLogExporter.formatSingleEntryText(selectedEntry))
                    feedbackMessage = copiedMsg
                },
                onExportText = {
                    onExportDownloads(listOf(selectedEntry), ErrorLogExportFormat.Text)
                },
                onShareJson = {
                    onShareBundle(listOf(selectedEntry), ErrorLogExportFormat.Json)
                },
                onDelete = {
                    val id = selectedEntry.id
                    selectedEntryId = null
                    onDeleteEntry(id)
                },
            )
        }
    }

    if (showExportDialog) {
        val exportTargets = if (filtered.isNotEmpty()) filtered else logs
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            modifier = Modifier.testTag("error_log_export_dialog"),
            title = { Text(stringResource(R.string.error_log_export_dialog_title)) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        stringResource(R.string.error_log_export_dialog_body, exportTargets.size),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(
                        onClick = {
                            showExportDialog = false
                            onExportDownloads(exportTargets, ErrorLogExportFormat.Json)
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("error_log_export_json_btn"),
                    ) {
                        Icon(Icons.Filled.Download, null, modifier = Modifier.padding(end = 6.dp))
                        Text(stringResource(R.string.error_log_export_json))
                    }
                    OutlinedButton(
                        onClick = {
                            showExportDialog = false
                            onExportDownloads(exportTargets, ErrorLogExportFormat.Text)
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("error_log_export_txt_btn"),
                    ) {
                        Icon(Icons.Filled.Download, null, modifier = Modifier.padding(end = 6.dp))
                        Text(stringResource(R.string.error_log_export_txt))
                    }
                    OutlinedButton(
                        onClick = {
                            showExportDialog = false
                            onShareBundle(exportTargets, ErrorLogExportFormat.Json)
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("error_log_share_json_btn"),
                    ) {
                        Icon(Icons.Filled.Share, null, modifier = Modifier.padding(end = 6.dp))
                        Text(stringResource(R.string.error_log_share_json))
                    }
                    OutlinedButton(
                        onClick = {
                            showExportDialog = false
                            onShareBundle(exportTargets, ErrorLogExportFormat.Text)
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("error_log_share_txt_btn"),
                    ) {
                        Icon(Icons.Filled.Share, null, modifier = Modifier.padding(end = 6.dp))
                        Text(stringResource(R.string.error_log_share_txt))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showExportDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_close)) }
            },
        )
    }

    if (showClearDialog) {
        val clearedMsg = stringResource(R.string.error_log_cleared_toast)
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            modifier = Modifier.testTag("error_log_clear_dialog"),
            title = { Text(stringResource(R.string.error_log_clear_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(R.string.error_log_clear_dialog_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (summary.resolvedCount > 0) {
                        OutlinedButton(
                            onClick = {
                                showClearDialog = false
                                onClearResolved()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("error_log_confirm_clear_resolved"),
                        ) {
                            Text(stringResource(R.string.error_log_clear_resolved), maxLines = 1, softWrap = false)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearAll()
                        feedbackMessage = clearedMsg
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("error_log_confirm_clear_all"),
                ) { Text(stringResource(R.string.error_log_clear_all), color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false) }
            },
        )
    }
}

@Composable
private fun ErrorLogEntryCard(
    entry: ErrorLogRecord,
    formattedDate: String,
    onClick: () -> Unit,
) {
    val glass = rememberGlass()
    val severityColor = severityAccent(entry.severity)
    val statusColor = statusAccent(entry.status)

    Column(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .glass(glass, RoundedCornerShape(20.dp), GlassKind.Chip, elevated = false)
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag("error_log_card_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BadgePill(stringResource(entry.severity.labelRes()), severityColor)
            if (entry.isFatal) {
                BadgePill(stringResource(R.string.error_log_fatal_badge), MaterialTheme.colorScheme.error)
            }
            BadgePill(stringResource(entry.cause.labelRes()), MaterialTheme.colorScheme.primary)
            BadgePill(stringResource(entry.status.labelRes()), statusColor)
        }
        Text(
            entry.errorMessage,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "$formattedDate · ${entry.errorCode} · ${entry.contextSummary}",
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ErrorLogDetailSheetContent(
    entry: ErrorLogRecord,
    formattedDate: String,
    onClose: () -> Unit,
    onUpdateStatus: (ErrorStatus) -> Unit,
    onCopy: () -> Unit,
    onExportText: () -> Unit,
    onShareJson: () -> Unit,
    onDelete: () -> Unit,
) {
    val semantic = LocalSemanticColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BadgePill(stringResource(entry.severity.labelRes()), severityAccent(entry.severity))
                if (entry.isFatal) {
                    BadgePill(stringResource(R.string.error_log_fatal_badge), MaterialTheme.colorScheme.error)
                }
                BadgePill(stringResource(entry.cause.labelRes()), MaterialTheme.colorScheme.primary)
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(48.dp).testTag("error_log_detail_close"),
            ) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
            }
        }
        Text(
            entry.errorCode,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFont),
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            entry.errorMessage,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        // Status transitions
        Text(
            stringResource(R.string.error_log_detail_status),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ErrorStatus.entries.forEach { st ->
                FarFilterPill(
                    label = stringResource(st.labelRes()),
                    selected = entry.status == st,
                    onClick = { onUpdateStatus(st) },
                    modifier = Modifier.testTag("error_log_detail_status_${st.name}"),
                )
            }
        }

        // Cause summary
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                "${stringResource(R.string.error_log_detail_cause)}: ${stringResource(entry.cause.labelRes())}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(entry.cause.explanationRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Metadata
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(R.string.error_log_detail_metadata),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            MetadataLine(stringResource(R.string.error_log_detail_timestamp), formattedDate)
            MetadataLine(stringResource(R.string.error_log_detail_version), entry.appVersion)
            MetadataLine(stringResource(R.string.error_log_detail_device), entry.deviceModel)
            MetadataLine(stringResource(R.string.error_log_detail_os), entry.osVersion)
            MetadataLine(stringResource(R.string.error_log_detail_context), entry.contextSummary)
        }

        // Steps to reproduce
        Text(
            stringResource(R.string.error_log_detail_steps),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (entry.stepsToReproduce.isEmpty()) {
            Text(
                stringResource(R.string.error_log_detail_steps_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(12.dp)
                    .testTag("error_log_detail_steps"),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                entry.stepsToReproduce.forEach { step ->
                    Text(
                        step,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        // Stack trace
        if (entry.stackTrace.isNotBlank()) {
            Text(
                stringResource(R.string.error_log_detail_stack),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp, max = 220.dp)
                    .background(semantic.elevatedSurface, RoundedCornerShape(12.dp))
                    .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(12.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp)
                    .testTag("error_log_detail_stack"),
            ) {
                Text(
                    entry.stackTrace,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // Action bar
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(
                onClick = onCopy,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("error_log_detail_copy"),
            ) {
                Icon(Icons.Filled.ContentCopy, null, modifier = Modifier.padding(end = 6.dp))
                Text(stringResource(R.string.error_log_copy_entry))
            }
            OutlinedButton(
                onClick = onExportText,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("error_log_detail_export"),
            ) {
                Icon(Icons.Filled.Download, null, modifier = Modifier.padding(end = 6.dp))
                Text(stringResource(R.string.error_log_export_action))
            }
            OutlinedButton(
                onClick = onShareJson,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("error_log_detail_share"),
            ) {
                Icon(Icons.Filled.Share, null, modifier = Modifier.padding(end = 6.dp))
                Text(stringResource(R.string.error_log_share_action))
            }
            TextButton(
                onClick = onDelete,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("error_log_detail_delete"),
            ) {
                Text(stringResource(R.string.error_log_delete_entry), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun MetricChip(label: String, color: Color) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = color,
    )
}

@Composable
private fun BadgePill(label: String, color: Color) {
    Text(
        label,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = color,
        modifier = Modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun MetadataLine(label: String, value: String) {
    Text(
        "$label: $value",
        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun severityAccent(severity: ErrorSeverity): Color {
    val semantic = LocalSemanticColors.current
    return when (severity) {
        ErrorSeverity.Critical -> MaterialTheme.colorScheme.error
        ErrorSeverity.Error -> MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
        ErrorSeverity.Warning -> semantic.warning
        ErrorSeverity.Info -> semantic.info
    }
}

@Composable
private fun statusAccent(status: ErrorStatus): Color {
    val semantic = LocalSemanticColors.current
    return when (status) {
        ErrorStatus.Open -> semantic.warning
        ErrorStatus.Acknowledged -> semantic.info
        ErrorStatus.Resolved -> semantic.success
    }
}
