package com.example.feature.recovery

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.database.DbRecoveryPhase
import com.example.core.database.RecoveryReport
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoFont
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

@Composable
fun DbRecoveryHostScreen(
    phase: DbRecoveryPhase,
    onContinueAfterRecovery: () -> Unit,
    onDismissBlocked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    val bgColor = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor, bgColor),
                        radius = size.maxDimension * 0.7f,
                    )
                )
            }
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (phase) {
            is DbRecoveryPhase.Idle -> Unit
            is DbRecoveryPhase.Restoring -> DbRecoveryProgressCard(phase.progress)
            is DbRecoveryPhase.Completed -> DbRecoverySummaryCard(
                report = phase.report,
                onContinue = onContinueAfterRecovery,
            )
            is DbRecoveryPhase.DowngradeBlocked -> DbDowngradeCard(
                dbVersion = phase.dbVersion,
                appVersion = phase.appVersion,
                onAcknowledge = onDismissBlocked,
            )
            is DbRecoveryPhase.SnapshotStorageFull -> DbSnapshotStorageFullCard(
                onAcknowledge = onDismissBlocked,
            )
        }
    }
}

@Composable
private fun DbRecoveryProgressCard(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    val clamped = progress.coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(semantic.elevatedSurface)
            .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(24.dp))
            .padding(24.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("db_recovery_progress_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.AutoFixHigh,
                contentDescription = null,
                modifier = Modifier.size(30.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = stringResource(R.string.db_recovery_in_progress_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.db_recovery_in_progress_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        LinearProgressIndicator(
            progress = { clamped },
            modifier = Modifier
                .fillMaxWidth()
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f) }
                .testTag("db_recovery_progress_bar"),
        )
    }
}

@Composable
fun DbRecoverySummaryCard(
    report: RecoveryReport,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    var showDetails by remember { mutableStateOf(false) }
    val numFmt = remember { NumberFormat.getIntegerInstance() }
    val dateFmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    BackHandler {
        if (showDetails) showDetails = false else onContinue()
    }

    val recoveredLine = stringResource(
        R.string.db_recovery_summary_recovered,
        numFmt.format(report.albumsRecovered),
        numFmt.format(report.tagsRecovered),
        numFmt.format(report.editsRecovered),
    )
    val lostLine = if (report.totalLost > 0) {
        stringResource(R.string.db_recovery_summary_lost, numFmt.format(report.totalLost))
    } else {
        stringResource(R.string.db_recovery_summary_none_lost)
    }

    Column(
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(semantic.elevatedSurface)
            .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(24.dp))
            .padding(24.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("db_recovery_summary_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.CheckCircleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(30.dp),
                    tint = semantic.success,
                )
            }
            Text(
                text = stringResource(R.string.db_recovery_done_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "$recoveredLine $lostLine",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("db_recovery_summary_text"),
            )
            Text(
                text = stringResource(R.string.error_originals_safe),
                style = MaterialTheme.typography.labelMedium,
                color = semantic.success,
                textAlign = TextAlign.Center,
            )

            AnimatedVisibility(visible = showDetails) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(14.dp)
                        .testTag("db_recovery_details_panel"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = dateFmt.format(Date(report.timestampMs)),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (report.perTable.isEmpty()) {
                        Text(
                            text = stringResource(R.string.db_recovery_summary_none_lost),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    } else {
                        report.perTable.forEach { entry ->
                            Text(
                                text = stringResource(
                                    R.string.db_recovery_table_row,
                                    entry.table,
                                    entry.recovered,
                                    entry.lost,
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = { showDetails = !showDetails },
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("db_recovery_view_details"),
            ) {
                Text(
                    stringResource(
                        if (showDetails) R.string.db_recovery_hide_details else R.string.db_recovery_view_details
                    )
                )
            }
            Button(
                onClick = onContinue,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("db_recovery_continue"),
            ) {
                Text(stringResource(R.string.db_recovery_continue))
            }
        }
    }
}

@Composable
private fun DbDowngradeCard(
    dbVersion: Int,
    appVersion: Int,
    onAcknowledge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    Column(
        modifier = modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(semantic.elevatedSurface)
            .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(24.dp))
            .padding(24.dp)
            .testTag("db_downgrade_blocked_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Outlined.Info, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            text = stringResource(R.string.db_downgrade_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.db_downgrade_body, dbVersion, appVersion),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = onAcknowledge,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("db_downgrade_ok"),
        ) { Text(stringResource(R.string.action_ok)) }
    }
}

@Composable
private fun DbSnapshotStorageFullCard(
    onAcknowledge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    Column(
        modifier = modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(semantic.elevatedSurface)
            .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(24.dp))
            .padding(24.dp)
            .testTag("db_snapshot_storage_full_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Outlined.Storage, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            text = stringResource(R.string.db_snapshot_full_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.db_snapshot_full_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = onAcknowledge,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("db_snapshot_full_ok"),
        ) { Text(stringResource(R.string.action_ok)) }
    }
}
