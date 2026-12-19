package com.zara.assistant

import android.content.Context
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import java.io.File

/**
 * One shared local Qwen instance for the chat and model settings screen.
 */
object ZaraAi {
    @Volatile private var engine: InferenceEngine? = null
    @Volatile private var loaded = false
    private val lock = Any()

    suspend fun isReady(): Boolean = loaded && engine?.state?.value is InferenceEngine.State.ModelReady

    suspend fun load(context: Context, modelFile: File) {
        synchronized(lock) {
            if (loaded && engine?.state?.value is InferenceEngine.State.ModelReady) return
        }
        require(modelFile.isFile && modelFile.canRead()) { "Файл модели не найден или недоступен." }
        val instance = engine ?: synchronized(lock) {
            engine ?: AiChat.getInferenceEngine(context.applicationContext).also { engine = it }
        }
        val state = instance.state.first {
            it is InferenceEngine.State.Initialized ||
                it is InferenceEngine.State.ModelReady ||
                it is InferenceEngine.State.Error
        }
        if (state is InferenceEngine.State.Error) throw state.exception
        if (state !is InferenceEngine.State.ModelReady) {
            instance.loadModel(modelFile.absolutePath)
            instance.setSystemPrompt(
                "Ты Zara — русскоязычный ИИ-помощник для Android. Отвечай естественно, ясно и по делу. " +
                "Учитывай историю диалога, если она дана в сообщении. Не утверждай, что выполнила действия на телефоне, " +
                "если они фактически не были выполнены. Если не знаешь ответ, честно скажи об этом."
            )
        }
        loaded = true
    }

    suspend fun reply(context: Context, prompt: String, history: List<Pair<Boolean, String>>): String {
        val manager = ModelManager(context)
        if (!isReady()) load(context, manager.modelFile)
        val recent = history.takeLast(12).joinToString("\n") { (user, text) ->
            (if (user) "Пользователь: " else "Zara: ") + text
        }
        val fullPrompt = if (recent.isBlank()) prompt else
            "Продолжение диалога. История:\n$recent\n\nНовое сообщение пользователя: $prompt"
        val tokens = withContext(Dispatchers.IO) {
            engine!!.sendUserPrompt(fullPrompt, 512).toList()
        }
        return tokens.joinToString("").trim().ifBlank { "Не удалось сформировать ответ. Попробуй переформулировать вопрос." }
    }

    fun unload() {
        engine?.let {
            try { it.cleanUp() } catch (_: Exception) { }
        }
        loaded = false
    }
}
