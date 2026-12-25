package com.openwatch.app.ui

import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import com.openwatch.app.AppSettings
import com.openwatch.app.WeatherStatus
import com.openwatch.core.VbandAlarm
import com.openwatch.core.VbandNotificationSettings
import com.openwatch.core.VbandReminders
import com.openwatch.core.WatchSnapshot
import com.openwatch.protocol.NpDialTransfer

private fun clock(totalMinutes: Int): String = "%02d:%02d".format(totalMinutes / 60, totalMinutes % 60)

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
    onSet24Hour: (Boolean) -> Unit,
    onDisconnectReminder: (Boolean) -> Unit,
    onTempMonitoring: (Boolean, Int) -> Unit,
    onProfile: (Int, Int, Int, Int, Int) -> Unit,
    onSendNotification: (Int, String) -> Unit,
    onSetDialStyle: (Int, Boolean) -> Unit,
    onSyncWeather: (String) -> Unit,
    dialUpload: Pair<Int, Int>? = null,
    onUploadDial: (ByteArray) -> Unit = {},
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
    val dialWidth = vband?.dialInfo?.width?.takeIf { it > 0 } ?: 240
    val dialHeight = vband?.dialInfo?.height?.takeIf { it > 0 } ?: 240
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            runCatching { loadDialRgb565(context, uri, dialWidth, dialHeight) }.getOrNull()?.let(onUploadDial)
        }
    }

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
                Spacer(Modifier.width(1.dp))
                if (dialUpload != null) {
                    val (sent, total) = dialUpload
                    LinearProgressIndicator(
                        progress = { if (total > 0) sent.toFloat() / total else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "Загрузка своего фона: $sent / $total",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    OutlinedButton(
                        onClick = { photoPicker.launch("image/*") },
                        enabled = connected,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Свой фон: выбрать фото") }
                    Text(
                        "Фото обрежется по центру до ${dialWidth}×${dialHeight} и уйдёт на часы (~3 мин, не выключайте экран).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                    Text("24-часовой формат", modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.use24Hour,
                        enabled = connected,
                        onCheckedChange = { onSet24Hour(it) },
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

/** Центрированный кроп под квадрат/пропорции экрана часов и упаковка в RGB565 LE. */
internal fun loadImagePixels(context: Context, uri: Uri, width: Int, height: Int): IntArray {
    val src = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        ?: error("Не удалось открыть картинку")
    return cropScalePixels(src, width, height)
}

/** То же для готового циферблата из ресурсов приложения. */
internal fun loadDrawablePixels(context: Context, resId: Int, width: Int, height: Int): IntArray {
    val src = BitmapFactory.decodeResource(context.resources, resId)
        ?: error("Не удалось открыть картинку")
    return cropScalePixels(src, width, height)
}

private fun cropScalePixels(src: Bitmap, width: Int, height: Int): IntArray {
    val targetRatio = width.toFloat() / height.toFloat()
    val srcRatio = src.width.toFloat() / src.height.toFloat()
    val cropW: Int
    val cropH: Int
    if (srcRatio > targetRatio) {
        cropH = src.height
        cropW = (src.height * targetRatio).toInt().coerceAtLeast(1)
    } else {
        cropW = src.width
        cropH = (src.width / targetRatio).toInt().coerceAtLeast(1)
    }
    val cropped = Bitmap.createBitmap(src, (src.width - cropW) / 2, (src.height - cropH) / 2, cropW, cropH)
    val scaled = Bitmap.createScaledBitmap(cropped, width, height, true)
    val pixels = IntArray(width * height)
    scaled.getPixels(pixels, 0, width, 0, 0, width, height)
    return pixels
}

private fun loadDialRgb565(context: Context, uri: Uri, width: Int, height: Int): ByteArray =
    NpDialTransfer.rgb565Le(loadImagePixels(context, uri, width, height))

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
