package com.openwatch.app.ui

import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openwatch.app.AppSettings
import com.openwatch.app.HryFacePreset
import com.openwatch.app.HryFacePresets
import com.openwatch.app.WfFacePresets
import com.openwatch.app.R
import com.openwatch.app.UserProfile
import com.openwatch.app.WeatherStatus
import com.openwatch.core.WatchLanguages
import com.openwatch.core.WatchSnapshot
import com.openwatch.core.WindowSetting
import com.openwatch.protocol.HryFace
import com.openwatch.protocol.HryFaceLayout
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    snapshot: WatchSnapshot,
    connected: Boolean,
    version: String,
    onAutoConnect: (Boolean) -> Unit,
    onLanguage: (Int) -> Unit,
    on24Hour: (Boolean) -> Unit,
    onUnits: (Boolean) -> Unit,
    onStepGoal: (Int) -> Unit,
    onWaterSchedule: (Boolean, Int, Int, Int, Int, Boolean) -> Unit,
    onSedentarySchedule: (Boolean, Int, Int, Int, Int, Int, Boolean) -> Unit,
    onRaiseWake: (Boolean, Int, Int) -> Unit,
    onSleepMonitoring: (Boolean, Int, Int) -> Unit,
    onDnd: (Boolean, Int, Int) -> Unit,
    onAutoHeart: (Boolean, Boolean, Int, Int, Int) -> Unit,
    onVibration: (Boolean) -> Unit,
    onWearingLeft: (Boolean) -> Unit,
    onPowerSave: (Boolean) -> Unit,
    onProfile: (String, Int, Int, Int, Int) -> Unit,
    weatherStatus: WeatherStatus,
    onSyncWeather: (String) -> Unit,
    onDisconnect: () -> Unit,
    faceUpload: Pair<Int, Int>? = null,
    faceSize: Pair<Int, Int> = 240 to 240,
    onUploadFace: (IntArray, Int, Int, HryFaceLayout) -> Unit = { _, _, _, _ -> },
    onUploadPreset: (HryFacePreset) -> Unit = {},
    onUploadWf: (String) -> Unit = {},
) {
    val context = LocalContext.current
    var faceDraft by remember { mutableStateOf<FaceDraft?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val (width, height) = faceSize
            runCatching { loadImagePixels(context, uri, width, height) }.getOrNull()
                ?.let { faceDraft = FaceDraft(it, width, height) }
        }
    }
    var languageDialog by remember { mutableStateOf(false) }
    var goalText by remember(settings.stepGoal) { mutableStateOf(settings.stepGoal.toString()) }
    var cityText by remember(settings.weatherCity) { mutableStateOf(settings.weatherCity) }
    var waterDialog by remember { mutableStateOf(false) }
    var sedentaryDialog by remember { mutableStateOf(false) }
    var windowDialog by remember { mutableStateOf<String?>(null) }
    var autoHeartDialog by remember { mutableStateOf(false) }

    val watchSettings = snapshot.settings
    val water = snapshot.water
    val sedentary = snapshot.sedentary ?: watchSettings?.sedentary
    val sleep = watchSettings?.sleep
    val raiseWake = watchSettings?.raiseWake
    val dnd = watchSettings?.dnd
    val autoHeart = watchSettings?.autoHeart

    LaunchedEffect(cityText) {
        val city = cityText.trim()
        if (city.isNotBlank() && city != settings.weatherCity) {
            delay(900)
            onSyncWeather(city)
        }
    }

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
                        .clickable(enabled = connected) { languageDialog = true }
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
                    Switch(checked = settings.use24Hour, onCheckedChange = on24Hour, enabled = connected)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.metric_units),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = settings.metricUnits, onCheckedChange = onUnits, enabled = connected)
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
                    Button(
                        onClick = { onStepGoal(goalText.toIntOrNull() ?: 0) },
                        enabled = connected,
                    ) {
                        Text(stringResource(R.string.save))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable(enabled = connected && water != null) { waterDialog = true }
                            .padding(vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.snapshot_water),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = if (water == null) "—"
                            else stringResource(
                                R.string.hours_range,
                                water.startHour,
                                water.endHour,
                            ) + " · " + stringResource(R.string.interval_minutes, water.intervalMinutes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = water?.enabled == true,
                        onCheckedChange = { enabled ->
                            water?.let {
                                onWaterSchedule(
                                    enabled,
                                    it.startHour,
                                    it.endHour,
                                    it.intervalMinutes.coerceAtLeast(15),
                                    it.repeatMask,
                                    it.lunchBreakRaw == 1,
                                )
                            }
                        },
                        enabled = connected && water != null,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable(enabled = connected) { sedentaryDialog = true }
                            .padding(vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.sedentary_reminder),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = if (sedentary == null) "—"
                            else stringResource(
                                R.string.hours_range,
                                sedentary.startHour,
                                sedentary.endHour,
                            ) + " · " + stringResource(R.string.interval_minutes, sedentary.intervalMinutes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = sedentary?.enabled == true,
                        onCheckedChange = { enabled ->
                            sedentary?.let {
                                onSedentarySchedule(
                                    enabled,
                                    it.startHour,
                                    it.endHour,
                                    it.intervalMinutes.coerceIn(30, 120),
                                    it.threshold,
                                    it.repeatMask,
                                    it.lunchBreakRaw == 1,
                                )
                            }
                        },
                        enabled = connected,
                    )
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.face_section)) {
                if (faceUpload != null) {
                    val (sent, total) = faceUpload
                    LinearProgressIndicator(
                        progress = { if (total > 0) sent.toFloat() / total else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.face_loading, sent, total),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        stringResource(R.string.face_presets),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    HryFacePresets.all.chunked(3).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { preset ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(enabled = connected) { onUploadPreset(preset) },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    val label = stringResource(preset.nameRes)
                                    Image(
                                        painter = painterResource(preset.previewRes),
                                        contentDescription = label,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(240f / 298f)
                                            .clip(RoundedCornerShape(10.dp)),
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Text(
                        stringResource(R.string.face_wf_section),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    WfFacePresets.all.chunked(2).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { preset ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(enabled = connected) { onUploadWf(preset.asset) },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    val label = stringResource(preset.nameRes)
                                    Image(
                                        painter = painterResource(preset.previewRes),
                                        contentDescription = label,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(240f / 298f)
                                            .clip(RoundedCornerShape(10.dp)),
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    val (width, height) = faceSize
                    OutlinedButton(
                        onClick = { photoPicker.launch("image/*") },
                        enabled = connected,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.face_pick_photo)) }
                    Text(
                        stringResource(R.string.face_hint, width, height),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.extra_settings)) {
                WindowSettingRow(
                    label = stringResource(R.string.sleep_monitoring),
                    setting = sleep,
                    enabled = connected,
                    onToggle = { on ->
                        val s = sleep
                        onSleepMonitoring(on, s?.startMinutes ?: 1320, s?.endMinutes ?: 480)
                    },
                    onClick = { windowDialog = "sleep" },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                WindowSettingRow(
                    label = stringResource(R.string.raise_to_wake),
                    setting = raiseWake,
                    enabled = connected,
                    onToggle = { on ->
                        val s = raiseWake
                        onRaiseWake(on, s?.startMinutes ?: 480, s?.endMinutes ?: 1320)
                    },
                    onClick = { windowDialog = "raise" },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                WindowSettingRow(
                    label = stringResource(R.string.dnd),
                    setting = dnd,
                    enabled = connected,
                    onToggle = { on ->
                        val s = dnd
                        onDnd(on, s?.startMinutes ?: 1320, s?.endMinutes ?: 480)
                    },
                    onClick = { windowDialog = "dnd" },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = connected) { autoHeartDialog = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.auto_heart),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = if (autoHeart == null) "—" else {
                                val cycle = autoHeart.cycleMinutes ?: 60
                                stringResource(R.string.interval_minutes, cycle) + " · " +
                                    stringResource(
                                        R.string.hours_range,
                                        autoHeart.startMinutes / 60,
                                        autoHeart.endMinutes / 60,
                                    )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = autoHeart?.enabled == true,
                        onCheckedChange = { on ->
                            val s = autoHeart
                            onAutoHeart(
                                on,
                                (s?.heartSleepRaw ?: 0) == 1,
                                s?.cycleMinutes ?: 60,
                                s?.startMinutes ?: 480,
                                s?.endMinutes ?: 1320,
                            )
                        },
                        enabled = connected,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.vibration),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = watchSettings?.vibration ?: true,
                        onCheckedChange = onVibration,
                        enabled = connected,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.wearing_left),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = watchSettings?.wearOnLeft ?: true,
                        onCheckedChange = onWearingLeft,
                        enabled = connected,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.power_save),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = settings.powerSaveEnabled,
                        onCheckedChange = onPowerSave,
                        enabled = connected,
                    )
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.profile)) {
                ProfileEditor(profile = settings.profile, enabled = connected, onSave = onProfile)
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
                    if (weatherStatus.syncing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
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
            }
        }

        item {
            SectionCard(title = stringResource(R.string.about)) {
                Text(
                    text = stringResource(R.string.about_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.app_version, version),
                    style = MaterialTheme.typography.labelSmall,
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
                            if (language.code == settings.languageCode) {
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

    if (waterDialog) {
        ReminderDialog(
            title = stringResource(R.string.snapshot_water),
            enabled = water?.enabled == true,
            startHour = water?.startHour ?: 8,
            endHour = water?.endHour ?: 22,
            intervalMinutes = water?.intervalMinutes ?: 60,
            intervalOptions = (1..12).map { it * 15 },
            daysMask = water?.repeatMask ?: 0x7F,
            lunchBreak = water?.lunchBreakRaw == 1,
            onDismiss = { waterDialog = false },
            onSave = { on, start, end, interval, mask, lunch ->
                waterDialog = false
                onWaterSchedule(on, start, end, interval, mask, lunch)
            },
        )
    }

    if (sedentaryDialog) {
        ReminderDialog(
            title = stringResource(R.string.sedentary_reminder),
            enabled = sedentary?.enabled == true,
            startHour = sedentary?.startHour ?: 8,
            endHour = sedentary?.endHour ?: 22,
            intervalMinutes = sedentary?.intervalMinutes ?: 45,
            intervalOptions = listOf(30, 45, 60, 75, 90, 105, 120),
            daysMask = sedentary?.repeatMask ?: 0x7F,
            lunchBreak = sedentary?.lunchBreakRaw == 1,
            onDismiss = { sedentaryDialog = false },
            onSave = { on, start, end, interval, mask, lunch ->
                sedentaryDialog = false
                onSedentarySchedule(on, start, end, interval, sedentary?.threshold ?: 15, mask, lunch)
            },
        )
    }

    if (windowDialog != null) {
        val key = windowDialog
        val title = when (key) {
            "sleep" -> stringResource(R.string.sleep_monitoring)
            "raise" -> stringResource(R.string.raise_to_wake)
            else -> stringResource(R.string.dnd)
        }
        val initial = when (key) {
            "sleep" -> sleep
            "raise" -> raiseWake
            else -> dnd
        }
        val defaultStart = if (key == "raise") 480 else 1320
        val defaultEnd = if (key == "raise") 1320 else 480
        WindowDialog(
            title = title,
            setting = initial,
            defaultStart = defaultStart,
            defaultEnd = defaultEnd,
            onDismiss = { windowDialog = null },
            onSave = { enabled, start, end ->
                windowDialog = null
                when (key) {
                    "sleep" -> onSleepMonitoring(enabled, start, end)
                    "raise" -> onRaiseWake(enabled, start, end)
                    else -> onDnd(enabled, start, end)
                }
            },
        )
    }

    if (autoHeartDialog) {
        AutoHeartDialog(
            setting = autoHeart,
            onDismiss = { autoHeartDialog = false },
            onSave = { enabled, sleepHeart, cycle, start, end ->
                autoHeartDialog = false
                onAutoHeart(enabled, sleepHeart, cycle, start, end)
            },
        )
    }

    faceDraft?.let { draft ->
        FaceEditorDialog(
            draft = draft,
            onDismiss = { faceDraft = null },
            onUpload = { layout ->
                faceDraft = null
                onUploadFace(draft.pixels, draft.width, draft.height, layout)
            },
        )
    }
}

private class FaceDraft(val pixels: IntArray, val width: Int, val height: Int)

private data class FaceColorOption(@androidx.annotation.StringRes val nameRes: Int, val rgb565: Int)

private val faceColorOptions = listOf(
    FaceColorOption(R.string.face_color_white, 0xFFFF),
    FaceColorOption(R.string.face_color_black, 0x0000),
    FaceColorOption(R.string.face_color_red, 0xF800),
    FaceColorOption(R.string.face_color_orange, 0xFD20),
    FaceColorOption(R.string.face_color_yellow, 0xFFE0),
    FaceColorOption(R.string.face_color_green, 0x07E0),
    FaceColorOption(R.string.face_color_cyan, 0x07FF),
    FaceColorOption(R.string.face_color_blue, 0x001F),
    FaceColorOption(R.string.face_color_pink, 0xF81F),
    FaceColorOption(R.string.face_color_purple, 0x8010),
)

private fun rgb565Color(value: Int): Color = Color(
    red = ((value shr 11) and 0x1F) * 255 / 31,
    green = ((value shr 5) and 0x3F) * 255 / 63,
    blue = (value and 0x1F) * 255 / 31,
)

@Composable
private fun FaceEditorDialog(
    draft: FaceDraft,
    onDismiss: () -> Unit,
    onUpload: (HryFaceLayout) -> Unit,
) {
    val default = remember(draft.width, draft.height) { HryFace.defaultLayout(draft.width, draft.height) }
    var timeX by remember(draft.width, draft.height) { mutableIntStateOf(default.timeX) }
    var timeY by remember(draft.width, draft.height) { mutableIntStateOf(default.timeY) }
    var color by remember(draft.width, draft.height) { mutableIntStateOf(default.color) }
    var aboveTime by remember(draft.width, draft.height) { mutableIntStateOf(default.aboveTime) }
    var belowTime by remember(draft.width, draft.height) { mutableIntStateOf(default.belowTime) }
    val maxX = (draft.width - HryFace.BLOCK_WIDTH).coerceAtLeast(0)
    val maxY = (draft.height - HryFace.BLOCK_HEIGHT).coerceAtLeast(0)
    val layout = HryFaceLayout(timeX, timeY, color, aboveTime, belowTime)
        .clampTo(draft.width, draft.height)
    val previewSteps = stringResource(R.string.face_preview_steps)
    val previewDate = stringResource(R.string.face_preview_date)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.face_editor_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FacePreview(
                    draft = draft,
                    layout = layout,
                    stepsText = previewSteps,
                    dateText = previewDate,
                    modifier = Modifier
                        .width(130.dp)
                        .aspectRatio(draft.width.toFloat() / draft.height.toFloat())
                        .clip(RoundedCornerShape(10.dp)),
                )
                Text(stringResource(R.string.face_block_position), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.face_shift_x, timeX), style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = timeX.toFloat(),
                    onValueChange = { timeX = it.roundToInt().coerceIn(0, maxX) },
                    valueRange = 0f..maxX.coerceAtLeast(1).toFloat(),
                    enabled = maxX > 0,
                )
                Text(stringResource(R.string.face_shift_y, timeY), style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = timeY.toFloat(),
                    onValueChange = { timeY = it.roundToInt().coerceIn(0, maxY) },
                    valueRange = 0f..maxY.coerceAtLeast(1).toFloat(),
                    enabled = maxY > 0,
                )
                Text(stringResource(R.string.face_text_color), style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    faceColorOptions.forEach { option ->
                        val selected = option.rgb565 == color
                        val optionName = stringResource(option.nameRes)
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(rgb565Color(option.rgb565))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape,
                                )
                                .clickable { color = option.rgb565 }
                                .semantics { contentDescription = optionName },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.face_steps_above), modifier = Modifier.weight(1f))
                    Switch(
                        checked = aboveTime != 0,
                        onCheckedChange = { aboveTime = if (it) 4 else 0 },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.face_date_below), modifier = Modifier.weight(1f))
                    Switch(
                        checked = belowTime != 0,
                        onCheckedChange = { belowTime = if (it) 1 else 0 },
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
        confirmButton = {
            Button(onClick = { onUpload(layout) }) { Text(stringResource(R.string.face_upload)) }
        },
    )
}

@Composable
private fun FacePreview(
    draft: FaceDraft,
    layout: HryFaceLayout,
    stepsText: String,
    dateText: String,
    modifier: Modifier,
) {
    val bitmap = remember(draft.pixels) {
        Bitmap.createBitmap(draft.pixels, draft.width, draft.height, Bitmap.Config.ARGB_8888)
    }
    DisposableEffect(bitmap) {
        onDispose { bitmap.recycle() }
    }
    Canvas(modifier = modifier) {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.drawBitmap(bitmap, null, RectF(0f, 0f, size.width, size.height), null)
            val sx = size.width / draft.width
            val sy = size.height / draft.height
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(
                    ((layout.color shr 11) and 0x1F) * 255 / 31,
                    ((layout.color shr 5) and 0x3F) * 255 / 63,
                    (layout.color and 0x1F) * 255 / 31,
                )
                typeface = Typeface.DEFAULT_BOLD
            }
            val x = layout.timeX * sx
            val y = layout.timeY * sy
            if (layout.aboveTime != 0) {
                paint.textSize = 16f * sy
                native.drawText(stepsText, x + 2 * sx, y + 16 * sy, paint)
            }
            paint.textSize = 40f * sy
            native.drawText("08:07", x + 6 * sx, y + 60 * sy, paint)
            if (layout.belowTime != 0) {
                paint.textSize = 18f * sy
                native.drawText(dateText, x + 2 * sx, y + 84 * sy, paint)
            }
        }
    }
}

@Composable
private fun WindowSettingRow(
    label: String,
    setting: WindowSetting?,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = if (setting == null) "—" else stringResource(
                    R.string.hours_range,
                    setting.startMinutes / 60,
                    setting.endMinutes / 60,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = setting?.enabled == true, onCheckedChange = onToggle, enabled = enabled)
    }
}

