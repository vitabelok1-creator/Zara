package com.zara.assistant

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.media.AudioManager
import android.view.KeyEvent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.EditText
import androidx.core.view.WindowCompat
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

class HomeActivity : Activity() {
    companion object {
        const val ACTION_PANEL_COMMAND = "com.zara.assistant.PANEL_COMMAND"
        const val ACTION_PANEL_VOICE = "com.zara.assistant.PANEL_VOICE"
        const val EXTRA_PANEL_COMMAND = "panel_command"
    }

    private val requestAudioPermission = 1001
    private val requestOverlayPermission = 1002
    private val requestNotificationPermission = 1003
    private val requestWakePermission = 1004
    private var pendingWakeStart = false
    private var pendingPanelStart = false
    private var panelActive = false
    private var currentAudioLevel = 0f
    private var speechRecognizer: SpeechRecognizer? = null
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var listenButton: TextView
    private lateinit var wakeButton: TextView
    private var drawerRoot: View? = null
    private val chatMessages = mutableListOf<Pair<Boolean, String>>()
    private var chatVoiceCapture = false
    private var chatVoiceInput: EditText? = null
    private val aiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ZaraSpeech.initialize(applicationContext)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        panelActive = getSharedPreferences("zara_panel", MODE_PRIVATE).getBoolean("active", false)
        restoreChatHistory()
        window.statusBarColor = Color.rgb(5, 4, 7)
        window.navigationBarColor = Color.rgb(5, 4, 7)

