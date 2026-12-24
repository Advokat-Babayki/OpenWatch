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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openwatch.app.AppSettings
import com.openwatch.app.WeatherStatus
import com.openwatch.core.BatteryState
import com.openwatch.core.ConnectionState
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.DeviceInfo
import com.openwatch.core.VbandAlarm
import com.openwatch.core.VbandMeasurement
import com.openwatch.core.VbandNotificationSettings
import com.openwatch.core.VbandReminders
import com.openwatch.core.WatchSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun clock(totalMinutes: Int): String = "%02d:%02d".format(totalMinutes / 60, totalMinutes % 60)

private fun recordTime(seconds: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(seconds * 1000))

@Composable
private fun StatCard(title: String, value: String, subtitle: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun VbandConnectionCard(
    state: ConnectionState,
    battery: BatteryState?,
    info: DeviceInfo?,
    onOpenScan: () -> Unit,
    onFind: () -> Unit,
    onReconnect: () -> Unit,
    onRefresh: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = state.deviceName ?: "V Band",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = info?.firmware?.let { "V Band · прошивка $it" } ?: "Nopointer / V Band",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                    )
                }
                StatusBadge(state.status)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.BatteryFull, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    text = battery?.percent?.let { "$it%" } ?: "заряд —",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.weight(1f))
                if (state.status == ConnectionStatus.READY) {
                    TextButton(onClick = onRefresh) { Text("Обновить") }
                }
            }
            state.reason?.takeIf { state.status != ConnectionStatus.READY }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpenScan, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Часы")
                }
                OutlinedButton(onClick = onReconnect, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Подключить")
                }
                OutlinedButton(onClick = onFind, enabled = state.status == ConnectionStatus.READY) {
                    Text("Найти")
                }
            }
        }
    }
}

