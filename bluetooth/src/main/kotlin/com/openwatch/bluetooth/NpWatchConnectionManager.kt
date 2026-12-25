package com.openwatch.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.openwatch.core.ActivityDay
import com.openwatch.core.ActivityTotal
import com.openwatch.core.AlarmList
import com.openwatch.core.AlarmWrite
import com.openwatch.core.BatteryState
import com.openwatch.core.CommandOutcome
import com.openwatch.core.ConnectionState
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.Contact
import com.openwatch.core.DailyWeather
import com.openwatch.core.DeviceInfo
import com.openwatch.core.SedentaryReminderInfo
import com.openwatch.core.WatchAlarm
import com.openwatch.core.WatchSettingsInfo
import com.openwatch.core.WaterReminderInfo
import com.openwatch.core.WindowSetting
import com.openwatch.core.Features
import com.openwatch.core.GattServiceInfo
import com.openwatch.core.LogEntry
import com.openwatch.core.NotificationApp
import com.openwatch.core.QueryResult
import com.openwatch.core.ReconnectPolicy
import com.openwatch.core.VbandAlarm
import com.openwatch.core.VbandDialInfo
import com.openwatch.core.VbandDialSelection
import com.openwatch.core.VbandFeatures
import com.openwatch.core.VbandHealthDay
import com.openwatch.core.VbandHealthRecord
import com.openwatch.core.VbandMeasurement
import com.openwatch.core.VbandNotificationSettings
import com.openwatch.core.VbandProfile
import com.openwatch.core.VbandReminders
import com.openwatch.core.VbandSleepDay
import com.openwatch.core.VbandSleepRecord
import com.openwatch.core.VbandSnapshot
import com.openwatch.core.VbandStepsDay
import com.openwatch.core.VbandStepsRecord
import com.openwatch.core.VbandStepsTotal
import com.openwatch.core.VbandTemperatureDay
import com.openwatch.core.VbandTemperatureRecord
import com.openwatch.core.WatchDevice
import com.openwatch.core.WatchEvent
import com.openwatch.core.WatchFaces
import com.openwatch.core.WatchSnapshot
import com.openwatch.core.WeatherSpec
import com.openwatch.protocol.Np
import com.openwatch.protocol.NpAlarm
import com.openwatch.protocol.NpCommands
import com.openwatch.protocol.NpDialTransfer
import com.openwatch.protocol.NpFunctions
import com.openwatch.protocol.NpNotificationSettings
import com.openwatch.protocol.NpWeatherCodes
import com.openwatch.protocol.NpParsers
import com.openwatch.protocol.NpRemindSettings
import com.openwatch.protocol.NpWeatherDay
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * WatchDevice implementation for Nopointer watches (V Band / U77Plus).
 * Uses the shared Np codec from :protocol and [NpBleTransport] for GATT.
 */
