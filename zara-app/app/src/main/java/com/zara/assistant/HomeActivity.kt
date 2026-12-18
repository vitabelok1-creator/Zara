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
import java.util.Locale

class HomeActivity : Activity() {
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        panelActive = getSharedPreferences("zara_panel", MODE_PRIVATE).getBoolean("active", false)
        window.statusBarColor = Color.rgb(5, 4, 7)
        window.navigationBarColor = Color.rgb(5, 4, 7)
        val root = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(13, 8, 20), Color.rgb(5, 4, 7), Color.BLACK))
        }
        val settings = TextView(this).apply {
            text = "⚙"; textSize = 23f; setTextColor(Color.rgb(190, 160, 220))
            gravity = Gravity.CENTER; contentDescription = "Настройки"
            setOnClickListener {
                val wakeActive = getSharedPreferences("zara_wake", MODE_PRIVATE).getBoolean("active", false)
                val accessibilityEnabled = isZaraAccessibilityEnabled()
                val details = "Фоновое прослушивание: " + (if (wakeActive) "включено" else "выключено") +
                    "\nУправление приложениями: " + (if (accessibilityEnabled) "разрешено" else "не включено") +
                    "\nРаспознавание речи после активации: локально, Vosk" +
                    "\nВыполнение команды из фона: нажми уведомление Zara" +
                    "\n\nЗащищённые экраны и некоторые приложения могут блокировать управление."
                val dialog = android.app.AlertDialog.Builder(this@HomeActivity)
                    .setTitle("Настройки Zara")
                    .setMessage(details)
                    .setPositiveButton("Настройки доступности") { _, _ ->
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                    .setNegativeButton("Закрыть", null)
                if (wakeActive) dialog.setNeutralButton("Остановить фон") { _, _ ->
                    stopService(Intent(this@HomeActivity, WakeWordService::class.java))
                    wakeButton.text = "ФОН"
                }
                dialog.show()
            }
        }
        root.addView(settings, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.TOP or Gravity.END))
        wakeButton = TextView(this).apply {
            text = if (getSharedPreferences("zara_wake", MODE_PRIVATE).getBoolean("active", false)) "ФОН ВКЛ" else "ФОН"
            textSize = 11f; letterSpacing = 0.08f
            setTextColor(Color.rgb(205, 166, 235)); gravity = Gravity.CENTER
            setOnClickListener {
                val active = getSharedPreferences("zara_wake", MODE_PRIVATE).getBoolean("active", false)
                if (active) {
                    stopService(Intent(this@HomeActivity, WakeWordService::class.java))
                    text = "ФОН"
                } else requestWakeWordService()
            }
        }
        root.addView(wakeButton, FrameLayout.LayoutParams(dp(88), dp(52), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        val panelButton = TextView(this).apply {
            text = "ОКНО"; textSize = 11f; letterSpacing = 0.08f
            setTextColor(Color.rgb(205, 166, 235)); gravity = Gravity.CENTER
            setOnClickListener {
                panelActive = getSharedPreferences("zara_panel", MODE_PRIVATE).getBoolean("active", false)
                if (panelActive) stopFloatingPanel() else requestFloatingPanel()
            }
        }
        root.addView(panelButton, FrameLayout.LayoutParams(dp(76), dp(52), Gravity.TOP or Gravity.START))
        val halo = View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.argb(24, 174, 92, 255)) }
            elevation = dp(8).toFloat()
        }
        val haloParams = FrameLayout.LayoutParams(dp(230), dp(230), Gravity.CENTER).apply { bottomMargin = dp(48) }
        root.addView(halo, haloParams)
        val logo = TextView(this).apply {
            text = "Z"; textSize = 154f; typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.rgb(195, 126, 255)); gravity = Gravity.CENTER
            setShadowLayer(34f, 0f, 0f, Color.rgb(139, 45, 255))
        }
        root.addView(logo, FrameLayout.LayoutParams(dp(250), dp(250), Gravity.CENTER).apply { bottomMargin = dp(54) })
        status = TextView(this).apply {
            text = "ЗАРА ГОТОВА"; textSize = 13f; letterSpacing = 0.22f
            setTextColor(Color.rgb(177, 153, 196)); gravity = Gravity.CENTER
        }
        root.addView(status, FrameLayout.LayoutParams(-1, dp(40), Gravity.CENTER).apply { topMargin = dp(190) })
        transcript = TextView(this).apply {
            text = "Скажи: «Открой YouTube» или «Найди видео про Rust»"
            textSize = 13f; setTextColor(Color.rgb(160, 145, 172)); gravity = Gravity.CENTER; maxLines = 4
        }
        root.addView(transcript, FrameLayout.LayoutParams(-1, dp(70), Gravity.BOTTOM).apply {
            setMargins(dp(28), 0, dp(28), dp(112))
        })
        listenButton = TextView(this).apply {
            text = "СЛУШАТЬ"; textSize = 13f; letterSpacing = 0.12f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE; cornerRadius = dp(28).toFloat()
                setColor(Color.rgb(119, 49, 184)); setStroke(dp(1), Color.rgb(190, 123, 255))
            }
            setOnClickListener { beginVoiceInput() }
        }
        root.addView(listenButton, FrameLayout.LayoutParams(dp(190), dp(54), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(34)
        })
        setContentView(root)
    }

    private fun isZaraAccessibilityEnabled(): Boolean {\n        val manager = getSystemService(ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager\n        return manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)\n            .any { it.resolveInfo.serviceInfo.packageName == packageName && it.resolveInfo.serviceInfo.name == ZaraAccessibilityService::class.java.name }\n    }\n\n    private fun isZaraAccessibilityEnabled(): Boolean {\n        val manager = getSystemService(ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager\n        return manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)\n            .any { it.resolveInfo.serviceInfo.packageName == packageName && it.resolveInfo.serviceInfo.name == ZaraAccessibilityService::class.java.name }\n    }\n\n    private fun requestWakeWordService() {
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
                        setStatus("ЗАРА ГОТОВА"); setTranscript("Не удалось распознать речь.")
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
            command in listOf("открой настройки", "открой настройки телефона", "настройки") ->
                runDeviceAction("Открываю настройки телефона") { startActivity(Intent(Settings.ACTION_SETTINGS)) }
            command in listOf("домой", "на главный экран", "вернись домой") ->
                runDeviceAction("Возвращаюсь на главный экран") {
                    startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
                }
            command.startsWith("отправь ") || command.startsWith("удали ") || command.startsWith("оплати ") || command.startsWith("купи ") || command.startsWith("переведи деньги") || command.startsWith("подтверди ") -> {\n                setStatus("ТРЕБУЕТСЯ ПОДТВЕРЖДЕНИЕ")\n                setTranscript("Это потенциально важное действие. В этой версии Zara не выполняет отправку, удаление, покупки и платежи.")\n            }\n            command.startsWith("нажми ") -> {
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
                    else -> showUnsupported(spokenText)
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
            else -> showUnsupported(spokenText)
        }
    }

    private fun showUnsupported(spokenText: String) {
        setStatus("КОМАНДА ПОКА НЕ ПОДДЕРЖИВАЕТСЯ")
        setTranscript("Я распознала: «$spokenText». Попробуй: «Открой YouTube», «Открой настройки» или «Найди видео про Rust».")
    }

    private fun openApp(packageName: String, appName: String) {
        runDeviceAction("Открываю $appName") {
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
                ?: throw ActivityNotFoundException("$appName не установлено")
            startActivity(launchIntent)
        }
    }

    private inline fun runDeviceAction(label: String, action: () -> Unit) {
        try {
            setStatus("ВЫПОЛНЯЮ"); setTranscript("$label...")
            action()
        } catch (_: ActivityNotFoundException) {
            setStatus("ПРИЛОЖЕНИЕ НЕ НАЙДЕНО"); setTranscript("Не удалось открыть нужное приложение на этом телефоне.")
        } catch (_: Exception) {
            setStatus("НЕ УДАЛОСЬ ВЫПОЛНИТЬ"); setTranscript("Действие не выполнено. Попробуй ещё раз.")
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
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) startListening()
            else {
                setStatus("НУЖЕН ДОСТУП К МИКРОФОНУ")
                setTranscript("Разреши Zara использовать микрофон в настройках приложения.")
            }
        }
    }

    override fun onResume() {
        super.onResume()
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
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
