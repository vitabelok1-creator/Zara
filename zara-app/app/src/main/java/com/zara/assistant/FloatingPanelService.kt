package com.zara.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

class FloatingPanelService : Service() {
    companion object {
        const val ACTION_UPDATE = "com.zara.assistant.UPDATE_PANEL"
        const val ACTION_STOP = "com.zara.assistant.STOP_PANEL"
        const val EXTRA_STATUS = "panel_status"
        const val EXTRA_TEXT = "panel_text"
        const val EXTRA_LEVEL = "panel_level"
        private const val CHANNEL_ID = "zara_floating_panel"
        private const val NOTIFICATION_ID = 504
    }

    private lateinit var windowManager: WindowManager
    private var panel: View? = null
    private var statusView: TextView? = null
    private var transcriptView: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var details: View? = null
    private var expanded = true
    private var waveformView: WaveformView? = null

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
            ACTION_UPDATE -> {
                statusView?.text = intent.getStringExtra(EXTRA_STATUS) ?: "ЗАРА АКТИВНА"
                transcriptView?.text = intent.getStringExtra(EXTRA_TEXT) ?: ""
                waveformView?.setInputLevel(intent.getFloatExtra(EXTRA_LEVEL, 0f))
            }
        }
        return START_NOT_STICKY
    }

    private fun createPanel() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.argb(242, 22, 16, 29))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.rgb(135, 75, 190))
            }
            elevation = dp(12).toFloat()
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = TextView(this).apply {
            text = "Z"; textSize = 23f; typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.rgb(205, 151, 255))
            setShadowLayer(14f, 0f, 0f, Color.rgb(139, 45, 255))
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(34), dp(34)))
        val title = TextView(this).apply {
            text = "ZARA"; textSize = 12f; letterSpacing = 0.16f
            setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(34), 1f).apply { gravity = Gravity.CENTER_VERTICAL })
        val close = TextView(this).apply {
            text = "×"; textSize = 25f; gravity = Gravity.CENTER
            setTextColor(Color.rgb(190, 170, 205))
            setOnClickListener { stopSelf() }
        }
        header.addView(close, LinearLayout.LayoutParams(dp(32), dp(34)))
        container.addView(header)

        val collapse = TextView(this).apply {
            text = "−"; textSize = 22f; gravity = Gravity.CENTER
            setTextColor(Color.rgb(190, 170, 205))
            setOnClickListener {
                expanded = !expanded
                details?.visibility = if (expanded) View.VISIBLE else View.GONE
                text = if (expanded) "−" else "+"
            }
        }
        header.addView(collapse, LinearLayout.LayoutParams(dp(30), dp(34)))
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val wave = WaveformView()
        waveformView = wave
        body.addView(wave, LinearLayout.LayoutParams(-1, dp(34)))

        statusView = TextView(this).apply {
            text = "ЗАРА ГОТОВА"; textSize = 11f; letterSpacing = 0.08f
            setTextColor(Color.rgb(199, 164, 225)); typeface = Typeface.DEFAULT_BOLD
        }
        body.addView(statusView)

        transcriptView = TextView(this).apply {
            text = "Здесь появится распознанная речь"
            textSize = 13f; setTextColor(Color.WHITE); maxLines = 3
            setPadding(0, dp(6), 0, 0)
        }
        body.addView(transcriptView)
        details = body
        container.addView(body)

        val lp = WindowManager.LayoutParams(
            dp(300), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0; y = dp(90)
        }
        var startX = 0f
        var startY = 0f
        var initialX = 0
        var initialY = 0
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX; startY = event.rawY
                    initialX = lp.x; initialY = lp.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = initialX + (event.rawX - startX).toInt()
                    lp.y = initialY + (event.rawY - startY).toInt()
                    try { windowManager.updateViewLayout(container, lp) } catch (_: Exception) {}
                    true
                }
                else -> false
            }
        }
        panel = container
        params = lp
        try {
            windowManager.addView(container, lp)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private inner class WaveformView : View(this@FloatingPanelService) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(190, 116, 255)
            strokeWidth = dp(3).toFloat()
            strokeCap = Paint.Cap.ROUND
        }
        private val levels = floatArrayOf(0.25f, 0.48f, 0.78f, 1f, 0.68f, 0.42f, 0.24f, 0.58f, 0.88f, 0.52f, 0.3f)
        private var inputLevel = 0f

        fun setInputLevel(value: Float) {
            inputLevel = value.coerceIn(0f, 1f)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val center = height / 2f
            val step = width.toFloat() / (levels.size + 1)
            val phase = (System.currentTimeMillis() % 1200L) / 1200f * 6.28318f
            levels.forEachIndexed { index, level ->
                val pulse = 0.55f + 0.45f * kotlin.math.abs(kotlin.math.sin(phase + index * 0.62f))
                val half = dp(2) + dp(12) * level * pulse * (0.12f + inputLevel * 0.88f)
                val x = step * (index + 1)
                canvas.drawLine(x, center - half, x, center + half, paint)
            }
            postInvalidateDelayed(70)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = PendingIntent.getService(
            this, 505, Intent(this, FloatingPanelService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(this, 506, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        builder.setSmallIcon(R.drawable.ic_zara)
            .setContentTitle("Zara — плавающее окно активно")
            .setContentText("Окно можно перемещать поверх приложений")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Остановить", stopIntent)
        if (contentIntent != null) builder.setContentIntent(contentIntent)
        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Плавающее окно Zara", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Статус работы плавающего окна Zara"
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        getSharedPreferences("zara_panel", MODE_PRIVATE).edit().putBoolean("active", false).apply()
        waveformView = null
        panel?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        panel = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
