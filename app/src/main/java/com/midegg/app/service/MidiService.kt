package com.midegg.app.service

import android.app.Service
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.midegg.app.R
import com.midegg.app.midi.MidiEvent
import com.midegg.app.midi.MidiParser
import java.util.UUID

class MidiService : Service() {

    private val binder = LocalBinder()
    private val handler = Handler(Looper.getMainLooper())
    private val parser = MidiParser()

    private var bluetoothGatt: BluetoothGatt? = null
    private var midiChar: BluetoothGattCharacteristic? = null
    private val listeners = mutableSetOf<MidiListener>()

    private val scanner: BluetoothLeScanner?
        get() = bluetoothAdapter?.bluetoothLeScanner

    private val bluetoothAdapter: BluetoothAdapter?
        get() = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    interface MidiListener {
        fun onEvent(ev: MidiEvent)
        fun onStateChanged(state: State, message: String? = null)
    }

    enum class State { IDLE, SCANNING, CONNECTING, CONNECTED, DISCONNECTED }

    inner class LocalBinder : Binder() {
        fun service(): MidiService = this@MidiService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channelId = "midi_channel"
                val channel = android.app.NotificationChannel(
                    channelId, "MIDI 连接状态", android.app.NotificationManager.IMPORTANCE_LOW
                )
                (getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager)
                    .createNotificationChannel(channel)
                val notification = NotificationCompat.Builder(this, channelId)
                    .setContentTitle("MIDI 弹蛋映射")
                    .setContentText("蓝牙 MIDI 服务运行中")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .build()
                startForeground(1, notification)
            }
        } catch (_: Throwable) {
        }
        return START_STICKY
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device
            val name = dev.name ?: "未知设备"
            val isMidi = result.scanRecord?.bytes?.let { bytes -> containsMidiService(bytes) } ?: true
            if (!isMidi) return
            notifyState(State.SCANNING, "发现 MIDI 设备：$name")
            stopScan()
            connect(dev)
        }

        override fun onScanFailed(errorCode: Int) {
            notifyState(State.IDLE, "扫描失败 code=$errorCode")
        }
    }

    private fun containsMidiService(bytes: ByteArray): Boolean {
        val uuid = UUID.fromString("03b80e5a-ede8-4b33-a751-6ce34ec4c700")
        val target = ByteArray(16).also { arr ->
            val msb = uuid.mostSignificantBits
            val lsb = uuid.leastSignificantBits
            for (i in 0 until 8) arr[7 - i] = ((msb shr (8 * i)) and 0xFF).toByte()
            for (i in 0 until 8) arr[15 - i] = ((lsb shr (8 * i)) and 0xFF).toByte()
        }
        outer@ for (i in 0..bytes.size - 16) {
            for (j in 0 until 16) if (bytes[i + j] != target[j]) continue@outer
            return true
        }
        return false
    }

    fun startScan() {
        val sc = scanner ?: return notifyState(State.IDLE, "蓝牙不可用")
        stopScan()
        notifyState(State.SCANNING, "正在扫描 MIDI 设备…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            sc.startScan(null, ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCallback)
        } else {
            sc.startScan(scanCallback)
        }
    }

    fun stopScan() {
        try { scanner?.stopScan(scanCallback) } catch (_: Throwable) { }
    }

    fun connect(device: BluetoothDevice) {
        disconnect()
        notifyState(State.CONNECTING, "连接 ${device.name ?: "设备"}…")
        bluetoothGatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        stopScan()
        bluetoothGatt?.let {
            try { it.close() } catch (_: Throwable) { }
        }
        bluetoothGatt = null
        midiChar = null
        if (listeners.isNotEmpty()) notifyState(State.DISCONNECTED, "已断开连接")
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    notifyState(State.CONNECTING, "已连接，发现服务…")
                    gatt.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    notifyState(State.DISCONNECTED, "连接断开")
                    midiChar = null
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                notifyState(State.DISCONNECTED, "服务发现失败")
                return
            }
            val midiService = gatt.services.firstOrNull {
                it.uuid.toString().equals("03b80e5a-ede8-4b33-a751-6ce34ec4c700", ignoreCase = true)
            }
            if (midiService == null) {
                notifyState(State.DISCONNECTED, "未找到 MIDI 服务")
                return
            }
            val datChar = midiService.characteristics.firstOrNull {
                it.uuid.toString().equals("7772e5db-3868-4112-a1a9-f2669d106bf3", ignoreCase = true)
            }
            if (datChar == null) {
                notifyState(State.DISCONNECTED, "未找到 MIDI 数据特征")
                return
            }
            midiChar = datChar
            gatt.setCharacteristicNotification(datChar, true)
            val desc = datChar.getDescriptor(CLIENT_CHARACTERISTIC_CONFIG)
            if (desc != null) {
                desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                gatt.writeDescriptor(desc)
            }
            notifyState(State.CONNECTED, "MIDI 已连接，可以弹奏了")
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            val data = characteristic.value ?: return
            val events = parser.feed(data)
            for (ev in events) {
                handler.post { notifyEvent(ev) }
            }
        }
    }

    private fun notifyEvent(ev: MidiEvent) {
        for (l in listeners.toList()) l.onEvent(ev)
    }

    private fun notifyState(state: State, message: String? = null) {
        handler.post {
            for (l in listeners.toList()) l.onStateChanged(state, message)
        }
    }

    fun addListener(l: MidiListener) { listeners.add(l) }
    fun removeListener(l: MidiListener) { listeners.remove(l) }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    companion object {
        private val CLIENT_CHARACTERISTIC_CONFIG =
            UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
