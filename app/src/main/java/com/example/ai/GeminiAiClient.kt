package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.core.AppConstants
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiAiClient"
private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class ChatTurn(val role: String, val text: String)

class GeminiAiClient {

    private fun buildModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: String?,
        temperature: Float,
        maxTokens: Int
    ): GenerativeModel {
        val sysContent = systemInstruction?.takeIf { it.isNotBlank() }?.let {
            content("system") { text(it) }
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                this.temperature = temperature.coerceIn(0f, 2f)
                this.maxOutputTokens = maxTokens.coerceIn(128, 8192)
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sysContent
        )
    }

    private fun thinkingLevelFor(modelName: String): ThinkingLevel = when (modelName) {
        AppConstants.GEMINI_FALLBACK_MODEL -> ThinkingLevel.MINIMAL
        // gemini-4-hydrogen and gemini-3.8-flash reject MINIMAL with HTTP 400
        else -> ThinkingLevel.LOW
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    fun streamChat(
        requestedModel: String,
        history: List<ChatTurn>,
        prompt: String,
        attachedBitmap: Bitmap? = null,
        systemInstruction: String? = null,
        temperature: Double = 0.7,
        maxTokens: Int = 2048
    ): Flow<String> = flow {
        val primaryName = requestedModel.ifBlank { AppConstants.GEMINI_PRIMARY_MODEL }
        val primaryModel by lazy {
            buildModel(primaryName, thinkingLevelFor(primaryName), systemInstruction, temperature.toFloat(), maxTokens)
        }
        val fallbackModel by lazy {
            buildModel(AppConstants.GEMINI_FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemInstruction, temperature.toFloat(), maxTokens)
        }

        val firebaseHistory: List<Content> = history.takeLast(16).mapNotNull { turn ->
            val r = when (turn.role.lowercase()) {
                "user" -> "user"
                "assistant", "model" -> "model"
                else -> null
            }
            r?.let { content(it) { text(turn.text) } }
        }

        val userContent: Content = content("user") {
            attachedBitmap?.let { image(it) }
            text(prompt)
        }

        suspend fun emitFrom(model: GenerativeModel) {
            val chat = model.startChat(history = firebaseHistory)
            chat.sendMessageStream(userContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    emit(delta)
                }
            }
        }

        var emittedAny = false
        try {
            withTimeout(AppConstants.PRIMARY_TIMEOUT_MS) {
                val chat = primaryModel.startChat(history = firebaseHistory)
                chat.sendMessageStream(userContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emittedAny = true
                        emit(delta)
                    }
                }
            }
            return@flow
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (emittedAny) throw e
            Log.w(TAG, "Primary model $primaryName timed out; failing over to ${AppConstants.GEMINI_FALLBACK_MODEL}", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (emittedAny || primaryName == AppConstants.GEMINI_FALLBACK_MODEL || !isTransientFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model $primaryName hit transient error; failing over", e)
        }

        withTimeout(AppConstants.FALLBACK_TIMEOUT_MS) {
            emitFrom(fallbackModel)
        }
    }
}
