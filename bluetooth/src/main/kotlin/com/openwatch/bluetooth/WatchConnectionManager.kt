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
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.content.ContextCompat
import com.openwatch.core.ActivityDay
import com.openwatch.core.AlarmWrite
import com.openwatch.core.BatteryState
import com.openwatch.core.CommandOutcome
import com.openwatch.core.ConnectionState
import com.openwatch.core.Contact
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.DailyWeather
import com.openwatch.core.DeviceInfo
import com.openwatch.core.Feature
import com.openwatch.core.Features
import com.openwatch.core.GattServiceInfo
import com.openwatch.core.LogEntry
import com.openwatch.core.QueryResult
import com.openwatch.core.ReconnectPolicy
import com.openwatch.core.WatchDevice
import com.openwatch.core.WatchEvent
import com.openwatch.core.WatchFaces
import com.openwatch.core.WatchSnapshot
import com.openwatch.protocol.Hry
import com.openwatch.protocol.HryCommands
import com.openwatch.protocol.HryFace
import com.openwatch.protocol.HryFaceLayout
import com.openwatch.protocol.HryFrame
import com.openwatch.protocol.HryOta
import com.openwatch.protocol.HryParsers
import com.openwatch.protocol.OtaResponse
import com.openwatch.protocol.OtaResponseAssembler
import com.openwatch.protocol.HrySession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicBoolean

