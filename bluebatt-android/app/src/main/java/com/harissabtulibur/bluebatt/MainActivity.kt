package com.harissabtulibur.bluebatt

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.harissabtulibur.bluebatt.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var permissionHelper: PermissionHelper
    private lateinit var batteryHelper: BluetoothBatteryHelper
    private lateinit var floatingSettings: FloatingSettings
    private val deviceAdapter = DeviceAdapter()
    private var isUpdatingSwitchUi = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        floatingSettings = FloatingSettings(this)

        permissionHelper = PermissionHelper(this) {
            batteryHelper.refreshDevices()
        }

        batteryHelper = BluetoothBatteryHelper(this) { devices ->
            deviceAdapter.submitList(devices)
            binding.tvEmptyState.visibility = if (devices.isEmpty()) View.VISIBLE else View.GONE
        }

        setupUi()
        setupBottomTabs()
        permissionHelper.startPermissionFlow()
    }

    override fun onStart() {
        super.onStart()
        batteryHelper.start()
        syncFloatingSwitches()
    }

    override fun onStop() {
        super.onStop()
        batteryHelper.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        floatingSettings.release()
    }

    private fun setupUi() {
        val versionText = "v${BuildConfig.VERSION_NAME}"
        binding.tvHeaderVersion.text = versionText
        binding.tvFooterVersion.text = "BlueBatt $versionText"

        binding.rvDevices.layoutManager = LinearLayoutManager(this)
        binding.rvDevices.adapter = deviceAdapter

        binding.btnScan.setOnClickListener {
            if (!permissionHelper.hasBluetoothPermissions()) {
                permissionHelper.startPermissionFlow()
                return@setOnClickListener
            }
            batteryHelper.refreshDevices()
            Toast.makeText(this, "Memindai perangkat Bluetooth...", Toast.LENGTH_SHORT).show()
        }

        binding.btnFloatingSettings.setOnClickListener {
            val sheet = FloatingSettingsBottomSheet()
            sheet.show(supportFragmentManager, FloatingSettingsBottomSheet.TAG)
        }

        binding.switchFloatingBattery.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingSwitchUi) return@setOnCheckedChangeListener
            if (isChecked) {
                if (!permissionHelper.hasOverlayPermission()) {
                    isUpdatingSwitchUi = true
                    binding.switchFloatingBattery.isChecked = false
                    isUpdatingSwitchUi = false
                    permissionHelper.promptOverlayPermission()
                    return@setOnCheckedChangeListener
                }
                floatingSettings.setBatteryFloatingEnabled(true)
                startOverlayService(FloatingBatteryService::class.java)
            } else {
                floatingSettings.setBatteryFloatingEnabled(false)
                stopService(Intent(this, FloatingBatteryService::class.java))
            }
        }

        binding.switchFloatingKeyboard.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingSwitchUi) return@setOnCheckedChangeListener
            if (isChecked) {
                if (!permissionHelper.hasOverlayPermission()) {
                    isUpdatingSwitchUi = true
                    binding.switchFloatingKeyboard.isChecked = false
                    isUpdatingSwitchUi = false
                    permissionHelper.promptOverlayPermission()
                    return@setOnCheckedChangeListener
                }
                if (!permissionHelper.hasAccessibilityPermission()) {
                    isUpdatingSwitchUi = true
                    binding.switchFloatingKeyboard.isChecked = false
                    isUpdatingSwitchUi = false
                    permissionHelper.promptAccessibilityPermission()
                    return@setOnCheckedChangeListener
                }
                floatingSettings.setKeyboardFloatingEnabled(true)
                startOverlayService(FloatingKeyboardService::class.java)
            } else {
                floatingSettings.setKeyboardFloatingEnabled(false)
                stopService(Intent(this, FloatingKeyboardService::class.java))
            }
        }
    }

    private fun setupBottomTabs() {
        binding.bottomNav.selectedItemId = R.id.nav_beranda
        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_beranda -> true
                R.id.nav_tentang -> {
                    startActivity(Intent(this, AboutActivity::class.java))
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                    true
                }
                else -> false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        binding.bottomNav.selectedItemId = R.id.nav_beranda
        syncFloatingSwitches()
    }

    private fun syncFloatingSwitches() {
        val settings = floatingSettings.getSettings()
        isUpdatingSwitchUi = true
        binding.switchFloatingBattery.isChecked =
            settings.batteryFloatingEnabled && permissionHelper.hasOverlayPermission()
        binding.switchFloatingKeyboard.isChecked =
            settings.keyboardFloatingEnabled &&
                permissionHelper.hasOverlayPermission() &&
                permissionHelper.hasAccessibilityPermission()
        isUpdatingSwitchUi = false
    }

    private fun startOverlayService(serviceClass: Class<*>) {
        val intent = Intent(this, serviceClass)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}
