package com.zara.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class FloatingPanelService : Service() {
    companion object {
        const val ACTION_UPDATE = "com.zara.assistant.UPDATE_PANEL"
        const val ACTION_STOP = "com.zara.assistant.STOP_PANEL"
        const val ACTION_COLLAPSE = "com.zara.assistant.COLLAPSE_PANEL"
        const val EXTRA_STATUS = "panel_status"
        const val EXTRA_TEXT = "panel_text"
        const val EXTRA_LEVEL = "panel_level"
        private const val CHANNEL_ID = "zara_floating_panel"
        private const val NOTIFICATION_ID = 504
    }

    private lateinit var windowManager: WindowManager
    private var panel: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var statusView: TextView? = null
    private var transcriptView: TextView? = null
    private var inputView: EditText? = null
    private var expanded = false

    override fun onCreate() {
        super.onCreate()
        getSharedPreferences("zara_panel", MODE_PRIVATE).edit().putBoolean("active", true).apply()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        createPanel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSelf()
            ACTION_COLLAPSE -> collapse()
            ACTION_UPDATE -> {
                statusView?.text = intent.getStringExtra(EXTRA_STATUS) ?: "ЗАРА ГОТОВА"
                transcriptView?.text = intent.getStringExtra(EXTRA_TEXT) ?: ""
            }
        }
        return START_NOT_STICKY
    }

    private fun createPanel() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(7), dp(7), dp(9), dp(7))
            background = surface(27)
            elevation = dp(12).toFloat()
        }

        val logo = TextView(this).apply {
            text = "Z"
            textSize = 25f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.rgb(211, 166, 255))
            setShadowLayer(13f, 0f, 0f, Color.rgb(139, 45, 255))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(42, 22, 62))
                setStroke(dp(1), Color.rgb(151, 87, 205))
            }
            setOnClickListener { if (expanded) collapse() else expand() }
            contentDescription = "Открыть Zara"
        }
        root.addView(logo, LinearLayout.LayoutParams(dp(42), dp(42)))

        val capsule = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(9), dp(1), 0, dp(1))
        }
        val stateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusView = TextView(this).apply {
            text = "ZARA ГОТОВА"
            textSize = 10f
            letterSpacing = .06f
            setTextColor(Color.rgb(196, 158, 225))
            typeface = Typeface.DEFAULT_BOLD
        }
        stateRow.addView(statusView, LinearLayout.LayoutParams(0, dp(18), 1f))
        val close = TextView(this).apply {
            text = "−"
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(211, 190, 225))
            setOnClickListener { collapse() }
        }
        stateRow.addView(close, LinearLayout.LayoutParams(dp(28), dp(24)))
        capsule.addView(stateRow)

        val transcript = TextView(this).apply {
            text = "Введите команду или нажмите микрофон"
            textSize = 11f
            setTextColor(Color.rgb(185, 169, 199))
            maxLines = 1
            visibility = View.GONE
        }
        transcriptView = transcript
        capsule.addView(transcript, LinearLayout.LayoutParams(-1, dp(18)))

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        inputView = EditText(this).apply {
            hint = "Сообщение Zara..."
            textSize = 13f
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(139, 123, 151))
            setPadding(dp(10), 0, dp(8), 0)
            background = surface(16)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                    sendTextCommand()
                    true
                } else false
            }
        }
        inputRow.addView(inputView, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(5) })

        val mic = TextView(this).apply {
            text = "●"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(218, 183, 248))
            background = surface(14)
            contentDescription = "Голосовая команда"
            setOnClickListener {
                launchHome(voice = true)
                collapse()
            }
        }
        inputRow.addView(mic, LinearLayout.LayoutParams(dp(38), dp(40)).apply { marginEnd = dp(5) })
        val send = TextView(this).apply {
            text = "➤"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = surface(14, true)
            contentDescription = "Отправить команду"
            setOnClickListener { sendTextCommand() }
        }
        inputRow.addView(send, LinearLayout.LayoutParams(dp(38), dp(40)))
        capsule.addView(inputRow)
        root.addView(capsule, LinearLayout.LayoutParams(dp(246), -2))
        panel = root

        val lp = WindowManager.LayoutParams(
            dp(58), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(14)
            y = dp(110)
        }
        params = lp
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        root.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = lp.x; startY = lp.y; moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) > dp(5) || kotlin.math.abs(dy) > dp(5)) moved = true
                    if (moved) {
                        lp.x = (startX + dx).coerceAtLeast(0)
                        lp.y = (startY + dy).coerceAtLeast(0)
                        try { windowManager.updateViewLayout(root, lp) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && !expanded) expand()
                    true
                }
                else -> true
            }
        }
        try { windowManager.addView(root, lp) } catch (_: Exception) { stopSelf() }
    }

    private fun expand() {
        val root = panel as? LinearLayout ?: return
        val capsule = root.getChildAt(1) as? LinearLayout ?: return
        expanded = true
        capsule.visibility = View.VISIBLE
        capsule.getChildAt(1).visibility = View.VISIBLE
        params?.let { lp ->
            lp.width = dp(300)
            // Keep the overlay interactive only inside its own bounds. Touches outside
            // the capsule must continue to reach the app underneath.
            lp.flags = (lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()) or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            try { windowManager.updateViewLayout(root, lp) } catch (_: Exception) {}
        }
        inputView?.requestFocus()
    }

    private fun collapse() {
        val root = panel as? LinearLayout ?: return
        val capsule = root.getChildAt(1) as? LinearLayout ?: return
        expanded = false
        capsule.visibility = View.GONE
        inputView?.clearFocus()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(root.windowToken, 0)
        params?.let { lp ->
            lp.width = dp(58)
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            try { windowManager.updateViewLayout(root, lp) } catch (_: Exception) {}
        }
    }

    private fun sendTextCommand() {
        val command = inputView?.text?.toString()?.trim().orEmpty()
        if (command.isBlank()) return
        transcriptView?.text = command
        inputView?.setText("")
        launchHome(command = command)
        collapse()
    }

    private fun launchHome(command: String? = null, voice: Boolean = false) {
        val intent = Intent(this, HomeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (!command.isNullOrBlank()) {
                action = HomeActivity.ACTION_PANEL_COMMAND
                putExtra(HomeActivity.EXTRA_PANEL_COMMAND, command)
            } else if (voice) {
                action = HomeActivity.ACTION_PANEL_VOICE
            }
        }
        startActivity(intent)
    }

    private fun surface(radius: Int, accent: Boolean = false) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(if (accent) Color.rgb(91, 35, 145) else Color.argb(246, 22, 16, 29))
        setStroke(dp(1), if (accent) Color.rgb(170, 104, 232) else Color.rgb(105, 68, 133))
    }

    private fun buildNotification(): Notification {
        val stopIntent = PendingIntent.getService(this, 505,
            Intent(this, FloatingPanelService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(this, 506, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        builder.setSmallIcon(R.drawable.ic_zara)
            .setContentTitle("Zara — плавающая кнопка активна")
            .setContentText("Нажми Z, чтобы открыть компактную капсулу")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Остановить", stopIntent)
        if (contentIntent != null) builder.setContentIntent(contentIntent)
        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Плавающее окно Zara", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Статус работы плавающей кнопки Zara"
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        getSharedPreferences("zara_panel", MODE_PRIVATE).edit().putBoolean("active", false).apply()
        panel?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        panel = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