class NpWatchConnectionManager(
    context: Context,
    private val scope: CoroutineScope,
) : WatchDevice, AutoCloseable {
    private companion object {
        const val RSP_FIND = 0xD1
        const val RSP_CAMERA = 0xD2
        const val MEASURE_STATUS = 0xE0
        const val MEASURE_AVG = 0xE1
        const val MEASURE_TEMP_STATUS = 0xEA
        const val MEASURE_TEMP_VALUE = 0xEB
        const val MEASURE_SHOW = 0x97
        const val RSP_FEATURES = 0x83
        const val RSP_FIRMWARE = 0x9F
        const val RSP_SETTINGS = 0xE2
        const val RSP_DIAL = 0xE7
        const val RSP_TODAY = 0xB3
    }

    private val appContext = context.applicationContext
    private val reconnectPolicy = ReconnectPolicy()

    private val _state = MutableStateFlow(ConnectionState())
    override val state: StateFlow<ConnectionState> = _state.asStateFlow()
    private val _battery = MutableStateFlow<BatteryState?>(null)
    override val battery: StateFlow<BatteryState?> = _battery.asStateFlow()
    private val _info = MutableStateFlow<DeviceInfo?>(null)
    override val info: StateFlow<DeviceInfo?> = _info.asStateFlow()
    private val _features = MutableStateFlow<Features?>(null)
    override val features: StateFlow<Features?> = _features.asStateFlow()
    private val _faces = MutableStateFlow<WatchFaces?>(null)
    override val faces: StateFlow<WatchFaces?> = _faces.asStateFlow()
    private val _gatt = MutableStateFlow<List<GattServiceInfo>?>(null)
    override val gatt: StateFlow<List<GattServiceInfo>?> = _gatt.asStateFlow()
    private val _mtu = MutableStateFlow<Int?>(null)
    override val mtu: StateFlow<Int?> = _mtu.asStateFlow()
    private val _snapshot = MutableStateFlow(WatchSnapshot())
    override val snapshot: StateFlow<WatchSnapshot> = _snapshot.asStateFlow()
    private val _lastSyncAt = MutableStateFlow<Long?>(null)
    override val lastSyncAt: StateFlow<Long?> = _lastSyncAt.asStateFlow()
    private val _events = MutableSharedFlow<WatchEvent>(extraBufferCapacity = 32)
    override val events: SharedFlow<WatchEvent> = _events.asSharedFlow()
    private val _logs = MutableSharedFlow<LogEntry>(extraBufferCapacity = 256)
    override val logs: SharedFlow<LogEntry> = _logs.asSharedFlow()

    private val connectMutex = Mutex()
    private val cmdMutex = Mutex()
    private val refreshMutex = Mutex()
    private val connectInProgress = AtomicBoolean(false)
    private var reconnectJob: Job? = null
    private var handshakeJob: Job? = null
    private var autoSyncJob: Job? = null
    private var generation = 0
    private var reconnectAttempt = 0
    private val collectors = mutableListOf<Job>()

    @Volatile private var transport: NpBleTransport? = null
    @Volatile private var lastAddress: String? = null
    @Volatile private var lastName: String? = null
    @Volatile private var userDisconnect = false
    @Volatile private var awaiting: Awaiting? = null
    @Volatile private var alarmsRead = false
    private var language = 7
    private var hour24 = true
    private var profileWeightKg = 60
    private var profileAge = 24
    private var profileHeightCm = 175
    private var profileMale = true
    private var stepGoal = 8000

    private class Awaiting(
        val match: (ByteArray) -> Boolean,
        val done: (ByteArray) -> Boolean,
        val frames: MutableList<ByteArray> = mutableListOf(),
        val deferred: CompletableDeferred<Unit> = CompletableDeferred(),
    )

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_OFF -> {
                    generation++
                    teardown()
                    setState(ConnectionStatus.BLUETOOTH_OFF, reason = "Bluetooth выключен")
                }
                BluetoothAdapter.STATE_ON -> {
                    if (!userDisconnect && lastAddress != null) {
                        scope.launch { reconnect() }
                    } else if (_state.value.status == ConnectionStatus.BLUETOOTH_OFF) {
                        setState(ConnectionStatus.IDLE)
                    }
                }
            }
        }
    }

    init {
        ContextCompat.registerReceiver(
            appContext,
            bluetoothReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    // ---- WatchDevice ----

    override suspend fun connect(address: String, name: String?) {
        userDisconnect = false
        lastAddress = address
        lastName = name
        reconnectAttempt = 0
        cancelReconnect()
        connectMutex.withLock { connectInternal(address, name) }
    }

    override suspend fun reconnect() {
        val address = lastAddress ?: run {
            setState(ConnectionStatus.FAILED, reason = "Нет сохранённого устройства")
            return
        }
        userDisconnect = false
        reconnectAttempt = 0
        cancelReconnect()
        connectMutex.withLock { connectInternal(address, lastName) }
    }

    override fun disconnect() {
        userDisconnect = true
        generation++
        cancelReconnect()
        teardown()
        setState(ConnectionStatus.DISCONNECTED, reason = "Отключено пользователем")
    }

    private suspend fun connectInternal(address: String, name: String?) {
        lastAddress = address
        lastName = name
        alarmsRead = false
        teardown()
        if (!bluetoothEnabled()) {
            setState(ConnectionStatus.BLUETOOTH_OFF, reason = "Bluetooth выключен")
            return
        }
        if (!hasConnectPermission()) {
            setState(ConnectionStatus.PERMISSION_REQUIRED, reason = "Нужно разрешение Bluetooth")
            return
        }
        val currentGeneration = ++generation
        val currentTransport = NpBleTransport(appContext, scope)
        transport = currentTransport
        collectors += scope.launch {
            currentTransport.events.collect { event -> onTransportEvent(currentGeneration, event) }
        }
        collectors += scope.launch {
            currentTransport.incoming.collect { frame -> onFrame(currentGeneration, frame) }
        }
        connectInProgress.set(true)
        setState(ConnectionStatus.CONNECTING, name = name, address = address, reason = null)
        try {
            currentTransport.connect(address)
            if (currentGeneration != generation) return
            if (!currentTransport.isOpen) throw IOException("connection lost during setup")
            _info.update { current ->
                (current ?: DeviceInfo()).copy(name = name ?: current?.name ?: "V Band", address = address)
            }
            reconnectAttempt = 0
            setState(ConnectionStatus.READY, name = name, address = address)
            handshakeJob = scope.launch { handshake() }
            startAutoSyncLoop()
        } catch (error: Exception) {
            if (currentGeneration != generation) return
            val reason = error.message ?: error.javaClass.simpleName
            log(LogEntry.Direction.SYSTEM, "connect failed", reason)
            if (userDisconnect) {
                setState(ConnectionStatus.DISCONNECTED, reason = "Отключено пользователем")
            } else {
                scheduleReconnect(reason)
            }
        } finally {
            connectInProgress.set(false)
            if (currentGeneration == generation &&
                _state.value.status == ConnectionStatus.READY &&
                !currentTransport.isOpen
            ) {
                scheduleReconnect("connection lost after setup")
            }
        }
    }

    private suspend fun handshake() {
        runCatching { syncTime() }
        runCatching { readBattery() }
        runCatching { readDeviceInfo() }
        runCatching { readFeatures() }
        for (sub in listOf(2, 3, 4, 5)) runCatching { readSettings(sub) }
        runCatching { readWatchFaces() }
        runCatching { readShowData() }
        delay(250)
        runCatching { doRefreshSnapshot() }
    }

    private fun startAutoSyncLoop() {
        autoSyncJob?.cancel()
        autoSyncJob = scope.launch {
            handshakeJob?.join()
            while (isActive) {
                delay(15 * 60_000L)
                if (_state.value.status == ConnectionStatus.READY) runCatching { doRefreshSnapshot() }
            }
        }
    }

    private fun onTransportEvent(currentGeneration: Int, event: NpTransportEvent) {
        if (currentGeneration != generation) return
        when (event) {
            is NpTransportEvent.Log -> _logs.tryEmit(event.entry)
            is NpTransportEvent.GattInventory -> {
                _gatt.value = event.services
                log(
                    LogEntry.Direction.SYSTEM,
                    "gatt inventory",
                    "${event.services.size} services, ${event.services.sumOf { it.characteristics.size }} characteristics",
                )
            }
            is NpTransportEvent.Mtu -> {
                _mtu.value = event.value
                log(LogEntry.Direction.SYSTEM, "mtu", "${event.value}")
            }
            is NpTransportEvent.Disconnected -> {
                if (connectInProgress.get()) return
                awaiting?.deferred?.complete(Unit)
                if (_state.value.status == ConnectionStatus.READY) {
                    log(LogEntry.Direction.SYSTEM, "disconnected", event.reason)
                    setState(ConnectionStatus.DISCONNECTED, reason = event.reason)
                    scheduleReconnect(event.reason)
                }
            }
        }
    }

    private fun onFrame(currentGeneration: Int, frame: ByteArray) {
        if (currentGeneration != generation || frame.isEmpty()) return
        applyFrame(frame)
        val pending = awaiting ?: return
        if (pending.match(frame)) {
            synchronized(pending.frames) { pending.frames += frame }
            if (pending.done(frame)) pending.deferred.complete(Unit)
        }
    }

    private fun applyFrame(frame: ByteArray) {
        val cmd = frame[0].toInt() and 0xFF
        when (cmd) {
            0x94 -> NpParsers.parseBattery(frame)?.let { percent ->
                _battery.value = BatteryState(percent, System.currentTimeMillis())
            }
            RSP_FEATURES -> NpFunctions.parse(frame)?.let { parsed ->
                val features = parsed.toVband(Np.hex(frame))
                _info.update { current ->
                    val base = current ?: DeviceInfo()
                    base.copy(
                        name = parsed.deviceName.ifBlank { base.name },
                        model = parsed.deviceName.ifBlank { base.model },
                        manufacturer = "Nopointer",
                    )
                }
                updateVband { it.copy(features = features) }
            }
            RSP_FIRMWARE -> NpParsers.parseFirmware(frame)?.let { fw ->
                val text = "${fw.version} (${fw.release})"
                _info.update { it?.copy(firmware = text) ?: DeviceInfo(firmware = text) }
                updateVband { it.copy(firmware = fw.release, firmwareVersion = fw.version) }
            }
            RSP_SETTINGS -> when (NpParsers.settingsSub(frame)) {
                2 -> NpParsers.parseNotificationSettings(frame)?.let { cfg ->
                    updateVband { it.copy(notificationSettings = cfg.toVband(Np.hex(frame))) }
                }
                3, 6 -> NpParsers.parseAlarms(frame)?.let { list ->
                    alarmsRead = true
                    val converted = list.mapIndexed { i, a ->
                        VbandAlarm(
                            index = i + if (NpParsers.settingsSub(frame) == 6) 3 else 0,
                            enabled = a.enabled,
                            hour = a.hour,
                            minute = a.minute,
                            daysMask = a.repeatMask,
                        )
                    }
                    updateVband { s -> s.copy(alarms = (s.alarms.filter { old -> converted.none { it.index == old.index } } + converted).sortedBy { it.index }) }
                }
                4 -> NpParsers.parseRemind(frame)?.let { r ->
                    updateVband { it.copy(reminders = r.toVband(Np.hex(frame))) }
                }
                5 -> NpParsers.parseDialCurrent(frame)?.let { (current, total) ->
                    updateVband { s ->
                        s.copy(
                            dialSelection = VbandDialSelection(
                                rawHex = Np.hex(frame),
                                current = current,
                                total = total,
                                tempIndex = s.dialSelection?.tempIndex ?: 0,
                                dlhIndex = s.dialSelection?.dlhIndex ?: 0,
                            ),
                        )
                    }
                }
            }
            RSP_DIAL -> NpParsers.parseDialInfo(frame)?.let { info ->
                updateVband { s ->
                    s.copy(
                        dialInfo = VbandDialInfo(
                            rawHex = Np.hex(frame),
                            width = info.width,
                            height = info.height,
                            numberDial = if (info.numberDial) 1 else 0,
                            pointDial = if (info.pointDial) 1 else 0,
                            imageType = info.imageType,
                            hadCustomBg = info.hadCustomBg,
                            currentCustomType = info.currentCustomType,
                            moreDialBinSizeMax = info.moreDialBinSizeMax.toInt(),
                        ),
                    )
                }
            }
            MEASURE_STATUS -> if (frame.size >= 3) {
                // Live U77Plus: E0 <state> <type> (start: E0 01 01, stop: E0 00 01).
                val running = (frame[1].toInt() and 0xFF) == 1
                updateVband { s -> s.copy(measurement = (s.measurement ?: VbandMeasurement()).copy(running = running, rawHex = Np.hex(frame))) }
            }
            MEASURE_AVG -> NpParsers.parseMeasureAvg(frame)?.let { avg ->
                updateVband { s ->
                    s.copy(
                        measurement = (s.measurement ?: VbandMeasurement()).copy(
                            heartRate = avg.heartRate.takeIf { it > 0 },
                            bpHigh = avg.bpHigh.takeIf { it > 0 },
                            bpLow = avg.bpLow.takeIf { it > 0 },
                            spo2 = avg.spo2.takeIf { it > 0 },
                            avgHeartRate = avg.avgHeartRate.takeIf { it > 0 },
                            maxHeartRate = avg.maxHeartRate.takeIf { it > 0 },
                            minHeartRate = avg.minHeartRate.takeIf { it > 0 },
                            rawHex = Np.hex(frame),
                        ),
                    )
                }
            }
            MEASURE_SHOW -> NpParsers.parseMeasureData(frame)?.let { data ->
                updateVband { s ->
                    val cur = s.measurement ?: VbandMeasurement()
                    s.copy(
                        measurement = cur.copy(
                            heartRate = data.heartRate.takeIf { it > 0 } ?: cur.heartRate,
                            bpHigh = data.bpHigh.takeIf { it > 0 } ?: cur.bpHigh,
                            bpLow = data.bpLow.takeIf { it > 0 } ?: cur.bpLow,
                            spo2 = data.spo2.takeIf { it > 0 } ?: cur.spo2,
                            rawHex = Np.hex(frame),
                        ),
                    )
                }
            }
            MEASURE_TEMP_VALUE -> NpParsers.parseTempValue(frame)?.let { temp ->
                updateVband { s ->
                    val today = LocalDate.now()
                    val existing = s.temperatureDay?.takeIf {
                        it.year == today.year && it.month == today.monthValue && it.day == today.dayOfMonth
                    }
                    val record = VbandTemperatureRecord(System.currentTimeMillis() / 1000, temp)
                    s.copy(
                        temperatureDay = VbandTemperatureDay(
                            rawHex = Np.hex(frame),
                            year = today.year,
                            month = today.monthValue,
                            day = today.dayOfMonth,
                            records = existing?.records?.takeLast(11).orEmpty() + record,
                        ),
                    )
                }
            }
            MEASURE_TEMP_STATUS -> if (frame.size >= 3) {
                val running = (frame[1].toInt() and 0xFF) == 1 && (frame[2].toInt() and 0xFF) == 1
                updateVband { s -> s.copy(measurement = (s.measurement ?: VbandMeasurement()).copy(type = 5, running = running, rawHex = Np.hex(frame))) }
            }
            RSP_TODAY -> NpParsers.parseToday(frame)?.let { totals ->
                updateVband { s ->
                    s.copy(
                        stepsToday = VbandStepsTotal(
                            rawHex = Np.hex(frame),
                            steps = totals.steps,
                            calories = totals.calories,
                            distanceMeters = totals.distanceMeters.toInt(),
                            activeMinutes = totals.activeMinutes.toInt(),
                        ),
                    )
                }
                if (totals.steps > 0 || totals.distanceMeters > 0 || totals.calories > 0) {
                    _events.tryEmit(
                        WatchEvent.DailyActivityData(
                            ActivityTotal(
                                rawHex = Np.hex(frame),
                                steps = totals.steps,
                                distanceMeters = totals.distanceMeters.toInt(),
                                calories = totals.calories.toLong(),
                            ),
                        ),
                    )
                }
            }
            0x53 -> {
                val value = frame.getOrNull(1)?.toInt()?.and(0xFF) ?: 1
                log(LogEntry.Direction.RX, "find phone", "$value")
                _events.tryEmit(WatchEvent.FindPhone)
                scope.launch { writeRaw(NpCommands.findPhoneAck(value)) }
            }
            0x52 -> {
                // Живой V Band: 52 01 от часов — «съёмка/камера»; считаем это открытием камеры, 52 00 — закрытие.
                val value = frame.getOrNull(1)?.toInt()?.and(0xFF) ?: 0
                if (value == 1) _events.tryEmit(WatchEvent.CameraOpen)
                else if (value == 0) _events.tryEmit(WatchEvent.CameraClose)
            }
        }
    }

    private fun updateVband(block: (VbandSnapshot) -> VbandSnapshot) {
        _snapshot.update { snap ->
            val vb = block(snap.vband ?: VbandSnapshot()).copy(updatedAt = System.currentTimeMillis())
            val today = LocalDate.now()
            val settings = WatchSettingsInfo(
                rawHex = vb.reminders?.rawHex ?: "",
                stepGoal = vb.profile?.goalSteps,
                metricUnits = vb.metricUnits,
                dnd = vb.reminders?.let {
                    WindowSetting(if (it.dndEnabled) 1 else 0, it.dndStartMinutes, it.dndEndMinutes)
                },
                sedentary = vb.reminders?.let {
                    SedentaryReminderInfo(
                        rawHex = it.rawHex,
                        lunchBreakRaw = 0,
                        switchRaw = if (it.sedentaryEnabled) 1 else 0,
                        threshold = 0,
                        intervalMinutes = it.sedentaryIntervalMinutes,
                        startHour = it.sedentaryStartMinutes / 60,
                        endHour = it.sedentaryEndMinutes / 60,
                        repeatMask = 0x7F,
                    )
                },
            )
            val alarms = if (alarmsRead) {
                AlarmList(
                    rawHex = "",
                    alarms = vb.alarms.filter { it.enabled }.mapIndexed { i, a ->
                        WatchAlarm(
                            index = i,
                            year = today.year,
                            month = today.monthValue,
                            day = today.dayOfMonth,
                            hour = a.hour,
                            minute = a.minute,
                            serialId = i,
                            repeatMask = a.daysMask and 0x7F,
                            rawHex = "",
                        )
                    },
                )
            } else snap.alarms
            val faces = vb.dialSelection?.let { sel ->
                WatchFaces(
                    count = sel.total,
                    activeCode = sel.current.toString(),
                    codes = (0 until sel.total).map { it.toString() },
                    backgroundLimitBytes = vb.dialInfo?.moreDialBinSizeMax?.toLong(),
                    faceLimitBytes = null,
                )
            } ?: snap.faces
            if (faces != snap.faces) _faces.value = faces
            snap.copy(
                vband = vb,
                alarms = alarms,
                water = vb.reminders?.let {
                    WaterReminderInfo(
                        rawHex = it.rawHex,
                        lunchBreakRaw = 0,
                        switchRaw = if (it.waterEnabled) 1 else 0,
                        intervalMinutes = it.waterIntervalMinutes,
                        startHour = it.waterStartMinutes / 60,
                        endHour = it.waterEndMinutes / 60,
                        repeatMask = 0x7F,
                    )
                },
                sedentary = settings.sedentary,
                settings = settings,
                faces = faces,
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    // ---- Command plumbing ----

    private suspend fun exchange(
        frames: List<ByteArray>,
        match: (ByteArray) -> Boolean,
        done: (ByteArray) -> Boolean,
        timeoutMs: Long,
    ): List<ByteArray>? = cmdMutex.withLock {
        val current = transport ?: return@withLock null
        if (!current.isOpen) return@withLock null
        val pending = Awaiting(match, done)
        awaiting = pending
        try {
            for (frame in frames) {
                if (!current.write(frame)) {
                    log(LogEntry.Direction.SYSTEM, "write failed", Np.hex(frame))
                    return@withLock null
                }
                if (frames.size > 1) delay(20)
            }
            withTimeoutOrNull(timeoutMs) { pending.deferred.await() }
            synchronized(pending.frames) { pending.frames.toList() }
        } finally {
            if (awaiting === pending) awaiting = null
        }
    }

    private fun toOutcome(frames: List<ByteArray>?): CommandOutcome {
        if (frames == null) return CommandOutcome.Failed("write failed")
        if (frames.isEmpty()) return CommandOutcome.Timeout
        val last = frames.last()
        val cmd = last[0].toInt() and 0xFF
        return when (cmd) {
            0x81, 0x82, 0x85, RSP_FIND, RSP_CAMERA -> CommandOutcome.Acked(cmd, last.getOrNull(1)?.toInt()?.and(0xFF) ?: 0)
            else -> CommandOutcome.Data(cmd, last.getOrNull(1)?.toInt()?.and(0xFF) ?: 0, last)
        }
    }

    private suspend fun command(
        payload: ByteArray,
        responsePrefix: Int,
        timeoutMs: Long = 2_500,
        sub: Int? = null,
    ): CommandOutcome {
        val frames = exchange(
            frames = listOf(payload),
            match = { f ->
                (f[0].toInt() and 0xFF) == responsePrefix &&
                    (sub == null || (f.getOrNull(1)?.toInt()?.and(0xFF) == sub))
            },
            done = { true },
            timeoutMs = timeoutMs,
        )
        return toOutcome(frames)
    }

    private suspend fun writeRaw(payload: ByteArray): Boolean {
        val current = transport ?: return false
        if (!current.isOpen) return false
        return current.write(payload)
    }

    private suspend fun withRetry(block: suspend () -> CommandOutcome): CommandOutcome {
        val first = block()
        if (first.isSuccess || first == CommandOutcome.NotConnected) return first
        delay(150)
        return block()
    }

    override suspend fun refreshSnapshot(): List<QueryResult> = doRefreshSnapshot()

    private suspend fun doRefreshSnapshot(): List<QueryResult> {
        handshakeJob?.let { job -> withTimeoutOrNull(30_000) { job.join() } }
        return refreshMutex.withLock { refreshSnapshotInternal() }
    }

    private suspend fun refreshSnapshotInternal(): List<QueryResult> {
        if (_state.value.status != ConnectionStatus.READY) {
            withTimeoutOrNull(10_000) { _state.first { it.status == ConnectionStatus.READY } }
        }
        if (_state.value.status != ConnectionStatus.READY) {
            return listOf(QueryResult("connection", CommandOutcome.NotConnected))
        }
        val results = mutableListOf<QueryResult>()
        val raw = _snapshot.value.rawResults.toMutableMap()

        suspend fun query(id: String, outcome: CommandOutcome) {
            results += QueryResult(id, outcome, (outcome as? CommandOutcome.Data)?.payload?.let { Np.hex(it) })
            if (outcome is CommandOutcome.Data) raw[id] = Np.hex(outcome.payload)
        }

        query("battery", withRetry { command(NpCommands.battery(), 0x94, 2_000) })
        query("features", withRetry { command(NpCommands.functions(), RSP_FEATURES, 4_000) })
        query("firmware", withRetry { command(NpCommands.firmware(), RSP_FIRMWARE, 2_500) })
        for (sub in listOf(2, 3, 4, 5)) {
            query("settings_$sub", withRetry { command(NpCommands.readSettings(sub), RSP_SETTINGS, 2_500, sub) })
        }
        query("dial_info", withRetry { command(NpCommands.dialInfo(), RSP_DIAL, 2_500) })
        query("show_data", withRetry { command(NpCommands.today(), MEASURE_SHOW, 2_500) })

        val today = LocalDate.now()
        val stepsOutcome = readStepsDay(today).also { query("steps", it) }
        val sleepOutcome = readSleepDay(today).also { query("sleep", it) }
        val healthOutcome = readHealthDay(today).also { query("health", it) }
        if (_snapshot.value.vband?.features?.temperature == true) {
            query("temperature", readTempDay(today))
        }
        _snapshot.update { it.copy(rawResults = it.rawResults + raw, updatedAt = System.currentTimeMillis()) }
        log(
            LogEntry.Direction.SYSTEM,
            "snapshot",
            "${results.count { it.outcome.isSuccess }} ok / ${results.size}",
        )
        if (stepsOutcome.isSuccess || sleepOutcome.isSuccess || healthOutcome.isSuccess) {
            _lastSyncAt.value = System.currentTimeMillis()
        }
        return results
    }

    private suspend fun readBattery(): CommandOutcome = withRetry { command(NpCommands.battery(), 0x94, 2_000) }

    override suspend fun syncTime(): CommandOutcome {
        val now = LocalDateTime.now()
        val instant = now.atZone(ZoneId.systemDefault()).toInstant()
        val tz = ZoneId.systemDefault().rules.getOffset(instant).totalSeconds
        val payload = NpCommands.timeSync(instant.epochSecond, tz, hour24, language)
        val outcome = withRetry { command(payload, 0x81, 2_500) }
        if (outcome.isSuccess) _lastSyncAt.value = System.currentTimeMillis()
        return outcome
    }

    override suspend fun readDeviceInfo(): CommandOutcome =
        withRetry { command(NpCommands.firmware(), RSP_FIRMWARE, 2_500) }

    override suspend fun readFeatures(): CommandOutcome =
        withRetry { command(NpCommands.functions(), RSP_FEATURES, 4_000) }

    override suspend fun readWatchFaces(): CommandOutcome =
        withRetry { command(NpCommands.dialInfo(), RSP_DIAL, 2_500) }

    private suspend fun readShowData(): CommandOutcome =
        withRetry { command(NpCommands.today(), MEASURE_SHOW, 2_500) }

    override suspend fun requestActivity(): CommandOutcome = readStepsDay(LocalDate.now())

    override suspend fun findWatch(): CommandOutcome {
        val outcome = command(NpCommands.findWatch(true), RSP_FIND, 2_000, sub = 1)
        if (outcome.isSuccess) {
            scope.launch {
                delay(3_000)
                runCatching { writeRaw(NpCommands.findWatch(false)) }
            }
        }
        return outcome
    }

    override suspend fun selectWatchFace(codeHex: String): CommandOutcome {
        val index = codeHex.trim().toIntOrNull() ?: return CommandOutcome.Failed("Invalid dial index")
        return writeDialIndex(index)
    }

    suspend fun writeDialIndex(index: Int): CommandOutcome {
        val selection = _snapshot.value.vband?.dialSelection
        if (index < 0 || index >= (selection?.total ?: 10)) return CommandOutcome.Failed("Dial index out of range")
        val written = writeRaw(NpCommands.dialSelect(index, selection?.tempIndex ?: 0, selection?.dlhIndex ?: 0))
        if (!written) return CommandOutcome.Failed("write failed")
        delay(400)
        readSettings(5)
        val actual = _snapshot.value.vband?.dialSelection?.current
        return if (actual == index) CommandOutcome.Acked(0x02, 5) else CommandOutcome.Failed("readback: $actual")
    }

    /**
     * Загрузка своего фона циферблата (живой захват 25.12): RGB565 LE width×height,
     * чанки 68 <idx> <16 байт> 00 подряд без ACK, потом 68 FF FF 00 → E8 FF FF 01 и
     * 69 <style> <dateSwitch> → E9 01. Живая загрузка 240×240 — ~3,3 мин (~28 мс/чанк
     * из-за паузы 20 мс в NpBleTransport.write).
     */
    suspend fun uploadDialImage(
        rgb565: ByteArray,
        style: Int = 0,
        dateSwitch: Boolean = false,
        onProgress: (sent: Int, total: Int) -> Unit = { _, _ -> },
    ): CommandOutcome = cmdMutex.withLock {
        val current = transport ?: return@withLock CommandOutcome.NotConnected
        if (!current.isOpen) return@withLock CommandOutcome.NotConnected
        val info = _snapshot.value.vband?.dialInfo
        val width = info?.width?.takeIf { it > 0 } ?: 240
        val height = info?.height?.takeIf { it > 0 } ?: 240
        val expected = width * height * 2
        if (rgb565.size != expected) {
            return@withLock CommandOutcome.Failed("Нужно ${width}×${height} RGB565 ($expected байт)")
        }
        val total = NpDialTransfer.chunkCount(rgb565.size)
        for (i in 0 until total) {
            if (!current.write(NpDialTransfer.chunk(i, rgb565))) {
                return@withLock CommandOutcome.Failed("запись оборвалась на чанке $i")
            }
            if (i % 60 == 0) onProgress(i, total)
        }
        onProgress(total, total)
        val endAck = awaitReply(NpDialTransfer.endFrame(), { NpDialTransfer.isEndAck(it) }, 4_000)
        if (!endAck) return@withLock CommandOutcome.Failed("нет ответа E8 на конец потока")
        var styleAck = awaitReply(NpDialTransfer.styleFrame(style, dateSwitch), { NpDialTransfer.isStyleAck(it) }, 3_000)
        if (!styleAck) {
            delay(300)
            styleAck = awaitReply(NpDialTransfer.styleFrame(style, dateSwitch), { NpDialTransfer.isStyleAck(it) }, 3_000)
        }
        return@withLock if (styleAck) CommandOutcome.Acked(0x68, 1) else CommandOutcome.Failed("нет ответа E9 на стиль")
    }

    /** Отправить кадр и дождаться ответа, подходящего под match (без захвата cmdMutex). */
    private suspend fun awaitReply(payload: ByteArray, match: (ByteArray) -> Boolean, timeoutMs: Long): Boolean {
        val current = transport ?: return false
        if (!current.isOpen) return false
        val pending = Awaiting(match, { true })
        awaiting = pending
        return try {
            if (!current.write(payload)) return false
            withTimeoutOrNull(timeoutMs) { pending.deferred.await() } != null
        } finally {
            if (awaiting === pending) awaiting = null
        }
    }

    override suspend fun pushNotification(appType: Int, text: String): CommandOutcome {
        val app = NotificationApp.entries.firstOrNull { it.id == appType } ?: NotificationApp.OTHER
        val type = vbandType(app)
        // Часы показывают уведомление только если его тип включён в фильтрах E2 02.
        val current = _snapshot.value.vband?.notificationSettings
        if (current != null && !isVbandNotificationAllowed(current, type)) {
            runCatching { writeNotificationSettings(allowVbandNotification(current, type)) }
        }
        val blocks = NpCommands.notification(text, type)
        for (block in blocks) {
            if (!writeRaw(block)) return CommandOutcome.Failed("write failed")
            delay(30)
        }
        return CommandOutcome.Acked(0x73, type)
    }

    override suspend fun pushCall(active: Boolean, caller: String): CommandOutcome {
        if (active) return pushNotification(NotificationApp.CALL.id, caller.ifBlank { "Входящий вызов" })
        return if (writeRaw(NpCommands.callAction(false))) CommandOutcome.Acked(0x55, 1) else CommandOutcome.Failed("write failed")
    }

    override suspend fun pushWeather(spec: WeatherSpec): CommandOutcome {
        val payload = NpCommands.weather(
            listOf(NpWeatherDay(NpWeatherCodes.fromHryFine(spec.code), spec.currentTemp, spec.minTemp, spec.maxTemp)),
        )
        return command(payload, 0x85, 3_000)
    }

    override suspend fun pushWeather7(days: List<DailyWeather>): CommandOutcome {
        val payload = NpCommands.weather(
            days.take(3).map { NpWeatherDay(NpWeatherCodes.fromHryFine(it.code), it.maxTemp, it.minTemp, it.maxTemp) },
        )
        return command(payload, 0x85, 3_000)
    }

    override suspend fun setLanguage(code: Int): CommandOutcome {
        language = code.coerceIn(0, 255)
        return syncTime()
    }

    override suspend fun set24Hour(enabled: Boolean): CommandOutcome {
        hour24 = enabled
        return syncTime()
    }

    override suspend fun setStepGoal(steps: Int): CommandOutcome {
        stepGoal = steps
        return writeProfile()
    }

    override suspend fun setProfile(sex: Int, age: Int, heightCm: Int, weightKg: Int): CommandOutcome {
        profileMale = sex == 1
        profileAge = age
        profileHeightCm = heightCm
        profileWeightKg = weightKg
        return writeProfile()
    }

    override suspend fun setUserName(name: String): CommandOutcome =
        CommandOutcome.Failed("V Band не поддерживает имя профиля")

    private suspend fun writeProfile(): CommandOutcome {
        val payload = NpCommands.profile(profileWeightKg, profileAge, profileHeightCm, profileMale, stepGoal)
        val outcome = command(payload, 0x82, 2_500, sub = 1)
        if (outcome.isSuccess) {
            updateVband { s ->
                s.copy(
                    profile = VbandProfile(
                        rawHex = Np.hex(payload),
                        weightKg = profileWeightKg.toDouble(),
                        age = profileAge,
                        heightCm = profileHeightCm,
                        sex = if (profileMale) 1 else 0,
                        goalSteps = stepGoal,
                    ),
                )
            }
        }
        return outcome
    }

    override suspend fun setHeartRateSensor(enabled: Boolean): CommandOutcome = startMeasurement(0, enabled)
    override suspend fun startSpo2(enabled: Boolean): CommandOutcome = startMeasurement(2, enabled)
    override suspend fun startBloodPressure(enabled: Boolean): CommandOutcome = startMeasurement(1, enabled)

    suspend fun startMeasurement(type: Int, start: Boolean): CommandOutcome {
        val payload = if (start) NpCommands.startMeasure(type) else NpCommands.stopMeasure(type)
        val outcome = command(payload, MEASURE_STATUS, 2_500)
        if (outcome.isSuccess) {
            updateVband { s ->
                val current = s.measurement ?: VbandMeasurement()
                s.copy(measurement = current.copy(type = type, running = start))
            }
        }
        return outcome
    }

    suspend fun startTempMeasurement(start: Boolean): CommandOutcome {
        val outcome = command(NpCommands.measureTemp(start), MEASURE_TEMP_STATUS, 2_500)
        if (outcome.isSuccess) {
            updateVband { s -> s.copy(measurement = (s.measurement ?: VbandMeasurement()).copy(type = 5, running = start)) }
        }
        return outcome
    }

    suspend fun readSettings(sub: Int): CommandOutcome =
        withRetry { command(NpCommands.readSettings(sub), RSP_SETTINGS, 2_500, sub) }

    suspend fun writeNotificationSettings(settings: VbandNotificationSettings): CommandOutcome {
        val cfg = NpNotificationSettings(
            skype = settings.skype, line = settings.line, call = settings.call, sms = settings.sms,
            wechat = settings.wechat, qq = settings.qq, kakao = settings.kakao, facebook = settings.facebook,
            twitter = settings.twitter, whatsapp = settings.whatsapp, linkedin = settings.linkedin,
            viber = settings.viber, instagram = settings.instagram, messenger = settings.messenger,
            other = settings.other, lightScreen = settings.lightScreen, hrCycle = settings.hrMeasureCycle,
            hrDurationMin = settings.heartCycleMinutes,
        )
        val outcome = withRetry { command(NpCommands.notificationSettings(cfg), 0x82, 2_500, sub = 2) }
        if (outcome.isSuccess) {
            delay(200)
            readSettings(2)
        }
        return outcome
    }

    suspend fun writeReminders(reminders: VbandReminders): CommandOutcome {
        val cfg = NpRemindSettings(
            sedentaryEnabled = reminders.sedentaryEnabled,
            sedentaryIntervalMin = reminders.sedentaryIntervalMinutes,
            sedentaryStartHour = reminders.sedentaryStartMinutes / 60,
            sedentaryStartMinute = reminders.sedentaryStartMinutes % 60,
            sedentaryEndHour = reminders.sedentaryEndMinutes / 60,
            sedentaryEndMinute = reminders.sedentaryEndMinutes % 60,
            dndEnabled = reminders.dndEnabled,
            dndStartHour = reminders.dndStartMinutes / 60,
            dndStartMinute = reminders.dndStartMinutes % 60,
            dndEndHour = reminders.dndEndMinutes / 60,
            dndEndMinute = reminders.dndEndMinutes % 60,
            waterEnabled = reminders.waterEnabled,
            waterIntervalMin = reminders.waterIntervalMinutes,
            waterStartHour = reminders.waterStartMinutes / 60,
            waterStartMinute = reminders.waterStartMinutes % 60,
            waterEndHour = reminders.waterEndMinutes / 60,
            waterEndMinute = reminders.waterEndMinutes % 60,
        )
        val outcome = withRetry { command(NpCommands.remindSettings(cfg), 0x82, 2_500, sub = 4) }
        if (outcome.isSuccess) {
            delay(200)
            readSettings(4)
        }
        return outcome
    }

    override suspend fun setWaterReminder(
        enabled: Boolean,
        startHour: Int,
        endHour: Int,
        intervalMinutes: Int,
        daysMask: Int,
        lunchBreak: Boolean,
    ): CommandOutcome {
        val current = _snapshot.value.vband?.reminders ?: VbandReminders(rawHex = "")
        return writeReminders(
            current.copy(
                waterEnabled = enabled,
                waterStartMinutes = startHour * 60,
                waterEndMinutes = endHour * 60,
                waterIntervalMinutes = intervalMinutes,
            ),
        )
    }

    override suspend fun setSedentary(
        startHour: Int,
        endHour: Int,
        intervalMinutes: Int,
        threshold: Int,
        daysMask: Int,
        enabled: Boolean,
        lunchBreak: Boolean,
    ): CommandOutcome {
        val current = _snapshot.value.vband?.reminders ?: VbandReminders(rawHex = "")
        return writeReminders(
            current.copy(
                sedentaryEnabled = enabled,
                sedentaryStartMinutes = startHour * 60,
                sedentaryEndMinutes = endHour * 60,
                sedentaryIntervalMinutes = intervalMinutes,
            ),
        )
    }

    override suspend fun setDnd(enabled: Boolean, startMinutes: Int, endMinutes: Int): CommandOutcome {
        val current = _snapshot.value.vband?.reminders ?: VbandReminders(rawHex = "")
        return writeReminders(current.copy(dndEnabled = enabled, dndStartMinutes = startMinutes, dndEndMinutes = endMinutes))
    }

    suspend fun writeAlarmsVband(alarms: List<VbandAlarm>): CommandOutcome {
        if (alarms.size > 3) return CommandOutcome.Failed("V Band поддерживает 3 будильника")
        val slots = (0 until 3).map { i -> alarms.firstOrNull { it.index == i } ?: VbandAlarm(i, false, 0, 0, 0) }
        val payload = NpCommands.alarms(slots.map { NpAlarm(it.enabled, it.hour, it.minute, it.daysMask) })
        val outcome = withRetry { command(payload, 0x82, 2_500, sub = 3) }
        if (!outcome.isSuccess) return outcome
        delay(250)
        readSettings(3)
        val actual = (0 until 3).map { i ->
            _snapshot.value.vband?.alarms?.firstOrNull { it.index == i } ?: VbandAlarm(i, false, 0, 0, 0)
        }
        val mismatch = slots.zip(actual).any { (want, got) ->
            want.enabled != got.enabled || want.hour != got.hour || want.minute != got.minute ||
                (want.daysMask and 0x7F) != (got.daysMask and 0x7F)
        }
        return if (mismatch) CommandOutcome.Failed("readback mismatch") else outcome
    }

    override suspend fun writeAlarms(alarms: List<AlarmWrite>): CommandOutcome {
        val slots = alarms.take(3).mapIndexed { i, a ->
            VbandAlarm(index = i, enabled = true, hour = a.hour, minute = a.minute, daysMask = a.daysMask)
        }
        return writeAlarmsVband(slots)
    }

    suspend fun setAlarmName(index: Int, name: String): CommandOutcome {
        if (index !in 0..2) return CommandOutcome.Failed("Alarm index")
        if (!writeRaw(NpCommands.alarmName(index, name))) return CommandOutcome.Failed("write failed")
        updateVband { s -> s.copy(alarmNames = s.alarmNames + (index to name)) }
        return CommandOutcome.Acked(0x74, index)
    }

    suspend fun setDisconnectReminder(enabled: Boolean): CommandOutcome {
        if (!writeRaw(NpCommands.disconnectReminder(enabled))) return CommandOutcome.Failed("write failed")
        updateVband { it.copy(disconnectReminder = enabled) }
        return CommandOutcome.Acked(0x70, if (enabled) 1 else 0)
    }

    suspend fun setTemperatureMonitoring(enabled: Boolean, intervalMinutes: Int): CommandOutcome {
        if (!writeRaw(NpCommands.tempPeriodic(enabled, intervalMinutes))) return CommandOutcome.Failed("write failed")
        updateVband { it.copy(temperatureMonitoring = enabled) }
        return CommandOutcome.Acked(0x6E, if (enabled) 1 else 0)
    }

    suspend fun setDialStyle(style: Int, dateSwitch: Boolean): CommandOutcome {
        if (!writeRaw(NpCommands.dialStyle(style, dateSwitch))) return CommandOutcome.Failed("write failed")
        return CommandOutcome.Acked(0x69, style)
    }

    override suspend fun setCameraMode(enabled: Boolean): CommandOutcome =
        command(NpCommands.camera(enabled), RSP_CAMERA, 2_000, sub = if (enabled) 1 else 0)

    override suspend fun setUnits(metric: Boolean): CommandOutcome {
        val outcome = command(NpCommands.units(if (metric) 0 else 1), 0x91, 2_000)
        if (outcome.isSuccess) updateVband { it.copy(metricUnits = metric) }
        return outcome
    }

    override suspend fun syncContacts(contacts: List<Contact>): CommandOutcome {
        if (_state.value.status != ConnectionStatus.READY) return CommandOutcome.NotConnected
        // U77Plus advertises sync contacts in 83 but ignores 0x66 (official V Band gets no ack either).
        return CommandOutcome.Failed("V Band: firmware does not accept contacts")
    }

    // ---- History streams ----

    private suspend fun readStepsDay(date: LocalDate): CommandOutcome {
        val frames = exchange(
            frames = listOf(NpCommands.stepsDay(date)),
            match = { it[0].toInt() and 0xFF == 0x93 },
            done = { it.size > 4 && (it[4].toInt() and 0xFF) == 0xFF },
            timeoutMs = 4_000,
        )
        val outcome = if (frames.isNullOrEmpty()) {
            if (frames == null) CommandOutcome.Failed("write failed") else CommandOutcome.Timeout
        } else {
            CommandOutcome.Data(0x93, 0, frames.last())
        }
        if (!frames.isNullOrEmpty()) {
            val records = frames.mapNotNull { frame -> NpParsers.parseStepChunk(frame) }.map { chunk ->
                VbandStepsRecord(
                    hour = chunk.hour,
                    steps = chunk.steps,
                    calories = chunk.calories,
                    distanceMeters = chunk.distanceMeters.toInt(),
                    activeMinutes = chunk.activeMinutes,
                )
            }
            val day = VbandStepsDay(Np.hex(frames.last()), date.year, date.monthValue, date.dayOfMonth, records)
            updateVband { it.copy(stepsDay = day) }
            publishActivity(day)
        }
        return outcome
    }

    /** Mirror V Band steps into the shared snapshot.activity as hourly slots for common charts. */
    private fun publishActivity(day: VbandStepsDay) {
        val hours = (0..23).map { h ->
            val record = day.records.firstOrNull { it.hour == h }
            com.openwatch.core.ActivityHour(
                hour = h,
                steps = record?.steps ?: 0,
                distanceRaw = record?.distanceMeters ?: 0,
                caloriesRaw = (record?.calories ?: 0).toLong(),
            )
        }
        val activity = ActivityDay(day.rawHex, day.year, day.month, day.day, hours)
        _snapshot.update { snap ->
            snap.copy(activity = activity, activityUpdatedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())
        }
        _events.tryEmit(WatchEvent.ActivityDayData(activity))
    }

    private suspend fun readSleepDay(date: LocalDate): CommandOutcome {
        val frames = exchange(
            frames = listOf(NpCommands.sleepDay(date)),
            match = { it[0].toInt() and 0xFF == 0x95 },
            done = { NpParsers.parseSleep(it)?.endOfDay == true },
            timeoutMs = 3_500,
        )
        val outcome = if (frames.isNullOrEmpty()) {
            if (frames == null) CommandOutcome.Failed("write failed") else CommandOutcome.Timeout
        } else {
            CommandOutcome.Data(0x95, 0, frames.last())
        }
        if (!frames.isNullOrEmpty()) {
            val records = frames.flatMap { frame -> NpParsers.parseSleep(frame)?.records.orEmpty() }
                .map { VbandSleepRecord(it.timestamp, it.durationMin, it.type) }
            val day = VbandSleepDay(Np.hex(frames.last()), date.year, date.monthValue, date.dayOfMonth, records)
            updateVband { it.copy(sleepDay = day) }
        }
        return outcome
    }

    private suspend fun readHealthDay(date: LocalDate): CommandOutcome {
        val frames = exchange(
            frames = listOf(NpCommands.healthDay(date)),
            match = { it[0].toInt() and 0xFF == 0x96 },
            done = { NpParsers.parseHealth(it)?.endOfDay == true },
            timeoutMs = 3_500,
        )
        val outcome = if (frames.isNullOrEmpty()) {
            if (frames == null) CommandOutcome.Failed("write failed") else CommandOutcome.Timeout
        } else {
            CommandOutcome.Data(0x96, 0, frames.last())
        }
        if (!frames.isNullOrEmpty()) {
            val records = frames.flatMap { frame -> NpParsers.parseHealth(frame)?.records.orEmpty() }
                .map { VbandHealthRecord(it.timestamp, it.heartRate, it.bpHigh, it.bpLow, it.spo2) }
            val day = VbandHealthDay(Np.hex(frames.last()), date.year, date.monthValue, date.dayOfMonth, records)
            updateVband { it.copy(healthDay = day) }
        }
        return outcome
    }

    private suspend fun readTempDay(date: LocalDate): CommandOutcome {
        val frames = exchange(
            frames = listOf(NpCommands.tempDay(date)),
            match = { it[0].toInt() and 0xFF == 0x9A },
            done = { NpParsers.parseTemp(it)?.endOfDay == true },
            timeoutMs = 3_500,
        )
        val outcome = if (frames.isNullOrEmpty()) {
            if (frames == null) CommandOutcome.Failed("write failed") else CommandOutcome.Timeout
        } else {
            CommandOutcome.Data(0x9A, 0, frames.last())
        }
        if (!frames.isNullOrEmpty()) {
            val records = frames.flatMap { frame -> NpParsers.parseTemp(frame)?.records.orEmpty() }
                .map { VbandTemperatureRecord(it.timestamp, it.temperatureC) }
            val day = VbandTemperatureDay(Np.hex(frames.last()), date.year, date.monthValue, date.dayOfMonth, records)
            updateVband { it.copy(temperatureDay = day) }
        }
        return outcome
    }

    // ---- Connection helpers ----

    private fun scheduleReconnect(reason: String) {
        if (userDisconnect) return
        val address = lastAddress ?: run {
            setState(ConnectionStatus.FAILED, reason = reason)
            return
        }
        if (!reconnectPolicy.canRetry(reconnectAttempt)) {
            reconnectAttempt = (reconnectPolicy.maxAttempts - 1).coerceAtLeast(0)
        }
        reconnectAttempt++
        val delayMs = reconnectPolicy.delayFor(reconnectAttempt)
        setState(
            ConnectionStatus.RECONNECTING,
            reason = reason,
            attempt = reconnectAttempt,
            nextRetryInMs = delayMs,
        )
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(delayMs)
            reconnectJob = null
            connectMutex.withLock {
                if (!userDisconnect) connectInternal(address, lastName)
            }
        }
    }

    private fun cancelReconnect() {
        reconnectJob?.cancel()
        reconnectJob = null
    }

    private fun teardown() {
        autoSyncJob?.cancel()
        autoSyncJob = null
        handshakeJob?.cancel()
        handshakeJob = null
        collectors.forEach { it.cancel() }
        collectors.clear()
        awaiting?.deferred?.complete(Unit)
        awaiting = null
        val current = transport
        transport = null
        current?.close()
    }

    private fun setState(
        status: ConnectionStatus,
        name: String? = lastName,
        address: String? = lastAddress,
        reason: String? = null,
        attempt: Int = 0,
        nextRetryInMs: Long? = null,
    ) {
        _state.value = ConnectionState(status, name, address, reason, attempt, nextRetryInMs)
        log(LogEntry.Direction.SYSTEM, "state", "${status.name} ${reason ?: ""}".trim())
    }

    private fun log(direction: LogEntry.Direction, label: String, hex: String) {
        _logs.tryEmit(LogEntry(System.currentTimeMillis(), direction, label, hex))
    }

    private fun bluetoothEnabled(): Boolean {
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter?.isEnabled == true
    }

    private fun hasConnectPermission(): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 31) return true
        return ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("UnregisterReceiver")
    override fun close() {
        userDisconnect = true
        generation++
        cancelReconnect()
        runCatching { appContext.unregisterReceiver(bluetoothReceiver) }
        teardown()
    }
}

private fun isVbandNotificationAllowed(s: VbandNotificationSettings, type: Int): Boolean = when (type) {
    0 -> s.call
    1 -> s.sms
    2 -> s.wechat
    3 -> s.qq
    5 -> s.facebook
    6 -> s.twitter
    7 -> s.whatsapp
    8 -> s.linkedin
    9 -> s.skype
    10 -> s.line
    11 -> s.kakao
    12 -> s.viber
    13 -> s.instagram
    15 -> s.messenger
    else -> s.other
}

private fun allowVbandNotification(s: VbandNotificationSettings, type: Int): VbandNotificationSettings = when (type) {
    0 -> s.copy(call = true)
    1 -> s.copy(sms = true)
    2 -> s.copy(wechat = true)
    3 -> s.copy(qq = true)
    5 -> s.copy(facebook = true)
    6 -> s.copy(twitter = true)
    7 -> s.copy(whatsapp = true)
    8 -> s.copy(linkedin = true)
    9 -> s.copy(skype = true)
    10 -> s.copy(line = true)
    11 -> s.copy(kakao = true)
    12 -> s.copy(viber = true)
    13 -> s.copy(instagram = true)
    15 -> s.copy(messenger = true)
    else -> s.copy(other = true)
}

private fun vbandType(app: NotificationApp): Int = when (app) {
    NotificationApp.CALL -> 0
    NotificationApp.SMS -> 1
    NotificationApp.WECHAT -> 2
    NotificationApp.QQ -> 3
    NotificationApp.FACEBOOK -> 5
    NotificationApp.TWITTER -> 6
    NotificationApp.WHATSAPP -> 7
    NotificationApp.LINKEDIN -> 8
    NotificationApp.SKYPE -> 9
    NotificationApp.LINE -> 10
    NotificationApp.KAKAO -> 11
    NotificationApp.VIBER -> 12
    NotificationApp.INSTAGRAM -> 13
    NotificationApp.MESSENGER -> 15
    NotificationApp.TELEGRAM -> 16
    else -> 14
}

private fun NpFunctions.toVband(rawHex: String) = VbandFeatures(
    rawHex = rawHex,
    name = deviceName,
    platform = firmPlatform,
    model = firmModel,
    heartRate = hasHeartRate,
    bloodPressure = hasBloodPressure,
    spo2 = hasSpo2,
    ota = hasOta,
    weather = hasWeather,
    clockCount = clockCount,
    remind = hasRemind,
    step = hasStep,
    sleep = hasSleep,
    contacts = hasSyncContacts,
    customDial = hasCustomDial,
    moreDial = hasMoreDial,
    unit = hasUnit,
    temperature = hasTemp,
    mtuChange = hasMtuChange,
    bloodSugar = hasBloodSugar,
    telegram = hasTelegram,
)

private fun NpNotificationSettings.toVband(rawHex: String) = VbandNotificationSettings(
    rawHex = rawHex,
    call = call,
    sms = sms,
    wechat = wechat,
    qq = qq,
    kakao = kakao,
    facebook = facebook,
    twitter = twitter,
    whatsapp = whatsapp,
    linkedin = linkedin,
    viber = viber,
    instagram = instagram,
    messenger = messenger,
    other = other,
    skype = skype,
    line = line,
    lightScreen = lightScreen,
    hrMeasureCycle = hrCycle,
    heartCycleMinutes = hrDurationMin,
)

private fun NpRemindSettings.toVband(rawHex: String) = VbandReminders(
    rawHex = rawHex,
    sedentaryEnabled = sedentaryEnabled,
    sedentaryIntervalMinutes = sedentaryIntervalMin,
    sedentaryStartMinutes = sedentaryStartHour * 60 + sedentaryStartMinute,
    sedentaryEndMinutes = sedentaryEndHour * 60 + sedentaryEndMinute,
    dndEnabled = dndEnabled,
    dndStartMinutes = dndStartHour * 60 + dndStartMinute,
    dndEndMinutes = dndEndHour * 60 + dndEndMinute,
    waterEnabled = waterEnabled,
    waterIntervalMinutes = waterIntervalMin,
    waterStartMinutes = waterStartHour * 60 + waterStartMinute,
    waterEndMinutes = waterEndHour * 60 + waterEndMinute,
)
