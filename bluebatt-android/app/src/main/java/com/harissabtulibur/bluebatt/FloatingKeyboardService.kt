package com.harissabtulibur.bluebatt

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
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

class FloatingKeyboardService : Service(), KeystrokeListener {

    private lateinit var windowManager: WindowManager
    private lateinit var floatingSettings: FloatingSettings
    private val keyBuffer = KeystrokeBuffer(maxLength = 30)

    private var rootView: View? = null
    private var containerKeyboard: LinearLayout? = null
    private var contentGroup: LinearLayout? = null
    private var tvKeyCombo: TextView? = null
    private var tvKeyHistory: TextView? = null
    private var tvMiniDot: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        floatingSettings = FloatingSettings(this)
        floatingSettings.registerExternalListener(prefListener)

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        setupFloatingView()
        KeystrokeBus.register(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        applyVisualSettings()
        resetAutoHideTimer()
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        KeystrokeBus.unregister(this)
        mainHandler.removeCallbacks(autoHideRunnable)
        floatingSettings.unregisterExternalListener(prefListener)
        floatingSettings.release()

        rootView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        rootView = null
    }

    override fun onKeystrokeCaptured(mapped: MappedKeyResult, sourceName: String) {
        if (isMinimized) {
            expandBubble()
        }

        val (primaryText, activeWord) = keyBuffer.push(mapped)
        tvKeyCombo?.text = primaryText.ifEmpty { "⌨️ Siap" }
        tvKeyHistory?.text = when {
            mapped.isWordBoundary -> "Kata baru..."
            activeWord.isNotEmpty() -> "Kata: $activeWord"
            else -> mapped.displayLabel
        }
        resetAutoHideTimer()
    }

    private fun setupFloatingView() {
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.floating_keyboard, null)
        rootView = view
        containerKeyboard = view.findViewById(R.id.containerKeyboardBubble)
        contentGroup = view.findViewById(R.id.layoutKeyboardContent)
        tvKeyCombo = view.findViewById(R.id.tvFloatingKeyCombo)
        tvKeyHistory = view.findViewById(R.id.tvFloatingKeyHistory)
        tvMiniDot = view.findViewById(R.id.tvKeyboardMiniDot)

        val settings = floatingSettings.getSettings()
        val dm = resources.displayMetrics
        val (initX, initY) = calculateCoordinates(settings, dm.widthPixels, dm.heightPixels)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            buildWindowFlags(settings.showOnLockScreen),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (settings.keyboardX >= 0) settings.keyboardX else initX
            y = if (settings.keyboardY >= 0) settings.keyboardY else initY
        }

        layoutParams = params
        windowManager.addView(view, params)

        setupTouchHandling(view)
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
                        floatingSettings.saveKeyboardPosition(params.x, params.y)
                    } else if (isClick) {
                        if (isMinimized) {
                            expandBubble()
                        } else {
                            keyBuffer.clear()
                            tvKeyCombo?.text = "⌨️ Siap"
                            tvKeyHistory?.text = "Kata baru..."
                        }
                    }
                    resetAutoHideTimer()
                    true
                }
                else -> false
            }
        }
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
        val container = containerKeyboard ?: return
        val comboText = tvKeyCombo ?: return
        val historyText = tvKeyHistory ?: return
        val params = layoutParams ?: return
        val settings = floatingSettings.getSettings()

        view.alpha = if (isMinimized) 0.4f else (settings.opacity / 100f)

        val comboSp: Float
        val historySp: Float
        val padH: Int
        val padV: Int
        when (settings.size) {
            FloatingSize.SMALL -> {
                comboSp = 13f
                historySp = 11f
                padH = dpToPx(10)
                padV = dpToPx(6)
            }
            FloatingSize.MEDIUM -> {
                comboSp = 16f
                historySp = 13f
                padH = dpToPx(14)
                padV = dpToPx(10)
            }
            FloatingSize.LARGE -> {
                comboSp = 20f
                historySp = 16f
                padH = dpToPx(18)
                padV = dpToPx(12)
            }
        }

        comboText.setTextSize(TypedValue.COMPLEX_UNIT_SP, comboSp)
        historyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, historySp)
        container.setPadding(padH, padV, padH, padV)

        val bgDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(16).toFloat()
            when (settings.backgroundColor) {
                FloatingBgColor.BLACK -> {
                    setColor(Color.parseColor("#EE111827"))
                    setStroke(dpToPx(1), Color.parseColor("#44FFFFFF"))
                    comboText.setTextColor(Color.WHITE)
                    historyText.setTextColor(Color.parseColor("#CBD5E1"))
                }
                FloatingBgColor.WHITE -> {
                    setColor(Color.parseColor("#F5FFFFFF"))
                    setStroke(dpToPx(1), Color.parseColor("#CBD5E1"))
                    comboText.setTextColor(Color.parseColor("#0F172A"))
                    historyText.setTextColor(Color.parseColor("#475569"))
                }
                FloatingBgColor.BLUE -> {
                    setColor(Color.parseColor("#EE1D4ED8"))
                    setStroke(dpToPx(1), Color.parseColor("#6693C5FD"))
                    comboText.setTextColor(Color.WHITE)
                    historyText.setTextColor(Color.parseColor("#DBEAFE"))
                }
                FloatingBgColor.TRANSPARENT -> {
                    setColor(Color.parseColor("#44000000"))
                    setStroke(dpToPx(1), Color.parseColor("#88FFFFFF"))
                    comboText.setTextColor(Color.WHITE)
                    historyText.setTextColor(Color.parseColor("#E2E8F0"))
                }
            }
        }
        container.background = bgDrawable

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
        contentGroup?.visibility = View.GONE
        tvMiniDot?.visibility = View.VISIBLE
        rootView?.alpha = 0.4f
    }

    private fun expandBubble() {
        isMinimized = false
        contentGroup?.visibility = View.VISIBLE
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
        val marginTop = dpToPx(140)
        val marginBottom = dpToPx(190)
        return when (settings.initialPosition) {
            InitialPosition.TOP_LEFT -> marginX to marginTop
            InitialPosition.TOP_RIGHT -> (screenW - dpToPx(200)).coerceAtLeast(marginX) to marginTop
            InitialPosition.BOTTOM_LEFT -> marginX to (screenH - marginBottom).coerceAtLeast(marginTop)
            InitialPosition.BOTTOM_RIGHT -> (screenW - dpToPx(200)).coerceAtLeast(marginX) to (screenH - marginBottom).coerceAtLeast(marginTop)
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
                "Floating Keyboard BlueBatt",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menampilkan pop up keystroke keyboard Bluetooth secara realtime"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            1,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("BlueBatt Floating Keyboard")
            .setContentText("Menangkap keystroke keyboard Bluetooth secara realtime")
            .setSmallIcon(R.drawable.ic_device_keyboard)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "bluebatt_floating_keyboard"
        private const val NOTIFICATION_ID = 1002
    }
}
