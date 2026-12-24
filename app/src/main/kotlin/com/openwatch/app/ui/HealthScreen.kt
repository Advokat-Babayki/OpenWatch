package com.openwatch.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.openwatch.app.ActivityHistoryEntry
import com.openwatch.app.BloodPressureHistoryEntry
import com.openwatch.app.HeartRateHistoryEntry
import com.openwatch.app.PulseHistoryEntry
import com.openwatch.app.R
import com.openwatch.app.SleepHistoryEntry
import com.openwatch.app.Spo2HistoryEntry
import com.openwatch.core.ActivityDay
import com.openwatch.core.ActivityTotal
import com.openwatch.core.formatKilocalories
import com.openwatch.core.formatKilometers
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

@Composable
fun HealthScreen(
    connected: Boolean,
    stepGoal: Int,
    heartActive: Boolean,
    heartBpm: Int?,
    pulseHistory: List<PulseHistoryEntry>,
    spo2Active: Boolean,
    spo2: Int?,
    bloodPressureActive: Boolean,
    bloodPressure: Pair<Int, Int>?,
    dailyActivity: ActivityTotal?,
    activity: ActivityDay?,
    activityUpdatedAt: Long?,
    activityHistory: List<ActivityHistoryEntry>,
    heartRateHistory: List<HeartRateHistoryEntry>,
    bloodPressureHistory: List<BloodPressureHistoryEntry>,
    spo2History: List<Spo2HistoryEntry>,
    sleepHistory: List<SleepHistoryEntry>,
    onStartHeart: () -> Unit,
    onStopHeart: () -> Unit,
    onStartSpo2: () -> Unit,
    onStopSpo2: () -> Unit,
    onStartBloodPressure: () -> Unit,
    onStopBloodPressure: () -> Unit,
    temperature: Double? = null,
    temperatureMeasuring: Boolean = false,
    onToggleTemperature: (() -> Unit)? = null,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ActivityCard(
                stepGoal = stepGoal,
                dailyActivity = dailyActivity,
                activity = activity,
                updatedAt = activityUpdatedAt,
            )
        }

        item {
            SectionCard(title = stringResource(R.string.activity_history)) {
                val history = activityHistory.takeLast(14).reversed()
                if (activityHistory.isNotEmpty()) {
                    val week = activityHistory.takeLast(7).sumOf { it.steps }
                    val month = activityHistory.takeLast(30).sumOf { it.steps }
                    Text(
                        text = stringResource(R.string.period_7_days, week),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.period_30_days, month),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (history.isEmpty()) {
                    Text(
                        text = stringResource(R.string.history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val maxSteps = history.maxOf { it.steps }.coerceAtLeast(1)
                    val today = LocalDate.now().toString()
                    history.forEach { day ->
                        HistoryRow(day = day, maxSteps = maxSteps, isToday = day.date == today)
                    }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.heart_rate)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        if (heartBpm != null) {
                            Text(
                                text = heartBpm.toString(),
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.bpm_short),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                text = "—",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(R.string.heart_measure_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (heartActive) {
                        OutlinedButton(onClick = onStopHeart) {
                            Text(stringResource(R.string.stop))
                        }
                    } else {
                        Button(onClick = onStartHeart, enabled = connected) {
                            Icon(Icons.Filled.Favorite, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.heart_measure))
                        }
                    }
                }
                val recentPulse = pulseHistory.takeLast(4).reversed()
                if (recentPulse.isNotEmpty()) {
                    val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        recentPulse.forEach { entry ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = entry.bpm.toString(),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = timeFormat.format(Date(entry.at)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (onToggleTemperature != null) {
            item {
                SectionCard(title = stringResource(R.string.temperature_title)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = temperature?.let { "%.1f °C".format(it) } ?: "—",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (temperatureMeasuring) {
                            OutlinedButton(onClick = onToggleTemperature, enabled = connected) {
                                Text(stringResource(R.string.stop))
                            }
                        } else {
                            Button(onClick = onToggleTemperature, enabled = connected) {
                                Text(stringResource(R.string.temperature_measure))
                            }
                        }
                    }
                }
            }
        }

        if (heartRateHistory.isNotEmpty()) {
            item {
                SectionCard(title = stringResource(R.string.heart_history)) {
                    heartRateHistory
                        .groupBy { it.date }
                        .toSortedMap()
                        .entries
                        .toList()
                        .takeLast(4)
                        .reversed()
                        .forEach { (date, samples) ->
                            val bpms = samples.map { it.bpm }
                            Text(
                                text = stringResource(
                                    R.string.day_summary,
                                    shortDate(date),
                                    bpms.max(),
                                    bpms.average().toInt(),
                                    bpms.min(),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.sleep_history)) {
                val last = sleepHistory.lastOrNull()
                if (last == null) {
                    Text(
                        text = stringResource(R.string.no_history_yet),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val total = last.lightMinutes + last.deepMinutes + last.awakeMinutes
                    Text(
                        text = shortDate(last.date),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.sleep_total) + ": " + minutesLabel(total),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.sleep_deep) + ": " + minutesLabel(last.deepMinutes) + " · " +
                            stringResource(R.string.sleep_light) + ": " + minutesLabel(last.lightMinutes) + " · " +
                            stringResource(R.string.sleep_awake) + ": " + minutesLabel(last.awakeMinutes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionCard(modifier = Modifier.weight(1f), content = {
                    Text(
                        text = stringResource(R.string.spo2),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val spo2Value = spo2 ?: spo2History.lastOrNull()?.percent
                    Text(
                        text = spo2Value?.let { stringResource(R.string.spo2_result, it) } ?: "—",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (spo2Value != null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (spo2Active) {
                        OutlinedButton(onClick = onStopSpo2, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.stop))
                        }
                    } else {
                        OutlinedButton(onClick = onStartSpo2, enabled = connected, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.measure_spo2_short))
                        }
                    }
                })
                SectionCard(modifier = Modifier.weight(1f), content = {
                    Text(
                        text = stringResource(R.string.blood_pressure),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val bpValue = bloodPressure ?: bloodPressureHistory.lastOrNull()?.let { it.systolic to it.diastolic }
                    Text(
                        text = bpValue?.let { (s, d) -> "$s/$d" } ?: "—",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (bpValue != null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (bpValue != null) {
                        Text(
                            text = stringResource(R.string.mmhg_short),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (bloodPressureActive) {
                        OutlinedButton(onClick = onStopBloodPressure, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.stop))
                        }
                    } else {
                        OutlinedButton(
                            onClick = onStartBloodPressure,
                            enabled = connected,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.measure_bp_short))
                        }
                    }
                })
            }
        }

        if (bloodPressureHistory.isNotEmpty()) {
            item {
                SectionCard(title = stringResource(R.string.pressure_history)) {
                    bloodPressureHistory.takeLast(6).reversed().forEach { entry ->
                        Text(
                            text = stringResource(
                                R.string.bp_day_summary,
                                shortDate(entry.date) + " " + "%02d:%02d".format(entry.timeSeconds / 3600, (entry.timeSeconds / 60) % 60),
                                entry.systolic,
                                entry.diastolic,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        if (spo2History.isNotEmpty()) {
            item {
                SectionCard(title = stringResource(R.string.spo2_history)) {
                    spo2History.takeLast(6).reversed().forEach { entry ->
                        Text(
                            text = stringResource(
                                R.string.spo2_day_summary,
                                shortDate(entry.date) + " " + "%02d:%02d".format(entry.timeSeconds / 3600, (entry.timeSeconds / 60) % 60),
                                entry.percent,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    Icons.Filled.WarningAmber,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.tertiary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.health_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ActivityCard(
    stepGoal: Int,
    dailyActivity: ActivityTotal?,
    activity: ActivityDay?,
    updatedAt: Long?,
) {
    val day = activity
    val hasData = dailyActivity != null || day != null
    val totalSteps = dailyActivity?.steps ?: day?.totalSteps ?: 0
    val totalDistance = dailyActivity?.distanceMeters ?: day?.totalDistanceMeters ?: 0
    val totalCalories = dailyActivity?.calories ?: day?.totalCalories ?: 0L
    val goal = stepGoal.coerceAtLeast(1)
    val progress = (totalSteps.toFloat() / goal).coerceIn(0f, 1f)

    SectionCard(title = stringResource(R.string.activity)) {
        if (!hasData) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.activity_waiting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(178.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.size(168.dp),
                    strokeWidth = 14.dp,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round,
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = totalSteps.toString(),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.steps),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.steps_of_goal, goal),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetricTile(
                    icon = Icons.Filled.Straighten,
                    label = stringResource(R.string.distance),
                    value = "${formatKilometers(totalDistance)} ${stringResource(R.string.kilometers)}",
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    icon = Icons.Filled.LocalFireDepartment,
                    label = stringResource(R.string.calories),
                    value = "${formatKilocalories(totalCalories)} ${stringResource(R.string.kilocalories)}",
                    modifier = Modifier.weight(1f),
                )
            }

            val hours = day?.hours.orEmpty()
            if (hours.any { it.steps > 0 }) {
                Text(
                    text = stringResource(R.string.activity_by_hour),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HourlyChart(day = day!!)
            }
            updatedAt?.let { updated ->
                Text(
                    text = stringResource(
                        R.string.activity_updated,
                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(updated)),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun HourlyChart(day: ActivityDay) {
    val maxSteps = day.hours.maxOf { it.steps }.coerceAtLeast(1)
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            day.hours.forEach { hour ->
                val barHeight = if (hour.steps == 0) 3.dp
                else ((hour.steps.toFloat() / maxSteps) * 84f).dp.coerceAtLeast(5.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(barHeight)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (hour.steps > 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                        ),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("00", "06", "12", "18").forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(day: ActivityHistoryEntry, maxSteps: Int, isToday: Boolean) {
    val rawFraction = (day.steps.toFloat() / maxSteps).coerceIn(0f, 1f)
    val fraction = if (day.steps > 0) rawFraction.coerceAtLeast(0.03f) else 0f
    val dateLabel = if (isToday) {
        stringResource(R.string.today)
    } else {
        day.date.split("-").let { parts ->
            if (parts.size == 3) "${parts[2]}.${parts[1]}" else day.date
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = dateLabel,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(84.dp),
            )
            Text(
                text = "${formatKilometers(day.distanceMeters)} ${stringResource(R.string.kilometers)} · " +
                    "${formatKilocalories(day.calories)} ${stringResource(R.string.kilocalories)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = day.steps.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = if (isToday) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.secondary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
    }
}

private fun shortDate(date: String): String =
    date.split("-").let { parts ->
        if (parts.size == 3) "${parts[2]}.${parts[1]}" else date
    }

private fun minutesLabel(minutes: Int): String = "${minutes / 60}h ${minutes % 60}m"
