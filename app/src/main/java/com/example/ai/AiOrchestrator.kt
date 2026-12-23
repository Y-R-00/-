package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import com.example.core.AppConstants
import com.example.core.LocalAppPrefs
import com.example.data.local.LocalRagDatabase
import com.example.data.model.CustomModelConfig
import com.example.data.model.PlatformSettings
import com.example.data.model.ProviderType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

data class OrchestratedChunk(
    val deltaText: String = "",
    val citations: String? = null,
    val pipelineNotes: List<String> = emptyList(),
    val effectiveModelId: String = ""
)

class AiOrchestrator(
    private val context: Context,
    private val geminiClient: GeminiAiClient = GeminiAiClient(),
    private val externalClient: ExternalProvidersClient = ExternalProvidersClient(),
    private val webClient: WebSearchAndWebhookClient = WebSearchAndWebhookClient(),
    private val ragDb: LocalRagDatabase = LocalRagDatabase.getInstance(context)
) {

    fun sendStreaming(
        requestedModelId: String,
        history: List<ChatTurn>,
        rawPrompt: String,
        attachedBitmap: Bitmap?,
        ragEnabled: Boolean,
        webSearchEnabled: Boolean,
        settings: PlatformSettings,
        prefs: LocalAppPrefs,
        customModels: List<CustomModelConfig>
    ): Flow<OrchestratedChunk> = flow {
        val pipeline = PipelineEngine.runPreProcess(
            prompt = rawPrompt,
            pipesEnabled = settings.pipesEnabled,
            filtersEnabled = settings.filtersEnabled
        )
        val notes = pipeline.appliedSteps.toMutableList()
        val effectiveModel = pipeline.routedModelOverride ?: requestedModelId
        val sbPrompt = StringBuilder(pipeline.processedPrompt)
        val citationsList = mutableListOf<String>()

        // 1. Optional RAG Grounding from Room Vector Index
        if (ragEnabled) {
            val allChunks = ragDb.ragDao().getAllChunks()
            val hits = RagEngine.rankChunks(
                query = rawPrompt,
                chunks = allChunks,
                hybridSearch = settings.ragHybridSearch,
                rerankerEnabled = settings.ragRerankerEnabled,
                topK = settings.ragTopK.toInt(),
                minConfidence = settings.ragMinConfidence
            )
            if (hits.isNotEmpty()) {
                val (ctxBlock, citText) = RagEngine.formatContextPrompt(hits)
                sbPrompt.insert(0, "$ctxBlock\n\n[USER QUESTION]\n")
                citationsList.add("RAG: $citText")
                notes.add("RAG (${hits.size} chunks)")
            }
        }

        // 2. Optional Live Web Search Grounding
        if (webSearchEnabled && settings.webSearchEnabled) {
            val res = webClient.searchWeb(
                query = rawPrompt,
                engine = settings.webSearchEngine,
                endpoint = settings.webSearchEndpoint,
                apiKey = prefs.webSearchApiKey,
                resultCount = settings.webSearchResultCount.toInt()
            )
            res.onSuccess { hits ->
                if (hits.isNotEmpty()) {
                    val webSb = StringBuilder("[LIVE WEB SEARCH RESULTS (${settings.webSearchEngine})]\n")
                    hits.forEachIndexed { idx, h ->
                        webSb.append("[W${idx + 1}] ${h.title}: ${h.snippet} (${h.url})\n")
                    }
                    sbPrompt.insert(0, "$webSb\n")
                    citationsList.add("Web: ${hits.joinToString(" | ") { it.title.take(32) }}")
                    notes.add("Web (${hits.size} hits)")
                }
            }.onFailure {
                notes.add("Web Search skipped: ${it.message?.take(40)}")
            }
        }

        val finalCitations = citationsList.joinToString(" • ").takeIf { it.isNotBlank() }
        val customMatch = customModels.firstOrNull { it.id == effectiveModel || it.baseModelId == effectiveModel }
        val systemPrompt = customMatch?.systemPrompt?.takeIf { it.isNotBlank() } ?: prefs.defaultSystemPrompt
        val temp = customMatch?.temperature ?: prefs.temperature
        val maxTok = customMatch?.maxTokens?.toInt() ?: prefs.maxTokens

        emit(OrchestratedChunk(deltaText = "", citations = finalCitations, pipelineNotes = notes, effectiveModelId = effectiveModel))

        val finalPrompt = sbPrompt.toString()
        val provider = when {
            customMatch != null -> runCatching { ProviderType.valueOf(customMatch.providerType) }.getOrDefault(ProviderType.GEMINI_CLOUD)
            effectiveModel.startsWith("ollama:") -> ProviderType.OLLAMA
            effectiveModel.startsWith("openai:") -> ProviderType.OPENAI_COMPAT
            effectiveModel.startsWith("aicore:") -> ProviderType.AICORE_NANO
            effectiveModel.startsWith("llamacpp:") -> ProviderType.LLAMA_CPP
            else -> ProviderType.GEMINI_CLOUD
        }

        when (provider) {
            ProviderType.GEMINI_CLOUD -> {
                val target = customMatch?.baseModelId?.takeIf { it.isNotBlank() } ?: effectiveModel
                emitAll(
                    geminiClient.streamChat(
                        requestedModel = target,
                        history = history,
                        prompt = finalPrompt,
                        attachedBitmap = attachedBitmap,
                        systemInstruction = systemPrompt,
                        temperature = temp,
                        maxTokens = maxTok
                    ).let { stream ->
                        flow {
                            stream.collect { delta ->
                                emit(OrchestratedChunk(deltaText = delta, effectiveModelId = target))
                            }
                        }
                    }
                )
            }
            ProviderType.OLLAMA -> {
                val urls = settings.ollamaUrls.ifEmpty {
                    prefs.ollamaUrlsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                }
                val target = customMatch?.baseModelId?.takeIf { it.isNotBlank() } ?: effectiveModel
                externalClient.streamOllamaChat(
                    urls = urls,
                    loadBalance = settings.ollamaLoadBalance,
                    modelName = target,
                    history = history,
                    prompt = finalPrompt,
                    systemPrompt = systemPrompt,
                    temperature = temp
                ).collect { delta ->
                    emit(OrchestratedChunk(deltaText = delta, effectiveModelId = target))
                }
            }
            ProviderType.OPENAI_COMPAT -> {
                val baseUrl = customMatch?.endpointUrl?.takeIf { it.isNotBlank() } ?: prefs.openAiBaseUrl
                val model = customMatch?.baseModelId?.takeIf { it.isNotBlank() } ?: prefs.openAiModelName
                externalClient.streamOpenAiCompatible(
                    baseUrl = baseUrl,
                    apiKey = prefs.openAiApiKey,
                    modelName = model,
                    history = history,
                    prompt = finalPrompt,
                    systemPrompt = systemPrompt,
                    temperature = temp,
                    maxTokens = maxTok
                ).collect { delta ->
                    emit(OrchestratedChunk(deltaText = delta, effectiveModelId = model))
                }
            }
            ProviderType.AICORE_NANO -> {
                val diag = OnDeviceAiManager.inspectAiCore(context)
                if (!diag.eligible) {
                    val notice = if (prefs.isArabic) {
                        "> **ملاحظة AICore:** ${diag.statusMessageAr}\n\n"
                    } else {
                        "> **AICore Status:** ${diag.statusMessageEn}\n\n"
                    }
                    emit(OrchestratedChunk(deltaText = notice, effectiveModelId = AppConstants.GEMINI_FALLBACK_MODEL))
                }
                // Seamlessly route via Firebase AI Logic Gemini fallback so the user always gets a real response
                geminiClient.streamChat(
                    requestedModel = AppConstants.GEMINI_FALLBACK_MODEL,
                    history = history,
                    prompt = finalPrompt,
                    attachedBitmap = attachedBitmap,
                    systemInstruction = systemPrompt,
                    temperature = temp,
                    maxTokens = maxTok
                ).collect { delta ->
                    emit(OrchestratedChunk(deltaText = delta, effectiveModelId = AppConstants.GEMINI_FALLBACK_MODEL))
                }
            }
            ProviderType.LLAMA_CPP -> {
                val diag = OnDeviceAiManager.inspectLlamaCpp(
                    context = context,
                    useMmap = prefs.llamaUseMmap,
                    modelPath = prefs.llamaModelPath,
                    contextSize = prefs.llamaContextSize,
                    threads = prefs.llamaThreads
                )
                val formatted = OnDeviceAiManager.formatQwenChatMlPrompt(
                    systemPrompt = systemPrompt,
                    history = history,
                    userPrompt = finalPrompt,
                    maxCharsBudget = (prefs.llamaContextSize * 2).coerceIn(1024, 16000)
                )
                val header = buildString {
                    append("> **llama.cpp (${AppConstants.LLAMA_MODEL_NAME})**\n")
                    append("> `use_mmap = ${diag.useMmap}` • `n_ctx = ${diag.contextWindow}` • `threads = ${diag.threads}` • ABI: `${diag.primaryAbi}`\n")
                    append("> ${if (prefs.isArabic) diag.statusAr else diag.statusEn}\n\n")
                    if (!diag.modelFilePresent) {
                        append("**Prepared ChatML Prompt Preview:**\n```text\n${formatted.take(600)}\n```\n")
                    }
                }
                emit(OrchestratedChunk(deltaText = header, effectiveModelId = "llamacpp:qwen2.5-1.5b-q4km"))
            }
        }
    }
}
