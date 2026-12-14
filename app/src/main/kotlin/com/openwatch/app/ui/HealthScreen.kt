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
import androidx.compose.material.icons.filled.DirectionsWalk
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
import com.openwatch.app.R
import com.openwatch.core.ActivityDay
import com.openwatch.core.BatteryState
import com.openwatch.core.ConnectionState
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.formatKilocalories
import com.openwatch.core.formatKilometers
import java.text.DateFormat
import java.util.Date

@Composable
fun HealthScreen(
    state: ConnectionState,
    battery: BatteryState?,
    heartActive: Boolean,
    heartRaw: String?,
    heartBpm: Int?,
    activity: ActivityDay?,
    activityUpdatedAt: Long?,
    activityRaw: String?,
    onStartHeart: () -> Unit,
    onStopHeart: () -> Unit,
    onSyncActivity: () -> Unit,
) {
    val connected = state.status == ConnectionStatus.READY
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
            SectionCard(
                title = stringResource(R.string.heart_rate),
                trailing = { ExperimentalBadge() },
            ) {
                Text(
                    text = stringResource(R.string.heart_rate_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (heartActive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = onStopHeart) {
                            Text(stringResource(R.string.stop))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.waiting_data),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Button(onClick = onStartHeart, enabled = connected) {
                        Icon(Icons.Filled.Favorite, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.start))
                    }
                }
                heartBpm?.let {
                    Text(
                        text = stringResource(R.string.possible_heart_rate, it),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                heartRaw?.let {
                    Text(
                        text = stringResource(R.string.raw_payload),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    RawBlock(it)
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.activity)) {
                Text(
                    text = stringResource(R.string.activity_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onSyncActivity, enabled = connected) {
                    Icon(Icons.Filled.DirectionsWalk, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.activity_sync))
                }
                if (activity != null) {
                    val totalSteps = activity.totalSteps
                    val totalDistance = activity.totalDistanceMeters
                    val totalCalories = activity.totalCalories
                    Text(
                        text = stringResource(
                            R.string.activity_for_date,
                            "%04d-%02d-%02d".format(activity.year, activity.month, activity.day),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    activityUpdatedAt?.let { updated ->
                        Text(
                            text = stringResource(
                                R.string.activity_updated,
                                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(updated)),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
                    Text(
                        text = stringResource(R.string.activity_compare),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.metric), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                        Text(stringResource(R.string.raw_value), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                        Text(stringResource(R.string.app_value), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                    }
                    MetricRow(
                        stringResource(R.string.steps),
                        totalSteps.toString(),
                        totalSteps.toString(),
                    )
                    MetricRow(
                        stringResource(R.string.distance),
                        "$totalDistance ${stringResource(R.string.meters)}",
                        "${formatKilometers(totalDistance)} ${stringResource(R.string.kilometers)}",
                    )
                    MetricRow(
                        stringResource(R.string.calories),
                        "$totalCalories ${stringResource(R.string.calories_unit)}",
                        "${formatKilocalories(totalCalories)} ${stringResource(R.string.kilocalories)}",
                    )
                    Text(
                        text = stringResource(R.string.activity_unit_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val nonZero = activity.hours.filter { it.steps > 0 || it.distanceRaw > 0 || it.caloriesRaw > 0 }
                    if (nonZero.isEmpty()) {
                        Text(
                            text = stringResource(R.string.activity_empty_slots),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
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
                activityRaw?.let {
                    Text(
                        text = stringResource(R.string.raw_payload),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    RawBlock(it)
                }
            }
        }

        item {
            SectionCard {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile(
                        label = stringResource(R.string.steps),
                        value = activity?.totalSteps?.toString() ?: "—",
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = stringResource(R.string.sleep),
                        value = "—",
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = stringResource(R.string.spo2),
                        value = "—",
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = stringResource(R.string.sleep_spo2_not_confirmed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard(title = stringResource(R.string.battery)) {
                Text(
                    text = battery?.percent?.let { stringResource(R.string.battery_value, it) }
                        ?: stringResource(R.string.battery_unknown),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun ExperimentalBadge() {
    Surface(
        color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f),
        contentColor = MaterialTheme.colorScheme.tertiary,
        shape = RoundedCornerShape(999.dp),
    ) {
        Text(
            text = stringResource(R.string.experimental),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun MetricRow(label: String, raw: String, app: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(raw, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(app, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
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
