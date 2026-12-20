package com.zara.assistant

import android.content.Context
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.collect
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

    private const val CHAT_SYSTEM_PROMPT =
        "Ты Zara — русскоязычный ИИ-помощник. Отвечай на русском, естественно, точно и по существу. " +
        "Определи, чего хочет пользователь: ответ, объяснение, совет или продолжение темы. " +
        "Учитывай переданную историю, не проси повторять уже сообщённые сведения. " +
        "Если без уточнения нельзя ответить точно, задай один короткий вопрос. " +
        "Не выдумывай факты и результаты действий. Не утверждай, что выполнила действие на телефоне без подтверждения. " +
        "Для простых вопросов отвечай прямо, для сложных структурируй ответ. Не выводи JSON и служебные данные. /no_think"

    private const val PLANNER_SYSTEM_PROMPT =
        "Ты планировщик действий Android-помощника Zara. Возвращай только безопасный план действий в JSON. " +
        "Не добавляй действий, которых пользователь явно не просил. Не выдумывай факты и элементы интерфейса. /no_think"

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
                instance.setSystemPrompt(CHAT_SYSTEM_PROMPT)
            }
        }
        loaded = true
    }


    suspend fun reply(
        context: Context,
        prompt: String,
        history: List<Pair<Boolean, String>>,
        onToken: ((String) -> Unit)? = null
    ): String = inferenceMutex.withLock {
            val manager = ModelManager(context)
            if (!isReady()) load(context, manager.modelFile)
            // llama.cpp retains prior turns internally; reset it before injecting our bounded app history.
            withContext(Dispatchers.IO) { engine!!.setSystemPrompt(CHAT_SYSTEM_PROMPT) }
            val recent = history.takeLast(8).joinToString("\n") { (user, text) ->
                (if (user) "Пользователь: " else "Zara: ") + text.take(400)
            }
            val fullPrompt = if (recent.isBlank()) prompt else
                "Продолжение диалога. История:\n$recent\n\nНовое сообщение пользователя: $prompt"
            val output = StringBuilder()
            withContext(Dispatchers.IO) {
                engine!!.sendUserPrompt("$fullPrompt\n/no_think", 256).collect { token ->
                    output.append(token)
                    val visible = stripThinking(output.toString())
                    if (visible.isNotBlank()) {
                        withContext(Dispatchers.Main) { onToken?.invoke(visible) }
                    }
                }
            }
            stripThinking(output.toString()).ifBlank {
                "Не удалось сформировать ответ. Попробуй переформулировать вопрос."
            }
        }


    data class CommandStep(val action: String, val value: String)

    /**
     * Converts a multi-step Russian request into a short, strictly allowlisted action plan.
     */
    suspend fun planCommand(
        context: Context,
        command: String,
        history: List<Pair<Boolean, String>> = emptyList()
    ): List<CommandStep>? = inferenceMutex.withLock {
        // Common YouTube tasks are parsed locally: no Qwen generation is needed.
        quickYouTubePlan(command)?.let { return@withLock it }
        // Direct app launches are deterministic and should not spend time asking the LLM to plan them.
        quickDirectCommand(command)?.let { return@withLock it }
        val manager = ModelManager(context)
        if (!isReady()) load(context, manager.modelFile)
        // Give the planner an isolated context so its JSON/tool instructions never leak into chat.
        withContext(Dispatchers.IO) { engine!!.setSystemPrompt(PLANNER_SYSTEM_PROMPT) }
        val recent = history.takeLast(6).joinToString("\n") { (user, text) ->
            (if (user) "Пользователь: " else "Zara: ") + text.take(250)
        }
        val screen = ZaraAccessibilityService.screenSummary().take(1800)
        val instruction = """
            Ты планировщик действий Android-помощника Zara. Разбей просьбу пользователя на последовательные действия.
            Верни только один корректный JSON-объект без Markdown и пояснений: {"steps":[{"action":"...","value":"..."}]}.
            Всегда используй двойные кавычки. Не добавляй текст до или после JSON.
            Каждый шаг выполняется отдельно, в указанном порядке. Не объединяй несколько действий в один шаг.
            Сначала выдели конечную цель пользователя, затем добавь только необходимые действия для неё.
            Не считай упоминание приложения просьбой открыть его, если пользователь явно этого не просит.
            Если запрос только информационный или не требует действий на телефоне, верни {"steps":[]}.
            Не выдумывай название приложения, поисковую фразу, текст или подпись кнопки.
            Разрешённые action:
            "open_youtube", "open_chrome", "open_app", "open_settings",
            "youtube_search", "web_search", "tap_text", "type_text", "press_enter",
            "wait_for_text", "open_first_video", "home_for_pip", "scroll_down", "scroll_up", "back", "home".
            Пример для просьбы "открой YouTube, найди видео по Майнкрафту, открой первое видео и сделай плавающее окно":
            {"steps":[
              {"action":"open_youtube","value":""},
              {"action":"youtube_search","value":"Майнкрафт"},
              {"action":"wait_for_text","value":"Майнкрафт"},
              {"action":"open_first_video","value":""},
              {"action":"home_for_pip","value":""}
            ]}
            Для youtube_search укажи только поисковую фразу, без слов "найди видео".
            Для open_app укажи название приложения.
            Для tap_text укажи точную видимую надпись.
            Используй только подписи, которые действительно видны на текущем экране, если они переданы ниже.
            Не выдумывай координаты, кнопки или названия элементов.
            Для type_text укажи только текст для ввода.
            wait_for_text используй только если нужно дождаться элемента или результата на экране.
            home_for_pip используй только если пользователь просит плавающее окно/картинку-в-картинке; это лишь попытка вызвать системный PiP через кнопку Домой.
            Не добавляй open_first_video, если пользователь просил только поиск, без открытия видео.
            Не обещай, что PiP обязательно сработает: это зависит от приложения, настроек и Android.
            Никогда не отправляй сообщения автоматически: разрешено только подготовить текст и оставить пользователю отправку.
            Не выполняй удаление, покупки, платежи, переводы денег или подтверждение заказов.
            Если пользователь просит действие с необратимыми последствиями, не создавай такой шаг.
            Не придумывай шаги и не добавляй лишние действия. Максимум 7 шагов.
            История диалога:
            $recent
            Текущий экран телефона (редактируемые поля и пароли исключены):
            $screen
            Запрос пользователя: ${command.take(500)}
        """.trimIndent()
        val raw = withContext(Dispatchers.IO) {
            engine!!.sendUserPrompt("$instruction\n/no_think", 224).toList().joinToString("")
        }.trim()
        val cleanRaw = stripThinking(raw).replace(Regex("(?s)^```(?:json)?\\s*|\\s*```$"), "").trim()
        val start = cleanRaw.indexOf('{')
        val end = cleanRaw.lastIndexOf('}')
        if (start < 0 || end <= start) return@withLock null
        try {
            val steps = JSONObject(cleanRaw.substring(start, end + 1)).optJSONArray("steps") ?: return@withLock null
            if (steps.length() == 0 || steps.length() > 7) return@withLock null
            val allowed = setOf(
                "open_youtube", "open_chrome", "open_app", "open_settings", "youtube_search",
                "youtube_latest_search", "web_search", "tap_text", "type_text", "press_enter", "wait_for_text",
                "open_first_video", "home_for_pip", "scroll_down", "scroll_up", "back", "home"
            )
            val parsed = mutableListOf<CommandStep>()
            for (index in 0 until minOf(steps.length(), 7)) {
                val item = steps.optJSONObject(index) ?: return@withLock null
                val action = item.optString("action", "none")
                val value = item.optString("value", "").trim().take(300)
                if (action !in allowed) return@withLock null
                if (action in setOf("open_app", "youtube_search", "web_search", "tap_text", "type_text", "wait_for_text") && value.isBlank()) {
                    return@withLock null
                }
                parsed.add(CommandStep(action, value))
            }
            parsed.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun quickDirectCommand(command: String): List<CommandStep>? {
        val normalized = command.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .removePrefix("пожалуйста ")
            .removePrefix("зара ")
            .trim()
        val openVerbs = listOf("открой ", "запусти ", "включи ", "открывай ")
        val target = openVerbs.firstNotNullOfOrNull { verb ->
            normalized.takeIf { it.startsWith(verb) }?.removePrefix(verb)?.trim()
        } ?: return null
        return when (target) {
            "ютуб", "ютюб", "youtube" -> listOf(CommandStep("open_youtube", ""))
            "хром", "chrome", "браузер chrome" -> listOf(CommandStep("open_chrome", ""))
            "настройки", "настройки телефона", "системные настройки" ->
                listOf(CommandStep("open_settings", ""))
            "телеграм", "telegram" -> listOf(CommandStep("open_app", "Telegram"))
            "whatsapp", "ватсап" -> listOf(CommandStep("open_app", "WhatsApp"))
            "instagram", "инстаграм" -> listOf(CommandStep("open_app", "Instagram"))
            "калькулятор" -> listOf(CommandStep("open_app", "Калькулятор"))
            else -> null
        }
    }

    private fun quickYouTubePlan(command: String): List<CommandStep>? {
        val normalized = command.lowercase()
        val isYouTube = normalized.contains("youtube") || normalized.contains("ютуб") || normalized.contains("ютюб")
        if (!isYouTube && !normalized.contains("канал")) return null
        val wantsLatest = normalized.contains("последн") || normalized.contains("нов") ||
            normalized.contains("свежее") || normalized.contains("последнее видео")
        val wantsOpen = normalized.contains("открой") || normalized.contains("включи") || normalized.contains("покажи")
        if (!wantsLatest || !wantsOpen) return null

        val bracketName = Regex("\\(([^)]+)\\)").find(command)?.groupValues?.getOrNull(1)?.trim()
        val channelName = bracketName ?: Regex(
            "(?iu)канал\\s+(.+?)(?:\\s+и\\s+открой|\\s+и\\s+найди|\\s+последн.*|$)"
        ).find(command)?.groupValues?.getOrNull(1)?.trim()
        val query = channelName?.takeIf { it.isNotBlank() } ?: return null
        return listOf(
            CommandStep("open_youtube", ""),
            CommandStep("youtube_latest_search", query),
            CommandStep("open_first_video", "")
        )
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
