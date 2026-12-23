package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiOrchestrator
import com.example.ai.ChatTurn
import com.example.ai.ExternalProvidersClient
import com.example.ai.RagEngine
import com.example.ai.RagSearchResult
import com.example.ai.VoiceManager
import com.example.ai.WebSearchAndWebhookClient
import com.example.core.AppConstants
import com.example.core.LocalAppPrefs
import com.example.core.PreferencesManager
import com.example.data.local.AppLogEntity
import com.example.data.local.LocalRagDatabase
import com.example.data.local.RagDocumentEntity
import com.example.data.model.ChatMessage
import com.example.data.model.ChatSession
import com.example.data.model.CustomModelConfig
import com.example.data.model.DefaultModels
import com.example.data.model.EvaluationEntry
import com.example.data.model.KnowledgeBaseMeta
import com.example.data.model.LeaderboardStat
import com.example.data.model.ModelDescriptor
import com.example.data.model.PlatformSettings
import com.example.data.model.PromptTemplate
import com.example.data.model.ProviderType
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.model.WorkGroup
import com.example.data.repository.FirestoreRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.security.MessageDigest
import java.util.UUID

sealed interface StreamState {
    data object Idle : StreamState
    data object Loading : StreamState
    data class Streaming(val text: String, val citations: String?, val notes: List<String>) : StreamState
    data class Error(val message: String) : StreamState
}

