package com.openwatch.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openwatch.app.R
import com.openwatch.core.BatteryState
import com.openwatch.core.ConnectionState
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.DeviceInfo
import com.openwatch.core.WatchFaces

@Composable
fun DeviceScreen(
    state: ConnectionState,
    battery: BatteryState?,
    info: DeviceInfo?,
    faces: WatchFaces?,
    onSelectFace: (String) -> Unit,
    onFind: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenContacts: () -> Unit,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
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
                    InfoRow(stringResource(R.string.info_firmware), info?.firmware ?: "—")
                    InfoRow(
                        stringResource(R.string.battery),
                        battery?.percent?.let { stringResource(R.string.battery_value, it) }
                            ?: stringResource(R.string.battery_unknown),
                    )
                }
            }
        }

        if (connected && faces != null) {
            item {
                SectionCard(title = stringResource(R.string.watch_faces)) {
                    Text(
                        text = stringResource(R.string.active_face) + ": " + faces.activeCode,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (faces.codes.isEmpty()) {
                        EmptyHint(stringResource(R.string.no_faces))
                    } else {
                        faces.codes.forEachIndexed { index, code ->
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text(
                                    text = "${index + 1}. $code",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = { onSelectFace(code) },
                                    enabled = code != faces.activeCode,
                                ) {
                                    Text(stringResource(R.string.select_face))
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.face_select_unconfirmed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (connected) {
            item {
                SectionCard {
                    OutlinedButton(onClick = onFind, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Vibration, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.find_watch_action))
                    }
                    OutlinedButton(onClick = onOpenCamera, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.camera_title))
                    }
                    OutlinedButton(onClick = onOpenContacts, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.contacts_open))
                    }
                    OutlinedButton(onClick = onReconnect, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.reconnect))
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
    }
}
