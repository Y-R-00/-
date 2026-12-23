package com.example.ui.admin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.OnDeviceAiManager
import com.example.core.AppConstants
import com.example.core.AppStrings
import com.example.data.model.BannerSeverity
import com.example.data.model.CustomModelConfig
import com.example.data.model.ProviderType
import com.example.data.model.UserRole
import com.example.ui.AppViewModel
import com.example.ui.components.GlassSectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AccentPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun AdminGeneralTab(vm: AppViewModel, strings: AppStrings) {
    val context = LocalContext.current
    val settings by vm.platformSettings.collectAsStateWithLifecycle()
    var enableSignUps by remember(settings.enableSignUps) { mutableStateOf(settings.enableSignUps) }
    var defaultRole by remember(settings.defaultUserRole) { mutableStateOf(settings.defaultUserRole) }
    var enableApiKeys by remember(settings.enableApiKeys) { mutableStateOf(settings.enableApiKeys) }
    var community by remember(settings.communityIntegration) { mutableStateOf(settings.communityIntegration) }
    var bannerOn by remember(settings.bannerEnabled) { mutableStateOf(settings.bannerEnabled) }
    var bannerText by remember(settings.bannerText) { mutableStateOf(settings.bannerText) }
    var bannerSev by remember(settings.bannerSeverity) { mutableStateOf(settings.bannerSeverity) }
    var webhookUrl by remember(settings.webhookUrl) { mutableStateOf(settings.webhookUrl) }
    var generatedKey by remember { mutableStateOf<String?>(null) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.tabGeneral, style = MaterialTheme.typography.titleMedium)
                    PermissionSwitchRow("Enable Sign Ups", enableSignUps) { enableSignUps = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Default Role:", style = MaterialTheme.typography.bodyMedium)
                        FilterChip(defaultRole == UserRole.USER.name, { defaultRole = UserRole.USER.name }, { Text("USER") })
                        FilterChip(defaultRole == UserRole.PENDING.name, { defaultRole = UserRole.PENDING.name }, { Text("PENDING") })
                    }
                    PermissionSwitchRow("Enable User API Keys", enableApiKeys) { enableApiKeys = it }
                    PermissionSwitchRow("Community Integration", community) { community = it }
                    if (enableApiKeys) {
                        OutlinedButton(onClick = {
                            val key = vm.generateUserApiKey()
                            generatedKey = key
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("api_key", key))
                        }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generate & Copy API Key")
                        }
                        generatedKey?.let { Text("Key (shown once): $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary) }
                    }
                }
            }
        }
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Announcement Banners", style = MaterialTheme.typography.titleMedium)
                    PermissionSwitchRow("Show Banner", bannerOn) { bannerOn = it }
                    OutlinedTextField(bannerText, { bannerText = it }, label = { Text("Banner Text") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BannerSeverity.entries.forEach { s ->
                            FilterChip(bannerSev == s.name, { bannerSev = s.name }, { Text(s.name) })
                        }
                    }
                }
            }
        }
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Webhooks (Slack / Discord / Telegram)", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(webhookUrl, { webhookUrl = it }, label = { Text("Webhook HTTPS URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.testWebhook(webhookUrl) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test Ping")
                        }
                        Button(onClick = {
                            vm.saveSettings(
                                settings.copy(
                                    enableSignUps = enableSignUps,
                                    defaultUserRole = defaultRole,
                                    enableApiKeys = enableApiKeys,
                                    communityIntegration = community,
                                    bannerEnabled = bannerOn,
                                    bannerText = bannerText,
                                    bannerSeverity = bannerSev,
                                    webhookUrl = webhookUrl
                                )
                            )
                        }, modifier = Modifier.weight(1f)) { Text(strings.save) }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminModelsConnectionsTab(vm: AppViewModel, strings: AppStrings) {
    val scope = rememberCoroutineScope()
    val settings by vm.platformSettings.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val customModels by vm.customModels.collectAsStateWithLifecycle()
    val ollamaModels by vm.ollamaModels.collectAsStateWithLifecycle()

    var ollamaCsv by remember(settings.ollamaUrls, prefs.ollamaUrlsCsv) {
        mutableStateOf(settings.ollamaUrls.ifEmpty { listOf(prefs.ollamaUrlsCsv) }.joinToString(", "))
    }
    var loadBal by remember(settings.ollamaLoadBalance) { mutableStateOf(settings.ollamaLoadBalance) }
    var pullModelName by remember { mutableStateOf("qwen2.5:1.5b") }
    var openAiBase by remember(prefs.openAiBaseUrl) { mutableStateOf(prefs.openAiBaseUrl) }
    var openAiKey by remember(prefs.openAiApiKey) { mutableStateOf(prefs.openAiApiKey) }
    var openAiLabel by remember(prefs.openAiProviderLabel) { mutableStateOf(prefs.openAiProviderLabel) }
    var openAiModel by remember(prefs.openAiModelName) { mutableStateOf(prefs.openAiModelName) }

    var newModelName by remember { mutableStateOf("") }
    var newModelBase by remember { mutableStateOf("") }
    var newModelPrompt by remember { mutableStateOf("") }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ollama Cluster & Load Balancing", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(ollamaCsv, { ollamaCsv = it }, label = { Text("Server URLs (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                    PermissionSwitchRow("Round-Robin Load Balancing", loadBal) { loadBal = it }
                    val urlList = ollamaCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.discoverOllamaModels(urlList, loadBal) }, modifier = Modifier.weight(1f)) { Text("Discover") }
                        Button(onClick = { vm.saveSettings(settings.copy(ollamaUrls = urlList, ollamaLoadBalance = loadBal)) }, modifier = Modifier.weight(1f)) { Text(strings.save) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(pullModelName, { pullModelName = it }, label = { Text("Pull Model") }, singleLine = true, modifier = Modifier.weight(1f))
                        Button(onClick = { urlList.firstOrNull()?.let { vm.pullOllamaModel(it, pullModelName) } }) { Text("Pull") }
                    }
                    ollamaModels.forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(m, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { urlList.firstOrNull()?.let { vm.deleteOllamaModel(it, m) } }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete model", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("OpenAI-Compatible APIs (OpenRouter / Groq / vLLM / LiteLLM)", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(openAiLabel, { openAiLabel = it }, label = { Text("Provider Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(openAiBase, { openAiBase = it }, label = { Text("Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(openAiKey, { openAiKey = it }, label = { Text("API Key (stored locally)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(openAiModel, { openAiModel = it }, label = { Text("Default Model ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                vm.externalClient.testOpenAiEndpoint(openAiBase, openAiKey)
                                    .onSuccess { vm.showToast("Connected! Found $it models.") }
                                    .onFailure { vm.showToast("Error: ${it.message}") }
                            }
                        }, modifier = Modifier.weight(1f)) { Text("Test") }
                        Button(onClick = {
                            scope.launch {
                                vm.prefsManager.updateProviderConfig(ollamaCsv, openAiBase, openAiKey, openAiLabel, openAiModel)
                                vm.showToast("Provider credentials saved locally")
                            }
                        }, modifier = Modifier.weight(1f)) { Text(strings.save) }
                    }
                }
            }
        }
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Custom Models Registry (${customModels.size})", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(newModelName, { newModelName = it }, label = { Text("Display Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(newModelBase, { newModelBase = it }, label = { Text("Base Model ID (e.g. gemini-4-hydrogen)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(newModelPrompt, { newModelPrompt = it }, label = { Text("System Prompt") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        if (newModelName.isNotBlank() && newModelBase.isNotBlank()) {
                            vm.saveCustomModel(CustomModelConfig(displayName = newModelName, baseModelId = newModelBase, systemPrompt = newModelPrompt, providerType = ProviderType.GEMINI_CLOUD.name, visible = true))
                            newModelName = ""; newModelBase = ""; newModelPrompt = ""
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Add Custom Model") }
                    customModels.forEach { cm ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cm.displayName, style = MaterialTheme.typography.labelLarge)
                                Text(cm.baseModelId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { vm.deleteCustomModel(cm.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminRagTab(vm: AppViewModel, strings: AppStrings) {
    val settings by vm.platformSettings.collectAsStateWithLifecycle()
    var embed by remember(settings.ragEmbeddingEngine) { mutableStateOf(settings.ragEmbeddingEngine) }
    var extract by remember(settings.ragExtractionEngine) { mutableStateOf(settings.ragExtractionEngine) }
    var chunkSize by remember(settings.ragChunkSize) { mutableStateOf(settings.ragChunkSize.toString()) }
    var overlap by remember(settings.ragChunkOverlap) { mutableStateOf(settings.ragChunkOverlap.toString()) }
    var hybrid by remember(settings.ragHybridSearch) { mutableStateOf(settings.ragHybridSearch) }
    var topK by remember(settings.ragTopK) { mutableStateOf(settings.ragTopK.toString()) }
    var minConf by remember(settings.ragMinConfidence) { mutableStateOf(settings.ragMinConfidence.toString()) }
    var rerank by remember(settings.ragRerankerEnabled) { mutableStateOf(settings.ragRerankerEnabled) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("RAG & Embeddings Settings", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("Local TF-IDF", "Ollama", "SentenceTransformers", "OpenAI").forEach { e ->
                            FilterChip(embed == e, { embed = e }, { Text(e) })
                        }
                    }
                    OutlinedTextField(extract, { extract = it }, label = { Text("Content Extraction (Native / OCR / Apache Tika)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(chunkSize, { chunkSize = it }, label = { Text("Chunk Size") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(overlap, { overlap = it }, label = { Text("Overlap") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(topK, { topK = it }, label = { Text("Top K") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(minConf, { minConf = it }, label = { Text("Min Confidence") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    PermissionSwitchRow("Hybrid Search (Keyword + Semantic)", hybrid) { hybrid = it }
                    PermissionSwitchRow("Enable Reranker", rerank) { rerank = it }
                    Button(onClick = {
                        vm.saveSettings(
                            settings.copy(
                                ragEmbeddingEngine = embed,
                                ragExtractionEngine = extract,
                                ragChunkSize = chunkSize.toLongOrNull() ?: 512L,
                                ragChunkOverlap = overlap.toLongOrNull() ?: 64L,
                                ragHybridSearch = hybrid,
                                ragTopK = topK.toLongOrNull() ?: 4L,
                                ragMinConfidence = minConf.toDoubleOrNull() ?: 0.08,
                                ragRerankerEnabled = rerank
                            )
                        )
                    }, modifier = Modifier.fillMaxWidth()) { Text(strings.save) }
                }
            }
        }
    }
}

@Composable
fun AdminWebSearchTab(vm: AppViewModel, strings: AppStrings) {
    val scope = rememberCoroutineScope()
    val settings by vm.platformSettings.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var enabled by remember(settings.webSearchEnabled) { mutableStateOf(settings.webSearchEnabled) }
    var engine by remember(settings.webSearchEngine) { mutableStateOf(settings.webSearchEngine) }
    var endpoint by remember(settings.webSearchEndpoint) { mutableStateOf(settings.webSearchEndpoint) }
    var apiKey by remember(prefs.webSearchApiKey) { mutableStateOf(prefs.webSearchApiKey) }
    var count by remember(settings.webSearchResultCount) { mutableStateOf(settings.webSearchResultCount.toString()) }
    var fetchContent by remember(settings.webSearchFetchContent) { mutableStateOf(settings.webSearchFetchContent) }
    var skipSsl by remember(settings.webSearchSkipSsl) { mutableStateOf(settings.webSearchSkipSsl) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Live Web Search", style = MaterialTheme.typography.titleMedium)
                    PermissionSwitchRow("Enable Web Search", enabled) { enabled = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("DuckDuckGo", "SearXNG", "Brave Search", "Google PSE", "Tavily").forEach { eng ->
                            FilterChip(engine == eng, { engine = eng }, { Text(eng) })
                        }
                    }
                    OutlinedTextField(endpoint, { endpoint = it }, label = { Text("Custom Endpoint (SearXNG / PSE)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(apiKey, { apiKey = it }, label = { Text("API Key (local only)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(count, { count = it }, label = { Text("Result Count") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    PermissionSwitchRow("Fetch Full Page Content", fetchContent) { fetchContent = it }
                    PermissionSwitchRow("Allow Internal Network Skip SSL", skipSsl) { skipSsl = it }
                    Button(onClick = {
                        scope.launch { vm.prefsManager.setWebSearchApiKey(apiKey) }
                        vm.saveSettings(
                            settings.copy(
                                webSearchEnabled = enabled,
                                webSearchEngine = engine,
                                webSearchEndpoint = endpoint,
                                webSearchResultCount = count.toLongOrNull() ?: 5L,
                                webSearchFetchContent = fetchContent,
                                webSearchSkipSsl = skipSsl
                            )
                        )
                    }, modifier = Modifier.fillMaxWidth()) { Text(strings.save) }
                }
            }
        }
    }
}

@Composable
fun AdminMediaTab(vm: AppViewModel, strings: AppStrings) {
    val settings by vm.platformSettings.collectAsStateWithLifecycle()
    var imgEngine by remember(settings.imageGenEngine) { mutableStateOf(settings.imageGenEngine) }
    var imgUrl by remember(settings.imageGenEndpoint) { mutableStateOf(settings.imageGenEndpoint) }
    var imgRes by remember(settings.imageGenResolution) { mutableStateOf(settings.imageGenResolution) }
    var imgSteps by remember(settings.imageGenSteps) { mutableStateOf(settings.imageGenSteps.toString()) }
    var stt by remember(settings.sttEngine) { mutableStateOf(settings.sttEngine) }
    var tts by remember(settings.ttsEngine) { mutableStateOf(settings.ttsEngine) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Images, STT & TTS", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("Automatic1111", "ComfyUI", "OpenAI DALL-E").forEach { e -> FilterChip(imgEngine == e, { imgEngine = e }, { Text(e) }) }
                    }
                    OutlinedTextField(imgUrl, { imgUrl = it }, label = { Text("Image Engine Endpoint") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(imgRes, { imgRes = it }, label = { Text("Resolution") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(imgSteps, { imgSteps = it }, label = { Text("Steps") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Text("Speech-to-Text (STT)", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("Android SpeechRecognizer", "Whisper Local", "OpenAI", "Deepgram").forEach { e -> FilterChip(stt == e, { stt = e }, { Text(e) }) }
                    }
                    Text("Text-to-Speech (TTS)", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("Android TTS", "OpenAI TTS", "ElevenLabs", "Azure").forEach { e -> FilterChip(tts == e, { tts = e }, { Text(e) }) }
                    }
                    Button(onClick = {
                        vm.saveSettings(settings.copy(imageGenEngine = imgEngine, imageGenEndpoint = imgUrl, imageGenResolution = imgRes, imageGenSteps = imgSteps.toLongOrNull() ?: 28L, sttEngine = stt, ttsEngine = tts))
                    }, modifier = Modifier.fillMaxWidth()) { Text(strings.save) }
                }
            }
        }
    }
}

@Composable
fun AdminDatabaseTab(vm: AppViewModel, strings: AppStrings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val json = vm.buildExportJson()
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                vm.showToast("Full JSON backup exported")
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val txt = context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }.orEmpty()
                if (txt.isNotBlank()) vm.importBackupJson(txt)
            }
        }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Database Backup & JSON Export/Import", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { exportLauncher.launch("glock_yousivar_full_backup.json") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Export Config & All Chats (JSON)")
                    }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json")) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Upload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Import Backup (JSON)")
                    }
                }
            }
        }
    }
}

