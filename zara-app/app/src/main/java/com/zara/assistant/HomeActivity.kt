package com.zara.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

class HomeActivity : Activity() {
    private val purple = Color.rgb(174, 92, 255)
    private val requestAudioPermission = 1001
    private var speechRecognizer: SpeechRecognizer? = null
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var listenButton: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(5, 4, 7)
        window.navigationBarColor = Color.rgb(5, 4, 7)
        window.decorView.systemUiVisibility = 0

        val root = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(13, 8, 20), Color.rgb(5, 4, 7), Color.BLACK)
            )
        }

        val settings = TextView(this).apply {
            text = "⚙"
            textSize = 23f
            setTextColor(Color.rgb(190, 160, 220))
            gravity = Gravity.CENTER
            contentDescription = "Настройки"
            setOnClickListener {
                android.app.AlertDialog.Builder(this@HomeActivity)
                    .setTitle("Настройки Zara")
                    .setMessage("Голосовой ввод работает при открытом приложении. Фоновая активация появится позже.")
                    .setPositiveButton("Понятно", null)
                    .show()
            }
        }
        val settingsParams = FrameLayout.LayoutParams(dp(52), dp(52), Gravity.TOP or Gravity.END)
        settingsParams.setMargins(0, dp(18), dp(14), 0)
        root.addView(settings, settingsParams)

        val halo = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(24, 174, 92, 255))
            }
            elevation = dp(8).toFloat()
        }
        val haloParams = FrameLayout.LayoutParams(dp(230), dp(230), Gravity.CENTER)
        haloParams.bottomMargin = dp(48)
        root.addView(halo, haloParams)

        val logo = TextView(this).apply {
            text = "Z"
            textSize = 154f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.rgb(195, 126, 255))
            gravity = Gravity.CENTER
            setShadowLayer(34f, 0f, 0f, Color.rgb(139, 45, 255))
        }
        val logoParams = FrameLayout.LayoutParams(dp(250), dp(250), Gravity.CENTER)
        logoParams.bottomMargin = dp(54)
        root.addView(logo, logoParams)

        status = TextView(this).apply {
            text = "ЗАРА ГОТОВА"
            textSize = 13f
            letterSpacing = 0.22f
            setTextColor(Color.rgb(177, 153, 196))
            gravity = Gravity.CENTER
        }
        val statusParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, dp(40), Gravity.CENTER
        )
        statusParams.topMargin = dp(190)
        root.addView(status, statusParams)

        transcript = TextView(this).apply {
            text = "Нажми кнопку, чтобы поговорить"
            textSize = 13f
            setTextColor(Color.rgb(160, 145, 172))
            gravity = Gravity.CENTER
            maxLines = 3
        }
        val transcriptParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, dp(58), Gravity.BOTTOM
        )
        transcriptParams.setMargins(dp(28), 0, dp(28), dp(112))
        root.addView(transcript, transcriptParams)

        listenButton = TextView(this).apply {
            text = "СЛУШАТЬ"
            textSize = 13f
            letterSpacing = 0.12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(Color.rgb(119, 49, 184))
                setStroke(dp(1), Color.rgb(190, 123, 255))
            }
            setOnClickListener { beginVoiceInput() }
        }
        val buttonParams = FrameLayout.LayoutParams(dp(190), dp(54), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        buttonParams.bottomMargin = dp(34)
        root.addView(listenButton, buttonParams)

        setContentView(root)
    }

    private fun beginVoiceInput() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "РАСПОЗНАВАНИЕ НЕДОСТУПНО"
            transcript.text = "На телефоне не найден сервис распознавания речи."
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), requestAudioPermission)
            return
        }
        startListening()
    }

    private fun startListening() {
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also { recognizer ->
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    status.text = "СЛУШАЮ..."
                    transcript.text = "Говори по-русски"
                    listenButton.text = "СЛУШАЮ"
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    status.text = "ОБРАБАТЫВАЮ РЕЧЬ..."
                    listenButton.text = "СЛУШАТЬ"
                }

                override fun onError(error: Int) {
                    status.text = "ЗАРА ГОТОВА"
                    listenButton.text = "СЛУШАТЬ"
                    transcript.text = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Ошибка записи звука. Попробуй ещё раз."
                        SpeechRecognizer.ERROR_CLIENT -> "Ошибка распознавания. Попробуй ещё раз."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет разрешения на микрофон."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Проблема с сетью. Проверь интернет."
                        SpeechRecognizer.ERROR_NO_MATCH -> "Не удалось разобрать речь. Повтори команду."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Распознавание занято. Попробуй через секунду."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Я не услышала речь. Нажми и попробуй снова."
                        else -> "Не получилось распознать речь. Код ошибки: $error"
                    }
                }

                override fun onResults(results: Bundle?) {
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val recognized = words?.firstOrNull()
                    status.text = if (recognized.isNullOrBlank()) "ЗАРА ГОТОВА" else "РЕЧЬ РАСПОЗНАНА"
                    transcript.text = recognized ?: "Не удалось распознать речь."
                    listenButton.text = "СЛУШАТЬ"
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        status.text = "ЗАПУСК МИКРОФОНА..."
        speechRecognizer?.startListening(intent)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestAudioPermission) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startListening()
            } else {
                status.text = "НУЖЕН ДОСТУП К МИКРОФОНУ"
                transcript.text = "Разреши Zara использовать микрофон в настройках приложения."
            }
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        speechRecognizer = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
