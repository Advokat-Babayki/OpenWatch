package com.openwatch.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openwatch.app.R
import com.openwatch.core.BatteryState
import com.openwatch.core.ConnectionState
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.DeviceInfo
import com.openwatch.core.Features
import com.openwatch.core.WatchSnapshot

@Composable
fun HomeScreen(
    state: ConnectionState,
    battery: BatteryState?,
    info: DeviceInfo?,
    features: Features?,
    snapshot: WatchSnapshot,
    lastSyncAt: Long?,
    refreshingData: Boolean,
    onOpenScan: () -> Unit,
    onSync: () -> Unit,
    onFind: () -> Unit,
    onTest: () -> Unit,
    onReconnect: () -> Unit,
    onRefreshData: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.home_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            ConnectionCard(
                state = state,
                battery = battery,
                info = info,
                lastSyncAt = lastSyncAt,
                onOpenScan = onOpenScan,
                onSync = onSync,
                onFind = onFind,
                onReconnect = onReconnect,
            )
        }
        if (state.status == ConnectionStatus.READY) {
            item {
                SectionCard(title = stringResource(R.string.quick_actions)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionTile(
                            icon = Icons.Filled.Sync,
                            label = stringResource(R.string.sync_time),
                            enabled = true,
                            onClick = onSync,
                            modifier = Modifier.weight(1f),
                        )
                        ActionTile(
                            icon = Icons.Filled.Vibration,
                            label = stringResource(R.string.find_watch_action),
                            enabled = true,
                            onClick = onFind,
                            modifier = Modifier.weight(1f),
                        )
                        ActionTile(
                            icon = Icons.Filled.Send,
                            label = stringResource(R.string.test_notification),
                            enabled = true,
                            onClick = onTest,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.alarms)) {
                val alarms = snapshot.alarms
                if (alarms == null) {
                    EmptyHint(stringResource(R.string.alarms_not_read))
                    OutlinedButton(
                        onClick = onRefreshData,
                        enabled = state.status == ConnectionStatus.READY && !refreshingData,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.read_data))
                    }
                } else if (alarms.alarms.isEmpty()) {
                    Text("0")
                } else {
                    alarms.alarms.forEach { alarm ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "%02d:%02d".format(alarm.hour, alarm.minute),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.alarm_repeat, alarm.repeatMask),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        item { FeaturesCard(features) }
        item { PrivacyCard() }
    }
}

@Composable
private fun ConnectionCard(
    state: ConnectionState,
    battery: BatteryState?,
    info: DeviceInfo?,
    lastSyncAt: Long?,
    onOpenScan: () -> Unit,
    onSync: () -> Unit,
    onFind: () -> Unit,
    onReconnect: () -> Unit,
) {
    SectionCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = info?.name ?: state.deviceName ?: stringResource(R.string.not_connected_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                val address = info?.address ?: state.address
                if (!address.isNullOrBlank()) {
                    Text(
                        text = address,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            StatusBadge(state.status)
        }

        if (state.status == ConnectionStatus.READY) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.BatteryFull,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                val percent = battery?.percent
                if (percent != null) {
                    LinearProgressIndicator(
                        progress = { percent / 100f },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.battery_value, percent),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.battery_unknown),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = stringResource(R.string.last_sync),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatTimestamp(lastSyncAt) ?: stringResource(R.string.never),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onSync, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.sync_time))
                }
                OutlinedButton(onClick = onFind, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Vibration, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.find_watch_action))
                }
            }
        } else {
            Text(
                text = stringResource(R.string.not_connected_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.status == ConnectionStatus.CONNECTING ||
                state.status == ConnectionStatus.DISCOVERING ||
                state.status == ConnectionStatus.RECONNECTING
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = statusLabel(state.status),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                state.reason?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Button(onClick = onOpenScan, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.find_watch))
                }
                val canReconnect = !state.address.isNullOrBlank()
                if (canReconnect) {
                    TextButton(onClick = onReconnect, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.reconnect))
                    }
                }
                state.reason?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

    @OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeaturesCard(features: Features?) {
    SectionCard(title = stringResource(R.string.device_features)) {
        if (features != null) {
            Text(
                text = stringResource(
                    R.string.feature_count,
                    features.enabled.size,
                    com.openwatch.core.Feature.entries.size,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val available = homeFeatureList.filter { features?.contains(it) == true }
        if (available.isEmpty()) {
            EmptyHint(stringResource(R.string.no_features))
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                available.forEach { feature ->
                    AssistChip(onClick = {}, label = { Text(featureLabel(feature)) })
                }
            }
        }
    }
}

@Composable
private fun PrivacyCard() {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.privacy_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