class WatchConnectionManager(
    context: Context,
    private val scope: CoroutineScope,
) : WatchDevice, AutoCloseable {
    private val reconnectPolicy = ReconnectPolicy()
    private var activityRefreshJob: Job? = null
    private var handshakeJob: Job? = null
    private var autoSyncJob: Job? = null
    @Volatile private var historyEndWaiter: CompletableDeferred<Unit>? = null
    private val refreshMutex = Mutex()

    private val appContext = context.applicationContext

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
    private val connectInProgress = AtomicBoolean(false)

    @Volatile private var transport: AndroidBleTransport? = null
    @Volatile private var session: HrySession? = null
    private val collectors = mutableListOf<Job>()
    private var reconnectJob: Job? = null
    private var generation = 0

    @Volatile private var lastAddress: String? = null
    @Volatile private var lastName: String? = null
    @Volatile private var userDisconnect = false
    private var reconnectAttempt = 0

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
        val currentTransport = AndroidBleTransport(appContext, scope)
        val currentSession = HrySession(currentTransport, scope)
        transport = currentTransport
        session = currentSession
        collectors += scope.launch {
            currentTransport.events.collect { event -> onTransportEvent(currentGeneration, event) }
        }
        collectors += scope.launch {
            currentSession.frames.collect { frame ->
                _events.tryEmit(HryParsers.event(frame))
                when {
                    frame.command == Hry.CMD_ACTIVITY && frame.key == 0x02 -> {
                        HryParsers.activity(frame.payload)?.let { day -> applyActivity(day) }
                    }
                    frame.command == Hry.CMD_ACTIVITY && frame.key == 0x08 -> {
                        historyEndWaiter?.complete(Unit)
                    }
                    frame.command == Hry.CMD_FACE && frame.key == 0x09 -> {
                        val codeBytes = if (_features.value?.contains(Feature.CODE_8BYTES) == true) 8 else 2
                        HryParsers.watchFaces(frame.payload, codeBytes)?.let { parsed ->
                            _faces.value = parsed
                            _snapshot.update { it.copy(faces = parsed, updatedAt = System.currentTimeMillis()) }
                        }
                    }
                    frame.command == 0x08 && frame.key == 0x10 -> {
                        _snapshot.update {
                            it.copy(alarms = HryParsers.alarms(frame.payload), updatedAt = System.currentTimeMillis())
                        }
                    }
                    frame.command == 0x09 && frame.key == 0x09 -> {
                        HryParsers.settings(frame.payload)?.let { parsed ->
                            _snapshot.update {
                                it.copy(settings = parsed, updatedAt = System.currentTimeMillis())
                            }
                        }
                    }
                    frame.command == 0x11 && frame.key == 0x11 -> {
                        HryParsers.waterReminder(frame.payload)?.let { parsed ->
                            _snapshot.update {
                                it.copy(water = parsed, updatedAt = System.currentTimeMillis())
                            }
                        }
                    }
                    frame.command == Hry.KEY_NOTIFICATION && frame.key == 0x12 -> {
                        _snapshot.update {
                            it.copy(
                                notifications = HryParsers.notificationSettings(frame.payload),
                                updatedAt = System.currentTimeMillis(),
                            )
                        }
                    }
                }
            }
        }
        currentSession.start()
        connectInProgress.set(true)
        setState(ConnectionStatus.CONNECTING, name = name, address = address, reason = null)
        try {
            currentTransport.connect(address)
            if (currentGeneration != generation) return
            if (!currentTransport.isOpen) throw IOException("connection lost during setup")
            _info.update { current ->
                (current ?: DeviceInfo()).copy(
                    name = name ?: current?.name ?: "HryFine",
                    address = address,
                )
            }
            reconnectAttempt = 0
            // Enable every channel before READY so notifications are not ACKed and dropped.
            if (_features.value?.contains(Feature.NEW_MSG_SETTINGS) == true) {
                runCatching { enableAllNotifications() }
            }
            handshakeJob = scope.launch { handshake() }
            setState(ConnectionStatus.READY, name = name, address = address)
            startActivityRefreshLoop()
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
        syncTime()
        readDeviceInfo()
        runCatching { sessionOrNull()?.execute(HryCommands.setCameraMode(false), timeoutMs = 2_000) }
        runCatching { readWatchFaces() }
        sessionOrNull()?.let { current ->
            runCatching {
                current.execute(
                    HryCommands.enableRealtimeActivity(true),
                    expectData = false,
                    timeoutMs = 5_000,
                )
            }
            runCatching { syncAllActivityHistory() }
        }
    }

    private suspend fun syncAllActivityHistory(): CommandOutcome {
        val current = sessionOrNull() ?: return CommandOutcome.NotConnected
        val end = CompletableDeferred<Unit>()
        historyEndWaiter = end
        return try {
            val started = current.execute(
                HryCommands.startActivitySync(),
                expectData = false,
                timeoutMs = 5_000,
            )
            withTimeoutOrNull(15_000) { end.await() }
            started
        } finally {
            if (historyEndWaiter === end) historyEndWaiter = null
        }
    }

    private fun startActivityRefreshLoop() {
        activityRefreshJob?.cancel()
        activityRefreshJob = scope.launch {
            while (isActive) {
                delay(5 * 60_000L)
                if (_state.value.status == ConnectionStatus.READY) {
                    requestActivity()
                }
            }
        }
    }

    private fun startAutoSyncLoop() {
        autoSyncJob?.cancel()
        autoSyncJob = scope.launch {
            handshakeJob?.join()
            while (isActive) {
                if (_state.value.status == ConnectionStatus.READY) {
                    runCatching { refreshSnapshot() }
                }
                delay(15 * 60_000L)
            }
        }
    }

    private fun applyActivity(day: ActivityDay) {
        val today = LocalDate.now()
        if (day.year != today.year || day.month != today.monthValue || day.day != today.dayOfMonth) {
            return
        }
        _snapshot.update { snap ->
            snap.copy(
                activity = day,
                activityUpdatedAt = System.currentTimeMillis(),
                rawResults = snap.rawResults + ("activity" to day.rawHex),
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    private fun onTransportEvent(currentGeneration: Int, event: TransportEvent) {
        if (currentGeneration != generation) return
        when (event) {
            is TransportEvent.Log -> _logs.tryEmit(event.entry)
            is TransportEvent.Battery -> {
                _battery.value = BatteryState(event.percent, System.currentTimeMillis())
            }
            is TransportEvent.FeatureBlock -> {
                HryParsers.features(event.bytes)?.let { parsed ->
                    _features.value = parsed
                    log(LogEntry.Direction.SYSTEM, "capabilities", parsed.rawHex)
                }
            }
            is TransportEvent.StandardInfo -> {
                _info.update { current ->
                    val base = current ?: DeviceInfo()
                    base.copy(
                        manufacturer = event.manufacturer ?: base.manufacturer,
                        model = event.model ?: base.model,
                        firmware = event.firmware ?: base.firmware,
                        hardware = event.hardware ?: base.hardware,
                        serial = event.serial ?: base.serial,
                    )
                }
            }
            is TransportEvent.GattInventory -> {
                _gatt.value = event.services
                log(
                    LogEntry.Direction.SYSTEM,
                    "gatt inventory",
                    "${event.services.size} services, ${event.services.sumOf { it.characteristics.size }} characteristics",
                )
            }
            is TransportEvent.Mtu -> {
                _mtu.value = event.value
                log(LogEntry.Direction.SYSTEM, "mtu", "${event.value}")
            }
            is TransportEvent.Ready -> {
                _mtu.value = event.mtu
                log(LogEntry.Direction.SYSTEM, "ready", "rx=${event.rx} mtu=${event.mtu}")
            }
            is TransportEvent.Disconnected -> {
                if (connectInProgress.get()) return
                if (_state.value.status == ConnectionStatus.READY) {
                    log(LogEntry.Direction.SYSTEM, "disconnected", event.reason)
                    setState(ConnectionStatus.DISCONNECTED, reason = event.reason)
                    scheduleReconnect(event.reason)
                }
            }
        }
    }

    private fun scheduleReconnect(reason: String) {
        if (userDisconnect) return
        val address = lastAddress ?: run {
            setState(ConnectionStatus.FAILED, reason = reason)
            return
        }
        // Keep trying while the user has not explicitly disconnected. The
        // previous 5-attempt cap left the background service stopped forever
        // after a short out-of-range period.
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
        activityRefreshJob?.cancel()
        activityRefreshJob = null
        autoSyncJob?.cancel()
        autoSyncJob = null
        handshakeJob?.cancel()
        handshakeJob = null
        collectors.forEach { it.cancel() }
        collectors.clear()
        val currentSession = session
        session = null
        currentSession?.stop()
        val currentTransport = transport
        transport = null
        currentTransport?.close()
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

    private fun sessionOrNull(): HrySession? = session

    override suspend fun syncTime(): CommandOutcome {
        val outcome = sessionOrNull()?.execute(HryCommands.timeSync(LocalDateTime.now())) ?: CommandOutcome.NotConnected
        if (outcome.isSuccess) _lastSyncAt.value = System.currentTimeMillis()
        return outcome
    }

    override suspend fun findWatch(): CommandOutcome {
        val current = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = current.execute(HryCommands.findWatch(true))
        if (outcome.isSuccess) {
            scope.launch {
                delay(1_500)
                runCatching { current.execute(HryCommands.findWatch(false), timeoutMs = 2_000) }
            }
        }
        return outcome
    }

    override suspend fun readDeviceInfo(): CommandOutcome {
        val outcome = sessionOrNull()?.execute(
            HryCommands.queryDeviceInfo(),
            expectData = true,
            timeoutMs = 5_000,
        ) ?: CommandOutcome.NotConnected
        if (outcome is CommandOutcome.Data) {
            HryParsers.deviceInfo(outcome.payload)?.let { parsed ->
                _info.update { current ->
                    (current ?: DeviceInfo()).copy(
                        firmware = parsed.firmware ?: current?.firmware,
                        project = parsed.project ?: current?.project,
                    )
                }
            }
        }
        return outcome
    }

    override suspend fun readFeatures(): CommandOutcome {
        // 19/00 is ACK-only on this device; 2A28 already provides the bitmap.
        val outcome = sessionOrNull()?.execute(
            HryCommands.queryFeatures(),
            expectData = false,
            timeoutMs = 1_500,
        ) ?: CommandOutcome.NotConnected
        if (outcome is CommandOutcome.Data) {
            HryParsers.features(outcome.payload)?.let { _features.value = it }
        }
        return outcome
    }

    override suspend fun readWatchFaces(): CommandOutcome {
        val outcome = sessionOrNull()?.execute(HryCommands.queryWatchFaces(), expectData = true)
            ?: CommandOutcome.NotConnected
        if (outcome is CommandOutcome.Data) {
            val codeBytes = if (_features.value?.contains(Feature.CODE_8BYTES) == true) 8 else 2
            HryParsers.watchFaces(outcome.payload, codeBytes)?.let {
                _faces.value = it
                _snapshot.update { snap -> snap.copy(faces = it, updatedAt = System.currentTimeMillis()) }
            }
        }
        return outcome
    }

    override suspend fun refreshSnapshot(): List<QueryResult> {
        // The handshake owns the session first; overlapping it with the sweep
        // produced timeouts on fragmented F3/settings/alarm replies.
        handshakeJob?.let { job ->
            withTimeoutOrNull(30_000) { job.join() }
            if (job.isActive) job.cancel()
        }
        return refreshMutex.withLock { refreshSnapshotInternal() }
    }

    private suspend fun refreshSnapshotInternal(): List<QueryResult> {
        if (_state.value.status != ConnectionStatus.READY) {
            withTimeoutOrNull(15_000) {
                _state.first { it.status == ConnectionStatus.READY }
            }
        }
        if (_state.value.status != ConnectionStatus.READY) {
            return listOf(QueryResult("connection", CommandOutcome.NotConnected))
        }
        val current = sessionOrNull() ?: return listOf(QueryResult("connection", CommandOutcome.NotConnected))
        val results = mutableListOf<QueryResult>()
        var snap = _snapshot.value
        val raw = snap.rawResults.toMutableMap()
        var alive = true

        suspend fun query(id: String, frame: HryFrame, expectData: Boolean = true, timeoutMs: Long = 2_500): CommandOutcome {
            if (!alive) return CommandOutcome.NotConnected
            log(LogEntry.Direction.SYSTEM, "query", id)
            // The transport write can outlive its own timeout; cap the whole query.
            val outcome = withTimeoutOrNull(timeoutMs + 2_000) {
                current.execute(frame, expectData = expectData, timeoutMs = timeoutMs)
            } ?: CommandOutcome.Timeout
            results += QueryResult(
                id = id,
                outcome = outcome,
                payloadHex = (outcome as? CommandOutcome.Data)?.payload?.let { Hry.hex(it) },
            )
            val kind = when (outcome) {
                is CommandOutcome.Data -> "data ${outcome.payload.size}B"
                is CommandOutcome.Acked -> "ack"
                CommandOutcome.Timeout -> "timeout"
                CommandOutcome.NotConnected -> "not connected"
                is CommandOutcome.Failed -> "failed: ${outcome.message}"
            }
            log(LogEntry.Direction.SYSTEM, "query $id", kind)
            if (outcome is CommandOutcome.Data) raw[id] = Hry.hex(outcome.payload)
            if (outcome is CommandOutcome.NotConnected) alive = false
            delay(150)
            return outcome
        }

        fun publishSnapshot() {
            _snapshot.update { current ->
                current.copy(
                    settings = snap.settings ?: current.settings,
                    alarms = snap.alarms ?: current.alarms,
                    // Never overwrite a newer 05/02 from the collector with the sweep's local copy.
                    activity = current.activity,
                    water = snap.water ?: current.water,
                    faces = snap.faces ?: current.faces,
                    notifications = snap.notifications ?: current.notifications,
                    sedentary = snap.sedentary ?: current.sedentary,
                    customFace = snap.customFace ?: current.customFace,
                    otaIdentity = snap.otaIdentity ?: current.otaIdentity,
                    productIdentity = snap.productIdentity ?: current.productIdentity,
                    rawResults = current.rawResults + raw,
                    updatedAt = System.currentTimeMillis(),
                )
            }
        }

        try {
            val settings = query("settings", HryCommands.querySettings(), timeoutMs = 8_000)
            if (settings is CommandOutcome.Data) {
                HryParsers.settings(settings.payload)?.let {
                    snap = snap.copy(settings = it)
                    publishSnapshot()
                }
            }
            val alarms = query("alarms", HryCommands.queryAlarms(), timeoutMs = 10_000)
            if (alarms is CommandOutcome.Data) {
                snap = snap.copy(alarms = HryParsers.alarms(alarms.payload))
                publishSnapshot()
            }
            val activity = query("activity", HryCommands.queryTodayActivity(), timeoutMs = 12_000)
            if (activity is CommandOutcome.Data) {
                HryParsers.activity(activity.payload)?.let { applyActivity(it) }
            }
            val water = query("water", HryCommands.queryWaterReminder(), timeoutMs = 8_000)
            if (water is CommandOutcome.Data) {
                HryParsers.waterReminder(water.payload)?.let {
                    snap = snap.copy(water = it)
                    publishSnapshot()
                }
            }
            val notifications = query("notifications", HryCommands.queryNotificationSettings(), timeoutMs = 5_000)
            if (notifications is CommandOutcome.Data) {
                snap = snap.copy(notifications = HryParsers.notificationSettings(notifications.payload))
                publishSnapshot()
            }
        } finally {
            // Publish partial results even if a later query stalls or is cancelled.
            publishSnapshot()
        }
        log(LogEntry.Direction.SYSTEM, "snapshot", "${results.count { it.outcome is CommandOutcome.Data }} data / ${results.size}")
        return results
    }

    override suspend fun selectWatchFace(codeHex: String): CommandOutcome {
        val code = runCatching { Hry.parseHex(codeHex) }.getOrNull()
            ?: return CommandOutcome.Failed("Invalid face code")
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(HryCommands.selectWatchFace(code))
        if (outcome.isSuccess) {
            delay(300)
            // The watch ACKs selection but does not echo the new active code.
            readWatchFaces()
        }
        return outcome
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
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(
            HryCommands.setSedentary(startHour, endHour, intervalMinutes, threshold, daysMask, enabled, lunchBreak),
        )
        if (outcome.isSuccess) {
            delay(200)
            // 14/00 is ACK-only on this firmware; the settings block carries tag 3.
            refreshSettings(session)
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
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(
            HryCommands.waterReminder(startHour, endHour, intervalMinutes, daysMask, enabled, lunchBreak),
        )
        if (outcome.isSuccess) {
            delay(200)
            refreshWater(session)
        }
        return outcome
    }

    override suspend fun writeAlarms(alarms: List<AlarmWrite>): CommandOutcome {
        if (alarms.size > 5) return CommandOutcome.Failed("HryFine supports at most 5 alarms")
        val current = sessionOrNull() ?: return CommandOutcome.NotConnected
        val specs = alarms.map {
            com.openwatch.protocol.AlarmSpec(
                year = it.year,
                month = it.month,
                day = it.day,
                hour = it.hour,
                minute = it.minute,
                id = it.id,
                daysMask = it.daysMask,
            )
        }
        val outcome = current.execute(HryCommands.setAlarms(specs), timeoutMs = 6_000)
        if (!outcome.isSuccess) return outcome
        delay(250)
        refreshAlarms(current)
        val actual = _snapshot.value.alarms?.alarms.orEmpty()
        if (actual.size != alarms.size) {
            return CommandOutcome.Failed("readback: ${actual.size} alarms")
        }
        val mismatch = alarms.zip(actual).any { (want, got) ->
            want.hour != got.hour || want.minute != got.minute ||
                want.daysMask != got.repeatMask
        }
        return if (mismatch) CommandOutcome.Failed("readback mismatch") else outcome
    }

    override suspend fun setUnits(metric: Boolean): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(HryCommands.setUnits(metric))
        if (outcome.isSuccess) {
            delay(200)
            refreshSettings(session)
        }
        return outcome
    }

    /** Enable every notification channel on the watch, then read the filter back. */
    suspend fun enableAllNotifications(): CommandOutcome {
        val current = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = current.execute(HryCommands.enableAllNotifications())
        if (outcome.isSuccess) {
            delay(200)
            val read = current.execute(
                HryCommands.queryNotificationSettings(),
                expectData = true,
                timeoutMs = 5_000,
            )
            if (read is CommandOutcome.Data) {
                val parsed = HryParsers.notificationSettings(read.payload)
                _snapshot.update {
                    it.copy(notifications = parsed, updatedAt = System.currentTimeMillis())
                }
                log(LogEntry.Direction.SYSTEM, "notification filter", parsed.rawHex)
            }
        }
        return outcome
    }

    override suspend fun startSpo2(enabled: Boolean): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.startSpo2(enabled)) ?: CommandOutcome.NotConnected

    override suspend fun startBloodPressure(enabled: Boolean): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.startBloodPressure(enabled)) ?: CommandOutcome.NotConnected

    override suspend fun pushNotification(appType: Int, text: String): CommandOutcome =
        sessionOrNull()?.execute(
            HryCommands.notification(appType, text),
            timeoutMs = 10_000,
        ) ?: CommandOutcome.NotConnected

    override suspend fun pushWeather(spec: com.openwatch.core.WeatherSpec): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.weather(spec)) ?: CommandOutcome.NotConnected

    override suspend fun pushWeather7(days: List<DailyWeather>): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.weather7(days)) ?: CommandOutcome.NotConnected

    override suspend fun pushCall(active: Boolean, caller: String): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.incomingCall(active, caller)) ?: CommandOutcome.NotConnected

    override suspend fun setCameraMode(enabled: Boolean): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.setCameraMode(enabled)) ?: CommandOutcome.NotConnected

    override suspend fun setSos(name: String, number: String): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.setSos(name, number)) ?: CommandOutcome.NotConnected

    /**
     * HryFine DIY background: 0F/04 gives the face code/layout, 0F/05 with bgUpdate=1
     * makes the watch request the file (0F/06 01), then FF00 main=2 second=1 uploads
     * PAR (is565Bmp) or RLE watchBg.bin.
     */
    suspend fun uploadCustomFace(
        pixels: IntArray,
        width: Int,
        height: Int,
        onProgress: (sent: Int, total: Int) -> Unit = { _, _ -> },
        layout: HryFaceLayout? = null,
    ): CommandOutcome {
        handshakeJob?.let { job ->
            withTimeoutOrNull(20_000) { job.join() }
            if (job.isActive) job.cancel()
        }
        return refreshMutex.withLock {
            val currentTransport = transport ?: return@withLock CommandOutcome.NotConnected
            if (_state.value.status != ConnectionStatus.READY) return@withLock CommandOutcome.NotConnected
            val currentSession = sessionOrNull() ?: return@withLock CommandOutcome.NotConnected
            val features = _features.value
            val codeBytes = if (features?.contains(Feature.CODE_8BYTES) == true) 8 else 2
            val limit = _faces.value?.backgroundLimitBytes ?: _snapshot.value.faces?.backgroundLimitBytes
            val file = runCatching {
                HryFace.encodeBackgroundWithinLimit(
                    pixels,
                    width,
                    height,
                    is565Bmp = features?.contains(Feature.BMP_565) == true,
                    limitBytes = limit,
                ) { px, quality -> jpegRoundTrip(px, width, height, quality) }
            }.getOrElse { return@withLock CommandOutcome.Failed(it.message ?: "Не удалось закодировать фон") }
            if (limit != null && file.size.toLong() > limit) {
                return@withLock CommandOutcome.Failed("Фон больше лимита часов: ${file.size} > $limit байт")
            }
            val infoOutcome = currentSession.execute(
                HryCommands.queryCustomFace(),
                expectData = true,
                timeoutMs = 5_000,
            )
            val info = (infoOutcome as? CommandOutcome.Data)
                ?.let { HryParsers.customFace(it.payload, codeBytes) }
            if (info == null) {
                return@withLock if (infoOutcome is CommandOutcome.Data) {
                    CommandOutcome.Failed("Некорректный ответ 0F/04")
                } else {
                    infoOutcome
                }
            }
            val faceCode = runCatching { Hry.parseHex(info.faceCode) }.getOrNull()
                ?: return@withLock CommandOutcome.Failed("Некорректный код циферблата")
            val updateReady = CompletableDeferred<Unit>()
            val watcher = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                currentSession.frames.firstOrNull { frame ->
                    frame.command == Hry.CMD_FACE && frame.key == 0x06 &&
                        ((frame.payload.firstOrNull()?.toInt() ?: -1) and 0xFF) == 1
                }?.let { updateReady.complete(Unit) }
            }
            try {
                val send = currentSession.execute(
                    HryFace.setCustomFace(
                        faceCode = faceCode,
                        timeX = layout?.timeX ?: info.x,
                        timeY = layout?.timeY ?: info.y,
                        color = layout?.color ?: info.color,
                        aboveTime = layout?.aboveTime ?: info.aboveTimeRaw,
                        belowTime = layout?.belowTime ?: info.belowTimeRaw,
                        bgUpdate = 1,
                        codeBytes = codeBytes,
                    ),
                )
                if (!send.isSuccess) return@withLock send
                if (withTimeoutOrNull(6_000) { updateReady.await() } == null) {
                    return@withLock CommandOutcome.Failed("Часы не запросили загрузку фона (0F/06)")
                }
                onProgress(0, 1)
                transferOtaFile(currentTransport, HryOta.MAIN_PAPER, 1, file, onProgress)
            } finally {
                watcher.cancel()
            }
        }
    }

    /** Загрузка циферблата «как из магазина»: WF-файл по OTA main=5 second=1 (как HryFire). */
    suspend fun uploadWfFace(
        file: ByteArray,
        onProgress: (sent: Int, total: Int) -> Unit = { _, _ -> },
    ): CommandOutcome {
        if (sessionOrNull() == null) return CommandOutcome.NotConnected
        handshakeJob?.let { job ->
            withTimeoutOrNull(20_000) { job.join() }
            if (job.isActive) job.cancel()
        }
        return refreshMutex.withLock {
            val currentTransport = transport ?: return@withLock CommandOutcome.NotConnected
            if (_state.value.status != ConnectionStatus.READY) return@withLock CommandOutcome.NotConnected
            val outcome = transferOtaFile(currentTransport, HryOta.MAIN_FACE, 1, file, onProgress)
            if (outcome.isSuccess) runCatching { readWatchFaces() }
            outcome
        }
    }

    private fun jpegRoundTrip(pixels: IntArray, width: Int, height: Int, quality: Int): IntArray {
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        val bytes = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, bytes)
        bitmap.recycle()
        val decoded = BitmapFactory.decodeByteArray(bytes.toByteArray(), 0, bytes.size()) ?: return pixels
        val result = IntArray(width * height)
        decoded.getPixels(result, 0, width, 0, 0, width, height)
        decoded.recycle()
        return result
    }

    override suspend fun syncContacts(contacts: List<Contact>): CommandOutcome {
        val file = runCatching {
            HryOta.buildContactsFile(contacts.map { it.name to it.number })
        }.getOrElse { return CommandOutcome.Failed(it.message ?: "invalid contacts") }
        if (sessionOrNull() == null) return CommandOutcome.NotConnected
        handshakeJob?.let { job ->
            withTimeoutOrNull(20_000) { job.join() }
            if (job.isActive) job.cancel()
        }
        return refreshMutex.withLock {
            val currentTransport = transport ?: return@withLock CommandOutcome.NotConnected
            if (_state.value.status != ConnectionStatus.READY) return@withLock CommandOutcome.NotConnected
            transferOtaFile(currentTransport, HryOta.MAIN_CONTACT, 1, file)
        }
    }

    private suspend fun transferOtaFile(
        currentTransport: AndroidBleTransport,
        main: Int,
        second: Int,
        file: ByteArray,
        onProgress: (sent: Int, total: Int) -> Unit = { _, _ -> },
    ): CommandOutcome {
        val responses = Channel<OtaResponse>(Channel.UNLIMITED)
        val assembler = OtaResponseAssembler()
        val collector = scope.launch {
            currentTransport.otaIncoming.collect { chunk ->
                assembler.feed(chunk).forEach { responses.trySend(it) }
            }
        }
        suspend fun awaitResponse(
            timeoutMs: Long,
            accept: (OtaResponse) -> Boolean,
        ): OtaResponse? {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) return null
                val response = withTimeoutOrNull(remaining) { responses.receive() } ?: return null
                if (response is OtaResponse.Error) return response
                if (accept(response)) return response
            }
        }
        try {
            log(LogEntry.Direction.SYSTEM, "ota transfer", "main=$main second=$second size=${file.size}")
            runCatching { currentTransport.setNotifyEnabled(AndroidBleTransport.NUS_TX, false) }
            delay(100)
            val mtu = currentTransport.requestMtuSync(185)
            if (!currentTransport.setNotifyEnabled(AndroidBleTransport.OTA_NOTIFY, true)) {
                return CommandOutcome.Failed("OTA notify failed")
            }
            val requestedChunk = (mtu - 3).coerceAtLeast(20)
            if (!currentTransport.writeOta(HryOta.startFile(main, second, requestedChunk, file.size))) {
                return CommandOutcome.Failed("OTA start write failed")
            }
            val start = awaitResponse(10_000) { it is OtaResponse.Start || it is OtaResponse.Finish }
            if (start is OtaResponse.Error) return CommandOutcome.Failed("OTA error ${start.code}")
            if (start !is OtaResponse.Start) return CommandOutcome.Timeout
            val params = start.parameters
            val chunkSize = (params.deviceMtu - 1).coerceIn(1, 512)
            val chunks = file.toList().chunked(chunkSize).map { it.toByteArray() }
            val groupSize = params.groupPackets.coerceIn(1, 64)
            val intervalMs = params.sendIntervalMs.coerceIn(0, 500)
            var fileCrc = 0
            var index = 0
            while (index < chunks.size) {
                val end = minOf(index + groupSize, chunks.size)
                val (groupCrc, nextFileCrc) = HryOta.groupCrcs(fileCrc, chunks.subList(index, end))
                for (i in index until end) {
                    if (!currentTransport.writeOta(HryOta.dataFrame(chunks[i]))) {
                        return CommandOutcome.Failed("OTA data write failed")
                    }
                    delay(if (intervalMs > 0) intervalMs.toLong() else 5L)
                }
                fileCrc = nextFileCrc
                if (!currentTransport.writeOta(HryOta.groupCrc(main, second, groupCrc))) {
                    return CommandOutcome.Failed("OTA group CRC write failed")
                }
                val group = awaitResponse(15_000) { it is OtaResponse.Group }
                if (group is OtaResponse.Error) return CommandOutcome.Failed("OTA error ${group.code}")
                if (group !is OtaResponse.Group) return CommandOutcome.Timeout
                if (!group.ok) return CommandOutcome.Failed("OTA group rejected ${group.error}")
                index = end
                onProgress(index, chunks.size)
                log(LogEntry.Direction.SYSTEM, "ota progress", "$index/${chunks.size}")
            }
            if (!currentTransport.writeOta(HryOta.fileCrc(main, second, fileCrc))) {
                return CommandOutcome.Failed("OTA file CRC write failed")
            }
            val finish = awaitResponse(15_000) { it is OtaResponse.Finish }
            if (finish is OtaResponse.Error) return CommandOutcome.Failed("OTA error ${finish.code}")
            if (finish !is OtaResponse.Finish) return CommandOutcome.Timeout
            if (!finish.ok) return CommandOutcome.Failed("OTA file rejected ${finish.error}")
            return CommandOutcome.Acked(main, second)
        } catch (error: Exception) {
            return CommandOutcome.Failed(error.message ?: error.javaClass.simpleName)
        } finally {
            collector.cancel()
            runCatching { currentTransport.setNotifyEnabled(AndroidBleTransport.OTA_NOTIFY, false) }
            delay(200)
            runCatching { currentTransport.requestMtuSync(28) }
            delay(700)
            runCatching { currentTransport.setNotifyEnabled(AndroidBleTransport.NUS_TX, true) }
            delay(300)
        }
    }

    override suspend fun setRaiseWake(enabled: Boolean, startMinutes: Int, endMinutes: Int): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(HryCommands.setRaiseWake(enabled, startMinutes, endMinutes))
        if (outcome.isSuccess) {
            delay(200)
            refreshSettings(session)
        }
        return outcome
    }

    override suspend fun setSleepMonitoring(enabled: Boolean, startMinutes: Int, endMinutes: Int): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(HryCommands.setSleepMonitoring(enabled, startMinutes, endMinutes))
        if (outcome.isSuccess) {
            delay(200)
            refreshSettings(session)
        }
        return outcome
    }

    override suspend fun setDnd(enabled: Boolean, startMinutes: Int, endMinutes: Int): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(HryCommands.setDnd(enabled, startMinutes, endMinutes))
        if (outcome.isSuccess) {
            delay(200)
            refreshSettings(session)
        }
        return outcome
    }

    override suspend fun setAutoHeart(
        enabled: Boolean,
        sleepHeart: Boolean,
        cycleMinutes: Int,
        startMinutes: Int,
        endMinutes: Int,
    ): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(
            HryCommands.setAutoHeart(enabled, sleepHeart, cycleMinutes, startMinutes, endMinutes),
        )
        if (outcome.isSuccess) {
            delay(200)
            refreshSettings(session)
        }
        return outcome
    }

    override suspend fun setVibration(enabled: Boolean): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(HryCommands.setVibration(enabled))
        if (outcome.isSuccess) {
            delay(200)
            refreshSettings(session)
        }
        return outcome
    }

    override suspend fun setWearingLeft(left: Boolean): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(HryCommands.setWearingLeft(left))
        if (outcome.isSuccess) {
            delay(200)
            refreshSettings(session)
        }
        return outcome
    }

    override suspend fun setProfile(sex: Int, age: Int, heightCm: Int, weightKg: Int): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.setProfile(sex, age, heightCm, weightKg))
            ?: CommandOutcome.NotConnected

    override suspend fun setUserName(name: String): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.setUserName(name)) ?: CommandOutcome.NotConnected

    override suspend fun setPowerSave(enabled: Boolean): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(HryCommands.setPowerSave(enabled))
        if (outcome.isSuccess) {
            delay(200)
            session.execute(HryCommands.queryPowerSave(), expectData = true, timeoutMs = 2_500)
        }
        return outcome
    }

    override suspend fun setLanguage(code: Int): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(HryCommands.setLanguage(code))
        if (outcome.isSuccess) {
            delay(200)
            refreshSettings(session)
        }
        return outcome
    }

    override suspend fun set24Hour(enabled: Boolean): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(HryCommands.set24Hour(enabled))
        if (outcome.isSuccess) {
            delay(200)
            refreshSettings(session)
        }
        return outcome
    }

    override suspend fun setStepGoal(steps: Int): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val outcome = session.execute(HryCommands.setStepGoal(steps))
        if (outcome.isSuccess) {
            delay(200)
            refreshSettings(session)
        }
        return outcome
    }

    override suspend fun setHeartRateSensor(enabled: Boolean): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.setHeartRate(enabled)) ?: CommandOutcome.NotConnected

    suspend fun debugActivityCommand(key: Int, value: Int?): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val payload = if (value == null) ByteArray(0) else byteArrayOf(value.toByte())
        val outcome = session.execute(
            HryFrame(Hry.CMD_ACTIVITY, key, payload),
            expectData = false,
            timeoutMs = 5_000,
        )
        log(LogEntry.Direction.SYSTEM, "debug activity key=$key value=$value", outcome.toString())
        return outcome
    }

    override suspend fun requestActivity(): CommandOutcome {
        val session = sessionOrNull() ?: return CommandOutcome.NotConnected
        val today = session.execute(HryCommands.queryTodayActivity(), expectData = true, timeoutMs = 10_000)
        if (today is CommandOutcome.Data) {
            HryParsers.activity(today.payload)?.let { applyActivity(it) }
        }
        return today
    }

    private suspend fun refreshSettings(session: HrySession) {
        val outcome = session.execute(HryCommands.querySettings(), expectData = true, timeoutMs = 3_000)
        if (outcome is CommandOutcome.Data) {
            HryParsers.settings(outcome.payload)?.let { parsed ->
                _snapshot.update { it.copy(settings = parsed, updatedAt = System.currentTimeMillis()) }
                log(
                    LogEntry.Direction.SYSTEM,
                    "settings verified",
                    "goal=${parsed.stepGoal} lang=${parsed.languageCode} 24h=${parsed.hour24}",
                )
            }
        }
    }

    private suspend fun refreshWater(session: HrySession) {
        val outcome = session.execute(HryCommands.queryWaterReminder(), expectData = true, timeoutMs = 3_000)
        if (outcome is CommandOutcome.Data) {
            HryParsers.waterReminder(outcome.payload)?.let { parsed ->
                _snapshot.update { it.copy(water = parsed, updatedAt = System.currentTimeMillis()) }
            }
        }
    }

    private suspend fun refreshSedentary(session: HrySession) {
        val outcome = session.execute(HryCommands.querySedentaryReminder(), expectData = true, timeoutMs = 3_000)
        if (outcome is CommandOutcome.Data) {
            HryParsers.sedentaryReminder(outcome.payload)?.let { parsed ->
                _snapshot.update { it.copy(sedentary = parsed, updatedAt = System.currentTimeMillis()) }
            }
        }
    }

    private suspend fun refreshAlarms(session: HrySession) {
        val outcome = session.execute(HryCommands.queryAlarms(), expectData = true, timeoutMs = 5_000)
        if (outcome is CommandOutcome.Data) {
            _snapshot.update {
                it.copy(alarms = HryParsers.alarms(outcome.payload), updatedAt = System.currentTimeMillis())
            }
        }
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
