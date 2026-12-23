package com.example.data.model

import androidx.annotation.Keep
import com.example.core.AppConstants
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserRole {
    ADMIN, USER, PENDING;
    companion object {
        fun safeParse(raw: String?): UserRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: USER
    }
}

enum class BannerSeverity {
    INFO, WARN, MAINT;
    companion object {
        fun safeParse(raw: String?): BannerSeverity =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: INFO
    }
}

enum class ProviderType {
    GEMINI_CLOUD, OLLAMA, OPENAI_COMPAT, AICORE_NANO, LLAMA_CPP
}

data class ModelDescriptor(
    val id: String,
    val displayName: String,
    val descriptionEn: String,
    val descriptionAr: String,
    val providerType: ProviderType,
    val supportsVision: Boolean = false,
    val badge: String = "CLOUD",
    val visible: Boolean = true,
    val systemPrompt: String = "",
    val temperature: Double = 0.7,
    val maxTokens: Int = 2048,
    val endpointUrl: String = ""
)

object DefaultModels {
    val builtIn = listOf(
        ModelDescriptor(
            id = AppConstants.GEMINI_PRIMARY_MODEL,
            displayName = "Gemini 4 Hydrogen",
            descriptionEn = "Flagship fast reasoning & multimodal cloud model via Firebase AI Logic.",
            descriptionAr = "نموذج سحابي رئيسي سريع للتحليل والصور عبر Firebase AI Logic.",
            providerType = ProviderType.GEMINI_CLOUD,
            supportsVision = true,
            badge = "GEMINI"
        ),
        ModelDescriptor(
            id = AppConstants.GEMINI_FALLBACK_MODEL,
            displayName = "Gemini 3.5 Flash-Lite",
            descriptionEn = "Ultra-low latency interactive model & automatic failover target.",
            descriptionAr = "نموذج فائق السرعة للاستجابات الفورية والاحتياط التلقائي.",
            providerType = ProviderType.GEMINI_CLOUD,
            supportsVision = true,
            badge = "FAST"
        ),
        ModelDescriptor(
            id = AppConstants.GEMINI_FLASH_MODEL,
            displayName = "Gemini 3.8 Flash",
            descriptionEn = "High-intelligence balanced general model for coding and deep tasks.",
            descriptionAr = "نموذج متوازن عالي الذكاء للبرمجة والمهام المتقدمة.",
            providerType = ProviderType.GEMINI_CLOUD,
            supportsVision = true,
            badge = "PRO"
        ),
        ModelDescriptor(
            id = "aicore:gemini-nano",
            displayName = "Android AICore (Gemini Nano)",
            descriptionEn = "Zero-app-memory on-device inference via Google AI Edge when supported.",
            descriptionAr = "استدلال محلي بصفر استهلاك لذاكرة التطبيق عبر AICore للأجهزة المدعومة.",
            providerType = ProviderType.AICORE_NANO,
            supportsVision = false,
            badge = "AICORE"
        ),
        ModelDescriptor(
            id = "llamacpp:qwen2.5-1.5b-q4km",
            displayName = AppConstants.LLAMA_MODEL_NAME,
            descriptionEn = "On-device llama.cpp runtime (use_mmap = true) with ChatML prompt tuning.",
            descriptionAr = "محرك llama.cpp محلي (use_mmap = true) مع قوالب توجيه ChatML.",
            providerType = ProviderType.LLAMA_CPP,
            supportsVision = false,
            badge = "LOCAL"
        ),
        ModelDescriptor(
            id = "ollama:auto",
            displayName = "Ollama Cluster (Load Balanced)",
            descriptionEn = "Routes across configured Ollama server endpoints with health failover.",
            descriptionAr = "توزيع الحمل تلقائياً بين خوادم Ollama المضافة مع تبديل احتياطي.",
            providerType = ProviderType.OLLAMA,
            supportsVision = false,
            badge = "OLLAMA"
        ),
        ModelDescriptor(
            id = "openai:custom",
            displayName = "OpenAI-Compatible API",
            descriptionEn = "Connect OpenAI, OpenRouter, Groq, vLLM, or LiteLLM endpoints.",
            descriptionAr = "ربط OpenAI أو OpenRouter أو Groq أو vLLM أو LiteLLM.",
            providerType = ProviderType.OPENAI_COMPAT,
            supportsVision = true,
            badge = "API"
        )
    )
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val role: String = UserRole.USER.name,
    val groupIds: List<String> = emptyList(),
    val chatCount: Long = 0L,
    val apiKeyHash: String? = null,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedRole(): UserRole = UserRole.safeParse(role)
}

