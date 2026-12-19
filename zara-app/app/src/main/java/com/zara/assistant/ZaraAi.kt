package com.zara.assistant

import android.content.Context
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import org.json.JSONObject

/**
 * One shared local Qwen instance for the chat and model settings screen.
 */
object ZaraAi {
    @Volatile private var engine: InferenceEngine? = null
    @Volatile private var loaded = false
    private val lock = Any()
    private val inferenceMutex = Mutex()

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
            // Model initialization and native backend work must never block the Android UI thread.
            withContext(Dispatchers.IO) {
                instance.loadModel(modelFile.absolutePath)
                instance.setSystemPrompt(
                    "Ты Zara — русскоязычный ИИ-помощник для Android. Отвечай естественно, ясно и по делу. " +
                    "Учитывай историю диалога, если она дана в сообщении. Не утверждай, что выполнила действия на телефоне, " +
                    "если они фактически не были выполнены. Если не знаешь ответ, честно скажи об этом. " +
                    "Не показывай внутренние рассуждения, отвечай только итоговым сообщением. /no_think"
                )
            }
        }
        loaded = true
    }


    suspend fun reply(context: Context, prompt: String, history: List<Pair<Boolean, String>>): String =
        inferenceMutex.withLock {
            val manager = ModelManager(context)
            if (!isReady()) load(context, manager.modelFile)
            val recent = history.takeLast(6).joinToString("\n") { (user, text) ->
                (if (user) "Пользователь: " else "Zara: ") + text.take(500)
            }
            val fullPrompt = if (recent.isBlank()) prompt else
                "Продолжение диалога. История:\n$recent\n\nНовое сообщение пользователя: $prompt"
            val tokens = withContext(Dispatchers.IO) {
                engine!!.sendUserPrompt("$fullPrompt\n/no_think", 256).toList()
            }
            stripThinking(tokens.joinToString("")).ifBlank {
                "Не удалось сформировать ответ. Попробуй переформулировать вопрос."
            }
        }


    /**
     * Converts a free-form Russian request into one strictly allowlisted phone action.
     */
    suspend fun interpretCommand(context: Context, command: String, history: List<Pair<Boolean, String>> = emptyList()): JSONObject? =
        inferenceMutex.withLock {
        val manager = ModelManager(context)
        if (!isReady()) load(context, manager.modelFile)
        val recent = history.takeLast(8).joinToString("\n") { (user, text) ->
            (if (user) "Пользователь: " else "Zara: ") + text.take(250)
        }
        val instruction = """
            Определи одно безопасное действие Android по просьбе пользователя.
            Верни только JSON-объект без Markdown и пояснений, строго с полями "action" и "value".
            Допустимые action:
            "open_youtube", "open_chrome", "open_settings", "open_app", "youtube_search", "web_search",
            "tap_text", "type_text", "scroll_down", "scroll_up", "back", "home", "none".
            Для open_app в value помести точное название приложения, которое нужно запустить.
            Используй open_app для просьб открыть или запустить любое установленное приложение, кроме YouTube и Chrome.
            Для youtube_search и web_search в value помести поисковый запрос.
            Для tap_text в value помести видимую надпись элемента.
            Для type_text в value помести текст для активного поля ввода.
            Для остальных действий value должен быть пустой строкой.
            Не выбирай tap_text или type_text, если просьба неоднозначна.
            Никогда не преобразуй просьбы отправить сообщение, удалить данные, оплатить, купить,
            перевести деньги, подтвердить заказ или изменить важные настройки в исполняемое действие.
            Для таких просьб верни {"action":"none","value":""}.
            Если не уверен или действие не входит в список, верни {"action":"none","value":""}.
            Контекст предыдущего общения (может быть пустым):
            $recent
            Текущая просьба пользователя: ${command.take(500)}
        """.trimIndent()
        val raw = withContext(Dispatchers.IO) {
            engine!!.sendUserPrompt("$instruction\n/no_think", 96).toList().joinToString("")
        }.trim()
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) null else try {
            JSONObject(raw.substring(start, end + 1)).let { result ->
                val action = result.optString("action", "none")
                val value = result.optString("value", "").take(300)
                if (action !in setOf("open_youtube", "open_chrome", "open_settings", "open_app",
                        "youtube_search", "web_search", "tap_text", "type_text",
                        "scroll_down", "scroll_up", "back", "home", "none")) null
                else JSONObject().put("action", action).put("value", value)
            }
        } catch (_: Exception) { null }
        }

    /** Remove Qwen3 private reasoning blocks before showing output in the chat. */
    private fun stripThinking(raw: String): String {
        var result = raw
        result = result.replace(Regex("(?is)<think>.*?</think>"), "")
        result = result.replace(Regex("(?is)<think>.*$"), "")
        result = result.replace("</think>", "")
        return result.trim()
    }

    suspend fun unload() = inferenceMutex.withLock {
        withContext(Dispatchers.IO) {
            engine?.let { it.cleanUp() }
        }
        loaded = false
    }
}
