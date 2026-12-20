package com.zara.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Android system TTS output. Uses the installed Russian voice and works offline
 * whenever the device has an offline Russian speech engine/voice installed.
 */
object ZaraSpeech {
    private const val PREFS = "zara_voice"
    private const val KEY_MUTED = "muted"
    private const val KEY_SPEED = "speed"
    private const val KEY_PITCH = "pitch"

    @Volatile private var engine: TextToSpeech? = null
    @Volatile private var ready = false
    @Volatile private var pendingText: String? = null
    @Volatile private var appContext: Context? = null

    @Synchronized
    fun initialize(context: Context) {
        if (engine != null) return
        val app = context.applicationContext
        appContext = app
        engine = TextToSpeech(app) { status ->
            val tts = engine ?: return@TextToSpeech
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                val russian = Locale("ru", "RU")
                val languageResult = tts.setLanguage(russian)
                val offlineRussian = tts.voices
                    ?.filter { it.locale.language == "ru" && !it.isNetworkConnectionRequired }
                    ?.maxByOrNull { it.quality }
                if (offlineRussian != null) tts.voice = offlineRussian
                applySettings(app, tts)
                if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                    languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    ready = false
                }
                val queued = pendingText
                pendingText = null
                if (ready && !isMuted(app) && !queued.isNullOrBlank()) {
                    tts.speak(queued, TextToSpeech.QUEUE_FLUSH, null, "zara-initial")
                }
            }
        }
    }

    fun speak(context: Context, text: String) {
        val clean = text
            .replace(Regex("(?m)^\\s*[✓•]+\\s*"), "")
            .replace(Regex("[*_#`]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1200)
        if (clean.isBlank() || isMuted(context)) return
        initialize(context)
        val tts = engine
        if (!ready || tts == null) {
            pendingText = clean
            return
        }
        applySettings(context.applicationContext, tts)
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "zara-" + System.currentTimeMillis())
    }

    fun stop() {
        pendingText = null
        engine?.stop()
    }

    fun isMuted(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_MUTED, false)

    fun setMuted(context: Context, muted: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_MUTED, muted).apply()
        if (muted) stop()
    }

    fun speed(context: Context): Float =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(KEY_SPEED, 1.0f)

    fun pitch(context: Context): Float =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(KEY_PITCH, 1.0f)

    fun setSpeed(context: Context, value: Float) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putFloat(KEY_SPEED, value.coerceIn(0.65f, 1.5f)).apply()
        engine?.let { if (ready) applySettings(context.applicationContext, it) }
    }

    fun setPitch(context: Context, value: Float) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putFloat(KEY_PITCH, value.coerceIn(0.7f, 1.4f)).apply()
        engine?.let { if (ready) applySettings(context.applicationContext, it) }
    }

    private fun applySettings(context: Context, tts: TextToSpeech) {
        tts.setSpeechRate(speed(context))
        tts.setPitch(pitch(context))
    }
}
