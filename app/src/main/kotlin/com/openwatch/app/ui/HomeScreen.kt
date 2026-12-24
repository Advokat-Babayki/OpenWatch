package com.openwatch.app.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openwatch.app.R
import com.openwatch.core.BatteryState
import com.openwatch.core.ConnectionState
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.DeviceInfo
import com.openwatch.core.WatchAlarm
import com.openwatch.core.WatchSnapshot

@Composable
fun HomeScreen(
    state: ConnectionState,
    battery: BatteryState?,
    info: DeviceInfo?,
    snapshot: WatchSnapshot,
    maxAlarms: Int = 5,
    onOpenScan: () -> Unit,
    onFind: () -> Unit,
    onReconnect: () -> Unit,
    onAddAlarm: (Int, Int, Int) -> Unit,
    onUpdateAlarm: (Int, Int, Int, Int) -> Unit,
    onDeleteAlarm: (Int) -> Unit,
) {
    var editorOpen by remember { mutableStateOf(false) }
    var editIndex by remember { mutableStateOf<Int?>(null) }
    val alarms = snapshot.alarms?.alarms.orEmpty()
    val connected = state.status == ConnectionStatus.READY

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ConnectionCard(
                state = state,
                battery = battery,
                info = info,
                onOpenScan = onOpenScan,
                onFind = onFind,
                onReconnect = onReconnect,
            )
        }
        item {
            SectionCard(
                title = stringResource(R.string.alarms),
                trailing = {
                    if (connected) {
                        TextButton(
                            onClick = {
                                editIndex = null
                                editorOpen = true
                            },
                            enabled = alarms.size < maxAlarms,
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.alarm_add))
                        }
                    }
                },
            ) {
                if (snapshot.alarms == null) {
                    Text(
                        text = stringResource(R.string.alarms_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (alarms.isEmpty()) {
                    Text(
                        text = stringResource(R.string.alarms_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    alarms.forEachIndexed { index, alarm ->
                        AlarmRow(
                            alarm = alarm,
                            enabled = connected,
                            onEdit = {
                                editIndex = index
                                editorOpen = true
                            },
                            onDelete = { onDeleteAlarm(index) },
                        )
                    }
                }
            }
        }
        item {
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
    }

    if (editorOpen) {
        AlarmEditorDialog(
            alarm = editIndex?.let { alarms.getOrNull(it) },
            onDismiss = { editorOpen = false },
            onSave = { hour, minute, mask ->
                val index = editIndex
                if (index == null) onAddAlarm(hour, minute, mask)
                else onUpdateAlarm(index, hour, minute, mask)
                editorOpen = false
            },
            onDelete = editIndex?.let { index ->
                {
                    onDeleteAlarm(index)
                    editorOpen = false
                }
            },
        )
    }
}

@Composable
private fun AlarmRow(
    alarm: WatchAlarm,
    enabled: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onEdit)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "%02d:%02d".format(alarm.hour, alarm.minute),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = repeatLabel(alarm.repeatMask),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (enabled) {
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.delete),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmEditorDialog(
    alarm: WatchAlarm?,
    onDismiss: () -> Unit,
    onSave: (Int, Int, Int) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    var hour by remember(alarm) { mutableIntStateOf(alarm?.hour ?: 8) }
    var minute by remember(alarm) { mutableIntStateOf(alarm?.minute ?: 0) }
    var mask by remember(alarm) { mutableIntStateOf(alarm?.repeatMask ?: 0x7F) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (alarm == null) R.string.alarm_new else R.string.alarm_edit))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedButton(
                    onClick = {
                        TimePickerDialog(
                            context,
                            { _, h, m ->
                                hour = h
                                minute = m
                            },
                            hour,
                            minute,
                            true,
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("%02d:%02d".format(hour, minute), style = MaterialTheme.typography.titleLarge)
                }
                Text(
                    text = stringResource(R.string.alarm_days),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DAY_BITS.forEach { (bit, label) ->
                        FilterChip(
                            selected = (mask and bit) != 0,
                            onClick = { mask = mask xor bit },
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
                if (mask == 0) {
                    Text(
                        text = stringResource(R.string.alarm_no_days),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(hour, minute, mask) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(
                            text = stringResource(R.string.delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        },
    )
}

private val DAY_BITS = listOf(
    0x01 to R.string.day_mon,
    0x02 to R.string.day_tue,
    0x04 to R.string.day_wed,
    0x08 to R.string.day_thu,
    0x10 to R.string.day_fri,
    0x20 to R.string.day_sat,
    0x40 to R.string.day_sun,
)

@Composable
private fun repeatLabel(mask: Int): String = when (mask and 0x7F) {
    0 -> stringResource(R.string.alarm_no_days)
    0x7F -> stringResource(R.string.alarm_every_day)
    0x1F -> stringResource(R.string.alarm_weekdays)
    0x60 -> stringResource(R.string.alarm_weekends)
    else -> {
        val labels = mutableListOf<String>()
        for ((bit, label) in DAY_BITS) {
            if (mask and bit != 0) labels += stringResource(label)
        }
        labels.joinToString(", ")
    }
}

@Composable
private fun ConnectionCard(
    state: ConnectionState,
    battery: BatteryState?,
    info: DeviceInfo?,
    onOpenScan: () -> Unit,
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
                if (state.status == ConnectionStatus.READY) {
                    Text(
                        text = stringResource(R.string.auto_sync_note),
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
            OutlinedButton(onClick = onFind, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Vibration, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.find_watch_action))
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
                if (!state.address.isNullOrBlank()) {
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
