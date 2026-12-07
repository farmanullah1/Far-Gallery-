package com.example.feature.connections

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.database.OperationRecord
import com.example.core.integration.fargallery.FarGalleryIntegrationContract
import com.example.core.integration.simservice.SimServiceConnectionState
import com.example.core.integration.simservice.SimServiceGateway
import com.example.core.integration.simservice.SimServiceStatusSnapshot
import com.example.core.integration.simservice.UnavailableSimServiceGateway
import com.example.ui.components.FarTopBar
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
fun simStateLabel(state: SimServiceConnectionState): String = when (state) {
    SimServiceConnectionState.NotConfigured -> stringResource(R.string.connections_status_not_configured)
    SimServiceConnectionState.CompanionNotInstalled -> stringResource(R.string.connections_status_not_installed)
    SimServiceConnectionState.Unsupported -> stringResource(R.string.connections_status_unsupported)
    SimServiceConnectionState.Ready -> stringResource(R.string.connections_status_ready)
    SimServiceConnectionState.Connected -> stringResource(R.string.connections_status_connected)
    SimServiceConnectionState.AuthRequired -> stringResource(R.string.connections_status_auth_required)
    SimServiceConnectionState.Unavailable -> stringResource(R.string.connections_status_unavailable)
    SimServiceConnectionState.Error -> stringResource(R.string.connections_status_error)
}

@Composable
fun simStateDescription(snapshot: SimServiceStatusSnapshot): String = when (snapshot.state) {
    SimServiceConnectionState.Ready,
    SimServiceConnectionState.Connected -> stringResource(
        R.string.connections_ready_body,
        snapshot.protocolVersion ?: FarGalleryIntegrationContract.PROTOCOL_VERSION.toString(),
    )
    SimServiceConnectionState.CompanionNotInstalled -> stringResource(R.string.connections_not_installed_body)
    SimServiceConnectionState.Unsupported -> stringResource(
        R.string.connections_unsupported_body,
        snapshot.detailCode ?: "PROTOCOL_MISMATCH",
    )
    SimServiceConnectionState.NotConfigured -> stringResource(R.string.connections_not_configured_body)
    SimServiceConnectionState.AuthRequired,
    SimServiceConnectionState.Unavailable,
    SimServiceConnectionState.Error -> stringResource(
        R.string.connections_unavailable_body,
        snapshot.detailCode ?: snapshot.state.name,
    )
}

@Composable
fun ConnectionsSummaryCard(
    snapshot: SimServiceStatusSnapshot,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalSemanticColors.current
    val badgeColor = when (snapshot.state) {
        SimServiceConnectionState.Connected,
        SimServiceConnectionState.Ready -> semantic.success
        SimServiceConnectionState.AuthRequired,
        SimServiceConnectionState.Unavailable -> semantic.warning
        SimServiceConnectionState.Error -> MaterialTheme.colorScheme.error
        SimServiceConnectionState.NotConfigured,
        SimServiceConnectionState.CompanionNotInstalled,
        SimServiceConnectionState.Unsupported -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val glass = rememberGlass()
    Column(
        modifier
            .fillMaxWidth()
            .glass(glass, RoundedCornerShape(16.dp), GlassKind.Chip, elevated = false)
            .padding(12.dp)
            .testTag("settings_connections_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stringResource(R.string.connections_sim_service_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Surface(
                color = badgeColor.copy(alpha = 0.14f),
                shape = CircleShape,
            ) {
                Text(
                    simStateLabel(snapshot.state),
                    style = MaterialTheme.typography.labelMedium,
                    color = badgeColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("connections_status_badge"),
                )
            }
        }
        Text(
            simStateDescription(snapshot),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = onOpenDetails,
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("settings_open_connections"),
        ) {
            Text(stringResource(R.string.connections_open_action))
        }
    }
}

