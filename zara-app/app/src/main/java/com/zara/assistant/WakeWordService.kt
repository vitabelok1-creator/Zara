package com.zara.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

class WakeWordService : Service() {
    companion object {
        const val ACTION_START = "com.zara.assistant.START_WAKE_WORD"
        const val ACTION_STOP = "com.zara.assistant.STOP_WAKE_WORD"
        private const val CHANNEL_ID = "zara_wake_word"
        private const val NOTIFICATION_ID = 707
        private const val SAMPLE_RATE = 16000
        private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip"
    }

    private val running = AtomicBoolean(false)
    @Volatile private var awaitingCommand = false
    private var audioRecord: AudioRecord? = null
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var worker: Thread? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, buildNotification("Подготавливаю локальное распознавание…"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else startForeground(NOTIFICATION_ID, buildNotification("Подготавливаю локальное распознавание…"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running.compareAndSet(false, true)) {
            getSharedPreferences("zara_wake", MODE_PRIVATE).edit()
                .putBoolean("active", true).putBoolean("wake_detected", false).remove("pending_command").apply()
            worker = Thread({ prepareAndListen() }, "Zara-WakeWord").also { it.start() }
        }
        return START_NOT_STICKY
    }

    private fun prepareAndListen() {
        try {
            val modelDir = File(filesDir, "vosk-model-small-ru-0.22")
            if (!File(modelDir, "am/final.mdl").exists()) downloadAndExtractModel(modelDir)
            if (!running.get()) return
            model = Model(modelDir.absolutePath)
            setWakeRecognizer()
            listenLoop()
        } catch (e: Exception) {
            updateNotification("Ошибка фонового распознавания: " + (e.message ?: "неизвестная ошибка"))
            running.set(false)
            getSharedPreferences("zara_wake", MODE_PRIVATE).edit().putBoolean("active", false).apply()
            stopSelf()
        }
    }

    private fun setWakeRecognizer() {
        recognizer?.close()
        recognizer = Recognizer(model, SAMPLE_RATE.toFloat(), "[\"зара\"]")
        awaitingCommand = false
    }

    private fun setCommandRecognizer() {
        recognizer?.close()
        recognizer = Recognizer(model, SAMPLE_RATE.toFloat())
        awaitingCommand = true
    }

    private fun downloadAndExtractModel(modelDir: File) {
        updateNotification("Скачиваю русскую модель Vosk при первом запуске…")
        val archive = File(cacheDir, "vosk-ru-model.zip")
        val connection = URL(MODEL_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 20000
        connection.readTimeout = 120000
        connection.instanceFollowRedirects = true
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) throw IllegalStateException("HTTP " + connection.responseCode)
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(archive).use { output -> input.copyTo(output) }
            }
        } finally { connection.disconnect() }

        val destination = filesDir
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val out = File(destination, entry.name).canonicalFile
                if (!out.path.startsWith(destination.canonicalPath + File.separator)) throw SecurityException("Недопустимый путь в архиве")
                if (entry.isDirectory) out.mkdirs() else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { output -> zip.copyTo(output) }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        archive.delete()
        if (!File(modelDir, "am/final.mdl").exists()) throw IllegalStateException("Модель распакована некорректно")
    }

    private fun listenLoop() {
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) throw IllegalStateException("Микрофон недоступен")
        val bufferSize = maxOf(minBuffer * 2, 4096)
        val recorder = AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, bufferSize)
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            throw IllegalStateException("Не удалось открыть микрофон")
        }
        audioRecord = recorder
        val buffer = ByteArray(bufferSize)
        recorder.startRecording()
        updateNotification("Слушаю ключевую фразу «Зара» локально.")
        while (running.get() && !Thread.currentThread().isInterrupted) {
            val count = recorder.read(buffer, 0, buffer.size)
            if (count > 0) {
                val active = recognizer ?: break
                if (active.acceptWaveForm(buffer, count)) {
                    val text = JSONObject(active.result).optString("text").trim()
                    if (awaitingCommand && text.isNotBlank()) onCommandRecognized(text)
                    else if (!awaitingCommand && text.contains("зара", ignoreCase = true)) onWakeWordDetected()
                } else if (!awaitingCommand) {
                    val partial = JSONObject(active.partialResult).optString("partial")
                    if (partial.contains("зара", ignoreCase = true)) onWakeWordDetected()
                }
            } else if (count < 0) throw IllegalStateException("Ошибка чтения микрофона: " + count)
        }
    }

    private fun onWakeWordDetected() {
        if (awaitingCommand || !running.get()) return
        setCommandRecognizer()
        getSharedPreferences("zara_wake", MODE_PRIVATE).edit().putBoolean("wake_detected", true).apply()
        updateNotification("Услышала «Зара». Теперь произнеси команду.")
    }

    private fun onCommandRecognized(command: String) {
        if (!awaitingCommand || !running.get()) return
        val prefs = getSharedPreferences("zara_wake", MODE_PRIVATE)
        prefs.edit().putString("pending_command", command).putBoolean("wake_detected", false).apply()
        setWakeRecognizer()
        updateNotification("Команда распознана: «$command». Нажми уведомление Zara, чтобы выполнить её.")
    }

    private fun updateNotification(message: String) {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun buildNotification(message: String): Notification {
        val openIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentPending = openIntent?.let {
            PendingIntent.getActivity(this, 701, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val stopPending = PendingIntent.getService(this, 702,
            Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        builder.setSmallIcon(R.drawable.ic_zara).setContentTitle("Zara — фоновое прослушивание")
            .setContentText(message).setStyle(Notification.BigTextStyle().bigText(message))
            .setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel, "Остановить", stopPending)
        if (contentPending != null) builder.setContentIntent(contentPending)
        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Фоновое прослушивание Zara", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Состояние локального распознавания ключевого слова и команды"
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        running.set(false)
        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null
        try { recognizer?.close() } catch (_: Exception) {}
        recognizer = null
        try { model?.close() } catch (_: Exception) {}
        model = null
        worker?.interrupt()
        getSharedPreferences("zara_wake", MODE_PRIVATE).edit().putBoolean("active", false).apply()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
