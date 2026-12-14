package com.openwatch.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openwatch.app.AppSettings
import com.openwatch.app.LastNotification
import com.openwatch.app.R
import com.openwatch.app.WeatherStatus
import com.openwatch.core.ActivityDay
import com.openwatch.core.ConnectionState
import com.openwatch.core.DeviceInfo
import com.openwatch.core.Feature
import com.openwatch.core.Features
import com.openwatch.core.GattServiceInfo
import com.openwatch.core.LogEntry
import com.openwatch.core.WatchSnapshot
import com.openwatch.core.formatKilocalories
import com.openwatch.core.formatKilometers
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    state: ConnectionState,
    info: DeviceInfo?,
    features: Features?,
    snapshot: WatchSnapshot,
    gatt: List<GattServiceInfo>?,
    mtu: Int?,
    logs: List<LogEntry>,
    lastNotification: LastNotification?,
    weatherStatus: WeatherStatus,
    settings: AppSettings,
    version: String,
    connected: Boolean,
    refreshing: Boolean,
    onBack: () -> Unit,
    onRefreshAll: () -> Unit,
    onTestNotificationType: (Int) -> Unit,
    onExport: () -> Unit,
) {
    var advanced by remember { mutableStateOf(false) }
    var flagsExpanded by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.diagnostics_back))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.app_version, version),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(R.string.diagnostics_stage_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.diagnostics_advanced),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = advanced, onCheckedChange = { advanced = it })
            }
        }

        item {
            SectionCard(title = stringResource(R.string.diagnostics_connection)) {
                InfoRow(stringResource(R.string.diagnostics_state), state.status.name)
                InfoRow(stringResource(R.string.device_info), info?.name ?: state.deviceName ?: "—")
                InfoRow(stringResource(R.string.info_firmware), info?.firmware ?: "—")
                InfoRow(stringResource(R.string.info_project), info?.project ?: "—")
                InfoRow(stringResource(R.string.diagnostics_mtu), mtu?.toString() ?: "—")
                InfoRow(
                    stringResource(R.string.diagnostics_last_error),
                    state.reason ?: stringResource(R.string.diagnostics_never),
                )
                if (advanced) {
                    InfoRow(stringResource(R.string.info_serial), info?.serial ?: "—")
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.diagnostics_sync)) {
                val activity = snapshot.activity
                InfoRow(
                    stringResource(R.string.diagnostics_activity),
                    activitySummary(
                        activity,
                        stringResource(R.string.kilometers),
                        stringResource(R.string.kilocalories),
                    ),
                )
                InfoRow(
                    stringResource(R.string.diagnostics_updated),
                    formatTime(snapshot.activityUpdatedAt),
                )
                InfoRow(
                    stringResource(R.string.diagnostics_weather),
                    weatherSummary(settings, weatherStatus),
                )
                InfoRow(
                    stringResource(R.string.diagnostics_notification),
                    notificationSummary(lastNotification),
                )
                InfoRow(stringResource(R.string.last_sync), formatTime(snapshot.updatedAt.takeIf { it > 0 }))
            }
        }

        item {
            SectionCard(title = stringResource(R.string.diagnostics_capabilities)) {
                if (features == null) {
                    Text(
                        text = stringResource(R.string.no_features),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = stringResource(
                            R.string.diagnostics_enabled_flags,
                            features.enabled.size,
                            Feature.entries.size,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    if (advanced) {
                        TextButton(onClick = { flagsExpanded = !flagsExpanded }) {
                            Text(
                                stringResource(
                                    if (flagsExpanded) R.string.diagnostics_hide_flags
                                    else R.string.diagnostics_show_flags,
                                ),
                            )
                        }
                    }
                    if (advanced && flagsExpanded) {
                        Feature.entries.forEach { feature ->
                            val enabled = feature in features.enabled
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = if (enabled) "✓" else "·",
                                    modifier = Modifier.width(20.dp),
                                    color = if (enabled) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                Text(
                                    text = feature.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (enabled) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (advanced) {
            item {
                SectionCard(title = stringResource(R.string.diagnostics_notification_types)) {
                    Text(
                        text = stringResource(R.string.diagnostics_notification_types_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 8, 13, 21, 22).forEach { type ->
                            OutlinedButton(
                                onClick = { onTestNotificationType(type) },
                                enabled = connected,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.diagnostics_send_type, type))
                            }
                        }
                    }
                }
            }
            item {
                SectionCard(title = stringResource(R.string.diagnostics_gatt)) {
                    if (gatt == null) {
                        Text(
                            text = stringResource(R.string.diagnostics_no_gatt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = stringResource(
                                R.string.diagnostics_services,
                                gatt.size,
                                gatt.sumOf { it.characteristics.size },
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        gatt.forEach { service ->
                            Text(
                                text = service.uuid,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                            )
                            service.characteristics.forEach { characteristic ->
                                Text(
                                    text = "  ${characteristic.uuid}  [${characteristic.properties}]",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                characteristic.descriptors.forEach { descriptor ->
                                    Text(
                                        text = "    desc ${descriptor.uuid} [${descriptor.permissions}]",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onRefreshAll,
                    enabled = connected && !refreshing,
                    modifier = Modifier.weight(1f),
                ) {
                    if (refreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.diagnostics_read_all))
                }
                OutlinedButton(onClick = onExport, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.diagnostics_export))
                }
            }
        }

        if (advanced) {
            item {
                SectionCard(title = stringResource(R.string.diagnostics_snapshot)) {
                    if (snapshot.rawResults.isEmpty()) {
                        Text(
                            text = stringResource(R.string.snapshot_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        snapshot.rawResults.forEach { (key, value) ->
                            Text(
                                text = "$key: $value",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item {
                SectionCard(title = "${stringResource(R.string.diagnostics_protocol)} (${logs.size})") {
                    if (logs.isEmpty()) {
                        Text(
                            text = stringResource(R.string.logs_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column {
                            logs.takeLast(200).reversed().forEach { entry ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                                Text(
                                    text = "${formatTime(entry.timestamp)} ${entry.direction} ${entry.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                )
                                if (entry.hex.isNotBlank()) {
                                    Text(
                                        text = entry.hex,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun activitySummary(activity: ActivityDay?, kmLabel: String, kcalLabel: String): String = activity?.let {
    "${it.totalSteps} · ${formatKilometers(it.totalDistanceMeters)} $kmLabel · " +
        "${formatKilocalories(it.totalCalories)} $kcalLabel"
} ?: "—"

private fun weatherSummary(settings: AppSettings, status: WeatherStatus): String {
    val city = settings.weatherCity.ifBlank { "—" }
    val last = formatTime(settings.weatherLastSync.takeIf { it > 0 })
    val message = status.message ?: "—"
    return "$city · $last · $message"
}

private fun notificationSummary(last: LastNotification?): String = last?.let {
    "${it.packageName} · type ${it.typeId} · ${it.result}"
} ?: "—"

private fun formatTime(timestamp: Long?): String {
    if (timestamp == null || timestamp <= 0) return "—"
    return SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()).format(Date(timestamp))
}
