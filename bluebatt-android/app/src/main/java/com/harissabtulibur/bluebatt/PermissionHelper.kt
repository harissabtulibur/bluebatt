package com.harissabtulibur.bluebatt

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class PermissionHelper(
    private val activity: AppCompatActivity,
    private val onAllStepsCompleted: () -> Unit = {}
) {

    private var currentStep = Step.BLUETOOTH
    private var isFlowRunning = false

    private enum class Step {
        BLUETOOTH,
        LOCATION,
        NOTIFICATIONS,
        OVERLAY,
        ACCESSIBILITY,
        DONE
    }

    private val runtimePermissionLauncher: ActivityResultLauncher<Array<String>> =
        activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val allGranted = results.values.all { it }
            if (allGranted) {
                advanceFrom(currentStep)
            } else {
                showDeniedDialog(
                    title = when (currentStep) {
                        Step.BLUETOOTH -> "Izin Bluetooth Diperlukan"
                        Step.LOCATION -> "Izin Lokasi Diperlukan"
                        Step.NOTIFICATIONS -> "Izin Notifikasi Diperlukan"
                        else -> "Izin Diperlukan"
                    },
                    message = when (currentStep) {
                        Step.BLUETOOTH -> "BlueBatt membutuhkan izin Bluetooth Scan, Connect, dan Advertise untuk membaca baterai perangkat Bluetooth Anda."
                        Step.LOCATION -> "Izin lokasi diperlukan oleh sistem Android untuk memindai perangkat Bluetooth Low Energy (BLE)."
                        Step.NOTIFICATIONS -> "Izin notifikasi diperlukan agar layanan Floating Baterai dan Keyboard tetap berjalan stabil di background."
                        else -> "Izin ini dibutuhkan agar fitur BlueBatt berjalan normal."
                    },
                    settingsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", activity.packageName, null)
                    }
                )
            }
        }

    private val settingsLauncher: ActivityResultLauncher<Intent> =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            advanceFrom(currentStep)
        }

    fun startPermissionFlow() {
        if (isFlowRunning) return
        isFlowRunning = true
        processStep(Step.BLUETOOTH)
    }

    fun hasBluetoothPermissions(): Boolean {
        return getBluetoothPermissions().all {
            ContextCompat.checkSelfPermission(activity, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasOverlayPermission(): Boolean {
        return Settings.canDrawOverlays(activity)
    }

    fun hasAccessibilityPermission(): Boolean {
        return isAccessibilityServiceEnabled(activity)
    }

    fun promptOverlayPermission(onLater: () -> Unit = {}) {
        AlertDialog.Builder(activity)
            .setTitle("Izin Tampil di Atas Aplikasi Lain")
            .setMessage("Aktifkan izin Overlay agar bubble Floating Baterai dan Floating Keyboard dapat tampil di atas aplikasi lain.")
            .setPositiveButton("Buka Setting") { _, _ ->
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${activity.packageName}")
                )
                settingsLauncher.launch(intent)
            }
            .setNegativeButton("Nanti Saja") { dialog, _ ->
                dialog.dismiss()
                onLater()
            }
            .setCancelable(false)
            .show()
    }

    fun promptAccessibilityPermission(onLater: () -> Unit = {}) {
        AlertDialog.Builder(activity)
            .setTitle("Izin Aksesibilitas Keyboard")
            .setMessage("Aktifkan layanan Aksesibilitas BlueBatt agar Floating Keyboard bisa membaca tombol keyboard Bluetooth secara realtime.")
            .setPositiveButton("Buka Setting") { _, _ ->
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                settingsLauncher.launch(intent)
            }
            .setNegativeButton("Nanti Saja") { dialog, _ ->
                dialog.dismiss()
                onLater()
            }
            .setCancelable(false)
            .show()
    }

    private fun processStep(step: Step) {
        currentStep = step
        when (step) {
            Step.BLUETOOTH -> {
                val perms = getBluetoothPermissions()
                if (hasBluetoothPermissions()) {
                    processStep(Step.LOCATION)
                } else {
                    runtimePermissionLauncher.launch(perms)
                }
            }
            Step.LOCATION -> {
                if (hasLocationPermission()) {
                    processStep(Step.NOTIFICATIONS)
                } else {
                    runtimePermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
                }
            }
            Step.NOTIFICATIONS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
                    runtimePermissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                } else {
                    processStep(Step.OVERLAY)
                }
            }
            Step.OVERLAY -> {
                if (hasOverlayPermission()) {
                    processStep(Step.ACCESSIBILITY)
                } else {
                    promptOverlayPermission {
                        processStep(Step.ACCESSIBILITY)
                    }
                }
            }
            Step.ACCESSIBILITY -> {
                if (hasAccessibilityPermission()) {
                    processStep(Step.DONE)
                } else {
                    promptAccessibilityPermission {
                        processStep(Step.DONE)
                    }
                }
            }
            Step.DONE -> {
                isFlowRunning = false
                onAllStepsCompleted()
            }
        }
    }

    private fun advanceFrom(step: Step) {
        val next = when (step) {
            Step.BLUETOOTH -> Step.LOCATION
            Step.LOCATION -> Step.NOTIFICATIONS
            Step.NOTIFICATIONS -> Step.OVERLAY
            Step.OVERLAY -> Step.ACCESSIBILITY
            Step.ACCESSIBILITY -> Step.DONE
            Step.DONE -> Step.DONE
        }
        processStep(next)
    }

    private fun showDeniedDialog(title: String, message: String, settingsIntent: Intent) {
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Buka Setting") { _, _ ->
                settingsLauncher.launch(settingsIntent)
            }
            .setNegativeButton("Nanti Saja") { dialog, _ ->
                dialog.dismiss()
                advanceFrom(currentStep)
            }
            .setCancelable(false)
            .show()
    }

    private fun getBluetoothPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN
            )
        }
    }

    companion object {
        fun isAccessibilityServiceEnabled(context: Context): Boolean {
            val expectedComponentName = ComponentName(context, KeyCaptureAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val componentNameString = splitter.next()
                val enabledService = ComponentName.unflattenFromString(componentNameString)
                if (enabledService != null && enabledService == expectedComponentName) {
                    return true
                }
            }
            return false
        }
    }
}
