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
import android.view.InputDevice
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.roundToInt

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
    private val lastGattAttemptMs = ConcurrentHashMap<String, Long>()
    private val pendingNotifyChars = ConcurrentHashMap<String, ConcurrentLinkedQueue<BluetoothGattCharacteristic>>()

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

        val inputBatteries = readExternalInputDeviceBatteries()

        bonded.forEach { device ->
            val category = classifyDevice(device)
            val deviceName = device.name ?: ""

            // 1. Official Android 12+ InputDevice BatteryState (for BT Keyboards, Mice, Gamepads)
            val inputMatch = findMatchingInputBattery(deviceName, category, inputBatteries)
            if (inputMatch != null && inputMatch.battery in 0..100) {
                batteryCache[device.address] = inputMatch.battery
                sourceCache[device.address] = "HID Input"
            }

            // 2. System / HFP / HOGP cached getBatteryLevel()
            val sysLevel = readSystemBatteryLevel(device)
            if (sysLevel in 0..100) {
                batteryCache[device.address] = sysLevel
                if (!sourceCache.containsKey(device.address)) {
                    sourceCache[device.address] = if (isHidDevice(device)) "HID / System" else "HFP / System"
                }
            }

            // 3. Linux kernel HID power_supply sysfs fallback
            if (!batteryCache.containsKey(device.address)) {
                val sysfsLevel = readSysfsHidBattery(device.address)
                if (sysfsLevel in 0..100) {
                    batteryCache[device.address] = sysfsLevel
                    sourceCache[device.address] = "HID Sysfs"
                }
            }

            // 4. Query BLE Battery Service (0x180F / 0x2A19) for connected or HID peripheral devices
            val connected = isDeviceConnected(device, inputBatteries)
            val shouldProbeBle = connected || category == DeviceCategory.KEYBOARD ||
                category == DeviceCategory.MOUSE || category == DeviceCategory.GAMEPAD
            if (shouldProbeBle) {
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

        val inputBatteries = readExternalInputDeviceBatteries()

        val uiModels = bonded.map { device ->
            val category = classifyDevice(device)
            val connected = isDeviceConnected(device, inputBatteries)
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

    private data class InputDeviceBatteryInfo(
        val name: String,
        val isKeyboard: Boolean,
        val isMouse: Boolean,
        val isGamepad: Boolean,
        val battery: Int // -1 if unavailable
    )

    private fun readExternalInputDeviceBatteries(): List<InputDeviceBatteryInfo> {
        val result = mutableListOf<InputDeviceBatteryInfo>()
        try {
            val ids = InputDevice.getDeviceIds()
            for (id in ids) {
                val dev = InputDevice.getDevice(id) ?: continue
                if (dev.isVirtual) continue
                val isExternal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    dev.isExternal
                } else {
                    !dev.isVirtual
                }
                if (!isExternal) continue

                val sources = dev.sources
                val isKeyboard = (sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD
                val isMouse = (sources and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
                val isGamepad = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                    (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK

                var batteryPct = -1
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val state = dev.batteryState
                    if (state.isPresent && !state.capacity.isNaN() && state.capacity >= 0f) {
                        batteryPct = (state.capacity * 100f).roundToInt().coerceIn(0, 100)
                    }
                }

                result.add(
                    InputDeviceBatteryInfo(
                        name = dev.name ?: "",
                        isKeyboard = isKeyboard,
                        isMouse = isMouse,
                        isGamepad = isGamepad,
                        battery = batteryPct
                    )
                )
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun findMatchingInputBattery(
        btName: String,
        category: DeviceCategory,
        inputs: List<InputDeviceBatteryInfo>
    ): InputDeviceBatteryInfo? {
        if (inputs.isEmpty()) return null
        val normalizedBt = btName.trim().lowercase()
        // Exact or substring name match first
        val nameMatch = inputs.firstOrNull { info ->
            val n = info.name.trim().lowercase()
            n.isNotEmpty() && normalizedBt.isNotEmpty() &&
                (n == normalizedBt || n.contains(normalizedBt) || normalizedBt.contains(n))
        }
        if (nameMatch != null) return nameMatch

        // Fallback if only one external keyboard/mouse/gamepad is active with battery data
        val categoryMatches = inputs.filter { info ->
            when (category) {
                DeviceCategory.KEYBOARD -> info.isKeyboard
                DeviceCategory.MOUSE -> info.isMouse
                DeviceCategory.GAMEPAD -> info.isGamepad
                else -> false
            }
        }
        return if (categoryMatches.size == 1) categoryMatches.first() else null
    }

    private fun readSysfsHidBattery(address: String): Int {
        return try {
            val cleanMac = address.lowercase()
            val noColonMac = cleanMac.replace(":", "")
            val powerSupplyDir = File("/sys/class/power_supply")
            val entries = powerSupplyDir.listFiles() ?: return -1
            for (dir in entries) {
                val dirName = dir.name.lowercase()
                if (dirName.contains(cleanMac) || dirName.contains(noColonMac)) {
                    val capFile = File(dir, "capacity")
                    if (capFile.exists() && capFile.canRead()) {
                        val value = capFile.readText().trim().toIntOrNull()
                        if (value != null && value in 0..100) {
                            return value
                        }
                    }
                }
            }
            -1
        } catch (_: Throwable) {
            -1
        }
    }

    @SuppressLint("MissingPermission")
    private fun queryBleBatteryService(device: BluetoothDevice) {
        val existingGatt = activeGattConnections[device.address]
        if (existingGatt != null) {
            val batteryChar = existingGatt.services
                .filter { it.uuid == BATTERY_SERVICE_UUID }
                .mapNotNull { it.getCharacteristic(BATTERY_LEVEL_CHAR_UUID) }
                .firstOrNull()
            if (batteryChar != null) {
                existingGatt.readCharacteristic(batteryChar)
                return
            }
        }

        // Throttle new connectGatt attempts so offline devices aren't spammed every 10s
        val now = System.currentTimeMillis()
        val lastAttempt = lastGattAttemptMs[device.address] ?: 0L
        if (now - lastAttempt < 12_000L) {
            return
        }
        lastGattAttemptMs[device.address] = now

        val transport = when (device.type) {
            BluetoothDevice.DEVICE_TYPE_LE,
            BluetoothDevice.DEVICE_TYPE_DUAL -> BluetoothDevice.TRANSPORT_LE
            else -> BluetoothDevice.TRANSPORT_AUTO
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
                            pendingNotifyChars.remove(device.address)
                            gatt.close()
                        }
                    }

                    override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                        if (status != BluetoothGatt.GATT_SUCCESS) return

                        val batteryChars = gatt.services
                            .filter { it.uuid == BATTERY_SERVICE_UUID }
                            .mapNotNull { it.getCharacteristic(BATTERY_LEVEL_CHAR_UUID) }

                        if (batteryChars.isEmpty()) return

                        val queue = ConcurrentLinkedQueue<BluetoothGattCharacteristic>()
                        queue.addAll(batteryChars)
                        pendingNotifyChars[device.address] = queue

                        // Read first characteristic first (Android BLE does not allow concurrent GATT ops)
                        gatt.readCharacteristic(batteryChars.first())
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
                            handleBatteryBytes(device.address, data, "BLE 0x180F")
                        }
                        enableNextBatteryNotification(gatt, device.address)
                    }

                    override fun onCharacteristicRead(
                        gatt: BluetoothGatt,
                        characteristic: BluetoothGattCharacteristic,
                        value: ByteArray,
                        status: Int
                    ) {
                        if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == BATTERY_LEVEL_CHAR_UUID) {
                            handleBatteryBytes(device.address, value, "BLE 0x180F")
                        }
                        enableNextBatteryNotification(gatt, device.address)
                    }

                    override fun onDescriptorWrite(
                        gatt: BluetoothGatt,
                        descriptor: BluetoothGattDescriptor,
                        status: Int
                    ) {
                        enableNextBatteryNotification(gatt, device.address)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onCharacteristicChanged(
                        gatt: BluetoothGatt,
                        characteristic: BluetoothGattCharacteristic
                    ) {
                        if (characteristic.uuid == BATTERY_LEVEL_CHAR_UUID) {
                            @Suppress("DEPRECATION")
                            val data = characteristic.value
                            handleBatteryBytes(device.address, data, "BLE Notify")
                        }
                    }

                    override fun onCharacteristicChanged(
                        gatt: BluetoothGatt,
                        characteristic: BluetoothGattCharacteristic,
                        value: ByteArray
                    ) {
                        if (characteristic.uuid == BATTERY_LEVEL_CHAR_UUID) {
                            handleBatteryBytes(device.address, value, "BLE Notify")
                        }
                    }
                },
                transport
            )
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun handleBatteryBytes(address: String, value: ByteArray?, sourceLabel: String) {
        if (value == null || value.isEmpty()) return
        val level = value[0].toInt() and 0xFF
        if (level in 0..100) {
            batteryCache[address] = level
            sourceCache[address] = sourceLabel
            emitCurrentList()
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableNextBatteryNotification(gatt: BluetoothGatt, address: String) {
        val queue = pendingNotifyChars[address] ?: return
        val char = queue.poll() ?: return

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
                return
            }
        }

        // If this characteristic had no notify descriptor, proceed to next if any
        if (queue.isNotEmpty()) {
            enableNextBatteryNotification(gatt, address)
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
    private fun isDeviceConnected(
        device: BluetoothDevice,
        inputBatteries: List<InputDeviceBatteryInfo> = emptyList()
    ): Boolean {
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
        val inHidDevice = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                hidDeviceProxy?.connectedDevices?.any { it.address == device.address } == true
            } else {
                false
            }
        } catch (_: SecurityException) {
            false
        }
        val inGatt = try {
            bluetoothManager?.getConnectedDevices(BluetoothProfile.GATT)
                ?.any { it.address == device.address } == true
        } catch (_: SecurityException) {
            false
        }
        val inActiveGatt = activeGattConnections.containsKey(device.address)
        val inInput = findMatchingInputBattery(
            device.name ?: "",
            classifyDevice(device),
            inputBatteries
        ) != null

        return inHeadset || inHidHost || inHidDevice || inGatt || inActiveGatt || inInput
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
                    peripheralSub == 0x0540 ||
                        nameLower.contains("keyboard") ||
                        nameLower.contains("kbd") ||
                        nameLower.contains("keychron") -> DeviceCategory.KEYBOARD
                    peripheralSub == 0x0580 || nameLower.contains("mouse") -> DeviceCategory.MOUSE
                    deviceClass == 0x0508 ||
                        nameLower.contains("gamepad") ||
                        nameLower.contains("controller") ||
                        nameLower.contains("xbox") ||
                        nameLower.contains("dualshock") -> DeviceCategory.GAMEPAD
                    else -> DeviceCategory.KEYBOARD
                }
            }
            nameLower.contains("keyboard") ||
                nameLower.contains("kbd") ||
                nameLower.contains("keychron") ||
                nameLower.contains("ajazz") ||
                nameLower.contains("akko") -> DeviceCategory.KEYBOARD
            nameLower.contains("mouse") -> DeviceCategory.MOUSE
            nameLower.contains("gamepad") || nameLower.contains("controller") -> DeviceCategory.GAMEPAD
            nameLower.contains("buds") ||
                nameLower.contains("pod") ||
                nameLower.contains("tws") ||
                nameLower.contains("head") ||
                nameLower.contains("speaker") -> DeviceCategory.HEADSET
            else -> DeviceCategory.OTHER
        }
    }

    private fun parseHfpVendorBattery(args: Array<*>?): Int {
        if (args == null || args.size < 2) return -1
        return try {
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
        pendingNotifyChars.clear()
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
