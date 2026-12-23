package com.example.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AccentPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "glock_yousivar_prefs")

data class LocalAppPrefs(
    val darkMode: Boolean = true,
    val isArabic: Boolean = false,
    val accentPreset: AccentPreset = AccentPreset.CYAN,
    val welcomeVideoSeen: Boolean = false,
    val activeModelId: String = AppConstants.GEMINI_PRIMARY_MODEL,
    val ragEnabled: Boolean = true,
    val webSearchEnabled: Boolean = false,
    // External API credentials stored strictly locally on device (never in APK/git)
    val ollamaUrlsCsv: String = "http://10.0.2.2:11434",
    val openAiBaseUrl: String = "https://api.openai.com/v1",
    val openAiApiKey: String = "",
    val openAiProviderLabel: String = "OpenAI",
    val openAiModelName: String = "gpt-4o-mini",
    val webSearchApiKey: String = "",
    val webhookSecretToken: String = "",
    // Inference parameters
    val defaultSystemPrompt: String = "You are Glock Yousivar AI, a precise, helpful, bilingual (Arabic/English) assistant.",
    val temperature: Double = 0.7,
    val maxTokens: Int = 2048,
    // llama.cpp settings
    val llamaUseMmap: Boolean = true,
    val llamaModelPath: String = "",
    val llamaContextSize: Int = 4096,
    val llamaThreads: Int = 4,
    // On-device / API Key
    val userGeneratedApiKeyHash: String = ""
)

class PreferencesManager(private val context: Context) {
    private object Keys {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val IS_ARABIC = booleanPreferencesKey("is_arabic")
        val ACCENT = stringPreferencesKey("accent_preset")
        val VIDEO_SEEN = booleanPreferencesKey("welcome_video_seen")
        val ACTIVE_MODEL = stringPreferencesKey("active_model_id")
        val RAG_ENABLED = booleanPreferencesKey("rag_enabled")
        val WEB_SEARCH_ENABLED = booleanPreferencesKey("web_search_enabled")
        val OLLAMA_URLS = stringPreferencesKey("ollama_urls_csv")
        val OPENAI_BASE = stringPreferencesKey("openai_base_url")
        val OPENAI_KEY = stringPreferencesKey("openai_api_key")
        val OPENAI_LABEL = stringPreferencesKey("openai_provider_label")
        val OPENAI_MODEL = stringPreferencesKey("openai_model_name")
        val WEB_SEARCH_KEY = stringPreferencesKey("web_search_api_key")
        val SYSTEM_PROMPT = stringPreferencesKey("default_system_prompt")
        val TEMPERATURE = doublePreferencesKey("temperature")
        val MAX_TOKENS = intPreferencesKey("max_tokens")
        val LLAMA_MMAP = booleanPreferencesKey("llama_use_mmap")
        val LLAMA_MODEL_PATH = stringPreferencesKey("llama_model_path")
        val LLAMA_CTX = intPreferencesKey("llama_context_size")
        val LLAMA_THREADS = intPreferencesKey("llama_threads")
        val API_KEY_HASH = stringPreferencesKey("user_api_key_hash")
    }

