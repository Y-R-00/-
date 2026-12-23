package com.example.ai

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

class VoiceManager(context: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ready = false

    init {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.e("VoiceManager", "TTS init failed", e)
        }
    }

    override fun onInit(status: Int) {
        ready = (status == TextToSpeech.SUCCESS)
    }

    fun speak(text: String, isArabic: Boolean) {
        if (!ready) return
        val engine = tts ?: return
        val cleaned = text
            .replace(Regex("```[\\s\\S]*?```"), " code block omitted ")
            .replace(Regex("[*_#`>]"), "")
            .take(1500)
        val hasArabic = cleaned.any { it in '\u0600'..'\u06FF' }
        engine.language = if (hasArabic || isArabic) Locale("ar") else Locale.US
        engine.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, "gy_${System.currentTimeMillis()}")
    }

    fun stop() {
        tts?.stop()
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
