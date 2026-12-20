package com.zara.assistant

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Downloads and verifies the optional local Qwen3.5 model.
 * The model is kept in app-private storage and is never bundled into the APK.
 */
class ModelManager(context: Context) {
    companion object {
        const val MODEL_FILE_NAME = "Qwen3.5-2B-Q4_K_M.gguf"
        const val MODEL_SIZE_BYTES = 1_290_270_816L
        const val MODEL_SHA256 = "84145cf143d4f815b440ca5b5c8751a53d65d5c0d1c92903010bd9ee7012f5b3"
        const val MODEL_URL = "https://huggingface.co/PatrykT/Qwen3.5-2B-GGUF/resolve/main/Qwen3.5-2B-Q4_K_M.gguf"
        private const val MIN_FREE_BYTES = 1_600_000_000L
    }

    private val modelDirectory = File(context.filesDir, "models").apply { mkdirs() }
    val modelFile: File get() = File(modelDirectory, MODEL_FILE_NAME)
    private val verifiedMarker: File get() = File(modelDirectory, "$MODEL_FILE_NAME.sha256")
    // Full SHA-256 is checked once at download time, not on every screen refresh.
    val isModelDownloaded: Boolean
        get() = modelFile.isFile && modelFile.length() == MODEL_SIZE_BYTES &&
            verifiedMarker.isFile && verifiedMarker.readText().trim().equals(MODEL_SHA256, ignoreCase = true)

    fun availableBytes(): Long = StatFs(modelDirectory.absolutePath).availableBytes

    suspend fun download(onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> }): File =
        withContext(Dispatchers.IO) {
            if (isModelDownloaded) return@withContext modelFile
            if (availableBytes() < MIN_FREE_BYTES) {
                throw IllegalStateException("Недостаточно свободного места. Нужно около 1,6 ГБ.")
            }

            val partial = File(modelDirectory, "$MODEL_FILE_NAME.part")
            if (partial.length() > MODEL_SIZE_BYTES) partial.delete()
            var offset = partial.length()

            // A complete interrupted file can be verified without downloading it again.
            if (offset == MODEL_SIZE_BYTES) {
                val hash = sha256(partial)
                if (hash.equals(MODEL_SHA256, ignoreCase = true)) {
                    if (modelFile.exists()) modelFile.delete()
                    if (!partial.renameTo(modelFile)) {
                        throw IllegalStateException("Не удалось сохранить загруженную модель.")
                    }
                    verifiedMarker.writeText(MODEL_SHA256)
                    return@withContext modelFile
                }
                partial.delete()
                offset = 0L
            }

            var connection: HttpURLConnection? = null
            try {
                connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Zara-Android/1.4.0")
                    if (offset > 0L) setRequestProperty("Range", "bytes=$offset-")
                }
                connection.connect()
                val code = connection.responseCode
                if (offset > 0L && code == HttpURLConnection.HTTP_OK) {
                    // The server ignored Range: safely restart instead of appending duplicate bytes.
                    offset = 0L
                } else if (offset > 0L && code != HttpURLConnection.HTTP_PARTIAL) {
                    throw IllegalStateException("Сервер не поддержал продолжение загрузки: HTTP $code")
                } else if (offset == 0L && code !in 200..299) {
                    throw IllegalStateException("Сервер модели ответил: HTTP $code")
                }

                if (code == HttpURLConnection.HTTP_PARTIAL) {
                    val range = connection.getHeaderField("Content-Range").orEmpty()
                    val match = Regex("^bytes (\\\\d+)-(\\\\d+)/(\\\\d+)$").find(range)
                        ?: throw IllegalStateException("Сервер вернул некорректный диапазон загрузки.")
                    val rangeStart = match.groupValues[1].toLong()
                    val rangeEnd = match.groupValues[2].toLong()
                    val rangeTotal = match.groupValues[3].toLong()
                    if (rangeStart != offset || rangeTotal != MODEL_SIZE_BYTES || rangeEnd < rangeStart) {
                        throw IllegalStateException("Диапазон загружаемой модели не совпадает с ожидаемым.")
                    }
                } else {
                    val contentLength = connection.contentLengthLong
                    if (contentLength > 0 && contentLength != MODEL_SIZE_BYTES) {
                        throw IllegalStateException("Размер файла модели не совпадает с ожидаемым: $contentLength байт.")
                    }
                }

                if (MODEL_SIZE_BYTES - offset > availableBytes()) {
                    throw IllegalStateException("Недостаточно места для продолжения загрузки модели.")
                }

                var downloaded = offset
                onProgress(downloaded, MODEL_SIZE_BYTES)
                BufferedInputStream(connection.inputStream).use { input ->
                    FileOutputStream(partial, offset > 0L).use { output ->
                        val buffer = ByteArray(1024 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            downloaded += count
                            onProgress(downloaded, MODEL_SIZE_BYTES)
                            if (downloaded > MODEL_SIZE_BYTES) {
                                throw IllegalStateException("Сервер передал слишком большой файл модели.")
                            }
                        }
                        output.fd.sync()
                    }
                }
                if (downloaded != MODEL_SIZE_BYTES) {
                    throw IllegalStateException("Загрузка прервана: сохранено $downloaded из $MODEL_SIZE_BYTES байт. Повтори загрузку — она продолжится.")
                }

                val actualHash = sha256(partial)
                if (!actualHash.equals(MODEL_SHA256, ignoreCase = true)) {
                    partial.delete()
                    throw SecurityException("Контрольная сумма модели не совпала. Файл удалён.")
                }
                if (modelFile.exists() && !modelFile.delete()) {
                    throw IllegalStateException("Не удалось заменить старый файл модели.")
                }
                if (!partial.renameTo(modelFile)) {
                    throw IllegalStateException("Не удалось сохранить загруженную модель.")
                }
                verifiedMarker.writeText(MODEL_SHA256)
                modelFile
            } finally {
                connection?.disconnect()
            }
        }

    fun deleteModel(): Boolean { verifiedMarker.delete(); return !modelFile.exists() || modelFile.delete() }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
