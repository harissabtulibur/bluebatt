package com.harissabtulibur.bluebatt

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlin.math.abs

class FloatingBatteryService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var floatingSettings: FloatingSettings
    private var rootView: View? = null
    private var containerBubble: LinearLayout? = null
    private var tvBubbleText: TextView? = null
    private var tvMiniDot: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var batteryHelper: BluetoothBatteryHelper? = null
    private var latestEmoji: String = "🎧"
    private var latestBattery: Int = -1
    private var isMinimized: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoHideRunnable = Runnable { minimizeBubble() }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == FloatingSettings.KEY_INITIAL_POSITION) {
            applyInitialPosition()
        }
        applyVisualSettings()
        resetAutoHideTimer()
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothBatteryHelper.ACTION_BLUEBATT_BATTERY_UPDATE) {
                val battery = intent.getIntExtra(BluetoothBatteryHelper.EXTRA_PRIMARY_BATTERY, -1)
                val categoryName = intent.getStringExtra(BluetoothBatteryHelper.EXTRA_PRIMARY_CATEGORY)
                latestBattery = battery
                latestEmoji = categoryToEmoji(categoryName)
                updateBubbleText()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        floatingSettings = FloatingSettings(this)
        floatingSettings.registerExternalListener(prefListener)

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        val filter = IntentFilter(BluetoothBatteryHelper.ACTION_BLUEBATT_BATTERY_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(batteryReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(batteryReceiver, filter)
        }

        setupFloatingView()

        batteryHelper = BluetoothBatteryHelper(this) { devices ->
            val primary = devices.firstOrNull { it.isConnected && it.batteryLevel >= 0 }
                ?: devices.firstOrNull { it.batteryLevel >= 0 }
            if (primary != null) {
                latestBattery = primary.batteryLevel
                latestEmoji = categoryToEmoji(primary.category.name)
            } else {
                latestBattery = -1
                latestEmoji = "🎧"
            }
            updateBubbleText()
        }.also { it.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        applyVisualSettings()
        resetAutoHideTimer()
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(autoHideRunnable)
        floatingSettings.unregisterExternalListener(prefListener)
        floatingSettings.release()
        batteryHelper?.stop()

        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: IllegalArgumentException) {
        }

        rootView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        rootView = null
    }

    private fun setupFloatingView() {
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.floating_battery, null)
        rootView = view
        containerBubble = view.findViewById(R.id.containerBatteryBubble)
        tvBubbleText = view.findViewById(R.id.tvFloatingBattery)
        tvMiniDot = view.findViewById(R.id.tvBatteryMiniDot)

        val settings = floatingSettings.getSettings()
        val displayMetrics = resources.displayMetrics
        val (initX, initY) = calculateCoordinates(settings, displayMetrics.widthPixels, displayMetrics.heightPixels)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            buildWindowFlags(settings.showOnLockScreen),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (settings.batteryX >= 0) settings.batteryX else initX
            y = if (settings.batteryY >= 0) settings.batteryY else initY
        }

        layoutParams = params
        windowManager.addView(view, params)

        setupTouchHandling(view)
        updateBubbleText()
        applyVisualSettings()
        resetAutoHideTimer()
    }

    private fun setupTouchHandling(view: View) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isClick = true

        view.setOnTouchListener { _, event ->
            val params = layoutParams ?: return@setOnTouchListener false
            val settings = floatingSettings.getSettings()

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isClick = true
                    if (isMinimized) {
                        expandBubble()
                    }
                    resetAutoHideTimer()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        isClick = false
                    }
                    if (settings.draggable) {
                        params.x = (initialX + dx).coerceAtLeast(0)
                        params.y = (initialY + dy).coerceAtLeast(0)
                        try {
                            windowManager.updateViewLayout(view, params)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (settings.draggable && !isClick) {
                        floatingSettings.saveBatteryPosition(params.x, params.y)
                    } else if (isClick && isMinimized) {
                        expandBubble()
                    }
                    resetAutoHideTimer()
                    true
                }
                else -> false
            }
        }
    }

    private fun updateBubbleText() {
        val label = if (latestBattery in 0..100) {
            "$latestEmoji $latestBattery%"
        } else {
            "$latestEmoji --%"
        }
        tvBubbleText?.text = label
    }

    private fun applyInitialPosition() {
        val view = rootView ?: return
        val params = layoutParams ?: return
        val settings = floatingSettings.getSettings()
        val dm = resources.displayMetrics
        val (x, y) = calculateCoordinates(settings, dm.widthPixels, dm.heightPixels)
        params.x = x
        params.y = y
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    private fun applyVisualSettings() {
        val view = rootView ?: return
        val bubble = containerBubble ?: return
        val textView = tvBubbleText ?: return
        val params = layoutParams ?: return
        val settings = floatingSettings.getSettings()

        // Opacity
        view.alpha = if (isMinimized) 0.4f else (settings.opacity / 100f)

        // Size
        val textSizeSp: Float
        val padH: Int
        val padV: Int
        when (settings.size) {
            FloatingSize.SMALL -> {
                textSizeSp = 12f
                padH = dpToPx(10)
                padV = dpToPx(6)
            }
            FloatingSize.MEDIUM -> {
                textSizeSp = 15f
                padH = dpToPx(14)
                padV = dpToPx(8)
            }
            FloatingSize.LARGE -> {
                textSizeSp = 18f
                padH = dpToPx(18)
                padV = dpToPx(11)
            }
        }
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
        bubble.setPadding(padH, padV, padH, padV)

        // Background color & text contrast
        val bgDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(24).toFloat()
            when (settings.backgroundColor) {
                FloatingBgColor.BLACK -> {
                    setColor(Color.parseColor("#EE111827"))
                    setStroke(dpToPx(1), Color.parseColor("#44FFFFFF"))
                    textView.setTextColor(Color.WHITE)
                }
                FloatingBgColor.WHITE -> {
                    setColor(Color.parseColor("#F5FFFFFF"))
                    setStroke(dpToPx(1), Color.parseColor("#CBD5E1"))
                    textView.setTextColor(Color.parseColor("#0F172A"))
                }
                FloatingBgColor.BLUE -> {
                    setColor(Color.parseColor("#EE1D4ED8"))
                    setStroke(dpToPx(1), Color.parseColor("#6693C5FD"))
                    textView.setTextColor(Color.WHITE)
                }
                FloatingBgColor.TRANSPARENT -> {
                    setColor(Color.parseColor("#44000000"))
                    setStroke(dpToPx(1), Color.parseColor("#88FFFFFF"))
                    textView.setTextColor(Color.WHITE)
                }
            }
        }
        bubble.background = bgDrawable

        // Lock screen flag
        params.flags = buildWindowFlags(settings.showOnLockScreen)
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    private fun resetAutoHideTimer() {
        mainHandler.removeCallbacks(autoHideRunnable)
        val settings = floatingSettings.getSettings()
        if (settings.autoHide) {
            mainHandler.postDelayed(autoHideRunnable, settings.autoHideDelaySec * 1000L)
        } else if (isMinimized) {
            expandBubble()
        }
    }

    private fun minimizeBubble() {
        val settings = floatingSettings.getSettings()
        if (!settings.autoHide) return
        isMinimized = true
        tvBubbleText?.visibility = View.GONE
        tvMiniDot?.visibility = View.VISIBLE
        rootView?.alpha = 0.4f
    }

    private fun expandBubble() {
        isMinimized = false
        tvBubbleText?.visibility = View.VISIBLE
        tvMiniDot?.visibility = View.GONE
        val settings = floatingSettings.getSettings()
        rootView?.alpha = settings.opacity / 100f
    }

    private fun buildWindowFlags(showOnLockScreen: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (showOnLockScreen) {
            @Suppress("DEPRECATION")
            flags = flags or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        }
        return flags
    }

    private fun calculateCoordinates(
        settings: FloatingSettingsData,
        screenW: Int,
        screenH: Int
    ): Pair<Int, Int> {
        val marginX = dpToPx(16)
        val marginTop = dpToPx(72)
        val marginBottom = dpToPx(120)
        return when (settings.initialPosition) {
            InitialPosition.TOP_LEFT -> marginX to marginTop
            InitialPosition.TOP_RIGHT -> (screenW - dpToPx(120)).coerceAtLeast(marginX) to marginTop
            InitialPosition.BOTTOM_LEFT -> marginX to (screenH - marginBottom).coerceAtLeast(marginTop)
            InitialPosition.BOTTOM_RIGHT -> (screenW - dpToPx(120)).coerceAtLeast(marginX) to (screenH - marginBottom).coerceAtLeast(marginTop)
        }
    }

    private fun categoryToEmoji(categoryName: String?): String {
        return when (categoryName) {
            DeviceCategory.KEYBOARD.name -> "⌨️"
            DeviceCategory.MOUSE.name -> "🖱️"
            DeviceCategory.GAMEPAD.name -> "🎮"
            DeviceCategory.HEADSET.name -> "🎧"
            else -> "🔋"
        }
    }

    private fun dpToPx(dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Floating Baterai BlueBatt",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menampilkan bubble baterai Bluetooth di atas aplikasi lain"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("BlueBatt Floating Baterai")
            .setContentText("Memantau baterai Bluetooth secara realtime")
            .setSmallIcon(R.drawable.ic_device_bluetooth)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "bluebatt_floating_battery"
        private const val NOTIFICATION_ID = 1001
    }
}
