package com.zara.assistant

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ModelSettingsActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var manager: ModelManager
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var downloadButton: Button
    private lateinit var loadButton: Button
    private lateinit var deleteButton: Button
    private var downloadJob: Job? = null
    private var modelLoaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        manager = ModelManager(this)
        window.statusBarColor = Color.rgb(8, 5, 13)
        window.navigationBarColor = Color.rgb(8, 5, 13)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(20))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(25, 12, 39), Color.rgb(8, 6, 13)))
        }
        root.addView(TextView(this).apply {
            text = "‹   Назад"
            textSize = 17f
            setTextColor(Color.rgb(218, 183, 248))
            setPadding(0, 0, 0, dp(18))
            setOnClickListener { finish() }
        })
        root.addView(TextView(this).apply {
            text = "Нейросеть Zara"
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        root.addView(TextView(this).apply {
            text = "Локальная модель Qwen3.5 2B · работает на телефоне после загрузки"
            textSize = 14f
            setTextColor(Color.rgb(183, 163, 198))
            setPadding(0, dp(8), 0, dp(18))
        })
        status = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.rgb(226, 211, 240))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = surface()
        }
        root.addView(status, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            visibility = View.GONE
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(8)).apply { bottomMargin = dp(14) })
        downloadButton = makeButton("Скачать модель") { startDownload() }
        root.addView(downloadButton, buttonParams())
        loadButton = makeButton("Загрузить в память") { loadModel() }
        root.addView(loadButton, buttonParams())
        deleteButton = makeButton("Удалить модель") { confirmDelete() }
        root.addView(deleteButton, buttonParams())
        root.addView(TextView(this).apply {
            text = "Размер загрузки — около 1,29 ГБ. Нужен Wi-Fi и достаточно свободного места. Модель хранится в закрытой памяти приложения. Первый запуск может занять некоторое время."
            textSize = 12f
            setTextColor(Color.rgb(160, 145, 172))
            setPadding(dp(2), dp(12), dp(2), 0)
        })
        setContentView(root)
        refreshState()
    }

    override fun onResume() {
        super.onResume()
        scope.launch {
            modelLoaded = ZaraAi.isReady()
            refreshState()
        }
    }

    private fun startDownload() {
        if (downloadJob?.isActive == true) {
            downloadJob?.cancel()
            downloadJob = null
            progress.visibility = View.GONE
            status.text = "Загрузка отменена."
            refreshButtons()
            return
        }
        downloadButton.text = "Отменить загрузку"
        loadButton.isEnabled = false
        deleteButton.isEnabled = false
        progress.visibility = View.VISIBLE
        progress.progress = 0
        downloadJob = scope.launch {
            try {
                val file = manager.download { downloaded, total ->
                    val percent = if (total > 0) (downloaded * 1000 / total).toInt().coerceIn(0, 1000) else 0
                    runOnUiThread {
                        progress.progress = percent
                        status.text = "Загрузка модели: ${downloaded / 1_000_000} / ${total / 1_000_000} МБ"
                    }
                }
                status.text = "Модель загружена и проверена: ${file.name}"
            } catch (cancelled: CancellationException) {
                status.text = "Загрузка отменена."
                throw cancelled
            } catch (error: Exception) {
                status.text = "Ошибка загрузки: ${error.message ?: "неизвестная ошибка"}"
            } finally {
                progress.visibility = View.GONE
                downloadJob = null
                refreshState()
            }
        }
    }

    private fun loadModel() {
        if (!manager.isModelDownloaded) {
            status.text = "Сначала скачай и проверь модель."
            return
        }
        loadButton.isEnabled = false
        status.text = "Загружаю нейросеть в память телефона…"
        scope.launch {
            try {
                ZaraAi.load(applicationContext, manager.modelFile)
                modelLoaded = true
                status.text = "Qwen3.5 загружена. Открой чат Zara и начни общение."
            } catch (error: Exception) {
                modelLoaded = false
                status.text = "Не удалось запустить модель: ${error.message ?: error.javaClass.simpleName}"
            } finally {
                refreshButtons()
            }
        }
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this)
            .setTitle("Удалить Qwen3.5?")
            .setMessage("Файл Qwen3.5 будет удалён из памяти приложения. При необходимости его можно скачать снова.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Удалить") { _, _ ->
                deleteButton.isEnabled = false
                loadButton.isEnabled = false
                scope.launch {
                    try {
                        ZaraAi.unload()
                        modelLoaded = false
                        val deleted = withContext(Dispatchers.IO) { manager.deleteModel() }
                        status.text = if (deleted) "Модель удалена." else "Не удалось удалить файл модели."
                    } catch (error: Exception) {
                        status.text = "Не удалось выгрузить модель: ${error.message ?: "ошибка"}"
                    } finally {
                        refreshState()
                    }
                }
            }
            .show()
    }

    private fun refreshState() {
        val present = manager.isModelDownloaded
        status.text = when {
            modelLoaded -> "Qwen3.5 загружена в память телефона."
            present -> "Модель скачана и проверена. Можно загрузить её в память."
            else -> "Модель ещё не скачана. Доступно: ${manager.availableBytes() / 1_000_000} МБ."
        }
        refreshButtons()
    }

    private fun refreshButtons() {
        val present = manager.isModelDownloaded
        downloadButton.isEnabled = downloadJob?.isActive != true
        downloadButton.text = if (downloadJob?.isActive == true) "Отменить загрузку" else if (present) "Скачать повторно" else "Скачать модель"
        loadButton.isEnabled = present && !modelLoaded && downloadJob?.isActive != true
        loadButton.text = if (modelLoaded) "Модель загружена" else "Загрузить в память"
        deleteButton.isEnabled = present && downloadJob?.isActive != true
    }

    private fun makeButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        setTextColor(Color.WHITE)
        background = surface()
        setOnClickListener { action() }
    }

    private fun buttonParams() = LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(10) }
    private fun surface() = GradientDrawable().apply {
        cornerRadius = dp(14).toFloat()
        setColor(Color.rgb(48, 27, 67))
        setStroke(dp(1), Color.rgb(111, 70, 145))
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        downloadJob?.cancel()
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }
}
