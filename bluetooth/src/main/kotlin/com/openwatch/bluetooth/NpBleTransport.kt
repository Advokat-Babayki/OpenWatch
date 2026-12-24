package com.openwatch.bluetooth

import android.annotation.SuppressLint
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
import com.openwatch.protocol.Hry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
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

sealed interface NpTransportEvent {
    data class Log(val entry: LogEntry) : NpTransportEvent
    data class GattInventory(val services: List<GattServiceInfo>) : NpTransportEvent
    data class Mtu(val value: Int) : NpTransportEvent
    data class Disconnected(val reason: String) : NpTransportEvent
}

/**
 * Raw GATT link for Nopointer watches (V Band / U77Plus):
 * service 6E40FC00, write 6E40FC20, notify 6E40FC21.
 */
class NpBleTransport(
    private val context: Context,
    private val scope: CoroutineScope,
) : AutoCloseable {
    companion object {
        val SERVICE: UUID = UUID.fromString("6e40fc00-b5a3-f393-e0a9-e50e24dcca9e")
        val WRITE: UUID = UUID.fromString("6e40fc20-b5a3-f393-e0a9-e50e24dcca9e")
        val NOTIFY: UUID = UUID.fromString("6e40fc21-b5a3-f393-e0a9-e50e24dcca9e")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    private val incomingFlow = MutableSharedFlow<ByteArray>(extraBufferCapacity = 128)
    val incoming: SharedFlow<ByteArray> = incomingFlow.asSharedFlow()

    private val eventFlow = MutableSharedFlow<NpTransportEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<NpTransportEvent> = eventFlow.asSharedFlow()

    private val writeMutex = Mutex()
    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var writeChar: BluetoothGattCharacteristic? = null
    @Volatile private var notifyChar: BluetoothGattCharacteristic? = null
    @Volatile private var mtu: Int = 23
    @Volatile private var ready: CompletableDeferred<Unit>? = null
    @Volatile private var descriptorWaiter: CompletableDeferred<Unit>? = null
    @Volatile private var mtuWaiter: CompletableDeferred<Int>? = null
    private val terminated = AtomicBoolean(false)

    val isOpen: Boolean get() = gatt != null && !terminated.get()
    fun currentMtu(): Int = mtu

    @SuppressLint("MissingPermission")
    suspend fun connect(address: String) {
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            ?: throw IOException("Bluetooth adapter unavailable")
        if (!adapter.isEnabled) throw IOException("Bluetooth is off")
        val deferred = CompletableDeferred<Unit>()
        ready = deferred
        terminated.set(false)
        val newGatt = adapter.getRemoteDevice(address).connectGatt(context, false, Callback(), BluetoothDevice.TRANSPORT_LE)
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

    /** Write one Nopointer payload; large payloads are split to the negotiated MTU. */
    suspend fun write(bytes: ByteArray): Boolean = writeMutex.withLock {
        val currentGatt = gatt ?: return@withLock false
        val characteristic = writeChar ?: return@withLock false
        if (terminated.get()) return@withLock false
        log(LogEntry.Direction.TX, "write", Hry.hex(bytes))
        val noResponse = characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
        val writeType = if (noResponse) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        val chunkSize = (mtu - 3).coerceAtLeast(20)
        for (chunk in bytes.toList().chunked(chunkSize)) {
            val accepted = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    currentGatt.writeCharacteristic(characteristic, chunk.toByteArray(), writeType) ==
                        BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    run {
                        characteristic.writeType = writeType
                        characteristic.value = chunk.toByteArray()
                        currentGatt.writeCharacteristic(characteristic)
                    }
                }
            }.getOrDefault(false)
            if (!accepted) return@withLock false
            // One GATT op at a time: BlueZ/Android drops back-to-back writes on some stacks.
            delay(20)
        }
        true
    }

    @SuppressLint("MissingPermission")
    private fun handleServicesDiscovered(gatt: BluetoothGatt, status: Int) {
        if (status != BluetoothGatt.GATT_SUCCESS) {
            terminate(gatt, "service discovery failed: $status")
            return
        }
        val service = gatt.getService(SERVICE)
        val write = service?.getCharacteristic(WRITE)
        val notify = service?.getCharacteristic(NOTIFY)
        if (write == null || notify == null) {
            terminate(gatt, "Nopointer channel FC20/FC21 not found")
            return
        }
        writeChar = write
        notifyChar = notify

        val inventory = gatt.services.map { svc ->
            GattServiceInfo(
                uuid = svc.uuid.toString(),
                type = if (svc.type == BluetoothGattService.SERVICE_TYPE_PRIMARY) "primary" else "secondary",
                characteristics = svc.characteristics.map { ch ->
                    GattCharacteristicInfo(
                        uuid = ch.uuid.toString(),
                        properties = propertiesText(ch.properties),
                        permissions = permissionsText(ch.permissions),
                        descriptors = ch.descriptors.map { d ->
                            GattDescriptorInfo(d.uuid.toString(), permissionsText(d.permissions))
                        },
                    )
                },
            )
        }
        eventFlow.tryEmit(NpTransportEvent.GattInventory(inventory))

        val descriptorQueued = runCatching {
            gatt.setCharacteristicNotification(notify, true)
            val descriptor = notify.getDescriptor(CCCD) ?: return@runCatching true
            val waiter = CompletableDeferred<Unit>()
            descriptorWaiter = waiter
            @Suppress("DEPRECATION")
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            val accepted = gatt.writeDescriptor(descriptor)
            if (!accepted) {
                descriptorWaiter = null
                false
            } else {
                true
            }
        }.getOrDefault(false)
        scope.launch {
            if (descriptorQueued) {
                val ok = withTimeoutOrNull(2_500) { descriptorWaiter?.await() } != null
                log(LogEntry.Direction.SYSTEM, "notify", if (ok) "enabled" else "failed")
            } else {
                log(LogEntry.Direction.SYSTEM, "notify", "failed")
            }
            if (true) { // Android 14+ тоже поддерживает requestMtu; без него на KM4 MTU остаётся 23
                val waiter = CompletableDeferred<Int>()
                mtuWaiter = waiter
                val requested = runCatching { gatt.requestMtu(247) }.getOrDefault(false)
                if (!requested) waiter.complete(mtu)
                withTimeoutOrNull(1_200) { waiter.await() }
                if (mtuWaiter === waiter) mtuWaiter = null
            }
            eventFlow.tryEmit(NpTransportEvent.Mtu(mtu))
            log(LogEntry.Direction.SYSTEM, "ready", "mtu=$mtu")
            ready?.complete(Unit)
        }
    }

    private fun onNotification(value: ByteArray) {
        if (value.isEmpty()) return
        log(LogEntry.Direction.RX, "notify", Hry.hex(value))
        incomingFlow.tryEmit(value)
    }

    private fun terminate(gatt: BluetoothGatt, reason: String) {
        if (!terminated.compareAndSet(false, true)) return
        if (this.gatt === gatt) this.gatt = null
        writeChar = null
        notifyChar = null
        runCatching { gatt.disconnect() }
        runCatching { gatt.close() }
        log(LogEntry.Direction.SYSTEM, "terminate", reason)
        eventFlow.tryEmit(NpTransportEvent.Disconnected(reason))
        ready?.completeExceptionally(IOException(reason))
        ready = null
    }

    @SuppressLint("MissingPermission")
    override fun close() {
        val current = gatt
        gatt = null
        writeChar = null
        notifyChar = null
        if (current != null && terminated.compareAndSet(false, true)) {
            runCatching { current.disconnect() }
            runCatching { current.close() }
            eventFlow.tryEmit(NpTransportEvent.Disconnected("closed"))
        }
        ready?.completeExceptionally(IOException("closed"))
        ready = null
    }

    private fun log(direction: LogEntry.Direction, label: String, hex: String) {
        eventFlow.tryEmit(NpTransportEvent.Log(LogEntry(System.currentTimeMillis(), direction, label, hex)))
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
            this@NpBleTransport.handleServicesDiscovered(gatt, status)
        }

        override fun onMtuChanged(gatt: BluetoothGatt, newMtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                mtu = newMtu
                eventFlow.tryEmit(NpTransportEvent.Mtu(newMtu))
                mtuWaiter?.complete(newMtu)
            } else {
                mtuWaiter?.complete(mtu)
            }
            log(LogEntry.Direction.SYSTEM, "mtu", "$newMtu status=$status")
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (descriptor.uuid == CCCD) {
                descriptorWaiter?.complete(Unit)
                descriptorWaiter = null
            }
            log(LogEntry.Direction.SYSTEM, "descriptor write", "${descriptor.uuid} status=$status")
        }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) {
                onNotification(characteristic.value ?: ByteArray(0))
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            onNotification(value)
        }
    }

    private fun propertiesText(value: Int): String = buildList {
        if (value and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("READ")
        if (value and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("WRITE")
        if (value and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("WRITE_NO_RESPONSE")
        if (value and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("NOTIFY")
        if (value and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("INDICATE")
    }.joinToString("|").ifBlank { "0x${value.toString(16)}" }

    private fun permissionsText(value: Int): String = buildList {
        if (value and BluetoothGattCharacteristic.PERMISSION_READ != 0) add("READ")
        if (value and BluetoothGattCharacteristic.PERMISSION_WRITE != 0) add("WRITE")
    }.joinToString("|").ifBlank { "0x${value.toString(16)}" }
}
