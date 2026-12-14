package com.openwatch.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import com.openwatch.core.GattCharacteristicInfo
import com.openwatch.core.GattDescriptorInfo
import com.openwatch.core.GattServiceInfo
import com.openwatch.core.LogEntry
import com.openwatch.protocol.FrameLink
import com.openwatch.protocol.Hry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

sealed interface TransportEvent {
    data class Log(val entry: LogEntry) : TransportEvent
    data class Battery(val percent: Int) : TransportEvent
    data class StandardInfo(
        val manufacturer: String? = null,
        val model: String? = null,
        val firmware: String? = null,
        val hardware: String? = null,
        val serial: String? = null,
    ) : TransportEvent
    data class FeatureBlock(val bytes: ByteArray, val source: String) : TransportEvent
    data class GattInventory(val services: List<GattServiceInfo>) : TransportEvent
    data class Mtu(val value: Int) : TransportEvent
    data class Ready(val rx: UUID, val tx: UUID, val mtu: Int) : TransportEvent
    data class Disconnected(val reason: String) : TransportEvent
}

class AndroidBleTransport(
    private val context: Context,
    private val scope: CoroutineScope,
) : FrameLink, AutoCloseable {
    companion object {
        val NUS_SERVICE: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9f")
        val NUS_RX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9f")
        val NUS_TX: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9f")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        val OTA_SERVICE: UUID = UUID.fromString("0000ff00-0000-1000-8000-00805f9b34fb")
        val OTA_NOTIFY: UUID = UUID.fromString("0000ff01-0000-1000-8000-00805f9b34fb")
        val OTA_WRITE: UUID = UUID.fromString("0000ff02-0000-1000-8000-00805f9b34fb")

        val BATTERY_SERVICE: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
        val BATTERY_LEVEL: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
        val DEVICE_INFO_SERVICE: UUID = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")
        val MANUFACTURER: UUID = UUID.fromString("00002a29-0000-1000-8000-00805f9b34fb")
        val MODEL: UUID = UUID.fromString("00002a24-0000-1000-8000-00805f9b34fb")
        val SERIAL: UUID = UUID.fromString("00002a25-0000-1000-8000-00805f9b34fb")
        val FIRMWARE: UUID = UUID.fromString("00002a26-0000-1000-8000-00805f9b34fb")
        val HARDWARE: UUID = UUID.fromString("00002a27-0000-1000-8000-00805f9b34fb")
        val SOFTWARE: UUID = UUID.fromString("00002a28-0000-1000-8000-00805f9b34fb")

        private val STANDARD_INFO = listOf(
            MANUFACTURER to "manufacturer",
            MODEL to "model",
            FIRMWARE to "firmware",
            HARDWARE to "hardware",
            SERIAL to "serial",
        )
    }

    private val incomingFlow = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
    override val incoming: Flow<ByteArray> = incomingFlow

    private val eventFlow = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<TransportEvent> = eventFlow.asSharedFlow()

    private val writeMutex = Mutex()
    private val otaWriteMutex = Mutex()
    private val readWaiters = mutableMapOf<UUID, CompletableDeferred<ByteArray?>>()
    private val otaIncomingFlow = MutableSharedFlow<ByteArray>(extraBufferCapacity = 256)
    val otaIncoming: SharedFlow<ByteArray> = otaIncomingFlow.asSharedFlow()

    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var rxCharacteristic: BluetoothGattCharacteristic? = null
    @Volatile private var txCharacteristic: BluetoothGattCharacteristic? = null
    @Volatile private var otaNotifyCharacteristic: BluetoothGattCharacteristic? = null
    @Volatile private var otaWriteCharacteristic: BluetoothGattCharacteristic? = null
    @Volatile private var mtuWaiter: CompletableDeferred<Int>? = null
    @Volatile private var ready: CompletableDeferred<Unit>? = null
    @Volatile private var descriptorWrite: CompletableDeferred<Unit>? = null
    @Volatile private var writeWaiter: CompletableDeferred<Unit>? = null
    @Volatile private var mtu: Int = 23
    private val terminated = AtomicBoolean(false)

    val isOpen: Boolean get() = gatt != null && !terminated.get()

    @SuppressLint("MissingPermission")
    suspend fun connect(address: String) {
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            ?: throw IOException("Bluetooth adapter unavailable")
        if (!adapter.isEnabled) throw IOException("Bluetooth is off")
        val device = adapter.getRemoteDevice(address)
        val deferred = CompletableDeferred<Unit>()
        ready = deferred
        terminated.set(false)
        val callback = Callback()
        val newGatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            ?: throw IOException("connectGatt returned null")
        gatt = newGatt
        log(LogEntry.Direction.SYSTEM, "connectGatt", address)
        try {
            withTimeout(20_000) { deferred.await() }
        } catch (error: Exception) {
            terminate(newGatt, "connection timeout")
            throw error
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun write(bytes: ByteArray) {
        writeMutex.withLock {
            val gatt = gatt ?: throw IOException("Not connected")
            val characteristic = rxCharacteristic ?: throw IOException("RX characteristic is not ready")
            log(LogEntry.Direction.TX, "write", Hry.hex(bytes))
            val properties = characteristic.properties
            // NUS RX advertises both WRITE and WRITE_NO_RESPONSE. HryFine uses
            // no-response; waiting for a GATT callback on this characteristic
            // costs seconds per frame and stalls the whole snapshot.
            val noResponse = properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
            val writeType = if (noResponse) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }
            val chunkSize = (mtu - 3).coerceAtLeast(20)
            for (chunk in bytes.toList().chunked(chunkSize)) {
                writeChunk(gatt, characteristic, chunk.toByteArray(), writeType, noResponse)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun writeChunk(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        bytes: ByteArray,
        writeType: Int,
        noResponse: Boolean,
    ) {
        var lastError: Exception? = null
        for (attempt in 0 until 3) {
            val waiter = CompletableDeferred<Unit>()
            writeWaiter = waiter
            val accepted = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeCharacteristic(characteristic, bytes, writeType) == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    run {
                        characteristic.writeType = writeType
                        characteristic.value = bytes
                        gatt.writeCharacteristic(characteristic)
                    }
                }
            } catch (error: Exception) {
                lastError = error
                false
            }
            if (accepted) {
                if (!noResponse) {
                    // One GATT operation at a time: wait for the stack callback before the next chunk.
                    if (withTimeoutOrNull(2_000) { waiter.await() } == null) {
                        log(LogEntry.Direction.SYSTEM, "write callback timeout", "continuing after 2 s")
                    }
                } else {
                    // HryFine paces 20-byte chunks by 20 ms.
                    delay(20)
                }
                writeWaiter = null
                return
            }
            writeWaiter = null
            delay(200L * (attempt + 1))
        }
        throw IOException("writeCharacteristic rejected after retries", lastError)
    }

    fun currentMtu(): Int = mtu

    @SuppressLint("MissingPermission")
    suspend fun requestMtuSync(requested: Int): Int {
        val currentGatt = gatt ?: return mtu
        val waiter = CompletableDeferred<Int>()
        mtuWaiter = waiter
        return try {
            if (!currentGatt.requestMtu(requested)) return mtu
            withTimeoutOrNull(2_500) { waiter.await() } ?: mtu
        } catch (error: Exception) {
            mtu
        } finally {
            if (mtuWaiter === waiter) mtuWaiter = null
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun setNotifyEnabled(uuid: UUID, enabled: Boolean): Boolean {
        val currentGatt = gatt ?: return false
        val characteristic = currentGatt.services.asSequence()
            .flatMap { it.characteristics.asSequence() }
            .firstOrNull { it.uuid == uuid } ?: return false
        val configured = currentGatt.setCharacteristicNotification(characteristic, enabled)
        if (!configured) return false
        val descriptor = characteristic.getDescriptor(CCCD) ?: return true
        val waiter = CompletableDeferred<Unit>()
        descriptorWrite = waiter
        descriptor.value = if (enabled) {
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        } else {
            BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
        }
        val accepted = runCatching {
            @Suppress("DEPRECATION")
            currentGatt.writeDescriptor(descriptor)
        }.getOrDefault(false)
        if (!accepted) return false
        val waited = withTimeoutOrNull(2_500) { waiter.await() } != null
        if (descriptorWrite === waiter) descriptorWrite = null
        return waited
    }

    @SuppressLint("MissingPermission")
    suspend fun writeOta(bytes: ByteArray): Boolean = otaWriteMutex.withLock {
        val currentGatt = gatt ?: return@withLock false
        val characteristic = otaWriteCharacteristic ?: return@withLock false
        log(LogEntry.Direction.TX, "ota write", Hry.hex(bytes))
        val accepted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                currentGatt.writeCharacteristic(
                    characteristic,
                    bytes,
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE,
                ) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run {
                    characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    characteristic.value = bytes
                    currentGatt.writeCharacteristic(characteristic)
                }
            }
        }.getOrDefault(false)
        if (accepted) delay(10)
        accepted
    }

    @SuppressLint("MissingPermission")
    private fun handleServicesDiscovered(gatt: BluetoothGatt, status: Int) {
        if (status != BluetoothGatt.GATT_SUCCESS) {
            terminate(gatt, "service discovery failed: $status")
            return
        }
        val resolved = resolveChannel(gatt)
        if (resolved == null) {
            terminate(gatt, "HryFine channel (6E400001) not found")
            return
        }
        val (rx, tx) = resolved
        rxCharacteristic = rx
        txCharacteristic = tx
        val otaService = gatt.services.firstOrNull { it.uuid == OTA_SERVICE }
        otaNotifyCharacteristic = otaService?.getCharacteristic(OTA_NOTIFY)
        otaWriteCharacteristic = otaService?.getCharacteristic(OTA_WRITE)
        log(LogEntry.Direction.SYSTEM, "channel", "rx=${rx.uuid} tx=${tx.uuid} ota=${otaWriteCharacteristic != null}")

        val inventory = gatt.services.map { service ->
            GattServiceInfo(
                uuid = service.uuid.toString(),
                type = if (service.type == BluetoothGattService.SERVICE_TYPE_PRIMARY) "primary" else "secondary",
                characteristics = service.characteristics.map { characteristic ->
                    GattCharacteristicInfo(
                        uuid = characteristic.uuid.toString(),
                        properties = propertiesText(characteristic.properties),
                        permissions = permissionsText(characteristic.permissions),
                        descriptors = characteristic.descriptors.map { descriptor ->
                            GattDescriptorInfo(descriptor.uuid.toString(), permissionsText(descriptor.permissions))
                        },
                    )
                },
            )
        }
        eventFlow.tryEmit(TransportEvent.GattInventory(inventory))

        runCatching {
            gatt.setCharacteristicNotification(tx, true)
            val descriptorWaiter = CompletableDeferred<Unit>()
            descriptorWrite = descriptorWaiter
            tx.getDescriptor(CCCD)?.let { descriptor ->
                @Suppress("DEPRECATION")
                descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                if (!gatt.writeDescriptor(descriptor)) descriptorWaiter.complete(Unit)
            } ?: descriptorWaiter.complete(Unit)
        }.onFailure { log(LogEntry.Direction.SYSTEM, "notify setup failed", it.message ?: "") }

        if (Build.VERSION.SDK_INT < 34) {
            runCatching { gatt.requestMtu(247) }
        }

        scope.launch(Dispatchers.IO) {
            withTimeoutOrNull(1_500) { descriptorWrite?.await() }
            readStandardInfo(gatt)
            eventFlow.tryEmit(TransportEvent.Ready(rx.uuid, tx.uuid, mtu))
            ready?.complete(Unit)
        }
    }

    @SuppressLint("MissingPermission")
    private fun resolveChannel(
        gatt: BluetoothGatt,
    ): Pair<BluetoothGattCharacteristic, BluetoothGattCharacteristic>? {
        val characteristics = gatt.services.flatMap { it.characteristics }
        val directRx = characteristics.firstOrNull { it.uuid == NUS_RX }
        val directTx = characteristics.firstOrNull { it.uuid == NUS_TX }
        if (directRx != null && directTx != null) return directRx to directTx

        // Fallback: one vendor service that has both a writable and a notifiable characteristic.
        // The OTA service is excluded so protocol frames can never be written into the file channel.
        val vendorService = gatt.services.firstOrNull { service ->
            service.uuid != NUS_SERVICE &&
                service.uuid != OTA_SERVICE &&
                service.uuid != BATTERY_SERVICE &&
                service.uuid != DEVICE_INFO_SERVICE &&
                service.characteristics.any {
                    it.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or
                        BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                } &&
                service.characteristics.any {
                    it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0
                }
        } ?: return null
        val writable = vendorService.characteristics.firstOrNull {
            it.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        } ?: return null
        val notifiable = vendorService.characteristics.firstOrNull {
            it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0
        } ?: return null
        log(LogEntry.Direction.SYSTEM, "channel fallback", "${writable.uuid} / ${notifiable.uuid}")
        return writable to notifiable
    }

    @SuppressLint("MissingPermission")
    private suspend fun readStandardInfo(gatt: BluetoothGatt) {
        val battery = readCharacteristic(gatt, BATTERY_LEVEL)
        if (battery != null && battery.isNotEmpty()) {
            val percent = battery[0].toInt() and 0xFF
            if (percent in 0..100) eventFlow.tryEmit(TransportEvent.Battery(percent))
            log(LogEntry.Direction.RX, "battery", "$percent%")
        }
        val capabilities = readCharacteristic(gatt, SOFTWARE)
        if (capabilities != null && capabilities.isNotEmpty()) {
            log(LogEntry.Direction.RX, "2A28 capabilities", Hry.hex(capabilities))
            eventFlow.tryEmit(TransportEvent.FeatureBlock(capabilities, "2A28"))
        }
        val values = mutableMapOf<UUID, String?>()
        for ((uuid, _) in STANDARD_INFO) {
            val raw = readCharacteristic(gatt, uuid) ?: continue
            values[uuid] = raw.toString(Charsets.UTF_8).trim().trimEnd('\u0000').ifBlank { null }
        }
        if (values.isNotEmpty()) {
            eventFlow.tryEmit(
                TransportEvent.StandardInfo(
                    manufacturer = values[MANUFACTURER],
                    model = values[MODEL],
                    firmware = values[FIRMWARE],
                    hardware = values[HARDWARE],
                    serial = values[SERIAL],
                ),
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun readCharacteristic(gatt: BluetoothGatt, uuid: UUID): ByteArray? {
        val characteristic = gatt.services.firstNotNullOfOrNull { it.getCharacteristic(uuid) } ?: return null
        val waiter = CompletableDeferred<ByteArray?>()
        synchronized(readWaiters) { readWaiters[uuid] = waiter }
        return try {
            if (!gatt.readCharacteristic(characteristic)) return null
            withTimeoutOrNull(2_500) { waiter.await() }
        } catch (error: Exception) {
            log(LogEntry.Direction.SYSTEM, "read $uuid failed", error.message ?: "")
            null
        } finally {
            synchronized(readWaiters) { readWaiters.remove(uuid) }
        }
    }

    private fun onNotification(characteristicUuid: UUID, value: ByteArray) {
        if (value.isEmpty()) return
        if (characteristicUuid == OTA_NOTIFY) {
            log(LogEntry.Direction.RX, "ota notify", Hry.hex(value))
            otaIncomingFlow.tryEmit(value)
        } else {
            log(LogEntry.Direction.RX, "notify", Hry.hex(value))
            incomingFlow.tryEmit(value)
        }
    }

    private fun terminate(gatt: BluetoothGatt, reason: String) {
        if (!terminated.compareAndSet(false, true)) return
        this.gatt = null
        rxCharacteristic = null
        txCharacteristic = null
        otaNotifyCharacteristic = null
        otaWriteCharacteristic = null
        runCatching { gatt.disconnect() }
        runCatching { gatt.close() }
        log(LogEntry.Direction.SYSTEM, "terminate", reason)
        eventFlow.tryEmit(TransportEvent.Disconnected(reason))
        ready?.completeExceptionally(IOException(reason))
        ready = null
    }

    @SuppressLint("MissingPermission")
    override fun close() {
        val current = gatt
        gatt = null
        rxCharacteristic = null
        txCharacteristic = null
        otaNotifyCharacteristic = null
        otaWriteCharacteristic = null
        if (current != null) {
            if (terminated.compareAndSet(false, true)) {
                runCatching { current.disconnect() }
                runCatching { current.close() }
                eventFlow.tryEmit(TransportEvent.Disconnected("closed"))
            }
        }
        ready?.completeExceptionally(IOException("closed"))
        ready = null
    }

    private fun log(direction: LogEntry.Direction, label: String, hex: String) {
        eventFlow.tryEmit(TransportEvent.Log(LogEntry(System.currentTimeMillis(), direction, label, hex)))
    }

    private inner class Callback : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                log(LogEntry.Direction.SYSTEM, "connected", gatt.device.address)
                if (!gatt.discoverServices()) terminate(gatt, "discoverServices rejected")
            } else {
                terminate(gatt, "disconnected status=$status state=$newState")
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            this@AndroidBleTransport.handleServicesDiscovered(gatt, status)
        }

        override fun onMtuChanged(gatt: BluetoothGatt, newMtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                mtu = newMtu
                eventFlow.tryEmit(TransportEvent.Mtu(newMtu))
                mtuWaiter?.complete(newMtu)
            } else {
                mtuWaiter?.complete(mtu)
            }
            log(LogEntry.Direction.SYSTEM, "mtu", "$newMtu status=$status")
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (characteristic.uuid == rxCharacteristic?.uuid) {
                writeWaiter?.complete(Unit)
                writeWaiter = null
            }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                log(LogEntry.Direction.SYSTEM, "write status", "$status ${characteristic.uuid}")
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (descriptor.uuid == CCCD) {
                descriptorWrite?.complete(Unit)
                descriptorWrite = null
            }
            log(LogEntry.Direction.SYSTEM, "descriptor write", "${descriptor.uuid} status=$status")
        }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) {
                onNotification(characteristic.uuid, characteristic.value ?: ByteArray(0))
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            onNotification(characteristic.uuid, value)
        }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (Build.VERSION.SDK_INT < 33) {
                completeRead(characteristic.uuid, if (status == BluetoothGatt.GATT_SUCCESS) characteristic.value else null)
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            completeRead(characteristic.uuid, if (status == BluetoothGatt.GATT_SUCCESS) value else null)
        }
    }

    private fun completeRead(uuid: UUID, value: ByteArray?) {
        val waiter = synchronized(readWaiters) { readWaiters[uuid] }
        waiter?.complete(value)
    }

    private fun propertiesText(value: Int): String = buildList {
        if (value and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("READ")
        if (value and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("WRITE")
        if (value and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("WRITE_NO_RESPONSE")
        if (value and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("NOTIFY")
        if (value and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("INDICATE")
        if (value and BluetoothGattCharacteristic.PROPERTY_SIGNED_WRITE != 0) add("SIGNED_WRITE")
        if (value and BluetoothGattCharacteristic.PROPERTY_BROADCAST != 0) add("BROADCAST")
        if (value and BluetoothGattCharacteristic.PROPERTY_EXTENDED_PROPS != 0) add("EXTENDED_PROPS")
    }.joinToString("|").ifBlank { "0x${value.toString(16)}" }

    private fun permissionsText(value: Int): String = buildList {
        if (value and BluetoothGattCharacteristic.PERMISSION_READ != 0) add("READ")
        if (value and BluetoothGattCharacteristic.PERMISSION_WRITE != 0) add("WRITE")
        if (value and BluetoothGattCharacteristic.PERMISSION_READ_ENCRYPTED != 0) add("READ_ENCRYPTED")
        if (value and BluetoothGattCharacteristic.PERMISSION_WRITE_ENCRYPTED != 0) add("WRITE_ENCRYPTED")
    }.joinToString("|").ifBlank { "0x${value.toString(16)}" }
}