@Composable
private fun WindowDialog(
    title: String,
    setting: WindowSetting?,
    defaultStart: Int,
    defaultEnd: Int,
    onDismiss: () -> Unit,
    onSave: (Boolean, Int, Int) -> Unit,
) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(setting?.enabled ?: false) }
    var start by remember { mutableIntStateOf(setting?.startMinutes ?: defaultStart) }
    var end by remember { mutableIntStateOf(setting?.endMinutes ?: defaultEnd) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.snapshot_enabled), modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                TimeButton(start) { start = it }
                TimeButton(end) { end = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(enabled, start, end) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun TimeButton(minutes: Int, onChange: (Int) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            TimePickerDialog(
                context,
                { _, h, m -> onChange(h * 60 + m) },
                minutes / 60,
                minutes % 60,
                true,
            ).show()
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("%02d:%02d".format(minutes / 60, minutes % 60))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoHeartDialog(
    setting: WindowSetting?,
    onDismiss: () -> Unit,
    onSave: (Boolean, Boolean, Int, Int, Int) -> Unit,
) {
    var enabled by remember { mutableStateOf(setting?.enabled ?: false) }
    var sleepHeart by remember { mutableStateOf((setting?.heartSleepRaw ?: 0) == 1) }
    var cycle by remember { mutableIntStateOf(setting?.cycleMinutes ?: 60) }
    var start by remember { mutableIntStateOf(setting?.startMinutes ?: 480) }
    var end by remember { mutableIntStateOf(setting?.endMinutes ?: 1320) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.auto_heart)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.snapshot_enabled), modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.auto_heart_sleep), modifier = Modifier.weight(1f))
                    Switch(checked = sleepHeart, onCheckedChange = { sleepHeart = it })
                }
                Text(
                    text = stringResource(R.string.auto_heart_cycle),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(60, 90, 120).forEach { value ->
                        FilterChip(
                            selected = cycle == value,
                            onClick = { cycle = value },
                            label = { Text(stringResource(R.string.interval_minutes, value)) },
                        )
                    }
                }
                TimeButton(start) { start = it }
                TimeButton(end) { end = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(enabled, sleepHeart, cycle, start, end) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderDialog(
    title: String,
    enabled: Boolean,
    startHour: Int,
    endHour: Int,
    intervalMinutes: Int,
    intervalOptions: List<Int>,
    daysMask: Int,
    lunchBreak: Boolean,
    onDismiss: () -> Unit,
    onSave: (Boolean, Int, Int, Int, Int, Boolean) -> Unit,
) {
    var on by remember { mutableStateOf(enabled) }
    var start by remember { mutableIntStateOf(startHour) }
    var end by remember { mutableIntStateOf(endHour) }
    var interval by remember { mutableIntStateOf(intervalMinutes) }
    var mask by remember { mutableIntStateOf(daysMask) }
    var lunch by remember { mutableStateOf(lunchBreak) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.snapshot_enabled), modifier = Modifier.weight(1f))
                    Switch(checked = on, onCheckedChange = { on = it })
                }
                Text(
                    text = stringResource(R.string.water_interval),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    intervalOptions.forEach { value ->
                        FilterChip(
                            selected = interval == value,
                            onClick = { interval = value },
                            label = { Text(stringResource(R.string.interval_minutes, value)) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.water_start), style = MaterialTheme.typography.labelSmall)
                        HourPicker(start) { start = it }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.water_end), style = MaterialTheme.typography.labelSmall)
                        HourPicker(end) { end = it }
                    }
                }
                Text(
                    text = stringResource(R.string.water_repeat),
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.water_lunch), modifier = Modifier.weight(1f))
                    Switch(checked = lunch, onCheckedChange = { lunch = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(on, start, end, interval, mask, lunch) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun HourPicker(hour: Int, onChange: (Int) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            TimePickerDialog(
                context,
                { _, h, _ -> onChange(h) },
                hour,
                0,
                true,
            ).show()
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("%02d:00".format(hour))
    }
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
private fun ProfileEditor(
    profile: UserProfile,
    enabled: Boolean,
    onSave: (String, Int, Int, Int, Int) -> Unit,
) {
    var name by remember(profile) { mutableStateOf(profile.name) }
    var sex by remember(profile) { mutableIntStateOf(profile.sex) }
    var age by remember(profile) { mutableStateOf(profile.age.toString()) }
    var height by remember(profile) { mutableStateOf(profile.heightCm.toString()) }
    var weight by remember(profile) { mutableStateOf(profile.weightKg.toString()) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(32) },
            label = { Text(stringResource(R.string.profile_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = sex == 1,
                onClick = { sex = 1 },
                label = { Text(stringResource(R.string.male)) },
            )
            FilterChip(
                selected = sex == 0,
                onClick = { sex = 0 },
                label = { Text(stringResource(R.string.female)) },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = age,
                onValueChange = { age = it.filter(Char::isDigit).take(3) },
                label = { Text(stringResource(R.string.profile_age)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = height,
                onValueChange = { height = it.filter(Char::isDigit).take(3) },
                label = { Text(stringResource(R.string.profile_height)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = weight,
                onValueChange = { weight = it.filter(Char::isDigit).take(3) },
                label = { Text(stringResource(R.string.profile_weight)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
        Button(
            onClick = {
                onSave(
                    name.trim(),
                    sex,
                    age.toIntOrNull()?.coerceIn(1, 120) ?: profile.age,
                    height.toIntOrNull()?.coerceIn(50, 250) ?: profile.heightCm,
                    weight.toIntOrNull()?.coerceIn(10, 300) ?: profile.weightKg,
                )
            },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.save))
        }
    }
}

/** Центрированный кроп под пропорции экрана часов. */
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