@Composable
fun VbandHomeScreen(
    state: ConnectionState,
    battery: BatteryState?,
    info: DeviceInfo?,
    snapshot: WatchSnapshot,
    onOpenScan: () -> Unit,
    onFind: () -> Unit,
    onReconnect: () -> Unit,
    onRefresh: () -> Unit,
    onStartMeasurement: (Int, Boolean) -> Unit,
) {
    val vband = snapshot.vband
    val steps = vband?.stepsToday?.steps ?: vband?.stepsDay?.totalSteps ?: snapshot.activity?.totalSteps ?: 0
    val distance = vband?.stepsToday?.distanceMeters ?: vband?.stepsDay?.totalDistanceMeters ?: 0
    val calories = vband?.stepsToday?.calories ?: vband?.stepsDay?.totalCalories ?: 0
    val sleep = vband?.sleepDay
    val measurement = vband?.measurement
    val connected = state.status == ConnectionStatus.READY

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            VbandConnectionCard(state, battery, info, onOpenScan, onFind, onReconnect, onRefresh)
        }
        item {
            SectionCard(title = "Активность за сегодня") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Шаги", steps.toString(), "шагов сегодня", Modifier.weight(1f))
                    StatCard("Км", "%.2f".format(distance / 1000.0), "$calories ккал", Modifier.weight(1f))
                }
                val goal = vband?.profile?.goalSteps ?: 8000
                if (goal > 0) {
                    LinearProgressIndicator(
                        progress = { (steps.toFloat() / goal).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                val stepsDay = vband?.stepsDay
                if (stepsDay?.records?.isNotEmpty() == true) {
                    Text(
                        "По часам: " + stepsDay.records.joinToString(", ") { r -> "${r.hour}:00 — ${r.steps}" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            SectionCard(title = "Сон") {
                if (sleep == null || sleep.records.isEmpty()) {
                    Text(
                        "За сегодня данных сна нет",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("Всего", "${sleep.totalMinutes} мин", "", Modifier.weight(1f))
                        StatCard("Глубокий", "${sleep.deepMinutes} мин", "лёгкий ${sleep.lightMinutes}", Modifier.weight(1f))
                        StatCard("Бодрств.", "${sleep.awakeMinutes} мин", "REM ${sleep.remMinutes}", Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            SectionCard(title = "Пульс, давление, SpO₂") {
                val m = measurement
                if (m == null || (m.heartRate == null && m.bpHigh == null && m.spo2 == null)) {
                    Text(
                        "Нажмите «Измерить», чтобы снять показатели",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("Пульс", m.heartRate?.toString() ?: "—", "уд/мин", Modifier.weight(1f))
                        StatCard("Давление", if (m.bpHigh != null && m.bpLow != null) "${m.bpHigh}/${m.bpLow}" else "—", "мм рт. ст.", Modifier.weight(1f))
                        StatCard("SpO₂", m.spo2?.let { "$it%" } ?: "—", "", Modifier.weight(1f))
                    }
                }
                MeasurementButtons(connected, measurement, onStartMeasurement)
            }
        }
        item {
            SectionCard(title = "Температура") {
                val tempRec = vband?.temperatureDay?.records?.lastOrNull()
                Text(
                    text = tempRec?.let { "%.1f °C".format(it.celsius) } ?: "Нет данных",
                    style = MaterialTheme.typography.titleLarge,
                )
                if (connected) {
                    OutlinedButton(onClick = { onStartMeasurement(5, measurement?.type != 5 || !measurement.running) }) {
                        Text(if (measurement?.type == 5 && measurement.running) "Остановить" else "Измерить температуру")
                    }
                }
            }
        }
        item {
            SectionCard(title = "Быстрые действия") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { onStartMeasurement(0, true) },
                        enabled = connected,
                        modifier = Modifier.weight(1f),
                    ) { Text("Пульс") }
                    Button(
                        onClick = { onStartMeasurement(1, true) },
                        enabled = connected,
                        modifier = Modifier.weight(1f),
                    ) { Text("Давление") }
                    Button(
                        onClick = { onStartMeasurement(2, true) },
                        enabled = connected,
                        modifier = Modifier.weight(1f),
                    ) { Text("SpO₂") }
                }
            }
        }
    }
}

@Composable
private fun MeasurementButtons(
    connected: Boolean,
    measurement: VbandMeasurement?,
    onStartMeasurement: (Int, Boolean) -> Unit,
) {
    val running = measurement?.running == true
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val run: (Int) -> Unit = { type -> onStartMeasurement(type, true) }
        val stop: (Int) -> Unit = { type -> onStartMeasurement(type, false) }
        OutlinedButton(onClick = { if (running) stop(measurement.type ?: 0) else run(0) }, enabled = connected) {
            Text(if (running) "Стоп" else "Пульс")
        }
        OutlinedButton(onClick = { run(1) }, enabled = connected) { Text("Давление") }
        OutlinedButton(onClick = { run(2) }, enabled = connected) { Text("SpO₂") }
        OutlinedButton(onClick = { run(3) }, enabled = connected) { Text("Всё") }
    }
}

@Composable
fun VbandHealthScreen(
    snapshot: WatchSnapshot,
    onStartMeasurement: (Int, Boolean) -> Unit,
) {
    val vband = snapshot.vband
    val measurement = vband?.measurement
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionCard(title = "Измерения") {
                val m = measurement
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Пульс", m?.heartRate?.toString() ?: "—", "уд/мин", Modifier.weight(1f))
                    StatCard("Давление", if (m?.bpHigh != null && m.bpLow != null) "${m.bpHigh}/${m.bpLow}" else "—", "мм рт. ст.", Modifier.weight(1f))
                    StatCard("SpO₂", m?.spo2?.let { "$it%" } ?: "—", "", Modifier.weight(1f))
                }
                if (m?.avgHeartRate != null) {
                    Text(
                        "Средний пульс ${m.avgHeartRate}, макс ${m.maxHeartRate ?: "—"}, мин ${m.minHeartRate ?: "—"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (m?.running == true) {
                    Text("Идёт измерение…", color = MaterialTheme.colorScheme.primary)
                }
                MeasurementButtons(connected = true, measurement = m, onStartMeasurement = onStartMeasurement)
            }
        }
        item {
            SectionCard(title = "История здоровья за сегодня") {
                val records = vband?.healthDay?.records.orEmpty()
                if (records.isEmpty()) {
                    EmptyHint("За сегодня записей нет. Часы сохраняют измерения в течение дня.")
                } else {
                    records.forEach { r ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(recordTime(r.timeRaw), modifier = Modifier.width(60.dp), style = MaterialTheme.typography.labelMedium)
                            Text(
                                buildString {
                                    if (r.heartRate > 0) append("пульс ${r.heartRate}  ")
                                    if (r.bpHigh > 0) append("АД ${r.bpHigh}/${r.bpLow}  ")
                                    if (r.spo2 > 0) append("SpO₂ ${r.spo2}%")
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
        item {
            SectionCard(title = "Шаги по часам") {
                val records = vband?.stepsDay?.records.orEmpty()
                if (records.isEmpty()) {
                    EmptyHint("За сегодня шагов пока нет")
                } else {
                    records.forEach { r ->
                        Row(Modifier.fillMaxWidth()) {
                            Text("${r.hour}:00", modifier = Modifier.width(60.dp), style = MaterialTheme.typography.labelMedium)
                            Text("${r.steps} шагов · ${r.distanceMeters} м · ${r.calories} ккал", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        item {
            SectionCard(title = "Сон за сегодня") {
                val sleep = vband?.sleepDay
                if (sleep == null || sleep.records.isEmpty()) {
                    EmptyHint("Данных сна нет")
                } else {
                    Text(
                        "Всего ${sleep.totalMinutes} мин · глубокий ${sleep.deepMinutes} · лёгкий ${sleep.lightMinutes} · бодрствование ${sleep.awakeMinutes} · REM ${sleep.remMinutes}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    sleep.records.takeLast(20).forEach { rec ->
                        val label = when (rec.type) {
                            1 -> "глубокий"
                            2 -> "лёгкий"
                            3 -> "бодрствование"
                            4 -> "REM"
                            else -> "сон"
                        }
                        Row(Modifier.fillMaxWidth()) {
                            Text(recordTime(rec.timeRaw), modifier = Modifier.width(60.dp), style = MaterialTheme.typography.labelMedium)
                            Text("$label · ${rec.minutes} мин", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        item {
            SectionCard(title = "Температура тела") {
                val records = vband?.temperatureDay?.records.orEmpty()
                if (records.isEmpty()) {
                    EmptyHint("За сегодня измерений температуры нет")
                } else {
                    records.forEach { r ->
                        Row(Modifier.fillMaxWidth()) {
                            Text(recordTime(r.timeRaw), modifier = Modifier.width(60.dp), style = MaterialTheme.typography.labelMedium)
                            Text("%.1f °C".format(r.celsius), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VbandSettingsScreen(
    settings: AppSettings,
    snapshot: WatchSnapshot,
    connected: Boolean,
    weatherStatus: WeatherStatus,
    onWriteNotifications: (VbandNotificationSettings) -> Unit,
    onWriteReminders: (VbandReminders) -> Unit,
    onWriteAlarms: (List<VbandAlarm>) -> Unit,
    onAlarmName: (Int, String) -> Unit,
    onSelectDial: (Int) -> Unit,
    onSetUnits: (Boolean) -> Unit,
    onDisconnectReminder: (Boolean) -> Unit,
    onTempMonitoring: (Boolean, Int) -> Unit,
    onProfile: (Int, Int, Int, Int, Int) -> Unit,
    onSendNotification: (Int, String) -> Unit,
    onSetDialStyle: (Int, Boolean) -> Unit,
    onSyncWeather: (String) -> Unit,
) {
    val vband = snapshot.vband
    val context = LocalContext.current
    val notifications = vband?.notificationSettings
    val reminders = vband?.reminders
    val alarms = remember(vband?.alarms) {
        (0 until 3).map { i -> vband?.alarms?.firstOrNull { it.index == i } ?: VbandAlarm(i, false, 7, 0, 0x7F) }
    }
    var alarmNameEdit by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var cityText by remember(settings.weatherCity) { mutableStateOf(settings.weatherCity) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (notifications != null) {
            item {
                SectionCard(title = "Фильтры уведомлений") {
                    val items = listOf(
                        Triple("Звонок", notifications.call) { s: VbandNotificationSettings -> s.copy(call = !s.call) },
                        Triple("SMS", notifications.sms) { s -> s.copy(sms = !s.sms) },
                        Triple("WeChat", notifications.wechat) { s -> s.copy(wechat = !s.wechat) },
                        Triple("QQ", notifications.qq) { s -> s.copy(qq = !s.qq) },
                        Triple("Facebook", notifications.facebook) { s -> s.copy(facebook = !s.facebook) },
                        Triple("Twitter", notifications.twitter) { s -> s.copy(twitter = !s.twitter) },
                        Triple("WhatsApp", notifications.whatsapp) { s -> s.copy(whatsapp = !s.whatsapp) },
                        Triple("LinkedIn", notifications.linkedin) { s -> s.copy(linkedin = !s.linkedin) },
                        Triple("Skype", notifications.skype) { s -> s.copy(skype = !s.skype) },
                        Triple("LINE", notifications.line) { s -> s.copy(line = !s.line) },
                        Triple("KakaoTalk", notifications.kakao) { s -> s.copy(kakao = !s.kakao) },
                        Triple("Viber", notifications.viber) { s -> s.copy(viber = !s.viber) },
                        Triple("Instagram", notifications.instagram) { s -> s.copy(instagram = !s.instagram) },
                        Triple("Messenger", notifications.messenger) { s -> s.copy(messenger = !s.messenger) },
                        Triple("Другие приложения", notifications.other) { s -> s.copy(other = !s.other) },
                        Triple("Подсветка экрана", notifications.lightScreen) { s -> s.copy(lightScreen = !s.lightScreen) },
                        Triple("Автопульс", notifications.hrMeasureCycle) { s -> s.copy(hrMeasureCycle = !s.hrMeasureCycle) },
                    )
                    items.forEach { (label, checked, toggle) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, modifier = Modifier.weight(1f))
                            Switch(checked = checked, enabled = connected, onCheckedChange = { onWriteNotifications(toggle(notifications)) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Интервал автопульса: ${notifications.heartCycleMinutes} мин", modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = { onWriteNotifications(notifications.copy(heartCycleMinutes = 30)) },
                            enabled = connected && notifications.heartCycleMinutes != 30,
                        ) { Text("30 мин") }
                        TextButton(
                            onClick = { onWriteNotifications(notifications.copy(heartCycleMinutes = 60)) },
                            enabled = connected && notifications.heartCycleMinutes != 60,
                        ) { Text("60 мин") }
                    }
                }
            }
        }
        item {
            SectionCard(title = "Проверка уведомлений") {
                Text(
                    "Тип выбирается по приложению: SMS = 1, Telegram = 16, звонок = 0. Фильтр должен быть включён.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onSendNotification(1, "OpenWatch: тест SMS") }, enabled = connected) { Text("SMS") }
                    OutlinedButton(onClick = { onSendNotification(21, "OpenWatch: Telegram") }, enabled = connected) { Text("Telegram") }
                    OutlinedButton(onClick = { onSendNotification(0, "Тест входящего вызова") }, enabled = connected) { Text("Звонок") }
                    OutlinedButton(onClick = { onSendNotification(3, "OpenWatch: WeChat") }, enabled = connected) { Text("WeChat") }
                }
            }
        }
        item {
            SectionCard(title = "Будильники") {
                alarms.forEach { alarm ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    TimePickerDialog(
                                        context,
                                        { _, h, m ->
                                            val updated = alarms.map { if (it.index == alarm.index) it.copy(hour = h, minute = m, enabled = true) else it }
                                            onWriteAlarms(updated)
                                        },
                                        alarm.hour,
                                        alarm.minute,
                                        true,
                                    ).show()
                                },
                            ) { Text("%02d:%02d".format(alarm.hour, alarm.minute), style = MaterialTheme.typography.titleLarge) }
                            Text(
                                text = vband?.alarmNames?.get(alarm.index)?.ifBlank { null } ?: "Будильник ${alarm.index + 1}",
                                modifier = Modifier.weight(1f).clickable { alarmNameEdit = alarm.index to (vband?.alarmNames?.get(alarm.index) ?: "") },
                            )
                            Switch(
                                checked = alarm.enabled,
                                enabled = connected,
                                onCheckedChange = { enabled ->
                                    val updated = alarms.map { if (it.index == alarm.index) it.copy(enabled = enabled) else it }
                                    onWriteAlarms(updated)
                                },
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEachIndexed { bit, label ->
                                FilterChip(
                                    selected = alarm.daysMask and (1 shl bit) != 0,
                                    onClick = {
                                        val mask = alarm.daysMask xor (1 shl bit)
                                        val updated = alarms.map { if (it.index == alarm.index) it.copy(daysMask = mask and 0x7F, enabled = true) else it }
                                        onWriteAlarms(updated)
                                    },
                                    enabled = connected,
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (reminders != null && connected) {
            item {
                SectionCard(title = "Напоминания") {
                    ReminderBlock(
                        title = "Мало двигаюсь",
                        enabled = reminders.sedentaryEnabled,
                        interval = reminders.sedentaryIntervalMinutes,
                        start = reminders.sedentaryStartMinutes,
                        end = reminders.sedentaryEndMinutes,
                        onToggle = { onWriteReminders(reminders.copy(sedentaryEnabled = it)) },
                        onInterval = { onWriteReminders(reminders.copy(sedentaryIntervalMinutes = it)) },
                        onStart = { onWriteReminders(reminders.copy(sedentaryStartMinutes = it)) },
                        onEnd = { onWriteReminders(reminders.copy(sedentaryEndMinutes = it)) },
                    )
                    ReminderBlock(
                        title = "«Не беспокоить»",
                        enabled = reminders.dndEnabled,
                        interval = null,
                        start = reminders.dndStartMinutes,
                        end = reminders.dndEndMinutes,
                        onToggle = { onWriteReminders(reminders.copy(dndEnabled = it)) },
                        onInterval = {},
                        onStart = { onWriteReminders(reminders.copy(dndStartMinutes = it)) },
                        onEnd = { onWriteReminders(reminders.copy(dndEndMinutes = it)) },
                    )
                    ReminderBlock(
                        title = "Пить воду",
                        enabled = reminders.waterEnabled,
                        interval = reminders.waterIntervalMinutes,
                        start = reminders.waterStartMinutes,
                        end = reminders.waterEndMinutes,
                        onToggle = { onWriteReminders(reminders.copy(waterEnabled = it)) },
                        onInterval = { onWriteReminders(reminders.copy(waterIntervalMinutes = it)) },
                        onStart = { onWriteReminders(reminders.copy(waterStartMinutes = it)) },
                        onEnd = { onWriteReminders(reminders.copy(waterEndMinutes = it)) },
                    )
                }
            }
        }
        item {
            SectionCard(title = "Циферблат") {
                val info = vband?.dialInfo
                val sel = vband?.dialSelection
                if (info != null) {
                    Text(
                        "Экран ${info.width}×${info.height} · цифровых ${info.numberDial} · точечных ${info.pointDial}" +
                            (info.moreDialBinSizeMax?.let { " · доп. ${it} Б" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val total = sel?.total ?: 0
                if (total > 0) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (0 until total).forEach { index ->
                            FilterChip(
                                selected = sel?.current == index,
                                onClick = { onSelectDial(index) },
                                enabled = connected,
                                label = { Text("${index + 1}") },
                            )
                        }
                    }
                    Text(
                        "Выбран: ${(sel?.current ?: 0) + 1} из $total",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    EmptyHint("Данные о циферблатах не получены")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Показывать дату", modifier = Modifier.weight(1f))
                    Switch(checked = (vband?.dialInfo?.imageType ?: 0) == 0, enabled = connected, onCheckedChange = { onSetDialStyle(0, it) })
                }
            }
        }
        item {
            SectionCard(title = "Устройство") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Метрические единицы", modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.metricUnits,
                        enabled = connected,
                        onCheckedChange = { onSetUnits(it) },
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Напоминать о разрыве связи", modifier = Modifier.weight(1f))
                    Switch(
                        checked = vband?.disconnectReminder ?: false,
                        enabled = connected,
                        onCheckedChange = { onDisconnectReminder(it) },
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Периодическая температура", modifier = Modifier.weight(1f))
                    Switch(
                        checked = vband?.temperatureMonitoring ?: false,
                        enabled = connected,
                        onCheckedChange = { onTempMonitoring(it, 30) },
                    )
                }
                InfoRow("Название", vband?.features?.name ?: "—")
                InfoRow("Платформа", vband?.features?.platform?.toString() ?: "—")
                InfoRow("Прошивка", vband?.let { listOfNotNull(it.firmwareVersion, it.firmware).joinToString(" · ").ifBlank { "—" } } ?: "—")
            }
        }
        item {
            SectionCard(title = "Погода") {
                val city = cityText
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = cityText,
                        onValueChange = { cityText = it },
                        label = { Text("Город") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onSyncWeather(city) },
                        enabled = connected && city.isNotBlank() && !weatherStatus.syncing,
                    ) { Text(if (weatherStatus.syncing) "…" else "Sync") }
                }
                weatherStatus.message?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            SectionCard(title = "Профиль и цель") {
                var weight by remember(settings.profile) { mutableStateOf(settings.profile.weightKg.toString()) }
                var height by remember(settings.profile) { mutableStateOf(settings.profile.heightCm.toString()) }
                var age by remember(settings.profile) { mutableStateOf(settings.profile.age.toString()) }
                var goal by remember(settings.stepGoal) { mutableStateOf(settings.stepGoal.toString()) }
                var male by remember(settings.profile) { mutableStateOf(settings.profile.sex == 1) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(weight, { weight = it.filter(Char::isDigit) }, label = { Text("Вес, кг") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(height, { height = it.filter(Char::isDigit) }, label = { Text("Рост") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(age, { age = it.filter(Char::isDigit) }, label = { Text("Возраст") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(goal, { goal = it.filter(Char::isDigit) }, label = { Text("Шагов в день") }, modifier = Modifier.weight(1.4f), singleLine = true)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Пол: ${if (male) "мужской" else "женский"}", modifier = Modifier.weight(1f))
                    Switch(checked = male, onCheckedChange = { male = it })
                }
                Button(
                    onClick = {
                        onProfile(
                            if (male) 1 else 0,
                            age.toIntOrNull() ?: 24,
                            height.toIntOrNull() ?: 175,
                            weight.toIntOrNull() ?: 60,
                            goal.toIntOrNull() ?: 8000,
                        )
                    },
                    enabled = connected,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Сохранить профиль") }
            }
        }
    }
    if (alarmNameEdit != null) {
        val (index, initial) = alarmNameEdit!!
        var name by remember(index) { mutableStateOf(initial) }
        AlertDialog(
            onDismissRequest = { alarmNameEdit = null },
            title = { Text("Имя будильника ${index + 1}") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    onAlarmName(index, name.take(18))
                    alarmNameEdit = null
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { alarmNameEdit = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun ReminderBlock(
    title: String,
    enabled: Boolean,
    interval: Int?,
    start: Int,
    end: Int,
    onToggle: (Boolean) -> Unit,
    onInterval: (Int) -> Unit,
    onStart: (Int) -> Unit,
    onEnd: (Int) -> Unit,
) {
    val context = LocalContext.current
    fun pick(current: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(
            context,
            { _, h, m -> onPicked(h * 60 + m) },
            current / 60,
            current % 60,
            true,
        ).show()
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Switch(checked = enabled, onCheckedChange = onToggle)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { pick(start, onStart) }) { Text(clock(start)) }
            Text("—")
            TextButton(onClick = { pick(end, onEnd) }) { Text(clock(end)) }
            if (interval != null) {
                TextButton(onClick = { onInterval(if (interval >= 120) 15 else interval + 15) }) {
                    Text("каждые $interval мин")
                }
            }
        }
    }
}
