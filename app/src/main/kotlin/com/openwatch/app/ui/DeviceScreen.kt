package com.openwatch.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.openwatch.app.R
import com.openwatch.core.BatteryState
import com.openwatch.core.ConnectionState
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.DeviceInfo
import com.openwatch.core.Features
import com.openwatch.core.WatchFaces

@Composable
fun DeviceScreen(
    state: ConnectionState,
    battery: BatteryState?,
    info: DeviceInfo?,
    features: Features?,
    faces: WatchFaces?,
    lastSyncAt: Long?,
    onSync: () -> Unit,
    onFind: () -> Unit,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onReadData: () -> Unit,
) {
    val connected = state.status == ConnectionStatus.READY
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionCard(title = stringResource(R.string.device_info)) {
                if (info == null && state.deviceName == null) {
                    EmptyHint(stringResource(R.string.not_connected_title))
                } else {
                    InfoRow(stringResource(R.string.info_name), info?.name ?: state.deviceName ?: "—")
                    InfoRow(stringResource(R.string.info_address), info?.address ?: state.address ?: "—")
                    InfoRow(stringResource(R.string.info_firmware), info?.firmware ?: "—")
                    InfoRow(stringResource(R.string.info_project), info?.project ?: "—")
                    InfoRow(stringResource(R.string.info_hardware), info?.hardware ?: "—")
                    InfoRow(stringResource(R.string.info_manufacturer), info?.manufacturer ?: "—")
                    InfoRow(stringResource(R.string.info_model), info?.model ?: "—")
                    InfoRow(stringResource(R.string.info_serial), info?.serial ?: "—")
                    InfoRow(
                        stringResource(R.string.battery),
                        battery?.percent?.let { stringResource(R.string.battery_value, it) }
                            ?: stringResource(R.string.battery_unknown),
                    )
                    InfoRow(stringResource(R.string.last_sync), formatTimestamp(lastSyncAt) ?: "—")
                }
            }
        }

        if (connected) {
            item {
                SectionCard {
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
                    OutlinedButton(onClick = onReconnect, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.reconnect))
                    }
                    OutlinedButton(onClick = onReadData, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.read_device_data))
                    }
                    TextButton(
                        onClick = onDisconnect,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.disconnect))
                    }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.audio_title)) {
                Text(
                    text = stringResource(R.string.audio_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onOpenBluetoothSettings, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.open_bluetooth_settings))
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.device_features)) {
                if (features == null) {
                    EmptyHint(stringResource(R.string.no_features))
                } else {
                    deviceFeatureList.forEach { feature ->
                        val enabled = features.contains(feature)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (enabled) Icons.Filled.CheckCircle else Icons.Filled.RemoveCircleOutline,
                                contentDescription = null,
                                tint = if (enabled) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = featureLabel(feature),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (enabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Text(
                        text = stringResource(
                            R.string.feature_count,
                            features.enabled.size,
                            com.openwatch.core.Feature.entries.size,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    RawBlock(features.rawHex)
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.watch_faces)) {
                if (faces == null) {
                    EmptyHint(stringResource(R.string.no_faces))
                } else {
                    Text(
                        text = stringResource(R.string.faces_count, faces.count),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    InfoRow(stringResource(R.string.active_face), faces.activeCode)
                    val backgroundLimit = faces.backgroundLimitBytes
                    if (backgroundLimit != null) {
                        InfoRow(
                            stringResource(R.string.background_limit),
                            stringResource(R.string.bytes_value, backgroundLimit),
                        )
                    }
                    val faceLimit = faces.faceLimitBytes
                    if (faceLimit != null) {
                        InfoRow(
                            stringResource(R.string.face_limit),
                            stringResource(R.string.bytes_value, faceLimit),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        faces.codes.forEach { code ->
                            Text(
                                text = code,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.face_select_unconfirmed),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }
    }
}
