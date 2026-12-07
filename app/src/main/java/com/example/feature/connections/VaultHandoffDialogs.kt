package com.example.feature.connections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.integration.fargallery.FarGalleryIntegrationContract
import com.example.core.integration.fargallery.VaultRemovalMode
import com.example.core.integration.simservice.SimServiceConnectionState
import com.example.core.integration.simservice.SimServiceStatusSnapshot

@Composable
fun VaultHideConfirmDialog(
    itemCount: Int,
    initialMode: VaultRemovalMode = VaultRemovalMode.Trash,
    onConfirm: (VaultRemovalMode) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember(itemCount) { mutableStateOf(initialMode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("vault_confirm_dialog"),
        title = {
            Text(stringResource(R.string.dialog_hide_in_vault_title))
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.dialog_hide_in_vault_count, itemCount),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.dialog_hide_in_vault_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.dialog_hide_in_vault_removal_heading),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                RemovalModeOptionRow(
                    selected = mode == VaultRemovalMode.Trash,
                    title = stringResource(R.string.dialog_hide_in_vault_mode_trash),
                    hint = stringResource(R.string.dialog_hide_in_vault_mode_trash_hint),
                    tag = "vault_mode_trash",
                    onSelect = { mode = VaultRemovalMode.Trash },
                )
                RemovalModeOptionRow(
                    selected = mode == VaultRemovalMode.PermanentDelete,
                    title = stringResource(R.string.dialog_hide_in_vault_mode_delete),
                    hint = stringResource(R.string.dialog_hide_in_vault_mode_delete_hint),
                    tag = "vault_mode_permanent",
                    onSelect = { mode = VaultRemovalMode.PermanentDelete },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(mode) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("vault_confirm_button"),
            ) {
                Text(
                    stringResource(R.string.dialog_hide_in_vault_confirm),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("vault_cancel_button"),
            ) {
                Text(
                    stringResource(R.string.dialog_hide_in_vault_cancel),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
    )
}

@Composable
private fun RemovalModeOptionRow(
    selected: Boolean,
    title: String,
    hint: String,
    tag: String,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onSelect)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun VaultUnavailableDialog(
    snapshot: SimServiceStatusSnapshot,
    onOpenConnections: () -> Unit,
    onDismiss: () -> Unit,
) {
    val body = when (snapshot.state) {
        SimServiceConnectionState.CompanionNotInstalled -> stringResource(
            R.string.dialog_hide_in_vault_unavailable_not_installed,
            FarGalleryIntegrationContract.VAULT_PACKAGE,
        )
        SimServiceConnectionState.Unsupported -> stringResource(
            R.string.dialog_hide_in_vault_unavailable_unsupported,
            FarGalleryIntegrationContract.PROTOCOL_VERSION,
            snapshot.detailCode ?: "UNSUPPORTED",
        )
        else -> stringResource(
            R.string.dialog_hide_in_vault_unavailable_generic,
            snapshot.detailCode ?: snapshot.state.name,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("vault_unavailable_dialog"),
        title = {
            Text(stringResource(R.string.dialog_hide_in_vault_unavailable_title))
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onOpenConnections,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("vault_unavailable_open_connections"),
            ) {
                Text(
                    stringResource(R.string.dialog_hide_in_vault_open_connections),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("vault_unavailable_cancel"),
            ) {
                Text(
                    stringResource(R.string.dialog_hide_in_vault_cancel),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
    )
}