@Keep
@IgnoreExtraProperties
data class ChatSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "New Chat",
    val modelId: String = AppConstants.GEMINI_PRIMARY_MODEL,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val messageCount: Long = 0L,
    val previewText: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val content: String = "",
    val modelId: String = "",
    val hasImage: Boolean = false,
    val citationsText: String? = null,
    val rating: Long = 0L,
    val latencyMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PromptTemplate(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val shortcut: String = "",
    val body: String = "",
    val category: String = "General",
    val shared: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class KnowledgeBaseMeta(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val docCount: Long = 0L,
    val chunkCount: Long = 0L,
    val embeddingEngine: String = "Local TF-IDF",
    val chunkSize: Long = 512L,
    val chunkOverlap: Long = 64L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WorkGroup(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val allowedModels: List<String> = emptyList(),
    val canUseKnowledge: Boolean = true,
    val canUseTools: Boolean = true,
    val canUseNotes: Boolean = true,
    val canExport: Boolean = true,
    val canCreateModels: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PlatformSettings(
    @DocumentId val id: String = "",
    val enableSignUps: Boolean = true,
    val defaultUserRole: String = UserRole.USER.name,
    val enableApiKeys: Boolean = true,
    val communityIntegration: Boolean = true,
    val bannerEnabled: Boolean = false,
    val bannerText: String = "",
    val bannerSeverity: String = BannerSeverity.INFO.name,
    val webhookUrl: String = "",
    val webhookEvents: String = "user_signup,admin_alert",
    val ollamaUrls: List<String> = emptyList(),
    val ollamaLoadBalance: Boolean = true,
    val hiddenModels: List<String> = emptyList(),
    val ragEmbeddingEngine: String = "Local TF-IDF",
    val ragExtractionEngine: String = "Native Text / PDF",
    val ragChunkSize: Long = 512L,
    val ragChunkOverlap: Long = 64L,
    val ragHybridSearch: Boolean = true,
    val ragTopK: Long = 4L,
    val ragMinConfidence: Double = 0.08,
    val ragRerankerEnabled: Boolean = true,
    val webSearchEnabled: Boolean = true,
    val webSearchEngine: String = "DuckDuckGo",
    val webSearchEndpoint: String = "",
    val webSearchResultCount: Long = 5L,
    val webSearchFetchContent: Boolean = false,
    val webSearchSkipSsl: Boolean = false,
    val imageGenEngine: String = "Automatic1111",
    val imageGenEndpoint: String = "",
    val imageGenResolution: String = "1024x1024",
    val imageGenSteps: Long = 28L,
    val sttEngine: String = "Android SpeechRecognizer",
    val sttEndpoint: String = "",
    val ttsEngine: String = "Android TTS",
    val ttsEndpoint: String = "",
    val pipelinesUrl: String = "",
    val pipesEnabled: Boolean = true,
    val filtersEnabled: Boolean = true,
    val actionsEnabled: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CustomModelConfig(
    @DocumentId val id: String = "",
    val displayName: String = "",
    val description: String = "",
    val providerType: String = ProviderType.OPENAI_COMPAT.name,
    val baseModelId: String = "",
    val endpointUrl: String = "",
    val systemPrompt: String = "",
    val temperature: Double = 0.7,
    val maxTokens: Long = 2048L,
    val visible: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EvaluationEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val modelId: String = "",
    val opponentModelId: String? = null,
    val rating: Long = 1L,
    val arenaWinner: String? = null,
    val tags: List<String> = emptyList(),
    val comment: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LeaderboardStat(
    @DocumentId val id: String = "",
    val modelName: String = "",
    val upVotes: Long = 0L,
    val downVotes: Long = 0L,
    val arenaWins: Long = 0L,
    val arenaMatches: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class BuiltInPromptSeed(
    val titleEn: String,
    val titleAr: String,
    val shortcut: String,
    val bodyEn: String,
    val bodyAr: String,
    val category: String
)

object DefaultPrompts {
    val starterPrompts = listOf(
        BuiltInPromptSeed(
            "Summarize", "تلخيص احترافي", "/sum",
            "Summarize the following content into crisp executive bullet points with key takeaways:",
            "لخّص المحتوى التالي في نقاط تنفيذية واضحة مع أبرز الاستنتاجات:",
            "Productivity"
        ),
        BuiltInPromptSeed(
            "Code Review", "مراجعة كود", "/review",
            "Review this code for bugs, security risks, memory leaks, and performance optimizations. Provide clean refactored code:",
            "راجع الكود التالي لاكتشاف الأخطاء والثغرات الأمنية وتحسين الأداء مع تقديم نسخة محسّنة:",
            "Engineering"
        ),
        BuiltInPromptSeed(
            "Translate AR/EN", "ترجمة احترافية", "/tr",
            "Translate accurately between Arabic and English preserving technical nuance and tone:",
            "ترجم النص التالي بدقة بين العربية والإنجليزية مع الحفاظ على المعنى التقني والأسلوب:",
            "Language"
        ),
        BuiltInPromptSeed(
            "Explain Step-by-Step", "شرح خطوة بخطوة", "/explain",
            "Explain this concept step by step with concrete examples, equations if helpful, and analogies:",
            "اشرح المفهوم التالي خطوة بخطوة مع أمثلة عملية ومعادلات واضحة عند الحاجة:",
            "Learning"
        )
    )
}
