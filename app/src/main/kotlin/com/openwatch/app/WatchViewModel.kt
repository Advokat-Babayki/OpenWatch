package com.openwatch.app

import android.app.Application
import android.content.Intent
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openwatch.core.ActivityTotal
import com.openwatch.core.AlarmWrite
import com.openwatch.core.BloodPressureSample
import com.openwatch.core.CommandOutcome
import com.openwatch.core.Contact
import com.openwatch.core.HeartRateSample
import com.openwatch.core.SleepSummary
import com.openwatch.core.DailyWeather
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.NotificationApp
import com.openwatch.core.PrivacyMask
import com.openwatch.core.ScannedWatch
import com.openwatch.core.WatchAlarm
import com.openwatch.core.WatchEvent
import com.openwatch.core.WatchLanguages
import com.openwatch.core.WatchKind
import com.openwatch.core.VbandAlarm
import com.openwatch.core.VbandNotificationSettings
import com.openwatch.core.VbandReminders
import com.openwatch.core.VbandSnapshot
import com.openwatch.protocol.Hry
import com.openwatch.protocol.HryFaceLayout
import com.openwatch.protocol.HryParsers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

class WatchViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as OpenWatchApplication).container
    private val watch = container.watch
    private val appSettings = container.settings

    val state = watch.state
    val watchKind: StateFlow<WatchKind> = watch.kind
    val battery = watch.battery
    val info = watch.info
    val features = watch.features
    val faces = watch.faces
    val snapshot = watch.snapshot
    val gatt = watch.gatt
    val mtu = watch.mtu
    val lastSyncAt = watch.lastSyncAt
    val logs = container.logs
    val settings = appSettings.settings
    private val _installedApps = MutableStateFlow<Map<String, String>>(emptyMap())
    val apps = combine(_installedApps, NotificationInsights.apps) { installed, seen -> installed + seen }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val weatherStatus = container.weather.status
    val lastNotification = NotificationInsights.lastSent

    private val _scanResults = MutableStateFlow<List<ScannedWatch>>(emptyList())
    val scanResults: StateFlow<List<ScannedWatch>> = _scanResults.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _lastHeartRateRaw = MutableStateFlow<String?>(null)
    val lastHeartRateRaw: StateFlow<String?> = _lastHeartRateRaw.asStateFlow()

    private val _heartRateActive = MutableStateFlow(false)
    val heartRateActive: StateFlow<Boolean> = _heartRateActive.asStateFlow()

    private val _heartRateBpm = MutableStateFlow<Int?>(null)
    val heartRateBpm: StateFlow<Int?> = _heartRateBpm.asStateFlow()

    private val _spo2 = MutableStateFlow<Int?>(null)
    val spo2: StateFlow<Int?> = _spo2.asStateFlow()

    private val _spo2Active = MutableStateFlow(false)
    val spo2Active: StateFlow<Boolean> = _spo2Active.asStateFlow()

    private val _bloodPressure = MutableStateFlow<Pair<Int, Int>?>(null)
    val bloodPressure: StateFlow<Pair<Int, Int>?> = _bloodPressure.asStateFlow()

    private val _bloodPressureActive = MutableStateFlow(false)
    val bloodPressureActive: StateFlow<Boolean> = _bloodPressureActive.asStateFlow()

    private val _dailyActivity = MutableStateFlow<ActivityTotal?>(null)
    val dailyActivity: StateFlow<ActivityTotal?> = _dailyActivity.asStateFlow()

    private val _lastActivityRaw = MutableStateFlow<String?>(null)
    val lastActivityRaw: StateFlow<String?> = _lastActivityRaw.asStateFlow()

    private val _refreshingSnapshot = MutableStateFlow(false)
    val refreshingSnapshot: StateFlow<Boolean> = _refreshingSnapshot.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()


    private var scanJob: Job? = null
    private var heartJob: Job? = null
    private var spo2Job: Job? = null
    private var bpJob: Job? = null
    private var ringtone: Ringtone? = null
    private var lastActivityRecord: String? = null
    private var lastVbandSleepRecord: String? = null
    private var lastVbandHealthRecord: String? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _installedApps.value = loadInstalledApps()
        }
        viewModelScope.launch {
            watch.events.collect { event ->
                when (event) {
                    is WatchEvent.HeartRateRaw -> {
                        _lastHeartRateRaw.value = event.hex
                        val parsed = runCatching { HryParsers.heartRate(Hry.parseHex(event.hex)) }.getOrNull()
                        FileLog.append("EVENT heart rate ${parsed?.samples?.lastOrNull()?.bpm} raw=${event.hex.take(120)}")
                        parsed?.let { history ->
                            val date = "%04d-%02d-%02d".format(history.year, history.month, history.day)
                            viewModelScope.launch { appSettings.recordHeartRate(date, history.samples) }
                            history.samples.lastOrNull()?.bpm?.let { bpm ->
                                _heartRateBpm.value = bpm
                                viewModelScope.launch { appSettings.recordPulse(bpm) }
                            }
                        }
                    }
                    is WatchEvent.Spo2Raw -> {
                        val parsed = runCatching { HryParsers.spo2(Hry.parseHex(event.hex)) }.getOrNull()
                        FileLog.append("EVENT spo2 ${parsed?.percent} raw=${event.hex.take(120)}")
                        parsed?.let {
                            _spo2.value = it.percent
                            val date = "%04d-%02d-%02d".format(it.year, it.month, it.day)
                            viewModelScope.launch { appSettings.recordSpo2(date, it.timeSeconds, it.percent) }
                        }
                    }
                    is WatchEvent.BloodPressureRaw -> {
                        val history = runCatching { HryParsers.bloodPressureHistory(Hry.parseHex(event.hex)) }.getOrNull()
                        val parsed = runCatching { HryParsers.bloodPressure(Hry.parseHex(event.hex)) }.getOrNull()
                        FileLog.append("EVENT bp ${parsed?.systolic}/${parsed?.diastolic} raw=${event.hex.take(120)}")
                        parsed?.let { _bloodPressure.value = it.systolic to it.diastolic }
                        history?.let {
                            val date = "%04d-%02d-%02d".format(it.year, it.month, it.day)
                            viewModelScope.launch { appSettings.recordBloodPressure(date, it.samples) }
                        }
                    }
                    is WatchEvent.SleepSummaryData -> {
                        FileLog.append("EVENT sleep ${event.summary.lightMinutes}/${event.summary.deepMinutes}/${event.summary.awakeMinutes}")
                        viewModelScope.launch { appSettings.recordSleep(event.summary) }
                    }
                    is WatchEvent.CameraOpen -> CameraActivity.start(getApplication())
                    is WatchEvent.CameraCapture -> sendCameraBroadcast(CameraActivity.ACTION_CAPTURE)
                    is WatchEvent.CameraClose -> sendCameraBroadcast(CameraActivity.ACTION_CLOSE)
                    is WatchEvent.ActivityDayData -> {
                        viewModelScope.launch { appSettings.recordActivity(event.day) }
                    }
                    is WatchEvent.DailyActivityData -> {
                        _dailyActivity.value = event.total
                        val today = java.time.LocalDate.now()
                        val date = "%04d-%02d-%02d".format(today.year, today.monthValue, today.dayOfMonth)
                        viewModelScope.launch {
                            appSettings.recordActivity(
                                date,
                                event.total.steps,
                                event.total.distanceMeters,
                                event.total.calories,
                            )
                        }
                    }
                    is WatchEvent.ActivityBlock -> _lastActivityRaw.value = event.hex
                    WatchEvent.FindPhone -> ringPhone()
                    WatchEvent.MediaNext -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                    WatchEvent.MediaPrevious -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    WatchEvent.MediaPlayPause -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    else -> Unit
                }
            }
        }
        viewModelScope.launch {
            watch.state.collect { current ->
                if (current.status in setOf(
                        ConnectionStatus.DISCONNECTED,
                        ConnectionStatus.PERMISSION_REQUIRED,
                    )
                ) {
                    WatchService.stop(getApplication<Application>())
                }
            }
        }
        viewModelScope.launch {
            val saved = appSettings.awaitSettings()
            watch.select(saved.watchKind)
            if (saved.autoConnect && saved.lastAddress != null) {
                runCatching { WatchService.start(getApplication<Application>()) }
                runCatching { watch.connect(saved.lastAddress, saved.lastName) }
            }
        }
        viewModelScope.launch {
            watch.snapshot.collect { snapshot ->
                snapshot.activity?.let { day ->
                    val key = "${day.year}-${day.month}-${day.day}:${day.totalSteps}:${day.totalDistanceMeters}:${day.totalCalories}"
                    if (key != lastActivityRecord) {
                        lastActivityRecord = key
                        appSettings.recordActivity(day)
                    }
                }
                snapshot.vband?.let { vband ->
                    syncVbandHistory(vband)
                }
                val parsed = snapshot.settings ?: return@collect
                val current = appSettings.settings.value
                parsed.stepGoal?.takeIf { it != current.stepGoal }?.let { appSettings.setStepGoal(it) }
                parsed.languageCode?.takeIf { it != current.languageCode }?.let { appSettings.setLanguage(it) }
                parsed.hour24?.takeIf { it != current.use24Hour }?.let { appSettings.set24Hour(it) }
                parsed.metricUnits?.takeIf { it != current.metricUnits }?.let { appSettings.setMetricUnits(it) }
            }
        }
        if (watch.state.value.status == ConnectionStatus.READY) {
            viewModelScope.launch { runCatching { watch.refreshSnapshot() } }
        }
    }

    fun startScan() {
        scanJob?.cancel()
        _scanResults.value = emptyList()
        _scanning.value = true
        scanJob = viewModelScope.launch {
            try {
                container.scanner.scan(12_000).collect { found ->
                    _scanResults.update { list ->
                        (list.filterNot { it.address == found.address } + found).sortedByDescending { it.rssi }
                    }
                }
            } catch (error: Exception) {
                _messages.emit(getApplication<Application>().getString(R.string.msg_scan_failed, error.message ?: ""))
            } finally {
                _scanning.value = false
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _scanning.value = false
    }

    fun connect(found: ScannedWatch) {
        viewModelScope.launch {
            watch.select(found.kind)
            appSettings.setWatchKind(found.kind)
            appSettings.setLastDevice(found.address, found.name)
            runCatching { WatchService.start(getApplication<Application>()) }
            runCatching { watch.connect(found.address, found.name) }
        }
    }

    fun reconnect() {
        viewModelScope.launch {
            runCatching { WatchService.start(getApplication<Application>()) }
            runCatching { watch.reconnect() }
        }
    }

    fun disconnect() {
        watch.disconnect()
        WatchService.stop(getApplication<Application>())
    }

    fun syncTime() = launchAction(getApplication<Application>().getString(R.string.msg_sync_done)) {
        watch.syncTime()
    }

    fun findWatch() = launchAction(getApplication<Application>().getString(R.string.msg_find_sent)) {
        watch.findWatch()
    }

    fun testNotification() = launchAction(getApplication<Application>().getString(R.string.msg_notification_sent)) {
        // Type 1 is SMS in the HryFine table and was visually confirmed.
        watch.pushNotification(
            NotificationApp.SMS.id,
            getApplication<Application>().getString(R.string.test_notification_text),
        )
    }

    fun testNotificationType(type: Int) {
        val text = "OpenWatch type $type"
        viewModelScope.launch {
            val outcome = runCatching { watch.pushNotification(type, text) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            val phase = when (outcome) {
                is CommandOutcome.Data -> "ACK + data"
                is CommandOutcome.Acked -> "ACK"
                CommandOutcome.Timeout -> "timeout"
                CommandOutcome.NotConnected -> "not connected"
                is CommandOutcome.Failed -> "failed: ${outcome.message}"
            }
            NotificationInsights.noteResult("com.openwatch.app.test", type, text, phase)
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.msg_notification_sent)))
        }
    }

    fun refreshAllData() {
        if (_refreshingSnapshot.value) return
        viewModelScope.launch {
            _refreshingSnapshot.value = true
            try {
                val results = watch.refreshSnapshot()
                watch.snapshot.value.settings?.let { parsed ->
                    parsed.stepGoal?.let { appSettings.setStepGoal(it) }
                    parsed.languageCode?.let { appSettings.setLanguage(it) }
                    parsed.hour24?.let { appSettings.set24Hour(it) }
                }
                val data = results.count { it.outcome is CommandOutcome.Data }
                _messages.emit(
                    getApplication<Application>().getString(R.string.msg_snapshot_done, data, results.size),
                )
            } catch (error: Exception) {
                _messages.emit(describe(CommandOutcome.Failed(error.message ?: "error"), ""))
            } finally {
                _refreshingSnapshot.value = false
            }
        }
    }

    fun requestActivity() {
        viewModelScope.launch {
            val outcome = runCatching { watch.requestActivity() }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            if (outcome is CommandOutcome.Data && outcome.payload.size >= 194) {
                _lastActivityRaw.value = outcome.payload.joinToString(" ") { "%02X".format(it) }
                _messages.emit(
                    getApplication<Application>().getString(R.string.msg_activity_received, outcome.payload.size),
                )
            } else if (outcome.isSuccess) {
                _messages.emit(getApplication<Application>().getString(R.string.msg_activity_requested))
            } else {
                _messages.emit(describe(outcome, ""))
            }
        }
    }

    fun startHeartRate() {
        _lastHeartRateRaw.value = null
        _heartRateBpm.value = null
        _heartRateActive.value = true
        launchAction(getApplication<Application>().getString(R.string.msg_heart_started)) {
            watch.setHeartRateSensor(true)
        }
        heartJob?.cancel()
        heartJob = viewModelScope.launch {
            delay(30_000)
            _heartRateActive.value = false
            runCatching { watch.setHeartRateSensor(false) }
        }
    }

    fun stopHeartRate() {
        heartJob?.cancel()
        heartJob = null
        _heartRateActive.value = false
        launchAction(getApplication<Application>().getString(R.string.msg_heart_stopped)) {
            watch.setHeartRateSensor(false)
        }
    }

    fun startSpo2() {
        _spo2Active.value = true
        launchAction(getApplication<Application>().getString(R.string.msg_spo2_started)) {
            watch.startSpo2(true)
        }
        spo2Job?.cancel()
        spo2Job = viewModelScope.launch {
            delay(30_000)
            _spo2Active.value = false
            runCatching { watch.startSpo2(false) }
        }
    }

    fun stopSpo2() {
        spo2Job?.cancel()
        spo2Job = null
        _spo2Active.value = false
        launchAction(getApplication<Application>().getString(R.string.msg_spo2_stopped)) {
            watch.startSpo2(false)
        }
    }

    fun startBloodPressure() {
        _bloodPressureActive.value = true
        launchAction(getApplication<Application>().getString(R.string.msg_bp_started)) {
            watch.startBloodPressure(true)
        }
        bpJob?.cancel()
        bpJob = viewModelScope.launch {
            delay(30_000)
            _bloodPressureActive.value = false
            runCatching { watch.startBloodPressure(false) }
        }
    }

    fun stopBloodPressure() {
        bpJob?.cancel()
        bpJob = null
        _bloodPressureActive.value = false
        launchAction(getApplication<Application>().getString(R.string.msg_bp_stopped)) {
            watch.startBloodPressure(false)
        }
    }

    fun applyLanguage(code: Int) {
        viewModelScope.launch {
            val outcome = runCatching { watch.setLanguage(code) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            if (outcome.isSuccess) appSettings.setLanguage(code)
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.language_saved)))
        }
    }

    fun apply24Hour(enabled: Boolean) {
        viewModelScope.launch {
            val outcome = runCatching { watch.set24Hour(enabled) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            if (outcome.isSuccess) appSettings.set24Hour(enabled)
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.hour_saved)))
        }
    }

    fun applyUnits(metric: Boolean) {
        viewModelScope.launch {
            val outcome = runCatching { watch.setUnits(metric) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            if (outcome.isSuccess) appSettings.setMetricUnits(metric)
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.units_saved)))
        }
    }

    fun applyStepGoal(goal: Int) {
        if (goal !in 100..100_000) {
            viewModelScope.launch {
                _messages.emit(getApplication<Application>().getString(R.string.msg_goal_invalid))
            }
            return
        }
        viewModelScope.launch {
            val outcome = runCatching { watch.setStepGoal(goal) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            if (outcome.isSuccess) appSettings.setStepGoal(goal)
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.goal_saved)))
        }
    }

    fun setWaterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val water = watch.snapshot.value.water
            val outcome = runCatching {
                watch.setWaterReminder(
                    enabled = enabled,
                    startHour = water?.startHour ?: 8,
                    endHour = water?.endHour ?: 22,
                    intervalMinutes = water?.intervalMinutes ?: 60,
                    daysMask = water?.repeatMask ?: 0x7F,
                    lunchBreak = water?.lunchBreakRaw == 1,
                )
            }.getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.msg_water_saved)))
        }
    }

    fun setSedentaryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val sedentary = watch.snapshot.value.sedentary ?: watch.snapshot.value.settings?.sedentary
            val outcome = runCatching {
                watch.setSedentary(
                    startHour = sedentary?.startHour ?: 8,
                    endHour = sedentary?.endHour ?: 22,
                    intervalMinutes = sedentary?.intervalMinutes ?: 45,
                    threshold = sedentary?.threshold ?: 15,
                    daysMask = sedentary?.repeatMask ?: 0x7F,
                    enabled = enabled,
                    lunchBreak = sedentary?.lunchBreakRaw == 1,
                )
            }.getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.msg_sedentary_saved)))
        }
    }

    fun addAlarm(hour: Int, minute: Int, daysMask: Int) {
        val current = watch.snapshot.value.alarms?.alarms.orEmpty()
        val maxAlarms = if (watchKind.value == WatchKind.VBAND) 3 else 5
        if (current.size >= maxAlarms) {
            viewModelScope.launch {
                _messages.emit(getApplication<Application>().getString(R.string.msg_alarms_max))
            }
            return
        }
        val today = LocalDate.now()
        val used = current.map { it.serialId }.toSet()
        val id = (0..4).firstOrNull { it !in used } ?: 0
        persistAlarms(
            current.map { it.toWrite() } + AlarmWrite(
                year = today.year,
                month = today.monthValue,
                day = today.dayOfMonth,
                hour = hour,
                minute = minute,
                id = id,
                daysMask = daysMask and 0x7F,
            ),
        )
    }

    fun updateAlarm(index: Int, hour: Int, minute: Int, daysMask: Int) {
        val current = watch.snapshot.value.alarms?.alarms.orEmpty()
        if (index !in current.indices) return
        persistAlarms(
            current.mapIndexed { i, alarm ->
                if (i == index) {
                    alarm.toWrite().copy(hour = hour, minute = minute, daysMask = daysMask and 0x7F)
                } else {
                    alarm.toWrite()
                }
            },
        )
    }

    fun deleteAlarm(index: Int) {
        val current = watch.snapshot.value.alarms?.alarms.orEmpty()
        if (index !in current.indices) return
        persistAlarms(current.filterIndexed { i, _ -> i != index }.map { it.toWrite() })
    }

    private fun persistAlarms(alarms: List<AlarmWrite>) {
        viewModelScope.launch {
            val outcome = runCatching { watch.writeAlarms(alarms) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.msg_alarms_saved)))
        }
    }

    private fun WatchAlarm.toWrite() = AlarmWrite(
        year = year,
        month = month,
        day = day,
        hour = hour,
        minute = minute,
        id = serialId,
        daysMask = repeatMask,
    )

    fun setRaiseWake(enabled: Boolean, startMinutes: Int, endMinutes: Int) {
        launchAction(getApplication<Application>().getString(R.string.msg_raise_saved)) {
            watch.setRaiseWake(enabled, startMinutes, endMinutes)
        }
    }

    fun setSleepMonitoring(enabled: Boolean, startMinutes: Int, endMinutes: Int) {
        launchAction(getApplication<Application>().getString(R.string.msg_sleep_saved)) {
            watch.setSleepMonitoring(enabled, startMinutes, endMinutes)
        }
    }

    fun setDnd(enabled: Boolean, startMinutes: Int, endMinutes: Int) {
        launchAction(getApplication<Application>().getString(R.string.msg_dnd_saved)) {
            watch.setDnd(enabled, startMinutes, endMinutes)
        }
    }

    fun setAutoHeart(
        enabled: Boolean,
        sleepHeart: Boolean,
        cycleMinutes: Int,
        startMinutes: Int,
        endMinutes: Int,
    ) {
        launchAction(getApplication<Application>().getString(R.string.msg_auto_heart_saved)) {
            watch.setAutoHeart(enabled, sleepHeart, cycleMinutes, startMinutes, endMinutes)
        }
    }

    fun setVibration(enabled: Boolean) {
        launchAction(getApplication<Application>().getString(R.string.msg_vibration_saved)) {
            watch.setVibration(enabled)
        }
    }

    fun setWearingLeft(left: Boolean) {
        launchAction(getApplication<Application>().getString(R.string.msg_wearing_saved)) {
            watch.setWearingLeft(left)
        }
    }

    fun setPowerSave(enabled: Boolean) {
        viewModelScope.launch {
            val outcome = runCatching { watch.setPowerSave(enabled) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            if (outcome.isSuccess) appSettings.setPowerSave(enabled)
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.msg_power_save_saved)))
        }
    }

    fun applyProfile(name: String, sex: Int, age: Int, heightCm: Int, weightKg: Int) {
        viewModelScope.launch {
            val trimmed = name.trim()
            val profileOutcome = runCatching { watch.setProfile(sex, age, heightCm, weightKg) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            var nameOutcome: CommandOutcome = CommandOutcome.Acked(0, 0)
            if (trimmed.isNotEmpty() && profileOutcome.isSuccess) {
                nameOutcome = runCatching { watch.setUserName(trimmed) }
                    .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            }
            if (profileOutcome.isSuccess) {
                appSettings.setProfile(
                    appSettings.settings.value.profile.copy(
                        name = if (trimmed.isNotEmpty()) trimmed else appSettings.settings.value.profile.name,
                        sex = sex,
                        age = age,
                        heightCm = heightCm,
                        weightKg = weightKg,
                    ),
                )
            }
            val outcome = if (profileOutcome.isSuccess) nameOutcome else profileOutcome
            _messages.emit(
                describe(outcome, getApplication<Application>().getString(R.string.msg_profile_saved)),
            )
        }
    }

    fun setWaterSchedule(
        enabled: Boolean,
        startHour: Int,
        endHour: Int,
        intervalMinutes: Int,
        daysMask: Int,
        lunchBreak: Boolean,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                watch.setWaterReminder(
                    enabled = enabled,
                    startHour = startHour,
                    endHour = endHour,
                    intervalMinutes = intervalMinutes,
                    daysMask = daysMask,
                    lunchBreak = lunchBreak,
                )
            }.getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.msg_water_saved)))
        }
    }

    fun setSedentarySchedule(
        enabled: Boolean,
        startHour: Int,
        endHour: Int,
        intervalMinutes: Int,
        threshold: Int,
        daysMask: Int,
        lunchBreak: Boolean,
    ) {
        viewModelScope.launch {
            val outcome = runCatching {
                watch.setSedentary(
                    startHour = startHour,
                    endHour = endHour,
                    intervalMinutes = intervalMinutes,
                    threshold = threshold,
                    daysMask = daysMask,
                    enabled = enabled,
                    lunchBreak = lunchBreak,
                )
            }.getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.msg_sedentary_saved)))
        }
    }

    fun openCamera() {
        CameraActivity.start(getApplication())
        launchAction(getApplication<Application>().getString(R.string.camera_title)) {
            watch.setCameraMode(true)
        }
    }

    private fun sendCameraBroadcast(action: String) {
        getApplication<Application>().sendBroadcast(
            Intent(action).setPackage(getApplication<Application>().packageName),
        )
    }

    fun addContact(name: String, number: String) {
        val trimmedName = name.trim()
        val trimmedNumber = number.trim()
        val app = getApplication<Application>()
        when {
            trimmedName.isEmpty() || trimmedNumber.isEmpty() -> {
                viewModelScope.launch { _messages.emit(app.getString(R.string.contact_invalid)) }
                return
            }
            appSettings.settings.value.contacts.size >= 50 -> {
                viewModelScope.launch { _messages.emit(app.getString(R.string.contact_max)) }
                return
            }
            trimmedName.toByteArray(Charsets.UTF_8).size > 30 -> {
                viewModelScope.launch { _messages.emit(app.getString(R.string.contact_name_too_long)) }
                return
            }
            trimmedNumber.length > 20 -> {
                viewModelScope.launch { _messages.emit(app.getString(R.string.contact_number_too_long)) }
                return
            }
        }
        viewModelScope.launch {
            appSettings.setContacts(appSettings.settings.value.contacts + Contact(trimmedName, trimmedNumber))
            _messages.emit(app.getString(R.string.contacts_saved))
        }
    }

    fun deleteContact(index: Int) {
        viewModelScope.launch {
            val current = appSettings.settings.value.contacts
            if (index in current.indices) {
                appSettings.setContacts(current.filterIndexed { i, _ -> i != index })
            }
        }
    }

    fun syncContacts() {
        viewModelScope.launch {
            val contacts = appSettings.settings.value.contacts
            val outcome = runCatching { watch.syncContacts(contacts) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.contacts_synced)))
        }
    }

    fun setSos(contact: Contact) {
        launchAction(getApplication<Application>().getString(R.string.sos_set)) {
            watch.setSos(contact.name, contact.number)
        }
    }

    fun setAutoConnect(enabled: Boolean) {
        viewModelScope.launch { appSettings.setAutoConnect(enabled) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { appSettings.setNotificationsEnabled(enabled) }
    }

    fun setNoDuplicateNotifications(enabled: Boolean) {
        viewModelScope.launch { appSettings.setNoDuplicateNotifications(enabled) }
    }

    private fun loadInstalledApps(): Map<String, String> {
        val application = getApplication<Application>()
        val pm = application.packageManager
        return pm.getInstalledApplications(0)
            .asSequence()
            .filter { it.packageName != application.packageName }
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }
            .toMap()
    }

    fun setPackageEnabled(packageName: String, enabled: Boolean) {
        viewModelScope.launch { appSettings.setPackageEnabled(packageName, enabled) }
    }

    fun setWeatherCity(city: String) = container.weather.saveCity(city)

    fun syncWeather(city: String) = container.weather.syncNow(city)

    fun clearLogs() {
        container.clearLogs()
    }

    fun readDeviceData() {
        viewModelScope.launch {
            val results = listOf(
                watch.readFeatures(),
                watch.readDeviceInfo(),
                watch.readWatchFaces(),
            )
            val ok = results.count { it is CommandOutcome.Data }
            _messages.emit(
                getApplication<Application>().getString(R.string.msg_data_read, ok, results.size),
            )
        }
    }

    fun buildExportText(): String {
        val current = state.value
        val device = info.value
        val featureBlock = features.value
        val app = getApplication<Application>()
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return buildString {
            appendLine("OpenWatch ${BuildConfig.VERSION_NAME} diagnostics")
            appendLine("Generated: ${formatter.format(Date())}")
            appendLine("Connection: ${current.status} ${current.reason ?: ""}")
            appendLine("Device: ${device?.name ?: current.deviceName ?: "unknown"}")
            appendLine("Address: ${maskAddress(current.address ?: device?.address)}")
            appendLine("Firmware: ${device?.firmware ?: "unknown"}")
            appendLine("Project: ${device?.project ?: "unknown"}")
            appendLine("Hardware: ${device?.hardware ?: "unknown"}")
            appendLine("Serial: ${PrivacyMask.serial(device?.serial)}")
            appendLine("Battery: ${battery.value?.percent ?: "unknown"}")
            appendLine("MTU: ${watch.mtu.value ?: "unknown"}")
            appendLine("Features: ${featureBlock?.enabled?.joinToString(",") ?: "unknown"}")
            appendLine("Features raw: ${featureBlock?.rawHex ?: "unknown"}")
            appendLine("Faces: ${faces.value?.count ?: "unknown"}")
            appendLine("Notifications enabled: ${settings.value.notificationsEnabled}")
            appendLine("No duplicate notifications: ${settings.value.noDuplicateNotifications}")
            appendLine("Disabled packages: ${settings.value.disabledPackages.joinToString(",")}")
            appendLine("Weather city: ${settings.value.weatherCity}")
            appendLine("Weather last sync: ${settings.value.weatherLastSync}")
            appendLine("Activity updated: ${watch.snapshot.value.activityUpdatedAt ?: "none"}")
            appendLine("Activity: ${watch.snapshot.value.activity?.let { "${it.totalSteps} steps, ${it.totalDistanceMeters} m, ${it.totalCalories} cal" } ?: "none"}")
            appendLine("Last notification: ${NotificationInsights.lastSent.value?.let { "${it.packageName} type=${it.typeId} result=${it.result} at=${it.at}" } ?: "none"}")
            appendLine("Last heart rate raw: ${_lastHeartRateRaw.value ?: "none"}")
            appendLine("Last activity raw: ${_lastActivityRaw.value ?: "none"}")
            appendLine("GATT services: ${watch.gatt.value?.size ?: "unknown"}")
            watch.gatt.value?.forEach { service ->
                appendLine("  service ${service.uuid} (${service.type})")
                service.characteristics.forEach { characteristic ->
                    appendLine("    char ${characteristic.uuid} [${characteristic.properties}]")
                    characteristic.descriptors.forEach { descriptor ->
                        appendLine("      desc ${descriptor.uuid} [${descriptor.permissions}]")
                    }
                }
            }
            appendLine("Logs:")
            appendLine("Privacy: MAC and serial are masked; notification text is redacted.")
            logs.value.forEach { entry ->
                val safeHex = PrivacyMask.notificationHex(entry.hex)
                appendLine(
                    "${formatter.format(Date(entry.timestamp))} ${entry.direction} ${entry.label} $safeHex",
                )
            }
            appendLine("App: ${app.packageName}")
        }
    }

    private fun maskAddress(address: String?): String {
        if (address == null) return "unknown"
        return PrivacyMask.maskMac(address)
    }

    private fun launchAction(successText: String, block: suspend () -> CommandOutcome) {
        viewModelScope.launch {
            val outcome = runCatching { block() }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            _messages.emit(describe(outcome, successText))
        }
    }

    // ---- V Band / Nopointer actions (no-op unless the V Band manager is active) ----

    /** Feed V Band history and live measurements into the shared app-side history/live models. */
    private fun syncVbandHistory(vband: VbandSnapshot) {
        vband.measurement?.let { m ->
            m.heartRate?.let { bpm -> if (_heartRateBpm.value != bpm) {
                _heartRateBpm.value = bpm
                viewModelScope.launch { appSettings.recordPulse(bpm) }
            } }
            m.spo2?.let { _spo2.value = it }
            val high = m.bpHigh
            val low = m.bpLow
            if (high != null && low != null) _bloodPressure.value = high to low
        }
        val zone = ZoneId.systemDefault()
        fun timeOfDay(sec: Long): Int = Instant.ofEpochSecond(sec).atZone(zone).toLocalTime()
            .let { it.hour * 3600 + it.minute * 60 + it.second }
        fun minuteOfDay(sec: Long): Int = timeOfDay(sec) / 60

        vband.sleepDay?.let { day ->
            val key = "${day.rawHex}:${day.records.size}:${day.totalMinutes}"
            if (key != lastVbandSleepRecord) {
                lastVbandSleepRecord = key
                if (day.records.isNotEmpty()) {
                    val sorted = day.records.sortedBy { it.timeRaw }
                    val last = sorted.last()
                    val summary = SleepSummary(
                        rawHex = day.rawHex,
                        year = day.year,
                        month = day.month,
                        day = day.day,
                        startMinutes = minuteOfDay(sorted.first().timeRaw),
                        // Shared summary has no REM bucket; fold REM into light so the total stays truthful.
                        lightMinutes = day.lightMinutes + day.remMinutes,
                        deepMinutes = day.deepMinutes,
                        endMinutes = (minuteOfDay(last.timeRaw) + last.minutes).coerceAtMost(1439),
                        awakeMinutes = day.awakeMinutes,
                    )
                    viewModelScope.launch { appSettings.recordSleep(summary) }
                }
            }
        }

        vband.healthDay?.let { day ->
            val key = "${day.rawHex}:${day.records.size}:${day.records.lastOrNull()?.timeRaw}"
            if (key != lastVbandHealthRecord) {
                lastVbandHealthRecord = key
                val date = "%04d-%02d-%02d".format(day.year, day.month, day.day)
                val hr = day.records.filter { it.heartRate > 0 }
                    .map { HeartRateSample(timeOfDay(it.timeRaw).toLong(), it.heartRate) }
                val bp = day.records.filter { it.bpHigh > 0 && it.bpLow > 0 }
                    .map { BloodPressureSample(timeOfDay(it.timeRaw), it.bpHigh, it.bpLow) }
                val spo2 = day.records.filter { it.spo2 in 50..100 }
                    .map { timeOfDay(it.timeRaw) to it.spo2 }
                if (hr.isNotEmpty() || bp.isNotEmpty() || spo2.isNotEmpty()) {
                    viewModelScope.launch {
                        if (hr.isNotEmpty()) appSettings.recordHeartRate(date, hr)
                        if (bp.isNotEmpty()) appSettings.recordBloodPressure(date, bp)
                        spo2.forEach { (time, value) -> appSettings.recordSpo2(date, time, value) }
                    }
                }
                hr.lastOrNull()?.let { _heartRateBpm.value = it.bpm }
                bp.lastOrNull()?.let { _bloodPressure.value = it.systolic to it.diastolic }
                spo2.lastOrNull()?.let { _spo2.value = it.second }
            }
        }
    }

    private fun launchVband(block: suspend () -> CommandOutcome) {
        viewModelScope.launch {
            if (watchKind.value != WatchKind.VBAND) return@launch
            val outcome = runCatching { block() }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            _messages.emit(describe(outcome, "Сохранено"))
        }
    }

    fun vbandWriteNotificationSettings(settings: VbandNotificationSettings) =
        launchVband { container.npWatch.writeNotificationSettings(settings) }

    fun vbandWriteReminders(reminders: VbandReminders) =
        launchVband { container.npWatch.writeReminders(reminders) }

    fun vbandWriteAlarms(alarms: List<VbandAlarm>) =
        launchVband { container.npWatch.writeAlarmsVband(alarms) }

    fun vbandSetAlarmName(index: Int, name: String) =
        launchVband { container.npWatch.setAlarmName(index, name) }

    fun vbandStartMeasurement(type: Int, start: Boolean) {
        viewModelScope.launch {
            if (watchKind.value != WatchKind.VBAND) return@launch
            val outcome = runCatching {
                if (type == 5) container.npWatch.startTempMeasurement(start)
                else container.npWatch.startMeasurement(type, start)
            }.getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            if (!outcome.isSuccess) _messages.emit(describe(outcome, ""))
        }
    }

    fun vbandSelectDial(index: Int) = launchVband { container.npWatch.writeDialIndex(index) }

    private val _dialUpload = MutableStateFlow<Pair<Int, Int>?>(null)
    val dialUpload: StateFlow<Pair<Int, Int>?> = _dialUpload.asStateFlow()

    private val _faceUpload = MutableStateFlow<Pair<Int, Int>?>(null)
    val faceUpload: StateFlow<Pair<Int, Int>?> = _faceUpload.asStateFlow()

    /** HryFine DIY-фон: ARGB-пиксели width×height, кодирование и OTA внутри менеджера. */
    fun hryUploadFace(pixels: IntArray, width: Int, height: Int, layout: HryFaceLayout? = null) {
        if (watchKind.value != WatchKind.HRYFINE) return
        if (_faceUpload.value != null) return
        _faceUpload.value = 0 to 1
        viewModelScope.launch {
            val outcome = runCatching {
                container.hryWatch.uploadCustomFace(pixels, width, height, { sent, total ->
                    _faceUpload.value = sent to total
                }, layout)
            }.getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            _faceUpload.value = null
            _messages.emit(describe(outcome, "Свой фон загружен"))
        }
    }

    /** Готовый циферблат из галереи: фон из ресурсов + его раскладка времени. */
    fun hryUploadPreset(preset: HryFacePreset) {
        if (watchKind.value != WatchKind.HRYFINE) return
        val (width, height) = com.openwatch.protocol.HryFace.screenSize(features.value)
        val pixels = runCatching {
            com.openwatch.app.ui.loadDrawablePixels(getApplication(), preset.backgroundRes, width, height)
        }.getOrNull() ?: return
        hryUploadFace(pixels, width, height, preset.layout)
    }

    /** Загрузить свой фон циферблата: готовый RGB565 LE width×height. */
    fun vbandUploadDial(rgb565: ByteArray) {
        if (watchKind.value != WatchKind.VBAND) return
        if (_dialUpload.value != null) return
        _dialUpload.value = 0 to com.openwatch.protocol.NpDialTransfer.chunkCount(rgb565.size)
        viewModelScope.launch {
            val outcome = runCatching {
                container.npWatch.uploadDialImage(rgb565) { sent, total -> _dialUpload.value = sent to total }
            }.getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            _dialUpload.value = null
            _messages.emit(describe(outcome, "Циферблат загружен"))
        }
    }

    fun vbandSetDisconnectReminder(enabled: Boolean) =
        launchVband { container.npWatch.setDisconnectReminder(enabled) }

    fun vbandSetTemperatureMonitoring(enabled: Boolean, intervalMinutes: Int) =
        launchVband { container.npWatch.setTemperatureMonitoring(enabled, intervalMinutes) }

    fun vbandSetDialStyle(style: Int, dateSwitch: Boolean) =
        launchVband { container.npWatch.setDialStyle(style, dateSwitch) }

    fun vbandSetUnits(metric: Boolean) {
        viewModelScope.launch {
            val outcome = runCatching { container.npWatch.setUnits(metric) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            if (outcome.isSuccess) appSettings.setMetricUnits(metric)
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.units_saved)))
        }
    }

    fun vbandApplyProfile(sex: Int, age: Int, heightCm: Int, weightKg: Int, goalSteps: Int) {
        viewModelScope.launch {
            if (watchKind.value != WatchKind.VBAND) return@launch
            val first = runCatching { container.npWatch.setProfile(sex, age, heightCm, weightKg) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            if (!first.isSuccess) {
                _messages.emit(describe(first, ""))
                return@launch
            }
            val second = runCatching { container.npWatch.setStepGoal(goalSteps) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            if (second.isSuccess) appSettings.setStepGoal(goalSteps)
            _messages.emit(describe(second, "Сохранено"))
        }
    }

    fun vbandSendNotification(type: Int, text: String) {
        viewModelScope.launch {
            if (watchKind.value != WatchKind.VBAND) return@launch
            val outcome = runCatching { container.npWatch.pushNotification(type, text) }
                .getOrElse { CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            val phase = when (outcome) {
                is CommandOutcome.Data -> "ACK + data"
                is CommandOutcome.Acked -> "ACK"
                CommandOutcome.Timeout -> "timeout"
                CommandOutcome.NotConnected -> "not connected"
                is CommandOutcome.Failed -> "failed: ${outcome.message}"
            }
            NotificationInsights.noteResult("com.openwatch.app.test", type, text, phase)
            _messages.emit(describe(outcome, getApplication<Application>().getString(R.string.msg_notification_sent)))
        }
    }

    private fun describe(outcome: CommandOutcome, successText: String): String {
        val app = getApplication<Application>()
        return when (outcome) {
            is CommandOutcome.Acked, is CommandOutcome.Data -> successText
            CommandOutcome.Timeout -> app.getString(R.string.msg_timeout)
            CommandOutcome.NotConnected -> app.getString(R.string.msg_not_connected)
            is CommandOutcome.Failed -> app.getString(R.string.msg_error, outcome.message)
        }
    }

    private fun dispatchMediaKey(keyCode: Int) {
        runCatching {
            val manager = getApplication<Application>().getSystemService(AudioManager::class.java)
            manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    private fun ringPhone() {
        ringtone?.stop()
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) ?: return
            val tone = RingtoneManager.getRingtone(getApplication(), uri) ?: return
            ringtone = tone
            tone.play()
            viewModelScope.launch {
                delay(15_000)
                tone.stop()
            }
        }
    }

    override fun onCleared() {
        ringtone?.stop()
        super.onCleared()
    }
}
