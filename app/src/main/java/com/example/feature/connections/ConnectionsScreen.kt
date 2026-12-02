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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.integration.simservice.SimServiceConnectionState
import com.example.core.integration.simservice.SimServiceGateway
import com.example.core.integration.simservice.SimServiceStatusSnapshot
import com.example.core.integration.simservice.UnavailableSimServiceGateway
import com.example.ui.components.FarTopBar
import com.example.ui.theme.FarSpacing
import com.example.ui.theme.LocalSemanticColors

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
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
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
                modifier = Modifier.weight(1f),
            )
            Surface(
                color = badgeColor.copy(alpha = 0.14f),
                shape = CircleShape,
            ) {
                Text(
                    simStateLabel(snapshot.state),
                    style = MaterialTheme.typography.labelMedium,
                    color = badgeColor,
                    modifier = Modifier
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("connections_status_badge"),
                )
            }
        }
        Text(
            stringResource(R.string.connections_not_configured_body),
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
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val semantic = LocalSemanticColors.current
    var snapshot by remember(gateway) { mutableStateOf(gateway.inspectStatus()) }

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

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding(),
    ) {
        FarTopBar(
            title = stringResource(R.string.connections_title),
            onBack = onBack,
            backTestTag = "connections_back_button",
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = FarSpacing.screenPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(semantic.elevatedSurface, RoundedCornerShape(22.dp))
                        .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(22.dp))
                        .padding(16.dp)
                        .testTag("connections_sim_service_panel"),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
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
                        stringResource(R.string.connections_not_configured_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { snapshot = gateway.inspectStatus() },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("connections_refresh_button"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Box(Modifier.size(8.dp))
                        Text(stringResource(R.string.connections_refresh))
                    }
                }
            }

            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(semantic.elevatedSurface, RoundedCornerShape(22.dp))
                        .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.connections_contract_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        snapshot.protocolVersion?.let {
                            stringResource(R.string.connections_contract_version, it)
                        } ?: stringResource(R.string.connections_contract_missing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(semantic.elevatedSurface, RoundedCornerShape(22.dp))
                        .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
