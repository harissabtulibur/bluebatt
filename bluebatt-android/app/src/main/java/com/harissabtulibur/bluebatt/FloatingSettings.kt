package com.harissabtulibur.bluebatt

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData

enum class FloatingSize(val key: String) {
    SMALL("small"),
    MEDIUM("medium"),
    LARGE("large");

    companion object {
        fun fromKey(key: String?): FloatingSize {
            return entries.firstOrNull { it.key == key } ?: MEDIUM
        }
    }
}

enum class InitialPosition(val key: String) {
    TOP_LEFT("top_left"),
    TOP_RIGHT("top_right"),
    BOTTOM_LEFT("bottom_left"),
    BOTTOM_RIGHT("bottom_right");

    companion object {
        fun fromKey(key: String?): InitialPosition {
            return entries.firstOrNull { it.key == key } ?: TOP_RIGHT
        }
    }
}

enum class FloatingBgColor(val key: String) {
    BLACK("black"),
    WHITE("white"),
    BLUE("blue"),
    TRANSPARENT("transparent");

    companion object {
        fun fromKey(key: String?): FloatingBgColor {
            return entries.firstOrNull { it.key == key } ?: BLACK
        }
    }
}

data class FloatingSettingsData(
    val opacity: Int = 90,
    val size: FloatingSize = FloatingSize.MEDIUM,
    val draggable: Boolean = true,
    val autoHide: Boolean = false,
    val autoHideDelaySec: Int = 5,
    val initialPosition: InitialPosition = InitialPosition.TOP_RIGHT,
    val showOnLockScreen: Boolean = false,
    val backgroundColor: FloatingBgColor = FloatingBgColor.BLACK,
    val batteryFloatingEnabled: Boolean = false,
    val keyboardFloatingEnabled: Boolean = false,
    val batteryX: Int = -1,
    val batteryY: Int = -1,
    val keyboardX: Int = -1,
    val keyboardY: Int = -1
)