data class ArenaState(
    val running: Boolean = false,
    val modelAId: String = AppConstants.GEMINI_PRIMARY_MODEL,
    val modelBId: String = AppConstants.GEMINI_FALLBACK_MODEL,
    val responseA: String = "",
    val responseB: String = "",
    val prompt: String = "",
    val voted: Boolean = false,
    val error: String? = null
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AppViewModel(
    private val context: Context,
    private val currentUserId: String,
    val prefsManager: PreferencesManager,
    private val repo: FirestoreRepository = FirestoreRepository(context),
    private val orchestrator: AiOrchestrator = AiOrchestrator(context),
    private val ragDb: LocalRagDatabase = LocalRagDatabase.getInstance(context),
    val externalClient: ExternalProvidersClient = ExternalProvidersClient(),
    val webClient: WebSearchAndWebhookClient = WebSearchAndWebhookClient(),
    val voiceManager: VoiceManager = VoiceManager(context)
) : ViewModel() {

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _currentChatId = MutableStateFlow<String?>(null)
    val currentChatId: StateFlow<String?> = _currentChatId.asStateFlow()

    private val _streamState = MutableStateFlow<StreamState>(StreamState.Idle)
    val streamState: StateFlow<StreamState> = _streamState.asStateFlow()

    private val _ragTestResults = MutableStateFlow<List<RagSearchResult>>(emptyList())
    val ragTestResults: StateFlow<List<RagSearchResult>> = _ragTestResults.asStateFlow()

    private val _ollamaModels = MutableStateFlow<List<String>>(emptyList())
    val ollamaModels: StateFlow<List<String>> = _ollamaModels.asStateFlow()

    private val _arenaState = MutableStateFlow(ArenaState())
    val arenaState: StateFlow<ArenaState> = _arenaState.asStateFlow()

    private val _bannerDismissed = MutableStateFlow(false)
    val bannerDismissed: StateFlow<Boolean> = _bannerDismissed.asStateFlow()

    private val _activeKbId = MutableStateFlow<String?>(null)
    val activeKbId: StateFlow<String?> = _activeKbId.asStateFlow()

    private var activeStreamJob: Job? = null

    val prefs: StateFlow<LocalAppPrefs> = prefsManager.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LocalAppPrefs())

    private fun <T> safeCatchFlow(tag: String, fallback: T): suspend kotlinx.coroutines.flow.FlowCollector<T>.(Throwable) -> Unit =
        { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.e(tag, "Stream error: ${fsErr?.message ?: error.message}", error)
            emit(fallback)
        }

    val userProfile: StateFlow<UserProfile?> = repo.observeCurrentUserProfile(currentUserId)
        .catch(safeCatchFlow("UserProfile", null))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val platformSettings: StateFlow<PlatformSettings> = repo.observePlatformSettings(currentUserId)
        .catch(safeCatchFlow("PlatformSettings", PlatformSettings()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PlatformSettings())

    val chats: StateFlow<List<ChatSession>> = repo.observeChats(currentUserId)
        .catch(safeCatchFlow("Chats", emptyList()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val messages: StateFlow<List<ChatMessage>> = _currentChatId
        .flatMapLatest { chatId ->
            if (chatId.isNullOrBlank()) flowOf(emptyList())
            else repo.observeMessages(currentUserId, chatId)
                .catch(safeCatchFlow("Messages", emptyList()))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val prompts: StateFlow<List<PromptTemplate>> = repo.observePrompts(currentUserId)
        .catch(safeCatchFlow("Prompts", emptyList()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val knowledgeBases: StateFlow<List<KnowledgeBaseMeta>> = repo.observeKnowledgeBases(currentUserId)
        .catch(safeCatchFlow("KnowledgeBases", emptyList()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeKbDocs: StateFlow<List<RagDocumentEntity>> = _activeKbId
        .flatMapLatest { kbId ->
            if (kbId.isNullOrBlank()) flowOf(emptyList())
            else ragDb.ragDao().observeDocuments(kbId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val groups: StateFlow<List<WorkGroup>> = repo.observeGroups(currentUserId)
        .catch(safeCatchFlow("Groups", emptyList()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val customModels: StateFlow<List<CustomModelConfig>> = repo.observeCustomModels(currentUserId)
        .catch(safeCatchFlow("CustomModels", emptyList()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val leaderboard: StateFlow<List<LeaderboardStat>> = repo.observeLeaderboard(currentUserId)
        .catch(safeCatchFlow("Leaderboard", emptyList()))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allUsers: StateFlow<List<UserProfile>> = userProfile
        .flatMapLatest { prof ->
            if (prof?.parsedRole() == UserRole.ADMIN) {
                repo.observeAllUsers(currentUserId).catch(safeCatchFlow("AllUsers", emptyList()))
            } else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val evaluations: StateFlow<List<EvaluationEntry>> = userProfile
        .flatMapLatest { prof ->
            val isAdmin = prof?.parsedRole() == UserRole.ADMIN
            repo.observeEvaluations(currentUserId, isAdmin).catch(safeCatchFlow("Evaluations", emptyList()))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val appLogs: StateFlow<List<AppLogEntity>> = ragDb.ragDao().observeLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    init {
        refreshUserProfile()
    }

    fun refreshUserProfile() {
        viewModelScope.launch {
            repo.ensureCurrentUserProfile().onFailure { e ->
                log("ERROR", "Auth", "Profile sync failed: ${e.message}")
            }
        }
    }

    fun clearToast() { _toastMessage.value = null }
    fun showToast(msg: String) { _toastMessage.value = msg }
    fun dismissBanner() { _bannerDismissed.value = true }

    fun log(level: String, tag: String, message: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                ragDb.ragDao().insertLog(
                    AppLogEntity(level = level, tag = tag, message = message.take(500), timestampMs = System.currentTimeMillis())
                )
            }
        }
    }

    fun availableModels(): List<ModelDescriptor> {
        val isAdmin = userProfile.value?.parsedRole() == UserRole.ADMIN
        val hidden = platformSettings.value.hiddenModels.toSet()
        val customs = customModels.value.map { c ->
            ModelDescriptor(
                id = c.id.ifBlank { c.baseModelId },
                displayName = c.displayName,
                descriptionEn = c.description,
                descriptionAr = c.description,
                providerType = runCatching { ProviderType.valueOf(c.providerType) }.getOrDefault(ProviderType.OPENAI_COMPAT),
                badge = "CUSTOM",
                visible = c.visible,
                systemPrompt = c.systemPrompt,
                temperature = c.temperature,
                maxTokens = c.maxTokens.toInt(),
                endpointUrl = c.endpointUrl
            )
        }
        val ollamaDiscovered = _ollamaModels.value.map { name ->
            ModelDescriptor(
                id = "ollama:$name",
                displayName = "Ollama: $name",
                descriptionEn = "Live discovered local Ollama model.",
                descriptionAr = "نموذج Ollama محلي مكتشف مباشرة.",
                providerType = ProviderType.OLLAMA,
                badge = "OLLAMA"
            )
        }
        return (DefaultModels.builtIn + ollamaDiscovered + customs)
            .filter { isAdmin || (it.visible && it.id !in hidden) }
    }

    // --- Chat Operations ---

    fun selectChat(chatId: String?) {
        _currentChatId.value = chatId
        _streamState.value = StreamState.Idle
    }

    fun startNewChat() {
        activeStreamJob?.cancel()
        _currentChatId.value = null
        _streamState.value = StreamState.Idle
    }

    fun stopGeneration() {
        activeStreamJob?.cancel()
        _streamState.value = StreamState.Idle
    }

    fun sendMessage(rawPrompt: String, attachedBitmap: Bitmap? = null) {
        val clean = rawPrompt.trim()
        if (clean.isEmpty() && attachedBitmap == null) return
        val promptToSend = if (clean.isEmpty()) "Analyze this attached image." else clean
        val activePrefs = prefs.value
        val activeSettings = platformSettings.value

        activeStreamJob?.cancel()
        activeStreamJob = viewModelScope.launch {
            val startMs = System.currentTimeMillis()
            _streamState.value = StreamState.Loading

            val chatId = _currentChatId.value ?: run {
                val created = repo.createChat(
                    title = promptToSend.take(48),
                    modelId = activePrefs.activeModelId
                ).getOrElse { e ->
                    _streamState.value = StreamState.Error(e.localizedMessage ?: "Failed to create chat session.")
                    return@launch
                }
                _currentChatId.value = created
                created
            }

            val historySnapshot = messages.value.map { ChatTurn(it.role, it.content) }
            repo.addMessage(
                chatId = chatId,
                role = "user",
                content = promptToSend,
                modelId = activePrefs.activeModelId,
                hasImage = attachedBitmap != null
            )

            val accumulated = StringBuilder()
            var latestCitations: String? = null
            var latestNotes: List<String> = emptyList()
            var usedModel = activePrefs.activeModelId

            try {
                orchestrator.sendStreaming(
                    requestedModelId = activePrefs.activeModelId,
                    history = historySnapshot,
                    rawPrompt = promptToSend,
                    attachedBitmap = attachedBitmap,
                    ragEnabled = activePrefs.ragEnabled,
                    webSearchEnabled = activePrefs.webSearchEnabled,
                    settings = activeSettings,
                    prefs = activePrefs,
                    customModels = customModels.value
                ).collect { chunk ->
                    if (chunk.citations != null) latestCitations = chunk.citations
                    if (chunk.pipelineNotes.isNotEmpty()) latestNotes = chunk.pipelineNotes
                    if (chunk.effectiveModelId.isNotBlank()) usedModel = chunk.effectiveModelId
                    if (chunk.deltaText.isNotEmpty()) {
                        accumulated.append(chunk.deltaText)
                        _streamState.value = StreamState.Streaming(accumulated.toString(), latestCitations, latestNotes)
                    }
                }
                val finalContent = accumulated.toString().trim()
                if (finalContent.isNotEmpty()) {
                    val elapsed = System.currentTimeMillis() - startMs
                    repo.addMessage(
                        chatId = chatId,
                        role = "assistant",
                        content = finalContent,
                        modelId = usedModel,
                        citationsText = latestCitations,
                        latencyMs = elapsed
                    )
                    log("INFO", "Chat", "Reply via $usedModel in ${elapsed}ms (${finalContent.length} chars)")
                } else {
                    _streamState.value = StreamState.Error("Model returned an empty response.")
                    return@launch
                }
                _streamState.value = StreamState.Idle
            } catch (e: CancellationException) {
                _streamState.value = StreamState.Idle
                throw e
            } catch (e: Exception) {
                Log.e("AppViewModel", "Inference failed", e)
                log("ERROR", "Inference", "${e.message}")
                _streamState.value = StreamState.Error(e.localizedMessage ?: "Generation failed.")
            }
        }
    }

    fun togglePinChat(chat: ChatSession) {
        viewModelScope.launch { repo.updateChatMeta(chat.id, pinned = !chat.pinned) }
    }

    fun toggleArchiveChat(chat: ChatSession) {
        viewModelScope.launch { repo.updateChatMeta(chat.id, archived = !chat.archived) }
    }

    fun renameChat(chat: ChatSession, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch { repo.updateChatMeta(chat.id, title = newTitle) }
    }

    fun deleteChat(chatId: String) {
        viewModelScope.launch {
            repo.deleteChat(chatId)
            if (_currentChatId.value == chatId) _currentChatId.value = null
        }
    }

    fun rateMessage(msg: ChatMessage, rating: Long, tags: List<String> = emptyList(), comment: String = "") {
        val cid = _currentChatId.value ?: return
        viewModelScope.launch {
            repo.rateMessage(cid, msg.id, rating)
            val modelLabel = availableModels().firstOrNull { it.id == msg.modelId }?.displayName ?: msg.modelId
            repo.submitEvaluation(msg.modelId, modelLabel, rating, tags, comment)
            showToast(if (prefs.value.isArabic) "تم حفظ التقييم" else "Feedback saved")
        }
    }

    // --- Prompts ---

    fun addPrompt(title: String, shortcut: String, body: String, category: String) {
        viewModelScope.launch {
            repo.savePrompt(title, shortcut, body, category, false)
                .onSuccess { showToast(if (prefs.value.isArabic) "تم حفظ المطالبة" else "Prompt saved") }
                .onFailure { showToast(it.localizedMessage ?: "Error") }
        }
    }

    fun deletePrompt(promptId: String) {
        viewModelScope.launch { repo.deletePrompt(promptId) }
    }

    // --- RAG & Knowledge Base ---

    fun selectKb(kbId: String?) { _activeKbId.value = kbId }

    fun createKb(name: String, description: String) {
        val s = platformSettings.value
        viewModelScope.launch {
            repo.createKnowledgeBase(name, description, s.ragEmbeddingEngine, s.ragChunkSize, s.ragChunkOverlap)
                .onSuccess { id ->
                    _activeKbId.value = id
                    showToast(if (prefs.value.isArabic) "تم إنشاء قاعدة المعرفة" else "Knowledge base created")
                }
                .onFailure { showToast(it.localizedMessage ?: "Error") }
        }
    }

    fun deleteKb(kbId: String) {
        viewModelScope.launch {
            ragDb.ragDao().deleteChunksForKb(kbId)
            ragDb.ragDao().deleteDocumentsForKb(kbId)
            repo.deleteKnowledgeBase(kbId)
            if (_activeKbId.value == kbId) _activeKbId.value = null
        }
    }

    fun importDocumentUri(kb: KnowledgeBaseMeta, uri: Uri, displayName: String, mimeType: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val rawText = context.contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = input.readBytes().take(500_000).toByteArray()
                    val decoded = if (mimeType.contains("pdf", true)) {
                        // Extract readable ASCII/UTF-8 text strings from PDF stream safely
                        String(bytes, Charsets.ISO_8859_1)
                            .replace(Regex("[^\\x20-\\x7E\\n\\r\\t\\u0600-\\u06FF]+"), " ")
                            .replace(Regex("\\s{2,}"), " ")
                            .take(120_000)
                    } else {
                        BufferedReader(InputStreamReader(bytes.inputStream(), Charsets.UTF_8)).readText()
                    }
                    decoded
                }.orEmpty()

                if (rawText.isBlank()) {
                    showToast("Empty or unreadable document.")
                    return@launch
                }
                val count = RagEngine.ingestDocument(
                    dao = ragDb.ragDao(),
                    kbId = kb.id,
                    fileName = displayName,
                    mimeType = mimeType,
                    rawText = rawText,
                    chunkSize = kb.chunkSize.toInt(),
                    chunkOverlap = kb.chunkOverlap.toInt()
                )
                val allChunks = ragDb.ragDao().getChunksForKb(kb.id)
                val allDocs = allChunks.map { it.documentName }.distinct().size
                repo.updateKnowledgeBaseCounts(kb.id, allDocs.toLong(), allChunks.size.toLong())
                log("INFO", "RAG", "Indexed $displayName -> $count chunks")
                showToast("Indexed $displayName ($count chunks)")
            } catch (e: Exception) {
                log("ERROR", "RAG", "Import failed: ${e.message}")
                showToast("Import failed: ${e.localizedMessage}")
            }
        }
    }

    fun runRagSearchTest(query: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val s = platformSettings.value
            val kbId = _activeKbId.value
            val chunks = if (kbId != null) ragDb.ragDao().getChunksForKb(kbId) else ragDb.ragDao().getAllChunks()
            _ragTestResults.value = RagEngine.rankChunks(
                query = query,
                chunks = chunks,
                hybridSearch = s.ragHybridSearch,
                rerankerEnabled = s.ragRerankerEnabled,
                topK = s.ragTopK.toInt(),
                minConfidence = s.ragMinConfidence
            )
        }
    }

    fun rebuildRagIndex(kbId: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val target = kbId ?: _activeKbId.value
            if (target != null) {
                ragDb.ragDao().deleteChunksForKb(target)
                ragDb.ragDao().deleteDocumentsForKb(target)
                repo.updateKnowledgeBaseCounts(target, 0L, 0L)
                showToast(if (prefs.value.isArabic) "تم مسح الفهرس لإعادة البناء" else "Index cleared for rebuild")
            }
        }
    }

    // --- Arena Comparison ---

    fun runArenaBattle(prompt: String, modelA: String, modelB: String) {
        if (prompt.isBlank()) return
        _arenaState.value = ArenaState(running = true, modelAId = modelA, modelBId = modelB, prompt = prompt)
        val activeSettings = platformSettings.value
        val activePrefs = prefs.value
        val customList = customModels.value

        val jobA = viewModelScope.launch {
            val sb = StringBuilder()
            runCatching {
                orchestrator.sendStreaming(modelA, emptyList(), prompt, null, false, false, activeSettings, activePrefs, customList)
                    .collect { if (it.deltaText.isNotEmpty()) { sb.append(it.deltaText); _arenaState.value = _arenaState.value.copy(responseA = sb.toString()) } }
            }.onFailure { _arenaState.value = _arenaState.value.copy(responseA = "Error: ${it.localizedMessage}") }
        }
        val jobB = viewModelScope.launch {
            val sb = StringBuilder()
            runCatching {
                orchestrator.sendStreaming(modelB, emptyList(), prompt, null, false, false, activeSettings, activePrefs, customList)
                    .collect { if (it.deltaText.isNotEmpty()) { sb.append(it.deltaText); _arenaState.value = _arenaState.value.copy(responseB = sb.toString()) } }
            }.onFailure { _arenaState.value = _arenaState.value.copy(responseB = "Error: ${it.localizedMessage}") }
        }
        viewModelScope.launch {
            jobA.join()
            jobB.join()
            _arenaState.value = _arenaState.value.copy(running = false)
        }
    }

    fun voteArenaWinner(winnerId: String) {
        val state = _arenaState.value
        if (state.voted) return
        val winnerName = availableModels().firstOrNull { it.id == winnerId }?.displayName ?: winnerId
        val loserId = if (winnerId == state.modelAId) state.modelBId else state.modelAId
        val loserName = availableModels().firstOrNull { it.id == loserId }?.displayName ?: loserId
        viewModelScope.launch {
            repo.submitEvaluation(winnerId, winnerName, 1L, listOf("arena"), "Arena winner", loserId, winnerId)
            repo.submitEvaluation(loserId, loserName, 0L, listOf("arena"), "Arena runner-up", winnerId, winnerId)
            _arenaState.value = state.copy(voted = true)
            showToast(if (prefs.value.isArabic) "تم تسجيل الفائز في المتصدرين" else "Arena vote recorded!")
        }
    }

    // --- Admin Actions ---

    fun updateUserRole(targetUid: String, displayName: String, role: UserRole, groupIds: List<String>) {
        viewModelScope.launch {
            repo.adminUpdateUser(targetUid, displayName, role, groupIds)
                .onSuccess { showToast("User updated") }
                .onFailure { showToast(it.localizedMessage ?: "Failed") }
        }
    }

    fun deleteUser(targetUid: String) {
        viewModelScope.launch {
            repo.adminDeleteUser(targetUid)
                .onSuccess { showToast("User deleted") }
                .onFailure { showToast(it.localizedMessage ?: "Failed") }
        }
    }

    fun saveGroup(group: WorkGroup) {
        viewModelScope.launch {
            repo.saveGroup(group)
                .onSuccess { showToast("Group saved") }
                .onFailure { showToast(it.localizedMessage ?: "Failed") }
        }
    }

    fun deleteGroup(groupId: String) {
        viewModelScope.launch { repo.deleteGroup(groupId) }
    }

    fun saveSettings(settings: PlatformSettings) {
        viewModelScope.launch {
            repo.savePlatformSettings(settings)
                .onSuccess {
                    _bannerDismissed.value = false
                    showToast(if (prefs.value.isArabic) "تم حفظ إعدادات النظام" else "Platform settings saved")
                }
                .onFailure { showToast(it.localizedMessage ?: "Failed") }
        }
    }

    fun saveCustomModel(model: CustomModelConfig) {
        viewModelScope.launch {
            repo.saveCustomModel(model)
                .onSuccess { showToast("Model saved") }
                .onFailure { showToast(it.localizedMessage ?: "Failed") }
        }
    }

    fun deleteCustomModel(modelId: String) {
        viewModelScope.launch { repo.deleteCustomModel(modelId) }
    }

    fun discoverOllamaModels(urls: List<String>, loadBalance: Boolean) {
        viewModelScope.launch {
            externalClient.listOllamaModels(urls, loadBalance)
                .onSuccess {
                    _ollamaModels.value = it
                    showToast("Found ${it.size} Ollama models")
                }
                .onFailure { showToast("Ollama error: ${it.message}") }
        }
    }

    fun pullOllamaModel(baseUrl: String, name: String) {
        viewModelScope.launch {
            showToast("Pulling $name…")
            externalClient.pullOllamaModel(baseUrl, name)
                .onSuccess { showToast(it); discoverOllamaModels(listOf(baseUrl), false) }
                .onFailure { showToast("Pull failed: ${it.message}") }
        }
    }

    fun deleteOllamaModel(baseUrl: String, name: String) {
        viewModelScope.launch {
            externalClient.deleteOllamaModel(baseUrl, name)
                .onSuccess { showToast(it); discoverOllamaModels(listOf(baseUrl), false) }
                .onFailure { showToast("Delete failed: ${it.message}") }
        }
    }

    fun testWebhook(url: String) {
        viewModelScope.launch {
            webClient.sendWebhook(url, "test_ping", "Test notification from Glock Yousivar Admin Panel.")
                .onSuccess { showToast(it) }
                .onFailure { showToast("Webhook failed: ${it.message}") }
        }
    }

    fun generateUserApiKey(): String {
        val raw = "gy_live_${UUID.randomUUID().toString().replace("-", "")}"
        val sha = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
            .joinToString("") { "%02x".format(it) }
        viewModelScope.launch {
            prefsManager.setApiKeyHash(sha)
            repo.saveUserApiKeyHash(sha)
            showToast("API key generated (hash saved)")
        }
        return raw
    }

    // --- Backup / Export JSON ---

    suspend fun buildExportJson(): String = withContext(Dispatchers.IO) {
        val root = JSONObject()
        val s = platformSettings.value
        root.put("platform", AppConstants.BRAND_ASCII)
        root.put("exportedAtMs", System.currentTimeMillis())
        root.put("settings", JSONObject().apply {
            put("enableSignUps", s.enableSignUps)
            put("defaultUserRole", s.defaultUserRole)
            put("bannerText", s.bannerText)
            put("ragEmbeddingEngine", s.ragEmbeddingEngine)
            put("ragChunkSize", s.ragChunkSize)
            put("ragChunkOverlap", s.ragChunkOverlap)
            put("webSearchEngine", s.webSearchEngine)
            put("ollamaUrls", JSONArray(s.ollamaUrls))
        })
        val chatsArr = JSONArray()
        for (c in chats.value) {
            val msgs = repo.fetchAllMessagesForExport(c.id)
            chatsArr.put(JSONObject().apply {
                put("title", c.title)
                put("modelId", c.modelId)
                put("pinned", c.pinned)
                put("archived", c.archived)
                put("messages", JSONArray().apply {
                    msgs.forEach { m ->
                        put(JSONObject().apply {
                            put("role", m.role)
                            put("content", m.content)
                            put("modelId", m.modelId)
                        })
                    }
                })
            })
        }
        root.put("chats", chatsArr)
        root.toString(2)
    }

    fun importBackupJson(jsonText: String) {
        viewModelScope.launch {
            try {
                val root = JSONObject(jsonText)
                val chatsArr = root.optJSONArray("chats") ?: JSONArray()
                var imported = 0
                for (i in 0 until chatsArr.length()) {
                    val obj = chatsArr.optJSONObject(i) ?: continue
                    val title = obj.optString("title", "Imported Chat")
                    val modelId = obj.optString("modelId", AppConstants.GEMINI_PRIMARY_MODEL)
                    val cid = repo.createChat(title, modelId).getOrNull() ?: continue
                    val msgs = obj.optJSONArray("messages") ?: JSONArray()
                    for (j in 0 until msgs.length()) {
                        val m = msgs.optJSONObject(j) ?: continue
                        repo.addMessage(cid, m.optString("role", "user"), m.optString("content"), m.optString("modelId", modelId))
                    }
                    imported++
                }
                showToast("Imported $imported chat(s) successfully")
            } catch (e: Exception) {
                showToast("Invalid JSON: ${e.message}")
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.release()
    }
}
