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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openwatch.app.ActivityHistoryEntry
import com.openwatch.app.PulseHistoryEntry
import com.openwatch.app.R
import com.openwatch.core.ActivityDay
import com.openwatch.core.formatKilocalories
import com.openwatch.core.formatKilometers
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HealthScreen(
    connected: Boolean,
    heartActive: Boolean,
    heartBpm: Int?,
    pulseHistory: List<PulseHistoryEntry>,
    spo2Active: Boolean,
    spo2: Int?,
    bloodPressureActive: Boolean,
    bloodPressure: Pair<Int, Int>?,
    activity: ActivityDay?,
    activityUpdatedAt: Long?,
    activityHistory: List<ActivityHistoryEntry>,
    onStartHeart: () -> Unit,
    onStopHeart: () -> Unit,
    onStartSpo2: () -> Unit,
    onStopSpo2: () -> Unit,
    onStartBloodPressure: () -> Unit,
    onStopBloodPressure: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionCard {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Filled.WarningAmber,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.health_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.heart_rate)) {
                if (heartActive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = onStopHeart) {
                            Text(stringResource(R.string.stop))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.heart_measuring),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Button(onClick = onStartHeart, enabled = connected) {
                        Icon(Icons.Filled.Favorite, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.heart_measure))
                    }
                }
                if (heartBpm != null) {
                    Text(
                        text = stringResource(R.string.heart_rate_result, heartBpm),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                val recentPulse = pulseHistory.takeLast(5).reversed()
                if (recentPulse.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.pulse_history),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
                    recentPulse.forEach { entry ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = timeFormat.format(Date(entry.at)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.heart_rate_result, entry.bpm),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.spo2)) {
                if (spo2Active) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = onStopSpo2) {
                            Text(stringResource(R.string.stop))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.heart_measuring),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Button(onClick = onStartSpo2, enabled = connected) {
                        Text(stringResource(R.string.measure_spo2))
                    }
                }
                spo2?.let {
                    Text(
                        text = stringResource(R.string.spo2_result, it),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.blood_pressure)) {
                if (bloodPressureActive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = onStopBloodPressure) {
                            Text(stringResource(R.string.stop))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.heart_measuring),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Button(onClick = onStartBloodPressure, enabled = connected) {
                        Text(stringResource(R.string.measure_bp))
                    }
                }
                bloodPressure?.let { (systolic, diastolic) ->
                    Text(
                        text = stringResource(R.string.bp_result, systolic, diastolic),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.activity)) {
                if (activity == null) {
                    Text(
                        text = stringResource(R.string.activity_waiting),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val totalSteps = activity.totalSteps
                    val totalDistance = activity.totalDistanceMeters
                    val totalCalories = activity.totalCalories
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile(stringResource(R.string.steps), totalSteps.toString(), Modifier.weight(1f))
                        StatTile(
                            stringResource(R.string.distance),
                            "${formatKilometers(totalDistance)} ${stringResource(R.string.kilometers)}",
                            Modifier.weight(1f),
                        )
                        StatTile(
                            stringResource(R.string.calories),
                            "${formatKilocalories(totalCalories)} ${stringResource(R.string.kilocalories)}",
                            Modifier.weight(1f),
                        )
                    }
                    activityUpdatedAt?.let { updated ->
                        Text(
                            text = stringResource(
                                R.string.activity_updated,
                                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(updated)),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val nonZero = activity.hours.filter { it.steps > 0 || it.distanceRaw > 0 || it.caloriesRaw > 0 }
                    if (nonZero.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.activity_by_hour),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        nonZero.forEach { hour ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("%02d:00".format(hour.hour), style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "${hour.steps} · ${formatKilometers(hour.distanceRaw)} " +
                                        "${stringResource(R.string.kilometers)} · " +
                                        "${formatKilocalories(hour.caloriesRaw)} " +
                                        stringResource(R.string.kilocalories),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.activity_history)) {
                val history = activityHistory.takeLast(7).reversed()
                if (history.isEmpty()) {
                    Text(
                        text = stringResource(R.string.history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    history.forEach { day ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = day.date,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${day.steps} · ${formatKilometers(day.distanceMeters)} " +
                                    "${stringResource(R.string.kilometers)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
