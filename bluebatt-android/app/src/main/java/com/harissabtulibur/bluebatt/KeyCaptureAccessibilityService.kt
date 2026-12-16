package com.harissabtulibur.bluebatt

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.CopyOnWriteArraySet

interface KeystrokeListener {
    fun onKeystrokeCaptured(mapped: MappedKeyResult, sourceName: String)
}

object KeystrokeBus {
    private val listeners = CopyOnWriteArraySet<KeystrokeListener>()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun register(listener: KeystrokeListener) {
        listeners.add(listener)
    }

    fun unregister(listener: KeystrokeListener) {
        listeners.remove(listener)
    }

    fun dispatch(mapped: MappedKeyResult, sourceName: String) {
        mainHandler.post {
            listeners.forEach { it.onKeystrokeCaptured(mapped, sourceName) }
        }
    }
}

class KeyCaptureAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceConnected = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Keystroke capture happens in onKeyEvent
    }

    override fun onInterrupt() {
        // Required override
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceConnected = false
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false

        if (event.action == KeyEvent.ACTION_DOWN) {
            val device = InputDevice.getDevice(event.deviceId)
            val isVirtual = device == null || device.isVirtual
            if (!isVirtual) {
                val mapped = KeyMapper.map(event)
                val sourceName = device?.name ?: "Bluetooth Keyboard"
                KeystrokeBus.dispatch(mapped, sourceName)
            } else if (event.isFromSource(InputDevice.SOURCE_KEYBOARD)) {
                val mapped = KeyMapper.map(event)
                KeystrokeBus.dispatch(mapped, "Keyboard")
            }
        }
        // Return false so keystrokes continue reaching the foreground app normally
        return false
    }

    companion object {
        @Volatile
        var isServiceConnected: Boolean = false
            private set
    }
}