class FloatingSettings(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settingsLiveData = MutableLiveData<FloatingSettingsData>()
    val settingsLiveData: LiveData<FloatingSettingsData> = _settingsLiveData

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _settingsLiveData.postValue(getSettings())
    }

    init {
        _settingsLiveData.value = getSettings()
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
    }

    fun getSettings(): FloatingSettingsData {
        return FloatingSettingsData(
            opacity = prefs.getInt(KEY_OPACITY, DEFAULT_OPACITY).coerceIn(20, 100),
            size = FloatingSize.fromKey(prefs.getString(KEY_SIZE, FloatingSize.MEDIUM.key)),
            draggable = prefs.getBoolean(KEY_DRAGGABLE, true),
            autoHide = prefs.getBoolean(KEY_AUTO_HIDE, false),
            autoHideDelaySec = prefs.getInt(KEY_AUTO_HIDE_DELAY, DEFAULT_AUTO_HIDE_SEC).coerceIn(3, 10),
            initialPosition = InitialPosition.fromKey(
                prefs.getString(KEY_INITIAL_POSITION, InitialPosition.TOP_RIGHT.key)
            ),
            showOnLockScreen = prefs.getBoolean(KEY_SHOW_ON_LOCK_SCREEN, false),
            backgroundColor = FloatingBgColor.fromKey(
                prefs.getString(KEY_BG_COLOR, FloatingBgColor.BLACK.key)
            ),
            batteryFloatingEnabled = prefs.getBoolean(KEY_BATTERY_ENABLED, false),
            keyboardFloatingEnabled = prefs.getBoolean(KEY_KEYBOARD_ENABLED, false),
            batteryX = prefs.getInt(KEY_BATTERY_X, -1),
            batteryY = prefs.getInt(KEY_BATTERY_Y, -1),
            keyboardX = prefs.getInt(KEY_KEYBOARD_X, -1),
            keyboardY = prefs.getInt(KEY_KEYBOARD_Y, -1)
        )
    }

    fun setOpacity(opacity: Int) {
        prefs.edit().putInt(KEY_OPACITY, opacity.coerceIn(20, 100)).apply()
    }

    fun setSize(size: FloatingSize) {
        prefs.edit().putString(KEY_SIZE, size.key).apply()
    }

    fun setDraggable(draggable: Boolean) {
        prefs.edit().putBoolean(KEY_DRAGGABLE, draggable).apply()
    }

    fun setAutoHide(autoHide: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_HIDE, autoHide).apply()
    }

    fun setAutoHideDelaySec(seconds: Int) {
        prefs.edit().putInt(KEY_AUTO_HIDE_DELAY, seconds.coerceIn(3, 10)).apply()
    }

    fun setInitialPosition(position: InitialPosition) {
        prefs.edit()
            .putString(KEY_INITIAL_POSITION, position.key)
            .putInt(KEY_BATTERY_X, -1)
            .putInt(KEY_BATTERY_Y, -1)
            .putInt(KEY_KEYBOARD_X, -1)
            .putInt(KEY_KEYBOARD_Y, -1)
            .apply()
    }

    fun setShowOnLockScreen(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_ON_LOCK_SCREEN, show).apply()
    }

    fun setBackgroundColor(color: FloatingBgColor) {
        prefs.edit().putString(KEY_BG_COLOR, color.key).apply()
    }

    fun setBatteryFloatingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BATTERY_ENABLED, enabled).apply()
    }

    fun setKeyboardFloatingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEYBOARD_ENABLED, enabled).apply()
    }

    fun saveBatteryPosition(x: Int, y: Int) {
        prefs.edit().putInt(KEY_BATTERY_X, x).putInt(KEY_BATTERY_Y, y).apply()
    }

    fun saveKeyboardPosition(x: Int, y: Int) {
        prefs.edit().putInt(KEY_KEYBOARD_X, x).putInt(KEY_KEYBOARD_Y, y).apply()
    }

    fun resetToDefaults() {
        prefs.edit()
            .putInt(KEY_OPACITY, DEFAULT_OPACITY)
            .putString(KEY_SIZE, FloatingSize.MEDIUM.key)
            .putBoolean(KEY_DRAGGABLE, true)
            .putBoolean(KEY_AUTO_HIDE, false)
            .putInt(KEY_AUTO_HIDE_DELAY, DEFAULT_AUTO_HIDE_SEC)
            .putString(KEY_INITIAL_POSITION, InitialPosition.TOP_RIGHT.key)
            .putBoolean(KEY_SHOW_ON_LOCK_SCREEN, false)
            .putString(KEY_BG_COLOR, FloatingBgColor.BLACK.key)
            .putInt(KEY_BATTERY_X, -1)
            .putInt(KEY_BATTERY_Y, -1)
            .putInt(KEY_KEYBOARD_X, -1)
            .putInt(KEY_KEYBOARD_Y, -1)
            .apply()
    }

    fun registerExternalListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterExternalListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun release() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
    }

    companion object {
        const val PREFS_NAME = "bluebatt_floating_prefs"
        const val KEY_OPACITY = "opacity"
        const val KEY_SIZE = "size"
        const val KEY_DRAGGABLE = "draggable"
        const val KEY_AUTO_HIDE = "auto_hide"
        const val KEY_AUTO_HIDE_DELAY = "auto_hide_delay_sec"
        const val KEY_INITIAL_POSITION = "initial_position"
        const val KEY_SHOW_ON_LOCK_SCREEN = "show_on_lock_screen"
        const val KEY_BG_COLOR = "bg_color"
        const val KEY_BATTERY_ENABLED = "battery_floating_enabled"
        const val KEY_KEYBOARD_ENABLED = "keyboard_floating_enabled"
        const val KEY_BATTERY_X = "battery_pos_x"
        const val KEY_BATTERY_Y = "battery_pos_y"
        const val KEY_KEYBOARD_X = "keyboard_pos_x"
        const val KEY_KEYBOARD_Y = "keyboard_pos_y"

        const val DEFAULT_OPACITY = 90
        const val DEFAULT_AUTO_HIDE_SEC = 5
    }
}