    val prefsFlow: Flow<LocalAppPrefs> = context.dataStore.data.map { p ->
        val accentRaw = p[Keys.ACCENT] ?: AccentPreset.CYAN.name
        val accent = AccentPreset.entries.firstOrNull { it.name == accentRaw } ?: AccentPreset.CYAN
        LocalAppPrefs(
            darkMode = p[Keys.DARK_MODE] ?: true,
            isArabic = p[Keys.IS_ARABIC] ?: false,
            accentPreset = accent,
            welcomeVideoSeen = p[Keys.VIDEO_SEEN] ?: false,
            activeModelId = p[Keys.ACTIVE_MODEL] ?: AppConstants.GEMINI_PRIMARY_MODEL,
            ragEnabled = p[Keys.RAG_ENABLED] ?: true,
            webSearchEnabled = p[Keys.WEB_SEARCH_ENABLED] ?: false,
            ollamaUrlsCsv = p[Keys.OLLAMA_URLS] ?: "http://10.0.2.2:11434",
            openAiBaseUrl = p[Keys.OPENAI_BASE] ?: "https://api.openai.com/v1",
            openAiApiKey = p[Keys.OPENAI_KEY] ?: "",
            openAiProviderLabel = p[Keys.OPENAI_LABEL] ?: "OpenAI",
            openAiModelName = p[Keys.OPENAI_MODEL] ?: "gpt-4o-mini",
            webSearchApiKey = p[Keys.WEB_SEARCH_KEY] ?: "",
            defaultSystemPrompt = p[Keys.SYSTEM_PROMPT] ?: "You are Glock Yousivar AI, a precise, helpful, bilingual (Arabic/English) assistant.",
            temperature = p[Keys.TEMPERATURE] ?: 0.7,
            maxTokens = p[Keys.MAX_TOKENS] ?: 2048,
            llamaUseMmap = p[Keys.LLAMA_MMAP] ?: true,
            llamaModelPath = p[Keys.LLAMA_MODEL_PATH] ?: "",
            llamaContextSize = p[Keys.LLAMA_CTX] ?: 4096,
            llamaThreads = p[Keys.LLAMA_THREADS] ?: 4,
            userGeneratedApiKeyHash = p[Keys.API_KEY_HASH] ?: ""
        )
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setArabic(enabled: Boolean) {
        context.dataStore.edit { it[Keys.IS_ARABIC] = enabled }
    }

    suspend fun setAccent(preset: AccentPreset) {
        context.dataStore.edit { it[Keys.ACCENT] = preset.name }
    }

    suspend fun setWelcomeVideoSeen(seen: Boolean) {
        context.dataStore.edit { it[Keys.VIDEO_SEEN] = seen }
    }

    suspend fun setActiveModel(modelId: String) {
        context.dataStore.edit { it[Keys.ACTIVE_MODEL] = modelId }
    }

    suspend fun setRagEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.RAG_ENABLED] = enabled }
    }

    suspend fun setWebSearchEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WEB_SEARCH_ENABLED] = enabled }
    }

    suspend fun updateProviderConfig(
        ollamaUrlsCsv: String,
        openAiBaseUrl: String,
        openAiApiKey: String,
        openAiProviderLabel: String,
        openAiModelName: String
    ) {
        context.dataStore.edit {
            it[Keys.OLLAMA_URLS] = ollamaUrlsCsv.trim()
            it[Keys.OPENAI_BASE] = openAiBaseUrl.trim()
            it[Keys.OPENAI_KEY] = openAiApiKey.trim()
            it[Keys.OPENAI_LABEL] = openAiProviderLabel.trim()
            it[Keys.OPENAI_MODEL] = openAiModelName.trim()
        }
    }

    suspend fun setWebSearchApiKey(key: String) {
        context.dataStore.edit { it[Keys.WEB_SEARCH_KEY] = key.trim() }
    }

    suspend fun updateInferenceParams(systemPrompt: String, temperature: Double, maxTokens: Int) {
        context.dataStore.edit {
            it[Keys.SYSTEM_PROMPT] = systemPrompt
            it[Keys.TEMPERATURE] = temperature.coerceIn(0.0, 2.0)
            it[Keys.MAX_TOKENS] = maxTokens.coerceIn(64, 32768)
        }
    }

    suspend fun updateLlamaConfig(useMmap: Boolean, modelPath: String, contextSize: Int, threads: Int) {
        context.dataStore.edit {
            it[Keys.LLAMA_MMAP] = useMmap
            it[Keys.LLAMA_MODEL_PATH] = modelPath
            it[Keys.LLAMA_CTX] = contextSize.coerceIn(512, 32768)
            it[Keys.LLAMA_THREADS] = threads.coerceIn(1, 16)
        }
    }

    suspend fun setApiKeyHash(hash: String) {
        context.dataStore.edit { it[Keys.API_KEY_HASH] = hash }
    }
}
