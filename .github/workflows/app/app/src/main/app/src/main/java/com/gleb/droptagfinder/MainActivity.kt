package com.gleb.droptagfinder

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private val targetMac = "4C:E1:00:75:04:13"
    private val targetName = "DROPTAG"

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var isScanning = false
    private var isLoopBeeping = false
    private var foundDevice: BluetoothDevice? = null
    private var activeGatt: BluetoothGatt? = null

    private lateinit var statusText: TextView
    private lateinit var rssiText: TextView
    private lateinit var proximityText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var btnScan: Button
    private lateinit var btnBeepOnce: Button
    private lateinit var btnBeepLoop: Button
    private lateinit var btnPerms: Button

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 64, 48, 64)
        }

        val title = TextView(this).apply {
            text = "Hoco E91 / DROPTAG Радар"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        statusText = TextView(this).apply {
            text = "Статус: готов к работе"
            textSize = 15f
            setTextColor(Color.LTGRAY)
            setPadding(0, 24, 0, 16)
            gravity = Gravity.CENTER
        }

        proximityText = TextView(this).apply {
            text = "СИГНАЛ НЕ НАЙДЕН"
            textSize = 24f
            setTextColor(Color.parseColor("#FF5252"))
            setPadding(0, 28, 0, 8)
            gravity = Gravity.CENTER
        }

        rssiText = TextView(this).apply {
            text = "RSSI: -- dBm (0%)"
            textSize = 18f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 24)
            gravity = Gravity.CENTER
        }

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 48
            ).apply { bottomMargin = 40 }
        }

        btnScan = Button(this).apply {
            text = "1. Начать поиск маячка"
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 136
            ).apply { bottomMargin = 20 }
            setOnClickListener { toggleScan() }
        }

        btnBeepOnce = Button(this).apply {
            text = "2. Пискнуть 1 раз"
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 136
            ).apply { bottomMargin = 20 }
            setOnClickListener { triggerSingleBeep() }
        }

        btnBeepLoop = Button(this).apply {
            text = "3. Пищать серией (Старт / Стоп)"
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 136
            ).apply { bottomMargin = 20 }
            setOnClickListener { toggleLoopBeep() }
        }

        btnPerms = Button(this).apply {
            text = "Запросить разрешения Bluetooth"
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 120
            )
            setOnClickListener { requestBlePermissions() }
        }

        root.addView(title)
        root.addView(statusText)
        root.addView(proximityText)
        root.addView(rssiText)
        root.addView(progressBar)
        root.addView(btnScan)
        root.addView(btnBeepOnce)
        root.addView(btnBeepLoop)
        root.addView(btnPerms)
        scroll.addView(root)
        setContentView(scroll)

        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = manager.adapter

        requestBlePermissions()
    }

    private fun requiredPermissions(): Array<String> {
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        return perms.toTypedArray()
    }

    private fun hasBlePermissions(): Boolean {
        return requiredPermissions().all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestBlePermissions() {
        val missing = requiredPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
        } else {
            statusText.text = "Разрешения выданы"
        }
    }

    @SuppressLint("MissingPermission")
    private fun toggleScan() {
        if (!hasBlePermissions()) {
            requestBlePermissions()
            statusText.text = "Выдай разрешения Bluetooth и геолокации"
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            statusText.text = "Включи Bluetooth на телефоне"
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            statusText.text = "BLE-сканер недоступен"
            return
        }

        if (!isScanning) {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, scanCallback)
            isScanning = true
            btnScan.text = "Остановить поиск"
            statusText.text = "Сканирую эфир вокруг..."
        } else {
            scanner.stopScan(scanCallback)
            isScanning = false
            btnScan.text = "1. Начать поиск маячка"
            statusText.text = "Поиск остановлен"
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val name = result.scanRecord?.deviceName ?: device.name ?: ""
            val isAppleFindMy = result.scanRecord?.manufacturerSpecificData?.get(0x004C) != null

            if (device.address.equals(targetMac, ignoreCase = true) ||
                name.contains(targetName, ignoreCase = true) ||
                isAppleFindMy
            ) {
                foundDevice = device
                val rssi = result.rssi
                val percent = (((rssi + 100).coerceIn(0, 65)) * 100) / 65

                runOnUiThread {
                    statusText.text = "Найден: ${name.ifEmpty { "FindMy Tag" }} (${device.address})"
                    rssiText.text = "RSSI: $rssi dBm ($percent%)"
                    progressBar.progress = percent

                    when {
                        rssi >= -55 -> {
                            proximityText.text = "ОЧЕНЬ ГОРЯЧО (рядом / в руках)"
                            proximityText.setTextColor(Color.parseColor("#00E676"))
                        }
                        rssi >= -70 -> {
                            proximityText.text = "ТЕПЛО (в комнате)"
                            proximityText.setTextColor(Color.parseColor("#FFEA00"))
                        }
                        rssi >= -85 -> {
                            proximityText.text = "ПРОХЛАДНО (через стену / подальше)"
                            proximityText.setTextColor(Color.parseColor("#40C4FF"))
                        }
                        else -> {
                            proximityText.text = "ХОЛОДНО (на грани сигнала)"
                            proximityText.setTextColor(Color.parseColor("#FF5252"))
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun triggerSingleBeep() {
        if (!hasBlePermissions()) {
            requestBlePermissions()
            statusText.text = "Выдай разрешения Bluetooth"
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            statusText.text = "Включи Bluetooth на телефоне"
            return
        }
        val device = foundDevice ?: if (BluetoothAdapter.checkBluetoothAddress(targetMac)) {
            adapter.getRemoteDevice(targetMac)
        } else null

        if (device == null) {
            statusText.text = "Некорректный MAC-адрес"
            return
        }

        statusText.text = "Подключаюсь к ${device.address}..."

        val previousGatt = activeGatt
        activeGatt = null
        previousGatt?.disconnect()
        previousGatt?.close()

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    runOnUiThread { statusText.text = "Подключено — брелок должен пискнуть" }
                    handler.postDelayed({
                        try {
                            gatt.disconnect()
                            gatt.close()
                        } catch (_: Exception) {
                        }
                        if (activeGatt == gatt) {
                            activeGatt = null
                        }
                        runOnUiThread { statusText.text = "Отключено" }
                    }, 900)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    try {
                        gatt.close()
                    } catch (_: Exception) {
                    }
                    if (activeGatt == gatt) {
                        activeGatt = null
                    }
                }
            }
        }

        activeGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(this, false, callback, BluetoothDevice.TRANSPORT_LE)
        } else {
            device.connectGatt(this, false, callback)
        }
    }

    private val loopRunnable = object : Runnable {
        override fun run() {
            if (!isLoopBeeping) return
            triggerSingleBeep()
            handler.postDelayed(this, 2700)
        }
    }

    private fun toggleLoopBeep() {
        isLoopBeeping = !isLoopBeeping
        if (isLoopBeeping) {
            btnBeepLoop.text = "СТОП (остановить писк)"
            handler.post(loopRunnable)
        } else {
            btnBeepLoop.text = "3. Пищать серией (Старт / Стоп)"
            handler.removeCallbacks(loopRunnable)
            statusText.text = "Серийный писк остановлен"
        }
    }

    @SuppressLint("MissingPermission")
    override fun onDestroy() {
        super.onDestroy()
        isLoopBeeping = false
        handler.removeCallbacks(loopRunnable)
        if (isScanning) {
            try {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
            } catch (_: Exception) {
            }
        }
        try {
            activeGatt?.disconnect()
            activeGatt?.close()
        } catch (_: Exception) {
        }
        activeGatt = null
    }
}