@Composable
fun AdminBrandingTab(vm: AppViewModel, strings: AppStrings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val ggufPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            var name = AppConstants.LLAMA_MODEL_NAME
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && i >= 0) name = c.getString(i) ?: name
            }
            scope.launch { vm.prefsManager.updateLlamaConfig(true, uri.toString(), prefs.llamaContextSize, prefs.llamaThreads) }
            vm.showToast("Selected GGUF: $name")
        }
    }
    val llamaDiag = remember(prefs.llamaUseMmap, prefs.llamaModelPath, prefs.llamaContextSize, prefs.llamaThreads) {
        OnDeviceAiManager.inspectLlamaCpp(context, prefs.llamaUseMmap, prefs.llamaModelPath, prefs.llamaContextSize, prefs.llamaThreads)
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Visual Identity & Language", style = MaterialTheme.typography.titleMedium)
                    PermissionSwitchRow(strings.darkModeLabel, prefs.darkMode) { enabled ->
                        scope.launch { vm.prefsManager.setDarkMode(enabled) }
                    }
                    PermissionSwitchRow(strings.languageLabel, prefs.isArabic) { ar ->
                        scope.launch { vm.prefsManager.setArabic(ar) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        AccentPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = prefs.accentPreset == preset,
                                onClick = { scope.launch { vm.prefsManager.setAccent(preset) } },
                                label = { Text(if (strings.isArabic) preset.labelAr else preset.labelEn) }
                            )
                        }
                    }
                }
            }
        }
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("llama.cpp (${AppConstants.LLAMA_MODEL_NAME})", style = MaterialTheme.typography.titleMedium)
                    StatusPill("use_mmap = ${prefs.llamaUseMmap}", MaterialTheme.colorScheme.tertiary)
                    PermissionSwitchRow("Enable use_mmap (Memory Mapping)", prefs.llamaUseMmap) { mm ->
                        scope.launch { vm.prefsManager.updateLlamaConfig(mm, prefs.llamaModelPath, prefs.llamaContextSize, prefs.llamaThreads) }
                    }
                    Text(if (strings.isArabic) llamaDiag.statusAr else llamaDiag.statusEn, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { ggufPicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Select .gguf Model File (SAF)")
                    }
                }
            }
        }
    }
}