@Composable
fun ConnectionsScreen(
    gateway: SimServiceGateway = UnavailableSimServiceGateway,
    latestVaultOperation: OperationRecord? = null,
    onOpenOperations: (() -> Unit)? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val semantic = LocalSemanticColors.current
    val scope = rememberCoroutineScope()
    var snapshot by remember(gateway) {
        mutableStateOf(
            SimServiceStatusSnapshot(
                state = SimServiceConnectionState.Unavailable,
                detailCode = "CHECKING",
            )
        )
    }
    LaunchedEffect(gateway) {
        snapshot = withContext(Dispatchers.IO) { gateway.inspectStatus() }
    }
    val dateFmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    val badgeColor = when (snapshot.state) {
        SimServiceConnectionState.Connected,
        SimServiceConnectionState.Ready -> semantic.success
        SimServiceConnectionState.AuthRequired,
        SimServiceConnectionState.Unavailable -> semantic.warning
        SimServiceConnectionState.Error -> MaterialTheme.colorScheme.error
        SimServiceConnectionState.NotConfigured,
        SimServiceConnectionState.CompanionNotInstalled,
        SimServiceConnectionState.Unsupported -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val glass = rememberGlass()
    Column(
        modifier
            .fillMaxSize()
            .editorialBackdrop()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FarTopBar(
            title = stringResource(R.string.connections_title),
            onBack = onBack,
            backTestTag = "connections_back_button",
        )
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = FarSpacing.screenPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                EditorialGlassCard(
                    glass = glass,
                    kind = GlassKind.Chip,
                    elevated = false,
                    modifier = Modifier.testTag("connections_sim_service_panel"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(badgeColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (snapshot.state == SimServiceConnectionState.Connected ||
                                    snapshot.state == SimServiceConnectionState.Ready
                                ) Icons.Filled.Shield else Icons.Filled.LinkOff,
                                contentDescription = null,
                                tint = badgeColor,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.connections_sim_service_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                simStateLabel(snapshot.state),
                                style = MaterialTheme.typography.labelLarge,
                                color = badgeColor,
                                modifier = Modifier.testTag("connections_screen_status_text"),
                            )
                        }
                    }
                    Text(
                        simStateDescription(snapshot),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("connections_screen_body_text"),
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                snapshot = withContext(Dispatchers.IO) { gateway.inspectStatus() }
                            }
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("connections_refresh_button"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Box(Modifier.size(8.dp))
                        Text(stringResource(R.string.connections_refresh), maxLines = 1, softWrap = false)
                    }
                }
            }

            if (latestVaultOperation != null) {
                item {
                    EditorialGlassCard(
                        glass = glass,
                        kind = GlassKind.Chip,
                        elevated = false,
                        verticalSpacing = 6.dp,
                        modifier = Modifier.testTag("connections_latest_handoff_card"),
                    ) {
                        Text(
                            stringResource(R.string.connections_latest_transfer_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            stringResource(
                                R.string.connections_latest_transfer_summary,
                                latestVaultOperation.status,
                                latestVaultOperation.done,
                                latestVaultOperation.total,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            dateFmt.format(Date(latestVaultOperation.updatedAt)) +
                                (latestVaultOperation.errorCode?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (onOpenOperations != null) {
                            TextButton(
                                onClick = onOpenOperations,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("connections_open_operations"),
                            ) {
                                Text(stringResource(R.string.connections_open_operations))
                            }
                        }
                    }
                }
            }

            item {
                EditorialGlassCard(
                    glass = glass,
                    kind = GlassKind.Chip,
                    elevated = false,
                    verticalSpacing = 8.dp,
                ) {
                    Text(
                        stringResource(R.string.connections_contract_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        when {
                            snapshot.protocolVersion != null &&
                                (snapshot.state == SimServiceConnectionState.Ready ||
                                    snapshot.state == SimServiceConnectionState.Connected) -> {
                                stringResource(
                                    R.string.connections_contract_active,
                                    snapshot.protocolVersion.orEmpty(),
                                    FarGalleryIntegrationContract.VAULT_PACKAGE,
                                )
                            }
                            snapshot.protocolVersion != null -> {
                                stringResource(R.string.connections_contract_version, snapshot.protocolVersion.orEmpty())
                            }
                            else -> stringResource(R.string.connections_contract_missing)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                EditorialGlassCard(
                    glass = glass,
                    kind = GlassKind.Chip,
                    elevated = false,
                    verticalSpacing = 8.dp,
                ) {
                    Text(
                        stringResource(R.string.connections_security_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    listOf(
                        R.string.connections_security_consent,
                        R.string.connections_security_offline,
                        R.string.connections_security_privacy,
                    ).forEach { resId ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = semantic.success,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                stringResource(resId),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}
