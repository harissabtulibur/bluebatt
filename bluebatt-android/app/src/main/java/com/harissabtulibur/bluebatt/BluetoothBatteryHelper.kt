package com.harissabtulibur.bluebatt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class DeviceCategory {
    HEADSET,
    KEYBOARD,
    MOUSE,
    GAMEPAD,
    OTHER
}

data class BluetoothDeviceUiModel(
    val address: String,
    val name: String,
    val category: DeviceCategory,
    val batteryLevel: Int, // -1 if not supported / unavailable
    val isConnected: Boolean,
    val sourceMethod: String
)

class BluetoothBatteryHelper(
    private val context: Context,
    private val onDevicesUpdated: (List<BluetoothDeviceUiModel>) -> Unit
) {

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val mainHandler = Handler(Looper.getMainLooper())
    private val batteryCache = ConcurrentHashMap<String, Int>()
    private val sourceCache = ConcurrentHashMap<String, String>()
    private val activeGattConnections = ConcurrentHashMap<String, BluetoothGatt>()

    private var headsetProxy: BluetoothProfile? = null
    private var hidHostProxy: BluetoothProfile? = null
    private var hidDeviceProxy: BluetoothProfile? = null
    private var isStarted = false

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (isStarted) {
                refreshDevices()
                mainHandler.postDelayed(this, AUTO_REFRESH_INTERVAL_MS)
            }
        }
    }

    private val btReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }

            when (intent.action) {
                ACTION_BATTERY_LEVEL_CHANGED -> {
                    val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
                    if (device != null && level in 0..100) {
                        batteryCache[device.address] = level
                        sourceCache[device.address] = "System BT"
                        emitCurrentList()
                    }
                }
                BluetoothHeadset.ACTION_VENDOR_SPECIFIC_HEADSET_EVENT -> {
                    if (device != null) {
                        val args = intent.getSerializableExtra(
                            BluetoothHeadset.EXTRA_VENDOR_SPECIFIC_HEADSET_EVENT_ARGS
                        ) as? Array<*>
                        val hfpBattery = parseHfpVendorBattery(args)
                        if (hfpBattery in 0..100) {
                            batteryCache[device.address] = hfpBattery
                            sourceCache[device.address] = "HFP"
                            emitCurrentList()
                        }
                    }
                }
                BluetoothDevice.ACTION_ACL_CONNECTED,
                BluetoothDevice.ACTION_ACL_DISCONNECTED,
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    refreshDevices()
                }
            }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            when (profile) {
                BluetoothProfile.HEADSET -> headsetProxy = proxy
                PROFILE_HID_HOST -> hidHostProxy = proxy
                BluetoothProfile.HID_DEVICE -> hidDeviceProxy = proxy
            }
            refreshDevices()
        }

        override fun onServiceDisconnected(profile: Int) {
            when (profile) {
                BluetoothProfile.HEADSET -> headsetProxy = null
                PROFILE_HID_HOST -> hidHostProxy = null
                BluetoothProfile.HID_DEVICE -> hidDeviceProxy = null
            }
        }
    }

    fun start() {
        if (isStarted) return
        isStarted = true

        val filter = IntentFilter().apply {
            addAction(ACTION_BATTERY_LEVEL_CHANGED)
            addAction(BluetoothHeadset.ACTION_VENDOR_SPECIFIC_HEADSET_EVENT)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(btReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(btReceiver, filter)
        }

        bluetoothAdapter?.getProfileProxy(context, profileListener, BluetoothProfile.HEADSET)
        bluetoothAdapter?.getProfileProxy(context, profileListener, PROFILE_HID_HOST)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            bluetoothAdapter?.getProfileProxy(context, profileListener, BluetoothProfile.HID_DEVICE)
        }

        refreshDevices()
        mainHandler.postDelayed(refreshRunnable, AUTO_REFRESH_INTERVAL_MS)
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false
        mainHandler.removeCallbacks(refreshRunnable)

        try {
            context.unregisterReceiver(btReceiver)
        } catch (_: IllegalArgumentException) {
        }

        headsetProxy?.let { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HEADSET, it) }
        hidHostProxy?.let { bluetoothAdapter?.closeProfileProxy(PROFILE_HID_HOST, it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            hidDeviceProxy?.let { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        }

        closeAllGatt()
    }

    @SuppressLint("MissingPermission")
    fun refreshDevices() {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            onDevicesUpdated(emptyList())
            return
        }

        val bonded = try {
            adapter.bondedDevices?.toList() ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }

        bonded.forEach { device ->
            // 1. Try system / HFP cached getBatteryLevel()
            val sysLevel = readSystemBatteryLevel(device)
            if (sysLevel in 0..100) {
                batteryCache[device.address] = sysLevel
                if (!sourceCache.containsKey(device.address)) {
                    sourceCache[device.address] = if (isHidDevice(device)) "HID / System" else "HFP / System"
                }
            }

            // 2. Query BLE Battery Service (0x180F / 0x2A19) if device is connected or supports LE
            val connected = isDeviceConnected(device)
            if (connected) {
                queryBleBatteryService(device)
            }
        }

        emitCurrentList()
    }

    @SuppressLint("MissingPermission")
    private fun emitCurrentList() {
        val adapter = bluetoothAdapter ?: return
        val bonded = try {
            adapter.bondedDevices?.toList() ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }

        val uiModels = bonded.map { device ->
            val category = classifyDevice(device)
            val connected = isDeviceConnected(device)
            val battery = batteryCache[device.address] ?: readSystemBatteryLevel(device)
            val source = sourceCache[device.address] ?: "-"

            BluetoothDeviceUiModel(
                address = device.address,
                name = device.name ?: "Perangkat Bluetooth",
                category = category,
                batteryLevel = if (battery in 0..100) battery else -1,
                isConnected = connected,
                sourceMethod = source
            )
        }.sortedWith(
            compareByDescending<BluetoothDeviceUiModel> { it.isConnected }
                .thenByDescending { it.batteryLevel >= 0 }
                .thenBy { it.name.lowercase() }
        )

        mainHandler.post {
            onDevicesUpdated(uiModels)
            broadcastBatterySummary(uiModels)
        }
    }

    @SuppressLint("MissingPermission")
    private fun queryBleBatteryService(device: BluetoothDevice) {
        val existingGatt = activeGattConnections[device.address]
        if (existingGatt != null) {
            val batteryService = existingGatt.getService(BATTERY_SERVICE_UUID)
            val batteryChar = batteryService?.getCharacteristic(BATTERY_LEVEL_CHAR_UUID)
            if (batteryChar != null) {
                existingGatt.readCharacteristic(batteryChar)
                return
            }
        }

        if (device.type == BluetoothDevice.DEVICE_TYPE_CLASSIC) {
            return
        }

        try {
            device.connectGatt(
                context,
                false,
                object : BluetoothGattCallback() {
                    override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                        if (newState == BluetoothProfile.STATE_CONNECTED) {
                            activeGattConnections[device.address] = gatt
                            gatt.discoverServices()
                        } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                            activeGattConnections.remove(device.address)
                            gatt.close()
                        }
                    }

                    override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                        if (status != BluetoothGatt.GATT_SUCCESS) return
                        val service = gatt.getService(BATTERY_SERVICE_UUID) ?: return
                        val char = service.getCharacteristic(BATTERY_LEVEL_CHAR_UUID) ?: return

                        gatt.readCharacteristic(char)

                        // Subscribe to realtime battery notifications if supported
                        val props = char.properties
                        if ((props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
                            gatt.setCharacteristicNotification(char, true)
                            val descriptor = char.getDescriptor(CCCD_UUID)
                            if (descriptor != null) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                                } else {
                                    @Suppress("DEPRECATION")
                                    descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                                    @Suppress("DEPRECATION")
                                    gatt.writeDescriptor(descriptor)
                                }
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onCharacteristicRead(
                        gatt: BluetoothGatt,
                        characteristic: BluetoothGattCharacteristic,
                        status: Int
                    ) {
                        if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == BATTERY_LEVEL_CHAR_UUID) {
                            @Suppress("DEPRECATION")
                            val data = characteristic.value
                            if (data != null && data.isNotEmpty()) {
                                val level = data[0].toInt() and 0xFF
                                if (level in 0..100) {
                                    batteryCache[device.address] = level
                                    sourceCache[device.address] = "BLE 0x180F"
                                    emitCurrentList()
                                }
                            }
                        }
                    }

                    override fun onCharacteristicRead(
                        gatt: BluetoothGatt,
                        characteristic: BluetoothGattCharacteristic,
                        value: ByteArray,
                        status: Int
                    ) {
                        if (status == BluetoothGatt.GATT_SUCCESS &&
                            characteristic.uuid == BATTERY_LEVEL_CHAR_UUID &&
                            value.isNotEmpty()
                        ) {
                            val level = value[0].toInt() and 0xFF
                            if (level in 0..100) {
                                batteryCache[device.address] = level
                                sourceCache[device.address] = "BLE 0x180F"
                                emitCurrentList()
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onCharacteristicChanged(
                        gatt: BluetoothGatt,
                        characteristic: BluetoothGattCharacteristic
                    ) {
                        if (characteristic.uuid == BATTERY_LEVEL_CHAR_UUID) {
                            @Suppress("DEPRECATION")
                            val data = characteristic.value
                            if (data != null && data.isNotEmpty()) {
                                val level = data[0].toInt() and 0xFF
                                if (level in 0..100) {
                                    batteryCache[device.address] = level
                                    sourceCache[device.address] = "BLE Notify"
                                    emitCurrentList()
                                }
                            }
                        }
                    }

                    override fun onCharacteristicChanged(
                        gatt: BluetoothGatt,
                        characteristic: BluetoothGattCharacteristic,
                        value: ByteArray
                    ) {
                        if (characteristic.uuid == BATTERY_LEVEL_CHAR_UUID && value.isNotEmpty()) {
                            val level = value[0].toInt() and 0xFF
                            if (level in 0..100) {
                                batteryCache[device.address] = level
                                sourceCache[device.address] = "BLE Notify"
                                emitCurrentList()
                            }
                        }
                    }
                },
                BluetoothDevice.TRANSPORT_LE
            )
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun readSystemBatteryLevel(device: BluetoothDevice): Int {
        return try {
            val method = device.javaClass.getMethod("getBatteryLevel")
            (method.invoke(device) as? Int) ?: -1
        } catch (_: Exception) {
            -1
        }
    }

    @SuppressLint("MissingPermission")
    private fun isDeviceConnected(device: BluetoothDevice): Boolean {
        try {
            val method = device.javaClass.getMethod("isConnected")
            val result = method.invoke(device) as? Boolean
            if (result == true) return true
        } catch (_: Exception) {
        }

        val inHeadset = try {
            headsetProxy?.connectedDevices?.any { it.address == device.address } == true
        } catch (_: SecurityException) {
            false
        }
        val inHidHost = try {
            hidHostProxy?.connectedDevices?.any { it.address == device.address } == true
        } catch (_: SecurityException) {
            false
        }
        val inGatt = try {
            bluetoothManager?.getConnectedDevices(BluetoothProfile.GATT)
                ?.any { it.address == device.address } == true
        } catch (_: SecurityException) {
            false
        }
        return inHeadset || inHidHost || inGatt
    }

    @SuppressLint("MissingPermission")
    private fun isHidDevice(device: BluetoothDevice): Boolean {
        val major = device.bluetoothClass?.majorDeviceClass
        return major == BluetoothClass.Device.Major.PERIPHERAL
    }

    @SuppressLint("MissingPermission")
    private fun classifyDevice(device: BluetoothDevice): DeviceCategory {
        val btClass = device.bluetoothClass
        val deviceClass = btClass?.deviceClass ?: 0
        val major = btClass?.majorDeviceClass ?: 0
        val nameLower = (device.name ?: "").lowercase()

        return when {
            major == BluetoothClass.Device.Major.AUDIO_VIDEO -> DeviceCategory.HEADSET
            major == BluetoothClass.Device.Major.PERIPHERAL -> {
                val peripheralSub = deviceClass and 0x05C0
                when {
                    peripheralSub == 0x0540 || nameLower.contains("keyboard") || nameLower.contains("keychron") -> DeviceCategory.KEYBOARD
                    peripheralSub == 0x0580 || nameLower.contains("mouse") -> DeviceCategory.MOUSE
                    deviceClass == 0x0508 || nameLower.contains("gamepad") || nameLower.contains("controller") || nameLower.contains("xbox") || nameLower.contains("dualshock") -> DeviceCategory.GAMEPAD
                    else -> DeviceCategory.KEYBOARD
                }
            }
            nameLower.contains("keyboard") || nameLower.contains("kbd") -> DeviceCategory.KEYBOARD
            nameLower.contains("mouse") -> DeviceCategory.MOUSE
            nameLower.contains("gamepad") || nameLower.contains("controller") -> DeviceCategory.GAMEPAD
            nameLower.contains("buds") || nameLower.contains("pod") || nameLower.contains("tws") || nameLower.contains("head") || nameLower.contains("speaker") -> DeviceCategory.HEADSET
            else -> DeviceCategory.OTHER
        }
    }

    private fun parseHfpVendorBattery(args: Array<*>?): Int {
        if (args == null || args.size < 2) return -1
        return try {
            // Apple / standard AT+IPHONEACCEV format: count, key1, val1, ... (key 1 = battery 0..9 -> (val+1)*10)
            val count = (args[0] as? Int) ?: return -1
            var i = 1
            var parsed = 0
            while (parsed < count && i + 1 < args.size) {
                val key = (args[i] as? Int) ?: -1
                val value = (args[i + 1] as? Int) ?: -1
                if (key == 1 && value in 0..9) {
                    return ((value + 1) * 10).coerceIn(0, 100)
                }
                i += 2
                parsed++
            }
            -1
        } catch (_: Exception) {
            -1
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeAllGatt() {
        activeGattConnections.values.forEach { gatt ->
            try {
                gatt.close()
            } catch (_: Exception) {
            }
        }
        activeGattConnections.clear()
    }

    private fun broadcastBatterySummary(devices: List<BluetoothDeviceUiModel>) {
        val primary = devices.firstOrNull { it.isConnected && it.batteryLevel >= 0 }
            ?: devices.firstOrNull { it.batteryLevel >= 0 }
        val hasConnectedKeyboard = devices.any { it.isConnected && it.category == DeviceCategory.KEYBOARD }

        val intent = Intent(ACTION_BLUEBATT_BATTERY_UPDATE).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_PRIMARY_NAME, primary?.name ?: "Bluetooth")
            putExtra(EXTRA_PRIMARY_BATTERY, primary?.batteryLevel ?: -1)
            putExtra(EXTRA_PRIMARY_CATEGORY, primary?.category?.name ?: DeviceCategory.OTHER.name)
            putExtra(EXTRA_HAS_KEYBOARD, hasConnectedKeyboard)
        }
        context.sendBroadcast(intent)
    }

    companion object {
        const val AUTO_REFRESH_INTERVAL_MS = 10_000L
        const val PROFILE_HID_HOST = 4
        const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"

        const val ACTION_BLUEBATT_BATTERY_UPDATE = "com.harissabtulibur.bluebatt.BATTERY_UPDATE"
        const val EXTRA_PRIMARY_NAME = "extra_primary_name"
        const val EXTRA_PRIMARY_BATTERY = "extra_primary_battery"
        const val EXTRA_PRIMARY_CATEGORY = "extra_primary_category"
        const val EXTRA_HAS_KEYBOARD = "extra_has_keyboard"

        val BATTERY_SERVICE_UUID: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
        val BATTERY_LEVEL_CHAR_UUID: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
