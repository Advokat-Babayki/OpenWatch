package com.openwatch.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openwatch.app.AppSettings
import com.openwatch.app.R
import com.openwatch.app.WeatherStatus
import com.openwatch.core.LogEntry
import com.openwatch.core.WatchLanguages
import com.openwatch.core.WatchSnapshot
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(
    settings: AppSettings,
    logs: List<LogEntry>,
    snapshot: WatchSnapshot,
    connected: Boolean,
    refreshing: Boolean,
    version: String,
    onRefreshAll: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onAutoConnect: (Boolean) -> Unit,
    onLanguage: (Int) -> Unit,
    on24Hour: (Boolean) -> Unit,
    onStepGoal: (Int) -> Unit,
    onWaterEnabled: (Boolean) -> Unit,
    weatherStatus: WeatherStatus,
    onSyncWeather: (String) -> Unit,
    onDisconnect: () -> Unit,
    onClearLogs: () -> Unit,
    onExport: () -> Unit,
) {
    var languageDialog by remember { mutableStateOf(false) }
    var logsExpanded by remember { mutableStateOf(false) }
    var snapshotExpanded by remember { mutableStateOf(false) }
    var goalText by remember(settings.stepGoal) { mutableStateOf(settings.stepGoal.toString()) }
    var cityText by remember(settings.weatherCity) { mutableStateOf(settings.weatherCity) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionCard(title = stringResource(R.string.settings_connection)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.auto_connect),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = settings.autoConnect, onCheckedChange = onAutoConnect)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.last_device),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = settings.lastName ?: settings.lastAddress ?: "—",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (settings.lastName != null && settings.lastAddress != null) {
                            Text(
                                text = settings.lastAddress,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (connected) {
                        OutlinedButton(onClick = onDisconnect) {
                            Text(stringResource(R.string.disconnect))
                        }
                    }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.watch_settings)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { languageDialog = true }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Language,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.language),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = WatchLanguages.byCode(settings.languageCode)?.displayName ?: "—",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.hour_24),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = settings.use24Hour, onCheckedChange = on24Hour)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = goalText,
                        onValueChange = { goalText = it.filter(Char::isDigit).take(6) },
                        label = { Text(stringResource(R.string.step_goal)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Button(onClick = { onStepGoal(goalText.toIntOrNull() ?: 0) }) {
                        Text(stringResource(R.string.save))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.snapshot_water),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        val water = snapshot.water
                        Text(
                            text = if (water == null) stringResource(R.string.read_first)
                            else "${water.intervalMinutes} min · ${water.startHour}:00–${water.endHour}:00",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = snapshot.water?.enabled == true,
                        onCheckedChange = onWaterEnabled,
                        enabled = connected && !refreshing && snapshot.water != null,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.snapshot_sedentary),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        val sedentary = snapshot.sedentary ?: snapshot.settings?.sedentary
                        Text(
                            text = if (sedentary == null) stringResource(R.string.read_first)
                            else "${sedentary.intervalMinutes} min · ${sedentary.startHour}:00–${sedentary.endHour}:00",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = if ((snapshot.sedentary ?: snapshot.settings?.sedentary)?.enabled == true) {
                            stringResource(R.string.snapshot_enabled)
                        } else {
                            stringResource(R.string.snapshot_disabled)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(R.string.setter_not_confirmed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                Text(
                    text = stringResource(R.string.watch_settings_verified),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }

        item {
            SectionCard(title = stringResource(R.string.weather_title)) {
                OutlinedTextField(
                    value = cityText,
                    onValueChange = { cityText = it },
                    label = { Text(stringResource(R.string.weather_city)) },
                    placeholder = { Text(stringResource(R.string.weather_city_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { onSyncWeather(cityText) },
                        enabled = connected && cityText.isNotBlank() && !weatherStatus.syncing,
                    ) {
                        if (weatherStatus.syncing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(stringResource(R.string.weather_send))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (settings.weatherLastSync > 0) {
                            stringResource(
                                R.string.weather_last_sync,
                                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                    .format(Date(settings.weatherLastSync)),
                            )
                        } else {
                            stringResource(R.string.weather_never)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                weatherStatus.message?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = stringResource(R.string.weather_source_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                Text(
                    text = stringResource(R.string.weather_ack_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }

        item {
            SectionCard(
                title = stringResource(R.string.diagnostics),
                trailing = {
                    Text(
                        text = stringResource(R.string.app_version, version),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            ) {
                Button(
                    onClick = onRefreshAll,
                    enabled = connected && !refreshing,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (refreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (refreshing) R.string.reading_data else R.string.read_all_data))
                }
                OutlinedButton(
                    onClick = onOpenDiagnostics,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.diagnostics_open))
                }
                if (snapshot.updatedAt > 0) {
                    Text(
                        text = stringResource(
                            R.string.snapshot_updated,
                            formatTimestamp(snapshot.updatedAt) ?: "",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SnapshotSummary(snapshot)
                    TextButton(onClick = { snapshotExpanded = !snapshotExpanded }) {
                        Text(
                            if (snapshotExpanded) "▲ ${stringResource(R.string.snapshot_raw)}"
                            else "▼ ${stringResource(R.string.snapshot_raw)}",
                        )
                    }
                    if (snapshotExpanded) {
                        Text(
                            text = snapshot.rawResults.entries.joinToString("\n") { "${it.key}: ${it.value}" },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    EmptyHint(stringResource(R.string.snapshot_empty))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { logsExpanded = !logsExpanded }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.BugReport,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${stringResource(R.string.logs)} (${logs.size})",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (logsExpanded) "▲" else "▼",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (logsExpanded) {
                    if (logs.isEmpty()) {
                        EmptyHint(stringResource(R.string.logs_empty))
                    } else {
                        LazyColumn(modifier = Modifier.height(320.dp)) {
                            items(logs.takeLast(200).reversed()) { entry ->
                                LogRow(entry)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onExport,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.export_logs))
                    }
                    OutlinedButton(
                        onClick = onClearLogs,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.clear_logs))
                    }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.about)) {
                Text(
                    text = stringResource(R.string.about_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (languageDialog) {
        AlertDialog(
            onDismissRequest = { languageDialog = false },
            title = { Text(stringResource(R.string.language)) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(WatchLanguages.all) { language ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    languageDialog = false
                                    onLanguage(language.code)
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = language.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = language.tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (language.code == settings.languageCode) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { languageDialog = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
}

@Composable
private fun SnapshotSummary(snapshot: WatchSnapshot) {
    val on = stringResource(R.string.snapshot_enabled)
    val off = stringResource(R.string.snapshot_disabled)
    val goalLabel = stringResource(R.string.snapshot_goal)
    val languageLabel = stringResource(R.string.snapshot_language)
    val hourLabel = stringResource(R.string.snapshot_hour24)
    val sleepLabel = stringResource(R.string.snapshot_sleep)
    val raiseLabel = stringResource(R.string.snapshot_raise)
    val autoHeartLabel = stringResource(R.string.snapshot_auto_heart)
    val dndLabel = stringResource(R.string.snapshot_dnd)
    val settingsLabel = stringResource(R.string.snapshot_settings)
    val alarmsLabel = stringResource(R.string.snapshot_alarms)
    val activityLabel = stringResource(R.string.snapshot_activity)
    val facesLabel = stringResource(R.string.snapshot_faces)
    val waterLabel = stringResource(R.string.snapshot_water)
    val notificationsLabel = stringResource(R.string.snapshot_notifications)
    val sedentaryLabel = stringResource(R.string.snapshot_sedentary)
    val customFaceLabel = stringResource(R.string.snapshot_custom_face)
    val otaLabel = stringResource(R.string.snapshot_ota)
    val productLabel = stringResource(R.string.snapshot_product)
    val stepsLabel = stringResource(R.string.steps).lowercase()

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val s = snapshot.settings
        if (s != null) {
            val parts = mutableListOf<String>()
            s.stepGoal?.let { parts += "$goalLabel: $it" }
            s.languageCode?.let { parts += "$languageLabel: $it" }
            s.hour24?.let { parts += "$hourLabel: ${if (it) on else off}" }
            s.sleep?.let { parts += "$sleepLabel: ${if (it.switchRaw != 0) on else off}" }
            s.raiseWake?.let { parts += "$raiseLabel: ${if (it.switchRaw != 0) on else off}" }
            s.autoHeart?.let { parts += "$autoHeartLabel: ${if (it.switchRaw != 0) on else off}" }
            s.dnd?.let { parts += "$dndLabel: ${if (it.switchRaw != 0) on else off}" }
            if (parts.isNotEmpty()) SnapshotRow(settingsLabel, parts.joinToString(" · "))
        }
        val alarms = snapshot.alarms
        if (alarms != null) {
            val times = alarms.alarms.take(3).joinToString(", ") { "%02d:%02d".format(it.hour, it.minute) }
            SnapshotRow(alarmsLabel, if (alarms.alarms.isEmpty()) "0" else "${alarms.alarms.size} — $times")
        }
        val day = snapshot.activity
        if (day != null) {
            val steps = day.hours.sumOf { it.steps }
            SnapshotRow(
                activityLabel,
                "%04d-%02d-%02d · %d %s".format(day.year, day.month, day.day, steps, stepsLabel),
            )
        }
        val faces = snapshot.faces
        if (faces != null) {
            SnapshotRow(facesLabel, "${faces.count} · ${faces.activeCode} (${faces.codeBytes} bytes)")
        }
        val water = snapshot.water
        if (water != null) {
            SnapshotRow(
                waterLabel,
                "${if (water.enabled) on else off} · ${water.intervalMinutes} min · ${water.startHour}:00–${water.endHour}:00",
            )
        }
        val notifications = snapshot.notifications
        if (notifications != null) {
            val enabled = notifications.channels.count { it.enabled }
            SnapshotRow(notificationsLabel, "$enabled / ${notifications.channels.size}")
        }
        val sedentary = snapshot.sedentary
        if (sedentary != null) {
            SnapshotRow(sedentaryLabel, "${if (sedentary.enabled) on else off} · ${sedentary.intervalMinutes} min")
        }
        val customFace = snapshot.customFace
        if (customFace != null) {
            SnapshotRow(customFaceLabel, customFace.faceCode)
        }
        val ota = snapshot.otaIdentity
        if (ota != null) {
            SnapshotRow(otaLabel, listOfNotNull(ota.firmware, ota.project).joinToString(" · ").ifBlank { ota.opaquePrefixHex })
        }
        val product = snapshot.productIdentity
        if (product != null) {
            SnapshotRow(productLabel, product.text ?: product.rawHex)
        }
    }
}

@Composable
private fun SnapshotRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun LogRow(entry: LogEntry) {
    val color = when (entry.direction) {
        LogEntry.Direction.TX -> MaterialTheme.colorScheme.primary
        LogEntry.Direction.RX -> MaterialTheme.colorScheme.secondary
        LogEntry.Direction.SYSTEM -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = formatLogTime(entry.timestamp),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = entry.direction.name,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = entry.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (entry.hex.isNotBlank()) {
            Text(
                text = entry.hex,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        Spacer(Modifier.height(6.dp))
    }
}
