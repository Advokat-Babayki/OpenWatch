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
import com.openwatch.core.BatteryState
import com.openwatch.core.CommandOutcome
import com.openwatch.core.ConnectionState
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.DeviceInfo
import com.openwatch.core.Features
import com.openwatch.core.LogEntry
import com.openwatch.core.ReconnectPolicy
import com.openwatch.core.WatchDevice
import com.openwatch.core.WatchEvent
import com.openwatch.core.WatchFaces
import com.openwatch.protocol.Hry
import com.openwatch.protocol.HryCommands
import com.openwatch.protocol.HryParsers
import com.openwatch.protocol.HrySession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicBoolean

class WatchConnectionManager(
    context: Context,
    private val scope: CoroutineScope,
) : WatchDevice, AutoCloseable {
    private val reconnectPolicy = ReconnectPolicy()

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
            currentSession.frames.collect { frame -> _events.tryEmit(HryParsers.event(frame)) }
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
            setState(ConnectionStatus.READY, name = name, address = address)
            scope.launch { handshake() }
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
        readFeatures()
        readDeviceInfo()
        readWatchFaces()
    }

    private fun onTransportEvent(currentGeneration: Int, event: TransportEvent) {
        if (currentGeneration != generation) return
        when (event) {
            is TransportEvent.Log -> _logs.tryEmit(event.entry)
            is TransportEvent.Battery -> {
                _battery.value = BatteryState(event.percent, System.currentTimeMillis())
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
            is TransportEvent.Ready -> {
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
        if (!reconnectPolicy.canRetry(reconnectAttempt)) {
            setState(ConnectionStatus.FAILED, reason = "Не удалось восстановить соединение: $reason")
            return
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
        val outcome = sessionOrNull()?.execute(HryCommands.queryDeviceInfo(), expectData = true)
            ?: CommandOutcome.NotConnected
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
        val outcome = sessionOrNull()?.execute(HryCommands.queryFeatures(), expectData = true)
            ?: CommandOutcome.NotConnected
        if (outcome is CommandOutcome.Data) {
            HryParsers.features(outcome.payload)?.let { _features.value = it }
        }
        return outcome
    }

    override suspend fun readWatchFaces(): CommandOutcome {
        val outcome = sessionOrNull()?.execute(HryCommands.queryWatchFaces(), expectData = true)
            ?: CommandOutcome.NotConnected
        if (outcome is CommandOutcome.Data) {
            HryParsers.watchFaces(outcome.payload)?.let { _faces.value = it }
        }
        return outcome
    }

    override suspend fun pushNotification(appType: Int, text: String): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.notification(appType, text)) ?: CommandOutcome.NotConnected

    override suspend fun pushCall(active: Boolean, caller: String): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.incomingCall(active, caller)) ?: CommandOutcome.NotConnected

    override suspend fun setLanguage(code: Int): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.setLanguage(code)) ?: CommandOutcome.NotConnected

    override suspend fun set24Hour(enabled: Boolean): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.set24Hour(enabled)) ?: CommandOutcome.NotConnected

    override suspend fun setStepGoal(steps: Int): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.setStepGoal(steps)) ?: CommandOutcome.NotConnected

    override suspend fun setHeartRateSensor(enabled: Boolean): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.setHeartRate(enabled)) ?: CommandOutcome.NotConnected

    override suspend fun requestActivity(): CommandOutcome =
        sessionOrNull()?.execute(HryCommands.startActivitySync(), expectData = true, timeoutMs = 8_000)
            ?: CommandOutcome.NotConnected

    @SuppressLint("UnregisterReceiver")
    override fun close() {
        userDisconnect = true
        generation++
        cancelReconnect()
        runCatching { appContext.unregisterReceiver(bluetoothReceiver) }
        teardown()
    }
}
