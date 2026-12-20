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
import java.util.Locale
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
            // Instant local answers for stable, common questions: no model inference required.
            quickChatReply(prompt)?.let { answer ->
                onToken?.invoke(answer)
                return@withLock answer
            }
            val manager = ModelManager(context)
            if (!isReady()) load(context, manager.modelFile)
            // llama.cpp retains prior turns internally; reset it before injecting our bounded app history.
            withContext(Dispatchers.IO) { engine!!.setSystemPrompt(CHAT_SYSTEM_PROMPT) }
            // Keep the newest turns while enforcing a small prompt budget for the 2B model.
            val simpleRequest = prompt.trim().length <= 100 &&
                !Regex("(?iu)почему|объясни подробно|сравни|проанализируй|составь план|расскажи подробно").containsMatchIn(prompt)
            val recentParts = history.asReversed().take(if (simpleRequest) 3 else 6).map { (user, text) ->
                (if (user) "Пользователь: " else "Zara: ") + text.trim().take(if (simpleRequest) 140 else 240)
            }.asReversed()
            val recentBuilder = StringBuilder()
            for (part in recentParts) {
                if (recentBuilder.length + part.length + 1 > if (simpleRequest) 500 else 1200) break
                if (recentBuilder.isNotEmpty()) recentBuilder.append('\n')
                recentBuilder.append(part)
            }
            val recent = recentBuilder.toString()
            val safePrompt = prompt.trim().take(if (simpleRequest) 700 else 1800)
            val responseStyle = if (simpleRequest) {
                "Ответь кратко и сразу по сути, максимум в двух предложениях. Не добавляй вступление и повтор вопроса. "
            } else ""
            val fullPrompt = responseStyle + if (recent.isBlank()) safePrompt else
                "Краткий контекст диалога:\n$recent\n\nТекущий запрос: $safePrompt"
            val output = StringBuilder()
            var tokenCount = 0
            val maxTokens = if (simpleRequest) 80 else 224
            withContext(Dispatchers.IO) {
                engine!!.sendUserPrompt("$fullPrompt\n/no_think", maxTokens).collect { token ->
                    output.append(token)
                    tokenCount++
                    // Avoid re-running the cleanup regex and updating the UI for every tiny token.
                    if (tokenCount % 4 == 0 || token.contains('\n')) {
                        val visible = cleanAssistantText(output.toString())
                        if (visible.isNotBlank()) {
                            withContext(Dispatchers.Main) { onToken?.invoke(visible) }
                        }
                    }
                }
            }
            cleanAssistantText(output.toString()).ifBlank {
                "Не удалось сформировать ответ. Попробуй переформулировать вопрос."
            }
        }


    /** Fast deterministic answers for common questions that do not need generative reasoning. */
    private fun quickChatReply(prompt: String): String? {
        val normalized = prompt.lowercase(Locale("ru", "RU"))
            .replace(Regex("[^\\\\p{L}\\\\p{N}\\\\s]"), " ")
            .replace(Regex("\\\\s+"), " ")
            .trim()
            .removePrefix("зара ")
            .removePrefix("пожалуйста ")
            .trim()
        val asksAboutAssistant = Regex("(?iu)^(?:расскажи о себе|кто ты|что ты умеешь|расскажи о своих возможностях|какие у тебя возможности|что ты можешь делать)(?:\\\\s+мне)?$")
            .matches(normalized)
        if (!asksAboutAssistant) return null
        return "Я Zara — локальный ИИ-помощник на твоём телефоне. Я могу отвечать на вопросы, поддерживать диалог, помогать с информацией и выполнять поддерживаемые команды Android: открывать приложения, искать видео, управлять некоторыми настройками и мультимедиа. Сложные запросы разбиваю на шаги. Часть функций зависит от разрешений и возможностей Android. После загрузки модели могу работать без интернета."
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
        // Deterministic local rules are always tried before loading or calling Qwen.
        quickSystemCommand(command)?.let { return@withLock it }
        quickYouTubePlan(command)?.let { return@withLock it }
        quickDirectCommand(command)?.let { return@withLock it }
        val manager = ModelManager(context)
        if (!isReady()) load(context, manager.modelFile)
        // Give the planner an isolated context so its JSON/tool instructions never leak into chat.
        withContext(Dispatchers.IO) { engine!!.setSystemPrompt(PLANNER_SYSTEM_PROMPT) }
        val recent = history.asReversed().take(6).map { (user, text) ->
            (if (user) "Пользователь: " else "Zara: ") + text.trim().take(180)
        }.asReversed().joinToString("\n").take(1100)
        val screen = ZaraAccessibilityService.screenSummary().take(1200)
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
            "youtube_search", "youtube_latest_search", "web_search", "tap_text", "type_text", "press_enter",
            "wait_for_text", "open_first_video", "home_for_pip", "scroll_down", "scroll_up", "back", "home",
            "set_timer", "set_alarm", "volume_up", "volume_down", "brightness_panel",
            "torch_on", "torch_off", "wifi_panel", "bluetooth_panel", "dial_number", "draft_message",
            "media_play", "media_pause", "media_toggle", "media_next", "media_previous".
            Для set_timer укажи длительность в секундах; для set_alarm — время HH:mm.
            Для dial_number укажи номер телефона, но только открой экран набора номера.
            Для draft_message подготовь текст, но никогда не отправляй его.
            Для Wi-Fi, Bluetooth и яркости открывай системную панель, не меняй настройки скрытно.
            Не создавай шаги для отправки сообщений, звонка, оплаты, покупки или удаления.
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
            if (steps.length() == 0) return@withLock emptyList()
            if (steps.length() > 7) return@withLock null
            val allowed = setOf(
                "open_youtube", "open_chrome", "open_app", "open_settings", "youtube_search",
                "youtube_latest_search", "web_search", "tap_text", "type_text", "press_enter", "wait_for_text",
                "open_first_video", "home_for_pip", "scroll_down", "scroll_up", "back", "home",
                "set_timer", "set_alarm", "volume_up", "volume_down", "brightness_panel",
                "torch_on", "torch_off", "wifi_panel", "bluetooth_panel", "dial_number", "draft_message",
                "media_play", "media_pause", "media_toggle", "media_next", "media_previous"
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
            validateCommandPlan(command, parsed)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Rejects plans that are syntactically valid but do not match the user's explicit intent.
     * This is a second safety layer after the model's JSON/action allowlist.
     */
    private fun validateCommandPlan(command: String, steps: List<CommandStep>): List<CommandStep>? {
        if (steps.isEmpty() || steps.size > 7) return null
        val request = command.lowercase(Locale("ru", "RU"))
        val explicitlyRequestsPip = Regex("(?iu)плавающ|картинк[ауе] ?в ?картинк").containsMatchIn(request)
        val explicitlyRequestsCall = Regex("(?iu)позвон|набери номер|соверши звонок").containsMatchIn(request)
        val explicitlyRequestsDraft = Regex("(?iu)черновик сообщения|подготовь сообщение|напиши сообщение").containsMatchIn(request)
        val explicitlyRequestsVideoOpen = Regex("(?iu)открой (?:первое )?видео|включи видео|запусти видео|посмотри видео").containsMatchIn(request)

        // Never allow the model to invent sensitive or consequential operations.
        if (steps.any { it.action == "dial_number" } && !explicitlyRequestsCall) return null
        if (steps.any { it.action == "draft_message" } && !explicitlyRequestsDraft) return null
        if (steps.any { it.action == "home_for_pip" } && !explicitlyRequestsPip) return null
        if (steps.any { it.action == "open_first_video" } && !explicitlyRequestsVideoOpen &&
            !request.contains("открой первое") && !request.contains("открой ролик")) return null

        // Enter is only valid after Zara has typed into a focused input field.
        // Search actions already submit their query themselves; allowing Enter after them
        // can accidentally activate an unrelated control on the newly opened results screen.
        val enterIndex = steps.indexOfFirst { it.action == "press_enter" }
        if (enterIndex >= 0 && (enterIndex == 0 ||
                steps.take(enterIndex).none { it.action == "type_text" })) return null
        if (enterIndex >= 0 && steps.take(enterIndex).lastOrNull()?.action != "type_text") return null

        // PiP must follow an actual video-opening step, not merely opening YouTube.
        val pipIndex = steps.indexOfFirst { it.action == "home_for_pip" }
        if (pipIndex >= 0 && steps.take(pipIndex).none { it.action == "open_first_video" }) return null

        // A video-opening step needs either an explicit video request or a preceding search.
        val videoIndex = steps.indexOfFirst { it.action == "open_first_video" }
        if (videoIndex >= 0 && !explicitlyRequestsVideoOpen &&
            steps.take(videoIndex).none { it.action == "youtube_search" || it.action == "youtube_latest_search" }) return null

        // Validate values before the executor receives them.
        for (step in steps) {
            when (step.action) {
                "set_timer" -> if (step.value.toLongOrNull()?.let { it in 1L..86400L } != true) return null
                "set_alarm" -> if (!Regex("^(?:[01]?\\d|2[0-3]):[0-5]\\d$").matches(step.value)) return null
                "dial_number" -> if (step.value.replace(Regex("[^0-9]"), "").length < 5) return null
                "draft_message" -> if (step.value.isBlank()) return null
                "youtube_search", "youtube_latest_search", "web_search", "open_app",
                "tap_text", "type_text", "wait_for_text" -> if (step.value.isBlank()) return null
            }
        }

        // Never tap controls that could send, pay, buy, delete, transfer, or confirm an order.
        if (steps.any { it.action == "tap_text" &&
                Regex("(?iu)(отправ|\\bsend\\b|оплат|купить|удал|подтверд|перевод|\\btransfer\\b)").containsMatchIn(it.value) }) return null

        return steps
    }


    /**
     * Small deterministic command layer. It deliberately handles only explicit,
     * low-risk requests; ambiguous or unsupported requests continue to Qwen.
     */
    private fun quickSystemCommand(command: String): List<CommandStep>? {
        val normalized = command.lowercase(Locale("ru", "RU"))
            .replace(Regex("[,!?;:]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .removePrefix("пожалуйста ")
            .removePrefix("зара ")
            .trim()

        val timer = Regex("^(?:поставь|установи|запусти) таймер(?: на)? (\\d+) (секунд(?:у|ы)?|с|минут(?:у|ы)?|мин)$")
            .find(normalized)
        if (timer != null) {
            val amount = timer.groupValues[1].toIntOrNull() ?: return null
            val unit = timer.groupValues[2]
            // Keep the conversion inside the supported 24-hour timer range without Int overflow.
            val maxAmount = if (unit.startsWith("мин")) 1440 else 86400
            if (amount !in 1..maxAmount) return null
            val seconds = if (unit.startsWith("мин")) amount * 60 else amount
            return listOf(CommandStep("set_timer", seconds.toString()))
        }

        val alarm = Regex("^(?:поставь|установи) будильник на (\\d{1,2})(?::| )([0-5]\\d)$")
            .find(normalized)
        if (alarm != null) {
            val hour = alarm.groupValues[1].toIntOrNull() ?: return null
            val minute = alarm.groupValues[2].toIntOrNull() ?: return null
            if (hour !in 0..23) return null
            return listOf(CommandStep("set_alarm", "$hour:$minute"))
        }

        return when {
            normalized in setOf("громче", "увеличь громкость", "прибавь громкость", "сделай громче", "прибавь звук") ->
                listOf(CommandStep("volume_up", ""))
            normalized in setOf("тише", "уменьши громкость", "убавь громкость", "сделай тише", "убавь звук") ->
                listOf(CommandStep("volume_down", ""))
            normalized in setOf("ярче", "увеличь яркость", "настрой яркость", "изменить яркость") ->
                listOf(CommandStep("brightness_panel", ""))
            normalized in setOf("пауза", "поставь музыку на паузу", "останови музыку", "пауза музыки") ->
                listOf(CommandStep("media_pause", ""))
            normalized in setOf("продолжи музыку", "возобнови музыку", "включи воспроизведение") ->
                listOf(CommandStep("media_play", ""))
            normalized in setOf("воспроизведение", "играй", "плей", "плей пауза") ->
                listOf(CommandStep("media_toggle", ""))
            normalized in setOf("следующий трек", "следующая песня", "переключи трек") ->
                listOf(CommandStep("media_next", ""))
            normalized in setOf("предыдущий трек", "предыдущая песня", "верни предыдущий трек") ->
                listOf(CommandStep("media_previous", ""))
            normalized in setOf("включи фонарик", "включи вспышку", "фонарик включи") ->
                listOf(CommandStep("torch_on", ""))
            normalized in setOf("выключи фонарик", "выключи вспышку", "фонарик выключи") ->
                listOf(CommandStep("torch_off", ""))
            normalized in setOf("открой wifi", "открой wi fi", "настройки wifi", "открой настройки wifi", "включи wifi", "открой вай фай", "настройки вай фай") ->
                listOf(CommandStep("wifi_panel", ""))
            normalized in setOf("открой bluetooth", "настройки bluetooth", "открой настройки bluetooth", "включи bluetooth") ->
                listOf(CommandStep("bluetooth_panel", ""))
            else -> {
                val number = Regex("^(?:позвони|набери номер|позвонить на) ([+0-9() -]{5,24})$")
                    .find(normalized)?.groupValues?.getOrNull(1)
                    ?.replace(Regex("[^+0-9]"), "")
                if (!number.isNullOrBlank() && number.count { it.isDigit() } >= 5) {
                    listOf(CommandStep("dial_number", number))
                } else {
                    val draft = Regex("(?iu)^(?:подготовь сообщение|создай черновик сообщения|напиши сообщение) (.+)$")
                        .find(command.trim())?.groupValues?.getOrNull(1)?.trim()
                    if (!draft.isNullOrBlank()) listOf(CommandStep("draft_message", draft.take(500))) else null
                }
            }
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

    /** Normalize model output for the chat and voice output. */
    private fun cleanAssistantText(raw: String): String {
        return stripThinking(raw)
            .replace("\\r\\n", "\n")
            .replace("\\n", "\n")
            .replace("\\r", "\n")
            .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), "")
            .trim()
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
