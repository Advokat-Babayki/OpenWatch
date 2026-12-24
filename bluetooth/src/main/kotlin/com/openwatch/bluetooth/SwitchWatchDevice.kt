package com.openwatch.bluetooth

import com.openwatch.core.ActivityDay
import com.openwatch.core.AlarmWrite
import com.openwatch.core.BatteryState
import com.openwatch.core.CommandOutcome
import com.openwatch.core.ConnectionState
import com.openwatch.core.Contact
import com.openwatch.core.DailyWeather
import com.openwatch.core.DeviceInfo
import com.openwatch.core.Features
import com.openwatch.core.GattServiceInfo
import com.openwatch.core.LogEntry
import com.openwatch.core.QueryResult
import com.openwatch.core.VbandNotificationSettings
import com.openwatch.core.WatchDevice
import com.openwatch.core.WatchEvent
import com.openwatch.core.WatchFaces
import com.openwatch.core.WatchKind
import com.openwatch.core.WatchSnapshot
import com.openwatch.core.WeatherSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Routes WatchDevice calls to the HryFine or Nopointer (V Band) manager
 * depending on the selected watch model.
 */
class SwitchWatchDevice(
    val hry: WatchConnectionManager,
    val np: NpWatchConnectionManager,
    private val scope: CoroutineScope,
) : WatchDevice, AutoCloseable {
    private val _kind = MutableStateFlow(WatchKind.HRYFINE)
    val kind: StateFlow<WatchKind> = _kind.asStateFlow()

    private fun device(kind: WatchKind): WatchDevice = if (kind == WatchKind.VBAND) np else hry
    private val active: WatchDevice get() = device(_kind.value)

    private fun <T> pick(flow: (WatchDevice) -> StateFlow<T>): StateFlow<T> =
        _kind.flatMapLatest { flow(device(it)) }.stateIn(scope, SharingStarted.Eagerly, flow(hry).value)

    override val state: StateFlow<ConnectionState> = pick { it.state }
    override val battery: StateFlow<BatteryState?> = pick { it.battery }
    override val info: StateFlow<DeviceInfo?> = pick { it.info }
    override val features: StateFlow<Features?> = pick { it.features }
    override val faces: StateFlow<WatchFaces?> = pick { it.faces }
    override val snapshot: StateFlow<WatchSnapshot> = pick { it.snapshot }
    override val gatt: StateFlow<List<GattServiceInfo>?> = pick { it.gatt }
    override val mtu: StateFlow<Int?> = pick { it.mtu }
    override val lastSyncAt: StateFlow<Long?> = pick { it.lastSyncAt }

    private val _events = MutableSharedFlow<WatchEvent>(extraBufferCapacity = 64)
    override val events: SharedFlow<WatchEvent> = _events.asSharedFlow()
    private val _logs = MutableSharedFlow<LogEntry>(extraBufferCapacity = 512)
    override val logs: SharedFlow<LogEntry> = _logs.asSharedFlow()

    init {
        scope.launch { hry.events.collect { _events.tryEmit(it) } }
        scope.launch { np.events.collect { _events.tryEmit(it) } }
        scope.launch { hry.logs.collect { _logs.tryEmit(it) } }
        scope.launch { np.logs.collect { _logs.tryEmit(it) } }
    }

    /** Switch the active protocol manager. Disconnects the previous one. */
    fun select(kind: WatchKind) {
        if (_kind.value == kind) return
        val previous = active
        if (previous.state.value.status !in setOf(
                com.openwatch.core.ConnectionStatus.IDLE,
                com.openwatch.core.ConnectionStatus.DISCONNECTED,
            )
        ) {
            runCatching { previous.disconnect() }
        }
        _kind.value = kind
    }

    override suspend fun connect(address: String, name: String?) = active.connect(address, name)
    override fun disconnect() = active.disconnect()
    override suspend fun reconnect() = active.reconnect()
    override suspend fun syncTime(): CommandOutcome = active.syncTime()
    override suspend fun findWatch(): CommandOutcome = active.findWatch()
    override suspend fun readDeviceInfo(): CommandOutcome = active.readDeviceInfo()
    override suspend fun readFeatures(): CommandOutcome = active.readFeatures()
    override suspend fun readWatchFaces(): CommandOutcome = active.readWatchFaces()
    override suspend fun pushNotification(appType: Int, text: String): CommandOutcome = active.pushNotification(appType, text)
    override suspend fun pushWeather(spec: WeatherSpec): CommandOutcome = active.pushWeather(spec)
    override suspend fun pushCall(active: Boolean, caller: String): CommandOutcome = this.active.pushCall(active, caller)
    override suspend fun setLanguage(code: Int): CommandOutcome = active.setLanguage(code)
    override suspend fun set24Hour(enabled: Boolean): CommandOutcome = active.set24Hour(enabled)
    override suspend fun setStepGoal(steps: Int): CommandOutcome = active.setStepGoal(steps)
    override suspend fun setHeartRateSensor(enabled: Boolean): CommandOutcome = active.setHeartRateSensor(enabled)
    override suspend fun requestActivity(): CommandOutcome = active.requestActivity()
    override suspend fun refreshSnapshot(): List<QueryResult> = active.refreshSnapshot()
    override suspend fun selectWatchFace(codeHex: String): CommandOutcome = active.selectWatchFace(codeHex)
    override suspend fun setSedentary(
        startHour: Int,
        endHour: Int,
        intervalMinutes: Int,
        threshold: Int,
        daysMask: Int,
        enabled: Boolean,
        lunchBreak: Boolean,
    ): CommandOutcome = active.setSedentary(startHour, endHour, intervalMinutes, threshold, daysMask, enabled, lunchBreak)

    override suspend fun setWaterReminder(
        enabled: Boolean,
        startHour: Int,
        endHour: Int,
        intervalMinutes: Int,
        daysMask: Int,
        lunchBreak: Boolean,
    ): CommandOutcome = active.setWaterReminder(enabled, startHour, endHour, intervalMinutes, daysMask, lunchBreak)

    override suspend fun writeAlarms(alarms: List<AlarmWrite>): CommandOutcome = active.writeAlarms(alarms)
    override suspend fun setUnits(metric: Boolean): CommandOutcome = active.setUnits(metric)
    override suspend fun startSpo2(enabled: Boolean): CommandOutcome = active.startSpo2(enabled)
    override suspend fun startBloodPressure(enabled: Boolean): CommandOutcome = active.startBloodPressure(enabled)
    override suspend fun pushWeather7(days: List<DailyWeather>): CommandOutcome = active.pushWeather7(days)
    override suspend fun setRaiseWake(enabled: Boolean, startMinutes: Int, endMinutes: Int): CommandOutcome =
        active.setRaiseWake(enabled, startMinutes, endMinutes)
    override suspend fun setSleepMonitoring(enabled: Boolean, startMinutes: Int, endMinutes: Int): CommandOutcome =
        active.setSleepMonitoring(enabled, startMinutes, endMinutes)
    override suspend fun setDnd(enabled: Boolean, startMinutes: Int, endMinutes: Int): CommandOutcome =
        active.setDnd(enabled, startMinutes, endMinutes)
    override suspend fun setAutoHeart(
        enabled: Boolean,
        sleepHeart: Boolean,
        cycleMinutes: Int,
        startMinutes: Int,
        endMinutes: Int,
    ): CommandOutcome = active.setAutoHeart(enabled, sleepHeart, cycleMinutes, startMinutes, endMinutes)
    override suspend fun setVibration(enabled: Boolean): CommandOutcome = active.setVibration(enabled)
    override suspend fun setWearingLeft(left: Boolean): CommandOutcome = active.setWearingLeft(left)
    override suspend fun setProfile(sex: Int, age: Int, heightCm: Int, weightKg: Int): CommandOutcome =
        active.setProfile(sex, age, heightCm, weightKg)
    override suspend fun setUserName(name: String): CommandOutcome = active.setUserName(name)
    override suspend fun setPowerSave(enabled: Boolean): CommandOutcome = active.setPowerSave(enabled)
    override suspend fun setCameraMode(enabled: Boolean): CommandOutcome = active.setCameraMode(enabled)
    override suspend fun setSos(name: String, number: String): CommandOutcome = active.setSos(name, number)
    override suspend fun syncContacts(contacts: List<Contact>): CommandOutcome = active.syncContacts(contacts)

    /** HryFine-only helper used by the notification screen. */
    suspend fun enableAllNotifications(): CommandOutcome = when (_kind.value) {
        WatchKind.HRYFINE -> hry.enableAllNotifications()
        WatchKind.VBAND -> {
            val current = np.snapshot.value.vband?.notificationSettings ?: VbandNotificationSettings(rawHex = "")
            val all = current.copy(
                call = true, sms = true, wechat = true, qq = true, kakao = true, facebook = true,
                twitter = true, whatsapp = true, linkedin = true, skype = true, line = true,
                viber = true, instagram = true, messenger = true, other = true, lightScreen = true,
            )
            np.writeNotificationSettings(all)
        }
    }

    suspend fun debugActivityCommand(key: Int, value: Int?): CommandOutcome = hry.debugActivityCommand(key, value)

    override fun close() {
        hry.close()
        np.close()
    }
}