        val root = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(16, 8, 28), Color.rgb(5, 4, 8), Color.BLACK))
        }

        val menuButton = TextView(this).apply {
            text = "☰"
            textSize = 27f
            setTextColor(Color.rgb(213, 178, 245))
            gravity = Gravity.CENTER
            contentDescription = "Открыть меню"
            setBackground(makeSurface(16))
            animateOnTouch()
            setOnClickListener { showDrawer(root) }
        }
        root.addView(menuButton, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.TOP or Gravity.START).apply {
            setMargins(dp(18), dp(22), 0, 0)
        })

        val settingsButton = TextView(this).apply {
            text = "⚙"
            textSize = 25f
            setTextColor(Color.rgb(213, 178, 245))
            gravity = Gravity.CENTER
            contentDescription = "Настройки"
            background = makeSurface(16)
            animateOnTouch()
            setOnClickListener { showSettingsScreen() }
        }
        root.addView(settingsButton, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(22), dp(18), 0)
        })

        val halo = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(28, 174, 92, 255))
            }
            elevation = dp(8).toFloat()
        }
        root.addView(halo, FrameLayout.LayoutParams(dp(230), dp(230), Gravity.CENTER).apply {
            bottomMargin = dp(54)
        })

        val ring = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(2), Color.argb(150, 177, 105, 235))
            }
        }
        root.addView(ring, FrameLayout.LayoutParams(dp(214), dp(214), Gravity.CENTER).apply {
            bottomMargin = dp(54)
        })

        val logo = TextView(this).apply {
            text = "Z"
            textSize = 154f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.rgb(195, 126, 255))
            gravity = Gravity.CENTER
            setShadowLayer(34f, 0f, 0f, Color.rgb(139, 45, 255))
        }
        root.addView(logo, FrameLayout.LayoutParams(dp(250), dp(250), Gravity.CENTER).apply {
            bottomMargin = dp(58)
        })

        status = TextView(this).apply {
            val active = getSharedPreferences("zara_wake", MODE_PRIVATE).getBoolean("active", false)
            text = if (active) "ЗАРА АКТИВНА" else "ЗАРА ГОТОВА"
            textSize = 14f
            letterSpacing = 0.16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(196, 163, 224))
            gravity = Gravity.CENTER
        }
        root.addView(status, FrameLayout.LayoutParams(-1, dp(44), Gravity.CENTER).apply {
            topMargin = dp(190)
        })

        transcript = TextView(this).apply {
            text = if (getSharedPreferences("zara_wake", MODE_PRIVATE).getBoolean("active", false))
                "Скажи «Зара», чтобы отдать команду"
            else "Фоновое прослушивание выключено"
            textSize = 14f
            setTextColor(Color.rgb(160, 145, 172))
            gravity = Gravity.CENTER
            maxLines = 3
        }
        root.addView(transcript, FrameLayout.LayoutParams(-1, dp(64), Gravity.CENTER).apply {
            topMargin = dp(270)
            setMargins(dp(28), dp(270), dp(28), 0)
        })

        // Kept as non-visible state holders for the existing speech callback code.
        listenButton = TextView(this)
        wakeButton = TextView(this).apply {
            text = if (getSharedPreferences("zara_wake", MODE_PRIVATE).getBoolean("active", false)) "ФОН ВКЛ" else "ФОН"
        }
        setContentView(root)
        // The conversation is the app's home screen; keep the legacy landing view underneath
        // only as a fallback for existing navigation paths.
        showChatScreen()
        consumePanelIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumePanelIntent(intent)
    }

    private fun consumePanelIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_PANEL_COMMAND -> {
                val command = intent.getStringExtra(EXTRA_PANEL_COMMAND)?.trim().orEmpty()
                if (command.isNotBlank()) {
                    setTranscript(command)
                    handleVoiceCommand(command)
                }
                intent.action = null
            }
            ACTION_PANEL_VOICE -> {
                beginVoiceInput()
                intent.action = null
            }
        }
    }

    private fun makeSurface(radius: Int, accent: Boolean = false): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(if (accent) Color.rgb(91, 35, 145) else Color.argb(210, 28, 17, 43))
            setStroke(dp(1), if (accent) Color.rgb(170, 104, 232) else Color.rgb(76, 48, 101))
        }

    private fun showDrawer(root: FrameLayout) {
        if (drawerRoot != null) return
        val overlay = FrameLayout(this).apply {
            alpha = 0f
            setBackgroundColor(Color.argb(155, 0, 0, 0))
        }
        val drawer = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(20), dp(30), dp(16), dp(18))
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.rgb(28, 13, 45), Color.rgb(12, 8, 20))).apply {
                setCornerRadii(floatArrayOf(0f, 0f, dp(26).toFloat(), dp(26).toFloat(),
                    dp(26).toFloat(), dp(26).toFloat(), 0f, 0f))
                setStroke(dp(1), Color.rgb(92, 52, 127))
            }
            isClickable = true
            setOnClickListener { }
        }
        overlay.setOnClickListener { closeDrawer(root, overlay, drawer) }

        val brand = TextView(this).apply {
            text = "Z"
            textSize = 52f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.rgb(195, 126, 255))
            setShadowLayer(22f, 0f, 0f, Color.rgb(139, 45, 255))
        }
        drawer.addView(brand, android.widget.LinearLayout.LayoutParams(-1, dp(72)))
        val name = TextView(this).apply {
            text = "Zara"
            textSize = 23f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        drawer.addView(name)
        val subtitle = TextView(this).apply {
            text = "Голосовой помощник"
            textSize = 13f
            setTextColor(Color.rgb(175, 155, 190))
        }
        drawer.addView(subtitle, android.widget.LinearLayout.LayoutParams(-1, dp(34)))

        addDrawerItem(drawer, "⌂", "Главная") { closeDrawer(root, overlay, drawer) }
        addDrawerItem(drawer, "✦", "Нейросеть") {
            root.removeView(overlay); drawerRoot = null
            startActivity(Intent(this, ModelSettingsActivity::class.java))
        }
        addDrawerItem(drawer, "✉", "Чат с Zara") {
            root.removeView(overlay); drawerRoot = null
            showChatScreen()
        }
        addDrawerItem(drawer, "▦", "Функции") {
            root.removeView(overlay); drawerRoot = null
            showFeaturesScreen()
        }
        addDrawerItem(drawer, "◉", "Фоновый режим") {
            root.removeView(overlay); drawerRoot = null
            val active = getSharedPreferences("zara_wake", MODE_PRIVATE).getBoolean("active", false)
            if (active) {
                stopService(Intent(this, WakeWordService::class.java))
                getSharedPreferences("zara_wake", MODE_PRIVATE).edit().putBoolean("active", false).apply()
                setStatus("ФОНОВОЕ ПРОСЛУШИВАНИЕ ВЫКЛЮЧЕНО")
                setTranscript("Zara больше не слушает ключевую фразу.")
                wakeButton.text = "ФОН"
            } else requestWakeWordService()
        }
        addDrawerItem(drawer, "▣", "Плавающее окно") {
            root.removeView(overlay); drawerRoot = null
            panelActive = getSharedPreferences("zara_panel", MODE_PRIVATE).getBoolean("active", false)
            if (panelActive) stopFloatingPanel() else requestFloatingPanel()
        }
        addDrawerItem(drawer, "⚙", "Настройки") {
            root.removeView(overlay); drawerRoot = null
            showSettingsScreen()
        }
        addDrawerItem(drawer, "ⓘ", "О приложении") {
            root.removeView(overlay); drawerRoot = null
            showAboutScreen()
        }

        val spacer = View(this)
        drawer.addView(spacer, android.widget.LinearLayout.LayoutParams(1, 0, 1f))
        val active = getSharedPreferences("zara_wake", MODE_PRIVATE).getBoolean("active", false)
        val footer = TextView(this).apply {
            text = if (active) "●  Активна\nГотова услышать «Зара»" else "○  Фоновый режим выключен"
            textSize = 13f
            setTextColor(if (active) Color.rgb(113, 235, 155) else Color.rgb(185, 164, 199))
            setPadding(dp(12), dp(16), dp(8), dp(16))
            background = makeSurface(18)
        }
        drawer.addView(footer, android.widget.LinearLayout.LayoutParams(-1, dp(70)))
        overlay.addView(drawer, FrameLayout.LayoutParams(dp(292), -1, Gravity.START))
        drawer.translationX = -dp(292).toFloat()
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        drawerRoot = overlay
        overlay.animate().alpha(1f).setDuration(180).start()
        drawer.animate().translationX(0f).alpha(1f).setDuration(240).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }

    private fun addDrawerItem(
        drawer: android.widget.LinearLayout,
        symbol: String,
        label: String,
        action: () -> Unit
    ) {
        val item = TextView(this).apply {
            text = "$symbol     $label"
            textSize = 16f
            setTextColor(Color.rgb(230, 216, 242))
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(8), 0)
            minHeight = dp(50)
            background = makeSurface(14)
            animateOnTouch()
            setOnClickListener { closeDrawer(drawerRoot?.parent as? FrameLayout ?: return@setOnClickListener, drawerRoot ?: return@setOnClickListener, drawer); action() }
        }
        val params = android.widget.LinearLayout.LayoutParams(-1, dp(48))
        params.bottomMargin = dp(6)
        drawer.addView(item, params)
    }

    private fun View.animateOnTouch() {
        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN ->
                    view.animate().scaleX(0.97f).scaleY(0.97f).alpha(0.88f).setDuration(90).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(150).start()
            }
            false
        }
    }

    private fun closeDrawer(root: FrameLayout, overlay: View, drawer: View) {
        if (drawerRoot == null) return
        overlay.animate().alpha(0f).setDuration(170).start()
        drawer.animate().translationX(-dp(292).toFloat()).alpha(0f).setDuration(190)
            .withEndAction {
                root.removeView(overlay)
                drawerRoot = null
            }.start()
    }

    private fun showSettingsScreen() {
        val wake = getSharedPreferences("zara_wake", MODE_PRIVATE).getBoolean("active", false)
        val overlay = Settings.canDrawOverlays(this)
        val notifications = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val accessibility = isZaraAccessibilityEnabled()
        showAppScreen("Настройки", "Управляй работой и разрешениями Zara") {
            addScreenCard("Голос Zara", "Русский голос Android. Можно изменить скорость и высоту голоса или отключить речь.", "Настроить") {
                showVoiceSettingsDialog()
            }
            addScreenCard("Нейросеть Qwen", "Загрузка и управление локальной моделью ИИ.", "Открыть") {
                startActivity(Intent(this@HomeActivity, ModelSettingsActivity::class.java))
            }
            addScreenCard("Фоновое прослушивание", if (wake) "Включено · Zara ждёт ключевую фразу" else "Выключено · включи, чтобы звать Zara голосом", if (wake) "Остановить" else "Включить") {
                if (wake) {
                    stopService(Intent(this@HomeActivity, WakeWordService::class.java))
                    getSharedPreferences("zara_wake", MODE_PRIVATE).edit().putBoolean("active", false).apply()
                    setStatus("ФОНОВОЕ ПРОСЛУШИВАНИЕ ВЫКЛЮЧЕНО")
                    setTranscript("Фоновый режим остановлен.")
                } else requestWakeWordService()
            }
            addScreenCard("Специальные возможности", if (accessibility) "Разрешены · Zara может нажимать и вводить текст" else "Не включены · нужны для управления экраном", "Открыть настройки") {
                showAccessibilityDisclosure()
            }
            addScreenCard("Плавающее окно", if (overlay) "Разрешено" else "Нужно разрешение на показ поверх приложений", "Настроить") {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            addScreenCard("Уведомления", if (notifications) "Разрешены" else "Не разрешены · нужны для видимого статуса фоновой работы", "Настроить") {
                if (Build.VERSION.SDK_INT >= 26) startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
            addScreenCard("Микрофон", if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) "Разрешён" else "Не разрешён", "Настроить") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
            addScreenCard("Энергосбережение", "Android может ограничивать фоновую работу. Проверь настройки батареи для Zara.", "Открыть настройки приложения") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
    }

    private fun showVoiceSettingsDialog() {
        val content = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val muted = ZaraSpeech.isMuted(this)
        val muteButton = android.widget.Button(this).apply {
            text = if (muted) "Включить голос" else "Замолчать"
            isAllCaps = false
            setOnClickListener {
                val next = !ZaraSpeech.isMuted(this@HomeActivity)
                ZaraSpeech.setMuted(this@HomeActivity, next)
                text = if (next) "Включить голос" else "Замолчать"
            }
        }
        content.addView(muteButton)
        val speedLabel = TextView(this).apply {
            setTextColor(Color.rgb(226, 211, 240))
            text = "Скорость речи: %.2f".format(Locale.US, ZaraSpeech.speed(this@HomeActivity))
            setPadding(0, dp(12), 0, 0)
        }
        content.addView(speedLabel)
        val speed = android.widget.SeekBar(this).apply {
            max = 85
            progress = ((ZaraSpeech.speed(this@HomeActivity) - 0.65f) / 0.85f * max).toInt().coerceIn(0, max)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                    val rate = 0.65f + value.toFloat() / bar!!.max.coerceAtLeast(1) * 0.85f
                    ZaraSpeech.setSpeed(this@HomeActivity, rate)
                    speedLabel.text = "Скорость речи: %.2f".format(Locale.US, rate)
                }
                override fun onStartTrackingTouch(bar: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(bar: android.widget.SeekBar?) {}
            })
        }
        content.addView(speed)
        val pitchLabel = TextView(this).apply {
            setTextColor(Color.rgb(226, 211, 240))
            text = "Высота голоса: %.2f".format(Locale.US, ZaraSpeech.pitch(this@HomeActivity))
            setPadding(0, dp(8), 0, 0)
        }
        content.addView(pitchLabel)
        val pitch = android.widget.SeekBar(this).apply {
            max = 70
            progress = ((ZaraSpeech.pitch(this@HomeActivity) - 0.7f) / 0.7f * max).toInt().coerceIn(0, max)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                    val tone = 0.7f + value.toFloat() / bar!!.max.coerceAtLeast(1) * 0.7f
                    ZaraSpeech.setPitch(this@HomeActivity, tone)
                    pitchLabel.text = "Высота голоса: %.2f".format(Locale.US, tone)
                }
                override fun onStartTrackingTouch(bar: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(bar: android.widget.SeekBar?) {}
            })
        }
        content.addView(pitch)
        val test = android.widget.Button(this).apply {
            text = "Проверить голос"
            isAllCaps = false
            setOnClickListener { ZaraSpeech.speak(this@HomeActivity, "Привет. Я Zara. Проверка русского голоса.") }
        }
        content.addView(test)
        android.app.AlertDialog.Builder(this)
            .setTitle("Голос Zara")
            .setView(content)
            .setPositiveButton("Готово", null)
            .show()
    }

    private fun showFeaturesScreen() {
        showAppScreen("Возможности", "Общая система голоса, чата и управления телефоном") {
            addScreenCard("Локальная нейросеть Qwen", "Отвечает на вопросы и разбирает свободные русские команды прямо на телефоне. Нужна предварительная загрузка модели.", "Настроить") {
                startActivity(Intent(this@HomeActivity, ModelSettingsActivity::class.java))
            }
            addScreenCard("Чат и голосовой ввод", "Можно писать сообщения или надиктовывать их. История чата сохраняется на телефоне.")
            addScreenCard("Единый контекст", "Голосовые команды и переписка используют общую историю, чтобы Zara учитывала предыдущие сообщения.")
            addScreenCard("Управление телефоном", "Открытие приложений, поиск, нажатия, ввод текста, прокрутка и возврат назад.", "Настроить") {
                showAccessibilityDisclosure()
            }
            addScreenCard("Фоновая активация", "Локальное распознавание ключевой фразы «Зара».", "Настроить") { showSettingsScreen() }
            addScreenCard("Плавающая панель", "Показывает состояние Zara поверх других приложений.", "Включить") { requestFloatingPanel() }
        }
    }


    private fun restoreChatHistory() {
        chatMessages.clear()
        val raw = getSharedPreferences("zara_chat", MODE_PRIVATE).getString("history", "[]") ?: "[]"
        try {
            val array = JSONArray(raw)
            for (i in 0 until minOf(array.length(), 100)) {
                val item = array.optJSONObject(i) ?: continue
                chatMessages.add(item.optBoolean("user") to item.optString("text"))
            }
        } catch (_: Exception) {
            chatMessages.clear()
        }
    }

    private fun saveChatHistory() {
        val array = JSONArray()
        chatMessages.takeLast(100).forEach { (user, message) ->
            array.put(JSONObject().put("user", user).put("text", message))
        }
        getSharedPreferences("zara_chat", MODE_PRIVATE).edit()
            .putString("history", array.toString()).apply()
    }

    private fun showChatScreen() {
        val dialog = android.app.Dialog(this)
        val page = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(10, 7, 15), Color.rgb(5, 4, 8)))
        }
        val header = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = TextView(this).apply {
            text = "‹"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(218, 183, 248))
            background = makeSurface(15)
            setOnClickListener { finish() }
        }
        header.addView(back, android.widget.LinearLayout.LayoutParams(dp(46), dp(46)))
        val title = TextView(this).apply {
            text = "Zara  ·  ИИ-помощник"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(12), 0, 0, 0)
        }
        header.addView(title, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
        val settings = TextView(this).apply {
            text = "⚙"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(205, 174, 231))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            contentDescription = "Настройки Zara"
            setOnClickListener { showSettingsScreen() }
        }
        header.addView(settings, android.widget.LinearLayout.LayoutParams(dp(42), dp(46)))
        val scroll = android.widget.ScrollView(this)
        val messages = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(2), dp(8), dp(2), dp(8))
        }

        val clear = TextView(this).apply {
            text = "⋯"
            textSize = 24f
            setTextColor(Color.rgb(205, 174, 231))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener {
                android.app.AlertDialog.Builder(this@HomeActivity)
                    .setTitle("Очистить переписку?")
                    .setMessage("История чата будет удалена с этого телефона.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Очистить") { _, _ ->
                        chatMessages.clear()
                        saveChatHistory()
                        messages.removeAllViews()
                        addChatBubble(messages, false, "История очищена. Можем начать новый разговор.")
                    }.show()
            }
        }
        header.addView(clear)
        page.addView(header, android.widget.LinearLayout.LayoutParams(-1, dp(54)))

        val hint = TextView(this).apply {
            text = "Проверяю состояние локальной нейросети…"
            textSize = 11f
            setTextColor(Color.rgb(177, 154, 195))
            setPadding(dp(4), dp(2), 0, dp(8))
        }
        page.addView(hint)
        aiScope.launch {
            hint.text = if (ZaraAi.isReady()) "Qwen загружена · чат и голос работают на общей нейросети"
                else "Локальная Qwen · если модель ещё не скачана, открой раздел «Нейросеть»"
        }

        if (chatMessages.isEmpty()) {
            addChatBubble(messages, false, "Привет! Я Zara. Напиши сообщение или надиктуй его кнопкой микрофона.")
        } else {
            chatMessages.forEach { item -> addChatBubble(messages, item.first, item.second) }
        }
        scroll.addView(messages)
        page.addView(scroll, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))

        val inputRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        val input = EditText(this).apply {
            this.hint = "Напиши сообщение..."
            textSize = 14f
            setSingleLine(false)
            maxLines = 3
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(151, 132, 166))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = makeSurface(16)
        }
        chatVoiceInput = input
        inputRow.addView(input, android.widget.LinearLayout.LayoutParams(0, dp(50), 1f).apply {
            marginEnd = dp(8)
        })
        val mic = TextView(this).apply {
            text = "🎙"
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(226, 205, 244))
            background = makeSurface(16)
            contentDescription = "Надиктовать сообщение"
            setOnClickListener {
                chatVoiceCapture = true
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    startListening()
                } else {
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), requestAudioPermission)
                }
            }
        }
        inputRow.addView(mic, android.widget.LinearLayout.LayoutParams(dp(50), dp(50)).apply {
            marginEnd = dp(8)
        })
        val send = TextView(this).apply {
            text = "➤"
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = makeSurface(16, true)
        }
        send.setOnClickListener {
            val message = input.text.toString().trim()
            if (message.isNotEmpty()) {
                chatMessages.add(true to message)
                while (chatMessages.size > 100) chatMessages.removeAt(0)
                saveChatHistory()
                addChatBubble(messages, true, message)
                input.setText("")
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                val waiting = TextView(this@HomeActivity).apply {
                    text = "Zara думает…"
                    textSize = 13f
                    setTextColor(Color.rgb(177, 154, 195))
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                }
                messages.addView(waiting)
                send.isEnabled = false
                input.isEnabled = false
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                val history = chatMessages.dropLast(1).toList()
                aiScope.launch {
                    val reply = try {
                        respondToChatMessage(message, history) { stage -> waiting.text = stage }
                    } catch (error: Exception) {
                        "Не удалось обработать сообщение. " +
                            (error.message ?: "Проверь, что локальная модель Qwen загружена.")
                    }
                    messages.removeView(waiting)
                    chatMessages.add(false to reply)
                    while (chatMessages.size > 100) chatMessages.removeAt(0)
                    saveChatHistory()
                    addChatBubble(messages, false, reply)
                    ZaraSpeech.speak(applicationContext, reply)
                    send.isEnabled = true
                    input.isEnabled = true
                    scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                }
            }
        }
        inputRow.addView(send, android.widget.LinearLayout.LayoutParams(dp(50), dp(50)))
        page.addView(inputRow)

        dialog.setOnDismissListener {
            chatVoiceCapture = false
            chatVoiceInput = null
            speechRecognizer?.cancel()
        }
        dialog.setContentView(page)
        dialog.show()
        dialog.window?.let { chatWindow ->
            WindowCompat.setDecorFitsSystemWindows(chatWindow, true)
            chatWindow.setBackgroundDrawableResource(android.R.color.transparent)
            chatWindow.statusBarColor = Color.rgb(5, 4, 8)
            chatWindow.navigationBarColor = Color.rgb(5, 4, 8)
            chatWindow.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT,
                android.view.WindowManager.LayoutParams.MATCH_PARENT)
            chatWindow.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }

    /**
     * Routes clear phone-control requests from chat to the same allowlisted executor as voice.
     * Ordinary conversation continues to use the normal local AI reply path.
     */
    private suspend fun respondToChatMessage(
        message: String,
        history: List<Pair<Boolean, String>>,
        onProgress: ((String) -> Unit)? = null
    ): String {
        // Remove the assistant wake-name prefix before classifying a chat command.
        // Without this, "Зара, открой ChatGPT..." was treated as ordinary chat and
        // the model could display its internal JSON plan instead of executing it.
        val commandText = message.trim().replace(Regex("(?iu)^зара[,:;\\s]+"), "").trim()
        val normalized = commandText.lowercase(Locale("ru", "RU"))
            .replace(Regex("[,!?;:]"), " ").replace(Regex("\\s+"), " ").trim()
        // Recognize polite/natural requests, but don't treat every mention of YouTube
        // or a floating window in an informational question as a phone-control command.
        val commandLead = Regex(
            "^(?:(?:пожалуйста|можешь|можно|давай|мне нужно|мне надо|хочу|помоги(?: мне)?)\\s+)*" +
                "(?:открой|запусти|перейди|переключи|нажми|введи|напиши|прокрути|листай|найди|найти|поищи|загугли|включи|выключи|верни|отправь|поставь|установи|позвони|набери|увеличь|уменьши|прибавь|убавь|подготовь|создай|громче|тише|ярче|следующий|предыдущий|пауза|продолжи)\\b"
        )
        val searchIntent = normalized.startsWith("сделай поиск ") ||
            normalized.startsWith("сделай поисковый запрос ") ||
            normalized.startsWith("поищи ") || normalized.startsWith("найди ")
        val floatingIntent = normalized.contains("плавающ") &&
            Regex("\\b(сделай|открой|переведи|помести|переключи|включи)\\b").containsMatchIn(normalized)
        val youtubeIntent = (normalized.startsWith("youtube ") || normalized.startsWith("ютуб ") || normalized.startsWith("ютюб ")) &&
            Regex("\\b(открой|найди|найти|поищи|включи)\\b").containsMatchIn(normalized)
        val looksLikeCommand = commandLead.containsMatchIn(normalized) || searchIntent ||
            floatingIntent || youtubeIntent ||
            normalized in listOf("назад", "домой", "вниз", "вверх", "открой настройки")

        if (!looksLikeCommand) return ZaraAi.reply(applicationContext, message, history) { partial -> onProgress?.invoke(partial) }
        val steps = ZaraAi.planCommand(applicationContext, commandText, history)
            ?: return "Не получилось составить безопасный план действий. Попробуй уточнить запрос."
        if (steps.isEmpty()) {
            return ZaraAi.reply(applicationContext, message, history) { partial -> onProgress?.invoke(partial) }
        }
        return executeCommandPlan(steps, onProgress)
    }

    private suspend fun executeCommandPlan(steps: List<ZaraAi.CommandStep>, onProgress: ((String) -> Unit)? = null): String {
        val completed = mutableListOf<String>()
        for ((index, step) in steps.withIndex()) {
            val label = when (step.action) {
                "open_youtube" -> "Открываю YouTube"
                "open_chrome" -> "Открываю Chrome"
                "open_app" -> "Открываю ${step.value}"
                "youtube_search", "youtube_latest_search" -> "Ищу на YouTube: ${step.value}"
                "web_search" -> "Ищу в интернете: ${step.value}"
                "wait_for_text" -> "Жду появления: ${step.value}"
                "open_first_video" -> "Открываю первое видео"
                "set_timer" -> "Ставлю таймер"
                "set_alarm" -> "Открываю установку будильника"
                "volume_up" -> "Увеличиваю громкость"
                "volume_down" -> "Уменьшаю громкость"
                "media_play" -> "Продолжаю музыку"
                "media_pause" -> "Ставлю музыку на паузу"
                "media_toggle" -> "Переключаю воспроизведение"
                "media_next" -> "Следующий трек"
                "media_previous" -> "Предыдущий трек"
                "brightness_panel" -> "Открываю настройки яркости"
                "torch_on" -> "Включаю фонарик"
                "torch_off" -> "Выключаю фонарик"
                "wifi_panel" -> "Открываю настройки Wi-Fi"
                "bluetooth_panel" -> "Открываю настройки Bluetooth"
                "dial_number" -> "Открываю набор номера"
                "draft_message" -> "Готовлю черновик сообщения"
                "home_for_pip" -> "Пробую включить плавающее окно"
                "tap_text" -> "Нажимаю: ${step.value}"
                "type_text" -> "Ввожу текст"
                "press_enter" -> "Запускаю поиск"
                "open_settings" -> "Открываю настройки"
                "scroll_down" -> "Прокручиваю вниз"
                "scroll_up" -> "Прокручиваю вверх"
                "back" -> "Возвращаюсь назад"
                "home" -> "Перехожу на главный экран"
                else -> "Выполняю действие"
            }
            setStatus("ШАГ ${index + 1} ИЗ ${steps.size}")
            setTranscript("$label…")
            onProgress?.invoke("Шаг ${index + 1} из ${steps.size}: $label…")
            // Hard safety gate: Zara may prepare a Telegram draft, but must never send it.
            val activePackage = ZaraAccessibilityService.activePackageName().lowercase(Locale.ROOT)
            val isMessenger = activePackage in setOf(
                "org.telegram.messenger", "org.thunderdog.challegram",
                "com.whatsapp", "com.whatsapp.w4b", "org.thoughtcrime.securesms",
                "com.discord", "com.instagram.android", "jp.naver.line.android",
                "com.viber.voip", "com.facebook.orca", "com.google.android.apps.messaging"
            ) || activePackage.startsWith("org.telegram.messenger.")
            val isSendButton = step.action == "tap_text" &&
                Regex("(?iu)\\b(?:отправить|send|отправка)\\b").containsMatchIn(step.value)
            if ((isMessenger && step.action == "press_enter") || isSendButton) {
                val blocked = "Отправку сообщений Zara не выполняет автоматически. Текст можно проверить и отправить вручную."
                setStatus("АВТООТПРАВКА ЗАБЛОКИРОВАНА")
                setTranscript(blocked)
                return (completed + blocked).joinToString("\n")
            }
            val ok = try {
                when (step.action) {
                    "open_youtube" -> launchPackage("com.google.android.youtube")
                    "open_chrome" -> launchPackage("com.android.chrome")
                    "open_app" -> launchAppByName(step.value)
                    "open_settings" -> { startActivity(Intent(Settings.ACTION_SETTINGS)); true }
                    "set_timer" -> {
                        val seconds = step.value.toIntOrNull()?.takeIf { it in 1..86400 } ?: throw IllegalArgumentException("Некорректная длительность таймера")
                        startActivity(Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                            .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, seconds)
                            .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "Zara")
                            .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false))
                        true
                    }
                    "set_alarm" -> {
                        val parts = step.value.split(":")
                        val hour = parts.getOrNull(0)?.toIntOrNull() ?: throw IllegalArgumentException("Некорректный час будильника")
                        val minute = parts.getOrNull(1)?.toIntOrNull() ?: throw IllegalArgumentException("Некорректная минута будильника")
                        if (hour !in 0..23 || minute !in 0..59) throw IllegalArgumentException("Некорректное время будильника")
                        startActivity(Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                            .putExtra(android.provider.AlarmClock.EXTRA_HOUR, hour)
                            .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, minute)
                            .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "Zara"))
                        true
                    }
                    "volume_up" -> {
                        (getSystemService(AUDIO_SERVICE) as AudioManager)
                            .adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                        true
                    }
                    "volume_down" -> {
                        (getSystemService(AUDIO_SERVICE) as AudioManager)
                            .adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                        true
                    }
                    "media_play" -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                    "media_pause" -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                    "media_toggle" -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    "media_next" -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                    "media_previous" -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    "brightness_panel" -> {
                        val panel = if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_BRIGHTNESS else Settings.ACTION_DISPLAY_SETTINGS
                        startActivity(Intent(panel))
                        true
                    }
                    "torch_on" -> setTorch(true)
                    "torch_off" -> setTorch(false)
                    "wifi_panel" -> {
                        val action = if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
                        startActivity(Intent(action)); true
                    }
                    "bluetooth_panel" -> {
                        val action = if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_BLUETOOTH else Settings.ACTION_BLUETOOTH_SETTINGS
                        startActivity(Intent(action)); true
                    }
                    "dial_number" -> {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(step.value))))
                        true
                    }
                    "draft_message" -> {
                        val sendIntent = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, step.value)
                        startActivity(Intent.createChooser(sendIntent, "Выбери приложение для черновика"))
                        true
                    }
                    "youtube_search" -> {
                        startActivity(Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(step.value))))
                        delay(1200)
                        true
                    }
                    "youtube_latest_search" -> {
                        val url = "https://www.youtube.com/results?search_query=" +
                            Uri.encode(step.value) + "&sp=CAI%3D"
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        // Wait briefly for YouTube to render the sorted results before tapping.
                        waitForVisibleText(step.value, 4500)
                        true
                    }
                    "web_search" -> {
                        startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", step.value))
                        delay(1800)
                        true
                    }
                    "wait_for_text" -> waitForVisibleText(step.value, 7000)
                    "open_first_video" -> ZaraAccessibilityService.clickFirstVideoResult()
                    "tap_text" -> ZaraAccessibilityService.clickText(step.value)
                    "type_text" -> ZaraAccessibilityService.typeText(step.value)
                    "press_enter" -> ZaraAccessibilityService.pressEnter()
                    "home_for_pip" -> ZaraAccessibilityService.goHome()
                    "scroll_down" -> ZaraAccessibilityService.scroll(false)
                    "scroll_up" -> ZaraAccessibilityService.scroll(true)
                    "back" -> ZaraAccessibilityService.globalBack()
                    "home" -> ZaraAccessibilityService.goHome()
                    else -> false
                }
            } catch (_: Exception) { false }

            if (!ok) {
                val message = "Остановилась на шаге ${index + 1} из ${steps.size}: не удалось выполнить «$label». " +
                    "Убедись, что Zara разрешён доступ к специальным возможностям и нужный экран открыт."
                setStatus("ЦЕПОЧКА ОСТАНОВЛЕНА")
                setTranscript(message)
                return (completed + message).joinToString("\\n")
            }
            completed.add("✓ $label")
            when (step.action) {
                "open_youtube", "open_chrome", "open_app" -> delay(700)
                "youtube_latest_search" -> delay(250)
                "open_first_video" -> delay(900)
                "home_for_pip" -> delay(900)
                "tap_text", "type_text", "press_enter" -> delay(500)
                else -> delay(350)
            }
        }
        val result = completed.joinToString("\\n") +
            if (steps.any { it.action == "home_for_pip" })
                "\\nПопытка PiP выполнена. Плавающее окно появится только если YouTube и настройки телефона разрешают PiP."
            else "\\nВсе шаги выполнены."
        setStatus("ЦЕПОЧКА ЗАВЕРШЕНА")
        setTranscript(result)
        return result
    }

    private fun dispatchMediaKey(keyCode: Int): Boolean {
        return try {
            val audio = getSystemService(AUDIO_SERVICE) as AudioManager
            val downTime = android.os.SystemClock.uptimeMillis()
            audio.dispatchMediaKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, keyCode, 0))
            val upTime = android.os.SystemClock.uptimeMillis()
            audio.dispatchMediaKeyEvent(KeyEvent(downTime, upTime, KeyEvent.ACTION_UP, keyCode, 0))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun setTorch(enabled: Boolean): Boolean {
        return try {
            val cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            cameraManager.setTorchMode(cameraId, enabled)
            true
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun waitForVisibleText(query: String, timeoutMs: Long): Boolean {
        val deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            if (ZaraAccessibilityService.hasVisibleText(query)) return true
            delay(350)
        }
        return false
    }

    private fun addChatBubble(container: android.widget.LinearLayout, fromUser: Boolean, message: String) {
        val bubble = TextView(this).apply {
            text = message
            textSize = 14f
            setTextColor(if (fromUser) Color.WHITE else Color.rgb(226, 211, 240))
            setPadding(dp(13), dp(10), dp(13), dp(10))
            background = makeSurface(16, fromUser)
        }
        val params = android.widget.LinearLayout.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.78f).toInt(), -2
        )
        params.gravity = if (fromUser) Gravity.END else Gravity.START
        params.bottomMargin = dp(9)
        container.addView(bubble, params)
    }

    private fun showAboutScreen() {
        showAppScreen("О приложении", "Zara · версия 1.3.1") {
            addScreenCard("Голосовой помощник", "Голос, чат и управление телефоном объединены. Локальная Qwen понимает свободные русские запросы и помогает выбирать действия.")
            addScreenCard("Приватность", "Qwen и распознавание ключевой фразы работают локально после загрузки моделей. Поиск в интернете требует подключения.")
            addScreenCard("Ограничения Android", "Некоторые действия недоступны из-за ограничений системы или конкретных приложений.")
        }
    }

    private fun showAppScreen(title: String, subtitle: String, content: android.widget.LinearLayout.() -> Unit) {
        val dialog = android.app.Dialog(this)
        val page = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(25, 12, 39), Color.rgb(8, 6, 13))).apply {
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), Color.rgb(91, 54, 122))
            }
        }
        val header = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = TextView(this).apply {
            text = "‹"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(218, 183, 248))
            background = makeSurface(15)
            animateOnTouch()
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(back, android.widget.LinearLayout.LayoutParams(dp(48), dp(48)))
        val titles = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        titles.addView(TextView(this).apply {
            text = title
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        titles.addView(TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(Color.rgb(177, 154, 195))
        })
        header.addView(titles, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(header, android.widget.LinearLayout.LayoutParams(-1, dp(58)))
        val scroll = android.widget.ScrollView(this)
        val cards = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, dp(8))
        }
        cards.content()
        scroll.addView(cards)
        page.addView(scroll, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
        dialog.setContentView(page)
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout(resources.displayMetrics.widthPixels - dp(28), resources.displayMetrics.heightPixels - dp(90))
    }

    private fun android.widget.LinearLayout.addScreenCard(
        title: String,
        description: String,
        actionLabel: String? = null,
        action: (() -> Unit)? = null
    ) {
        val card = android.widget.LinearLayout(this@HomeActivity).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(15), dp(13), dp(15), dp(13))
            background = makeSurface(17)
        }
        card.addView(TextView(this@HomeActivity).apply {
            text = title
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(240, 226, 250))
        })
        card.addView(TextView(this@HomeActivity).apply {
            text = description
            textSize = 12f
            setTextColor(Color.rgb(178, 160, 191))
            setPadding(0, dp(5), 0, if (actionLabel == null) 0 else dp(11))
        })
        if (actionLabel != null && action != null) {
            val button = TextView(this@HomeActivity).apply {
                text = actionLabel + "   ›"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(222, 194, 248))
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), 0, dp(10), 0)
                background = makeSurface(12, true)
                animateOnTouch()
                setOnClickListener { action() }
            }
            card.addView(button, android.widget.LinearLayout.LayoutParams(-1, dp(42)))
        }
        val params = android.widget.LinearLayout.LayoutParams(-1, -2)
        params.bottomMargin = dp(10)
        addView(card, params)
    }

    private fun showAccessibilityDisclosure() {
        android.app.AlertDialog.Builder(this)
            .setTitle("Доступ к специальным возможностям")
            .setMessage(
                "Чтобы выполнять твои команды, Zara использует службу специальных возможностей. " +
                "Она может находить элементы на текущем экране, нажимать на них, вводить продиктованный тобой текст, " +
                "прокручивать экран и выполнять возврат назад.\n\n" +
                "Служба работает только после того, как ты сам включишь её в системных настройках. " +
                "Действия запускаются по твоим командам. Не используй Zara для ввода паролей, платёжных данных " +
                "или управления банковскими операциями.\n\n" +
                "Разрешение можно в любой момент отключить в настройках специальных возможностей Android."
            )
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Перейти в настройки") { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .show()
    }

    private fun isZaraAccessibilityEnabled(): Boolean {
        val manager = getSystemService(ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
        return manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName && it.resolveInfo.serviceInfo.name == ZaraAccessibilityService::class.java.name }
    }

    private fun requestWakeWordService() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingWakeStart = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), requestNotificationPermission)
            return
        }
        requestWakeMicrophonePermission()
    }

    private fun requestWakeMicrophonePermission() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingWakeStart = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), requestWakePermission)
            return
        }
        val serviceIntent = Intent(this, WakeWordService::class.java).apply { action = WakeWordService.ACTION_START }
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent) else startService(serviceIntent)
            setStatus("ФОНОВОЕ ПРОСЛУШИВАНИЕ ЗАПУЩЕНО")
            setTranscript("Зара слушает ключевую фразу. Остановить можно кнопкой «ФОН» или из уведомления.")
        } catch (_: Exception) {
            setStatus("НЕ УДАЛОСЬ ЗАПУСТИТЬ ФОН")
            setTranscript("Android не разрешил запустить микрофонный сервис. Открой Zara и попробуй снова.")
        }
    }

    private fun requestFloatingPanel() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingPanelStart = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), requestNotificationPermission)
            return
        }
        requestOverlayAndStart()
    }

    private fun requestOverlayAndStart() {
        if (!Settings.canDrawOverlays(this)) {
            pendingPanelStart = true
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivityForResult(intent, requestOverlayPermission)
            return
        }
        val intent = Intent(this, FloatingPanelService::class.java).apply {
            action = FloatingPanelService.ACTION_UPDATE
            putExtra(FloatingPanelService.EXTRA_STATUS, status.text.toString())
            putExtra(FloatingPanelService.EXTRA_TEXT, transcript.text.toString())
            putExtra(FloatingPanelService.EXTRA_LEVEL, currentAudioLevel)
        }
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        panelActive = true
    }

    private fun stopFloatingPanel() {
        stopService(Intent(this, FloatingPanelService::class.java))
        panelActive = false
    }

    private fun publishPanel() {
        if (!panelActive) return
        val intent = Intent(this, FloatingPanelService::class.java).apply {
            action = FloatingPanelService.ACTION_UPDATE
            putExtra(FloatingPanelService.EXTRA_STATUS, status.text.toString())
            putExtra(FloatingPanelService.EXTRA_TEXT, transcript.text.toString())
            putExtra(FloatingPanelService.EXTRA_LEVEL, currentAudioLevel)
        }
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        } catch (_: Exception) {}
    }

    private fun setStatus(value: CharSequence) {
        status.text = value
        publishPanel()
    }

    private fun setTranscript(value: CharSequence) {
        transcript.text = value
        publishPanel()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestOverlayPermission && pendingPanelStart) {
            pendingPanelStart = false
            if (Settings.canDrawOverlays(this)) requestOverlayAndStart()
        }
    }

    private fun beginVoiceInput() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus("РАСПОЗНАВАНИЕ НЕДОСТУПНО")
            setTranscript("На телефоне не найден сервис распознавания речи.")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), requestAudioPermission); return
        }
        startListening()
    }

    private fun startListening() {
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also { recognizer ->
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    setStatus("СЛУШАЮ..."); setTranscript("Говори по-русски"); listenButton.text = "СЛУШАЮ"
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
                    currentAudioLevel = ((rmsdB + 2f) / 14f).coerceIn(0f, 1f)
                    publishPanel()
                }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { setStatus("ОБРАБАТЫВАЮ РЕЧЬ..."); listenButton.text = "СЛУШАТЬ" }
                override fun onError(error: Int) {
                    chatVoiceCapture = false
                    setStatus("ЗАРА ГОТОВА"); listenButton.text = "СЛУШАТЬ"
                    setTranscript(when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Ошибка записи звука. Попробуй ещё раз."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет разрешения на микрофон."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Проблема с сетью. Проверь интернет."
                        SpeechRecognizer.ERROR_NO_MATCH -> "Не удалось разобрать речь. Повтори команду."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Распознавание занято. Попробуй через секунду."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Я не услышала речь. Попробуй снова."
                        else -> "Не получилось распознать речь. Код ошибки: $error"
                    })
                }
                override fun onResults(results: Bundle?) {
                    val recognized = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    listenButton.text = "СЛУШАТЬ"
                    if (recognized.isNullOrBlank()) {
                        chatVoiceCapture = false
                        setStatus("ЗАРА ГОТОВА"); setTranscript("Не удалось распознать речь.")
                    } else if (chatVoiceCapture) {
                        chatVoiceCapture = false
                        chatVoiceInput?.let { field ->
                            field.setText(recognized)
                            field.setSelection(field.text.length)
                        }
                        setStatus("РЕЧЬ РАСПОЗНАНА")
                        setTranscript("Текст добавлен в чат. Проверь его и нажми отправить.")
                    } else {
                        setTranscript(recognized)
                        handleVoiceCommand(recognized)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                    if (!partial.isNullOrBlank()) {
                        setStatus("РАСПОЗНАЮ РЕЧЬ...")
                        setTranscript(partial)
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        setStatus("ЗАПУСК МИКРОФОНА...")
        speechRecognizer?.startListening(intent)
    }

    private fun handleVoiceCommand(spokenText: String) {
        val command = spokenText.lowercase(Locale("ru", "RU"))
            .replace(Regex("[.!?,]"), " ").replace(Regex("\\s+"), " ")
            .trim().removePrefix("зара ").trim()
        setStatus("КОМАНДА РАСПОЗНАНА")
        when {
            command.contains(" и ") || (command.contains("ютуб") || command.contains("youtube") || command.contains("ютюб")) &&
                (command.contains("найди") || command.contains("найти") || command.contains("видео") || command.contains("плавающ") || command.contains("окно")) ->
                interpretVoiceCommand(spokenText)
            command in listOf("открой настройки", "открой настройки телефона", "настройки") ->
                runDeviceAction("Открываю настройки телефона") { startActivity(Intent(Settings.ACTION_SETTINGS)) }
            command in listOf("домой", "на главный экран", "вернись домой") ->
                runDeviceAction("Возвращаюсь на главный экран") {
                    startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
                }
            command.startsWith("отправь ") || command.startsWith("удали ") || command.startsWith("оплати ") || command.startsWith("купи ") || command.startsWith("переведи деньги") || command.startsWith("подтверди ") -> {
                setStatus("ТРЕБУЕТСЯ ПОДТВЕРЖДЕНИЕ")
                setTranscript("Это потенциально важное действие. В этой версии Zara не выполняет отправку, удаление, покупки и платежи.")
            }
            command.startsWith("нажми ") -> {
                val target = command.removePrefix("нажми ").trim()
                if (target.isBlank()) { setStatus("УТОЧНИ, ЧТО НАЖАТЬ"); setTranscript("Назови текст кнопки или элемента.") }
                else if (!ZaraAccessibilityService.clickText(target)) { setStatus("НУЖЕН ДОСТУП ИЛИ ЭЛЕМЕНТ НЕ НАЙДЕН"); setTranscript("Включи службу Zara в настройках специальных возможностей и убедись, что элемент виден на экране.") }
                else { setStatus("ГОТОВО"); setTranscript("Нажала: $target") }
            }
            command.startsWith("введи ") -> {
                val value = command.removePrefix("введи ").trim()
                if (value.isBlank()) { setStatus("НЕТ ТЕКСТА"); setTranscript("Скажи текст, который нужно ввести.") }
                else if (!ZaraAccessibilityService.typeText(value)) { setStatus("НЕ НАЙДЕНО ПОЛЕ ВВОДА"); setTranscript("Открой поле ввода, установи курсор и повтори команду. Проверь доступность Zara.") }
                else { setStatus("ТЕКСТ ВВЕДЁН"); setTranscript(value) }
            }
            command in listOf("прокрути вниз", "листай вниз", "вниз") -> {
                if (ZaraAccessibilityService.scroll(false)) { setStatus("ГОТОВО"); setTranscript("Прокрутила вниз.") }
                else { setStatus("НЕ УДАЛОСЬ ПРОКРУТИТЬ"); setTranscript("Включи службу Zara в настройках специальных возможностей.") }
            }
            command in listOf("прокрути вверх", "листай вверх", "вверх") -> {
                if (ZaraAccessibilityService.scroll(true)) { setStatus("ГОТОВО"); setTranscript("Прокрутила вверх.") }
                else { setStatus("НЕ УДАЛОСЬ ПРОКРУТИТЬ"); setTranscript("Включи службу Zara в настройках специальных возможностей.") }
            }
            command in listOf("назад", "вернись назад") -> {
                if (ZaraAccessibilityService.globalBack()) { setStatus("ГОТОВО"); setTranscript("Возвращаюсь назад.") }
                else { setStatus("НУЖЕН ДОСТУП"); setTranscript("Включи службу Zara в настройках специальных возможностей.") }
            }
            command.startsWith("открой ") || command.startsWith("запусти ") -> {
                val target = command.substringAfter(" ").trim()
                when {
                    target.contains("youtube") || target.contains("ютуб") || target.contains("ютюб") ->
                        openApp("com.google.android.youtube", "YouTube")
                    target.contains("chrome") || target.contains("хром") || target.contains("браузер") ->
                        openApp("com.android.chrome", "Chrome")
                    else -> interpretVoiceCommand(spokenText)
                }
            }
            command.startsWith("найди видео") || command.startsWith("покажи видео") || command.startsWith("видео про") -> {
                val query = command.removePrefix("найди видео").removePrefix("покажи видео").removePrefix("видео про")
                    .removePrefix("про").trim()
                if (query.isBlank()) {
                    setStatus("УТОЧНИ ЗАПРОС"); setTranscript("Скажи, какое видео нужно найти.")
                } else runDeviceAction("Ищу видео на YouTube") {
                    val url = "https://www.youtube.com/results?search_query=${Uri.encode(query)}"
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            }
            command.startsWith("найди ") || command.startsWith("поищи ") || command.startsWith("загугли ") -> {
                val query = command.substringAfter(" ").trim()
                if (query.isBlank()) {
                    setStatus("УТОЧНИ ЗАПРОС"); setTranscript("Скажи, что именно нужно найти.")
                } else runDeviceAction("Ищу в интернете") {
                    startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", query))
                }
            }
            else -> interpretVoiceCommand(spokenText)
        }
    }



    private fun interpretVoiceCommand(spokenText: String) {
        setStatus("СОСТАВЛЯЮ ПЛАН")
        setTranscript("Разбираю запрос на последовательные действия…")
        aiScope.launch {
            val history = chatMessages.takeLast(12).toList()
            val steps = try {
                ZaraAi.planCommand(applicationContext, spokenText, history)
            } catch (error: Exception) {
                setStatus("НЕ УДАЛОСЬ СОСТАВИТЬ ПЛАН")
                setTranscript("Проверь, что локальная модель Qwen загружена. ${error.message ?: ""}")
                addVoiceExchange(spokenText, transcript.text.toString())
                return@launch
            }
            if (steps == null) {
                showUnsupported(spokenText)
                addVoiceExchange(spokenText, transcript.text.toString())
                return@launch
            }
            if (steps.isEmpty()) {
                setStatus("ФОРМИРУЮ ОТВЕТ")
                val answer = try {
                    ZaraAi.reply(applicationContext, spokenText, history) { partial ->
                        setTranscript(partial)
                    }
                } catch (error: Exception) {
                    "Не удалось сформировать ответ. " + (error.message ?: "Попробуй ещё раз.")
                }
                setStatus("ОТВЕТ ГОТОВ")
                setTranscript(answer)
                addVoiceExchange(spokenText, answer)
                return@launch
            }
            val result = executeCommandPlan(steps)
            addVoiceExchange(spokenText, result)
        }
    }

    private fun addVoiceExchange(command: String, result: String) {
        chatMessages.add(true to command)
        chatMessages.add(false to result)
        while (chatMessages.size > 100) chatMessages.removeAt(0)
        saveChatHistory()
        ZaraSpeech.speak(applicationContext, result)
    }

    private fun showUnsupported(spokenText: String) {
        setStatus("КОМАНДА ПОКА НЕ ПОДДЕРЖИВАЕТСЯ")
        setTranscript("Я распознала: «$spokenText». Попробуй: «Открой YouTube», «Открой настройки» или «Найди видео про Rust».")
    }

    private fun launchPackage(packageName: String): Boolean {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return try {
            startActivity(launchIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun openApp(packageName: String, appName: String) {
        runDeviceAction("Открываю $appName") {
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
                ?: throw ActivityNotFoundException("$appName не установлено")
            startActivity(launchIntent)
        }
    }

    /**
     * Finds an installed launcher app by its visible Russian or English label.
     * Android package visibility is limited to launcher activities declared in manifest queries.
     */
    private fun launchAppByName(requestedName: String): Boolean {
        val wanted = requestedName.lowercase(Locale("ru", "RU"))
            .replace(Regex("[^\\p{L}\\p{N}]"), "")
        if (wanted.isBlank()) return false
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val candidates = try {
            packageManager.queryIntentActivities(launcher, 0)
        } catch (_: Exception) {
            emptyList()
        }
        val match = candidates.firstOrNull { info ->
            val label = info.loadLabel(packageManager).toString()
                .lowercase(Locale("ru", "RU")).replace(Regex("[^\\p{L}\\p{N}]"), "")
            label == wanted || label.contains(wanted) || wanted.contains(label)
        } ?: return false
        val launchIntent = packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(match.activityInfo.packageName, match.activityInfo.name)
        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launchIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private inline fun runDeviceAction(label: String, action: () -> Unit) {
        try {
            setStatus("ВЫПОЛНЯЮ"); setTranscript("$label...")
            action()
            ZaraSpeech.speak(applicationContext, "$label. Готово.")
        } catch (_: ActivityNotFoundException) {
            val message = "Не удалось открыть нужное приложение на этом телефоне."
            setStatus("ПРИЛОЖЕНИЕ НЕ НАЙДЕНО"); setTranscript(message)
            ZaraSpeech.speak(applicationContext, message)
        } catch (_: Exception) {
            val message = "Действие не выполнено. Попробуй ещё раз."
            setStatus("НЕ УДАЛОСЬ ВЫПОЛНИТЬ"); setTranscript(message)
            ZaraSpeech.speak(applicationContext, message)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestNotificationPermission) {
            if (pendingPanelStart && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) requestOverlayAndStart()
            pendingPanelStart = false
            if (pendingWakeStart) requestWakeMicrophonePermission()
        }
        if (requestCode == requestWakePermission) {
            pendingWakeStart = false
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                val serviceIntent = Intent(this, WakeWordService::class.java).apply { action = WakeWordService.ACTION_START }
                try {
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent) else startService(serviceIntent)
                    setStatus("ФОНОВОЕ ПРОСЛУШИВАНИЕ ЗАПУЩЕНО")
                    setTranscript("Зара слушает ключевую фразу. Остановить можно кнопкой «ФОН» или из уведомления.")
                } catch (_: Exception) {
                    setStatus("НЕ УДАЛОСЬ ЗАПУСТИТЬ ФОН")
                    setTranscript("Android не разрешил запустить микрофонный сервис.")
                }
            } else {
                setStatus("НУЖЕН ДОСТУП К МИКРОФОНУ")
                setTranscript("Разреши Zara использовать микрофон для фонового прослушивания.")
            }
        }
        if (requestCode == requestAudioPermission) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED &&
                chatVoiceCapture && chatVoiceInput != null) {
                startListening()
            } else {
                chatVoiceCapture = false
                if (grantResults.isEmpty() || grantResults[0] != PackageManager.PERMISSION_GRANTED) {
                    setStatus("НУЖЕН ДОСТУП К МИКРОФОНУ")
                    setTranscript("Разреши Zara использовать микрофон в настройках приложения.")
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        wakeButton.text = if (getSharedPreferences("zara_wake", MODE_PRIVATE).getBoolean("active", false)) "ФОН ВКЛ" else "ФОН"
        val prefs = getSharedPreferences("zara_wake", MODE_PRIVATE)
        val pendingCommand = prefs.getString("pending_command", null)
        if (!pendingCommand.isNullOrBlank()) {
            prefs.edit().remove("pending_command").apply()
            setStatus("КОМАНДА ИЗ ФОНОВОГО РЕЖИМА")
            setTranscript(pendingCommand)
            handleVoiceCommand(pendingCommand)
        } else if (prefs.getBoolean("wake_detected", false)) {
            setStatus("Я УСЛЫШАЛА «ЗАРА»")
            setTranscript("Скажи команду после ключевого слова.")
            prefs.edit().putBoolean("wake_detected", false).apply()
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy(); speechRecognizer = null
        aiScope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
