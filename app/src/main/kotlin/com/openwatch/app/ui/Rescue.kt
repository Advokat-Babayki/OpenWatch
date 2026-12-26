package com.openwatch.app.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.openwatch.protocol.Hry
import com.openwatch.protocol.HryCodec
import java.util.UUID

/**
 * Аварийный обход штатного протокола: подключается «сырым» GATT, пишет команды сразу после
 * обнаружения сервисов, не дожидаясь рукопожатия. Нужен, если часы зависли на циферблате:
 *  - основной сервис NUS: 0D (сброс настроек), 13/02 (вход в режим обновления);
 *  - сервис загрузчика 18A8: CMD 1 (инфо) и CMD 14 (перезагрузка).
 */
class RescueBle(private val context: Context, private val log: (String) -> Unit) {
    companion object {
        val NUS_SERVICE: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9f")
        val NUS_RX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9f")
        val NUS_TX: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9f")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        val OTA5610_SERVICE: UUID = UUID.fromString("000018a8-0000-1000-8000-00805f9b34fb")
        val OTA5610_NOTIFY: UUID = UUID.fromString("00002aa8-0000-1000-8000-00805f9b34fb")
        val OTA5610_WRITE: UUID = UUID.fromString("00002aa9-0000-1000-8000-00805f9b34fb")
    }

    private val main = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var scanCallback: ScanCallback? = null

    private fun say(text: String) = main.post { log(text) }

    @SuppressLint("MissingPermission")
    fun scan(onFound: (String, String) -> Unit) {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val scanner = manager?.adapter?.bluetoothLeScanner ?: run { say("нет сканера"); return }
        scanCallback?.let { runCatching { scanner.stopScan(it) } }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device
                val name = runCatching { device.name }.getOrNull() ?: result.scanRecord?.deviceName ?: "?"
                main.post { onFound(name, device.address) }
            }

            override fun onScanFailed(errorCode: Int) {
                say("скан не удался: $errorCode")
            }
        }
        scanCallback = callback
        runCatching {
            scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        }
        main.postDelayed({ runCatching { scanner.stopScan(callback) } }, 12_000)
    }

    private var action = 0
    private var target = ""
    private var attemptsLeft = 0
    private var done = false

    fun start(address: String, action: Int) {
        target = address
        this.action = action
        attemptsLeft = 8
        done = false
        connectOnce()
    }

    @SuppressLint("MissingPermission")
    private fun connectOnce() {
        close()
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val device = manager?.adapter?.getRemoteDevice(target) ?: return
        say("подключаюсь к $target (действие $action, осталось попыток $attemptsLeft)")
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    private fun writeChar(g: BluetoothGatt, c: BluetoothGattCharacteristic, bytes: ByteArray) {
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
        } else {
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            c.value = bytes
            g.writeCharacteristic(c)
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            say("соединение: статус=$status состояние=$newState")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                val cached = g.getService(NUS_SERVICE) ?: g.getService(OTA5610_SERVICE)
                if (cached != null) {
                    say("сервисы из кеша")
                    handleServices(g)
                } else {
                    say("ищу сервисы")
                    g.discoverServices()
                }
            }
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                runCatching { g.close() }
                if (!done && attemptsLeft > 0) {
                    attemptsLeft--
                    main.postDelayed({ connectOnce() }, 1200)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            say("сервисы: статус=$status")
            for (s in g.services) say("  " + s.uuid.toString().take(8))
            handleServices(g)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            say("ответ: " + Hry.hex(value))
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            val value = c.value ?: return
            say("ответ: " + Hry.hex(value))
        }
    }

    private fun enableNotify(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
        runCatching { g.setCharacteristicNotification(c, true) }
        val descriptor = c.getDescriptor(CCCD) ?: return
        if (Build.VERSION.SDK_INT >= 33) {
            runCatching { g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }
        } else {
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            runCatching { g.writeDescriptor(descriptor) }
        }
    }

    private fun handleServices(g: BluetoothGatt) {
        val nus = g.getService(NUS_SERVICE)
        val ota = g.getService(OTA5610_SERVICE)
        if (nus != null) {
            val tx = nus.getCharacteristic(NUS_TX)
            val rx = nus.getCharacteristic(NUS_RX)
            if (tx == null || rx == null) { say("у основного сервиса нет RX/TX"); return }
            done = true
            enableNotify(g, tx)
            val frame = if (action == 0) {
                HryCodec.encode(0x13, 0x02, byteArrayOf(1))
            } else {
                HryCodec.encode(0x0D, 0x00)
            }
            say((if (action == 0) "шлю 13/02 (режим обновления) " else "шлю 0D (сброс) ") + Hry.hex(frame))
            writeChar(g, rx, frame)
        } else if (ota != null) {
            val w = ota.getCharacteristic(OTA5610_WRITE)
            val n = ota.getCharacteristic(OTA5610_NOTIFY)
            if (w == null || n == null) { say("у загрузчика нет 2AA8/2AA9"); return }
            done = true
            enableNotify(g, n)
            val info = Hry.parseHex("d501010100000000d80000")
            say("загрузчик: инфо")
            writeChar(g, w, info)
            main.postDelayed({
                val reboot = Hry.parseHex("d50e010100000000e50000")
                say("загрузчик: перезагрузка")
                runCatching { writeChar(g, w, reboot) }
            }, 1500)
        } else {
            say("нет ни основного сервиса, ни загрузчика")
        }
    }

    fun close() {
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
    }
}

@Composable
fun RescueSection() {
    val context = LocalContext.current
    var devices by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var log by remember { mutableStateOf(listOf<String>()) }
    val ble = remember {
        RescueBle(context) { line ->
            runCatching { log = (log + line).takeLast(40) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Если часы зависли или не подключаются. Сначала «Найти», потом «Спасать» у нужных часов.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = {
                devices = emptyList()
                log = listOf("скан...")
                ble.scan { name, address ->
                    if (devices.none { it.second == address }) devices = devices + (name to address)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Найти часы") }
        var mode by remember { mutableStateOf(0) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("В режим обновления", "Сброс").forEachIndexed { i, label ->
                androidx.compose.material3.FilterChip(
                    selected = mode == i,
                    onClick = { mode = i },
                    label = { Text(label) },
                )
            }
        }
        devices.take(12).forEach { (name, address) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "$name  $address",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = {
                        log = listOf("спасаю $name")
                        ble.start(address, mode)
                    },
                ) { Text("Спасать") }
            }
        }
        log.forEach { line ->
            Text(line, style = MaterialTheme.typography.labelSmall)
        }
    }
}
