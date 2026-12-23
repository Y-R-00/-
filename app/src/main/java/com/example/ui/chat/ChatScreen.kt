package com.example.ui.chat

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppConstants
import com.example.core.AppStrings
import com.example.data.model.ChatMessage
import com.example.data.model.ChatSession
import com.example.data.model.DefaultPrompts
import com.example.ui.AppViewModel
import com.example.ui.StreamState
import com.example.ui.components.OfficialBrandAvatar
import com.example.ui.components.RichMarkdownContent
import com.example.ui.components.StatusPill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    vm: AppViewModel,
    strings: AppStrings,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val chats by vm.chats.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val currentChatId by vm.currentChatId.collectAsStateWithLifecycle()
    val streamState by vm.streamState.collectAsStateWithLifecycle()
    val prompts by vm.prompts.collectAsStateWithLifecycle()
    val models = remember(vm.availableModels()) { vm.availableModels() }

    var composerText by remember { mutableStateOf("") }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showPromptsSheet by remember { mutableStateOf(false) }
    var showAddPromptDialog by remember { mutableStateOf(false) }
    var historyQuery by remember { mutableStateOf("") }

    val listState = rememberLazyListState()

    val activeModel = models.firstOrNull { it.id == prefs.activeModelId } ?: models.first()

    // Photo Picker (zero broad storage permissions!)
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val bmp = BitmapFactory.decodeStream(stream)
                        // Downscale safely to stay well below 20MB inline limit
                        val maxDim = 1024
                        val ratio = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height, 1f)
                        val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).toInt().coerceAtLeast(1), (bmp.height * ratio).toInt().coerceAtLeast(1), true)
                        withContext(Dispatchers.Main) { attachedBitmap = scaled }
                    }
                }.onFailure {
                    vm.showToast("Unable to load image")
                }
            }
        }
    }

    // SAF File Attachment for quick prompt context injection
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val snippet = runCatching {
                    context.contentResolver.openInputStream(uri)?.use {
                        it.bufferedReader().readText().take(6000)
                    }.orEmpty()
                }.getOrDefault("")
                if (snippet.isNotBlank()) {
                    withContext(Dispatchers.Main) {
                        composerText = "$composerText\n\n[Attached File]\n$snippet".trim()
                    }
                }
            }
        }
    }

    // Speech-to-Text Launcher + Runtime RECORD_AUDIO Permission
    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            composerText = if (composerText.isBlank()) spoken else "$composerText $spoken"
        }
    }
    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (strings.isArabic) "ar-SA" else Locale.getDefault().toLanguageTag())
            }
            runCatching { speechLauncher.launch(intent) }
                .onFailure { vm.showToast("Speech recognizer unavailable on this device") }
        } else {
            vm.showToast("Microphone permission required for voice input")
        }
    }

    // Export / Import JSON Chats via SAF
    val exportChatsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val json = vm.buildExportJson()
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                vm.showToast("Backup exported")
            }
        }
    }
    val importChatsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val text = context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }.orEmpty()
                if (text.isNotBlank()) vm.importBackupJson(text)
            }
        }
    }

    LaunchedEffect(messages.size, streamState) {
        if (messages.isNotEmpty() || streamState is StreamState.Streaming) {
            listState.animateScrollToItem(index = (messages.size).coerceAtLeast(0))
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Chat Action Bar (Model Selector + History + New Chat)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                onClick = { showModelSheet = true },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier
                    .weight(1f)
                    .testTag("model_selector_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(label = activeModel.badge, accent = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = activeModel.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.Rounded.ExpandMore, contentDescription = strings.selectModel, modifier = Modifier.size(18.dp))
                }
            }

            IconButton(
                onClick = { showHistorySheet = true },
                modifier = Modifier.testTag("chat_history_button")
            ) {
                Icon(Icons.Rounded.History, contentDescription = strings.chatHistory)
            }

            IconButton(
                onClick = { vm.startNewChat() },
                modifier = Modifier.testTag("new_chat_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = strings.newChat)
            }
        }

        // Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (messages.isEmpty() && streamState is StreamState.Idle) {
                item {
                    WelcomeEmptyChat(
                        strings = strings,
                        onPickPrompt = { composerText = it }
                    )
                }
            }

            items(messages, key = { it.id }) { msg ->
                ChatMessageBubble(
                    message = msg,
                    strings = strings,
                    onSpeak = { vm.voiceManager.speak(msg.content, strings.isArabic) },
                    onThumbUp = { vm.rateMessage(msg, 1L, listOf("helpful")) },
                    onThumbDown = { vm.rateMessage(msg, -1L, listOf("needs_work")) }
                )
            }

            when (val s = streamState) {
                StreamState.Loading -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    if (strings.isArabic) "جاري التفكير وتوليد الإجابة..." else "Thinking & streaming...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                is StreamState.Streaming -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                if (s.notes.isNotEmpty()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                                        s.notes.forEach { n -> StatusPill(n, MaterialTheme.colorScheme.secondary) }
                                    }
                                }
                                RichMarkdownContent(
                                    markdown = s.text,
                                    copyLabel = strings.copyCode,
                                    copiedLabel = strings.copied
                                )
                                if (!s.citations.isNullOrBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "${strings.sources}: ${s.citations}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
                is StreamState.Error -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = s.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
                StreamState.Idle -> Unit
            }
        }

        // Composer Area
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                // Quick Toggles Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = prefs.ragEnabled,
                        onClick = { scope.launch { vm.prefsManager.setRagEnabled(!prefs.ragEnabled) } },
                        label = { Text(strings.ragToggle) },
                        leadingIcon = { Icon(Icons.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("toggle_rag_chip")
                    )
                    FilterChip(
                        selected = prefs.webSearchEnabled,
                        onClick = { scope.launch { vm.prefsManager.setWebSearchEnabled(!prefs.webSearchEnabled) } },
                        label = { Text(strings.webSearchToggle) },
                        leadingIcon = { Icon(Icons.Rounded.TravelExplore, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("toggle_web_chip")
                    )
                    FilterChip(
                        selected = false,
                        onClick = { showPromptsSheet = true },
                        label = { Text(strings.promptsLibrary) },
                        leadingIcon = { Icon(Icons.Rounded.Book, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("open_prompts_chip")
                    )
                }

                // Attached Image Preview
                AnimatedVisibility(visible = attachedBitmap != null) {
                    attachedBitmap?.let { bmp ->
                        Row(
                            modifier = Modifier.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Attached image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = { attachedBitmap = null }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove image")
                            }
                        }
                    }
                }

                // Input Box + Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.testTag("attach_image_button")
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = strings.attachImage)
                    }
                    IconButton(
                        onClick = {
                            filePicker.launch(arrayOf("text/*", "application/json", "application/pdf"))
                        },
                        modifier = Modifier.testTag("attach_file_button")
                    ) {
                        Icon(Icons.Rounded.AttachFile, contentDescription = strings.attachFile)
                    }
                    OutlinedTextField(
                        value = composerText,
                        onValueChange = { composerText = it },
                        placeholder = { Text(strings.composerHint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        maxLines = 4,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_composer_input")
                    )
                    IconButton(
                        onClick = { audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        modifier = Modifier.testTag("voice_input_button")
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = strings.voiceInput)
                    }
                    val isBusy = streamState is StreamState.Loading || streamState is StreamState.Streaming
                    IconButton(
                        onClick = {
                            if (isBusy) {
                                vm.stopGeneration()
                            } else {
                                val txt = composerText
                                val bmp = attachedBitmap
                                composerText = ""
                                attachedBitmap = null
                                vm.sendMessage(txt, bmp)
                            }
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (isBusy) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                            .testTag("send_message_button")
                    ) {
                        Icon(
                            if (isBusy) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                            contentDescription = strings.send,
                            tint = if (isBusy) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }

    // --- History Sheet ---
    if (showHistorySheet) {
        ModalBottomSheet(onDismissRequest = { showHistorySheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.chatHistory, style = MaterialTheme.typography.titleLarge)
                    Row {
                        IconButton(onClick = { exportChatsLauncher.launch("glock_yousivar_backup.json") }) {
                            Icon(Icons.Rounded.Download, contentDescription = strings.exportJson)
                        }
                        IconButton(onClick = { importChatsLauncher.launch(arrayOf("application/json")) }) {
                            Icon(Icons.Rounded.Upload, contentDescription = strings.importJson)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = historyQuery,
                    onValueChange = { historyQuery = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text(strings.searchChats) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                val filtered = chats.filter {
                    historyQuery.isBlank() || it.title.contains(historyQuery, true) || (it.previewText ?: "").contains(historyQuery, true)
                }.sortedByDescending { it.pinned }
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.id }) { chat ->
                        ChatHistoryRow(
                            chat = chat,
                            selected = chat.id == currentChatId,
                            strings = strings,
                            onSelect = {
                                vm.selectChat(chat.id)
                                showHistorySheet = false
                            },
                            onPin = { vm.togglePinChat(chat) },
                            onArchive = { vm.toggleArchiveChat(chat) },
                            onDelete = { vm.deleteChat(chat.id) }
                        )
                    }
                }
            }
        }
    }

    // --- Model Selector Sheet ---
    if (showModelSheet) {
        ModalBottomSheet(onDismissRequest = { showModelSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(strings.selectModel, style = MaterialTheme.typography.titleLarge)
                models.forEach { m ->
                    val isSelected = m.id == prefs.activeModelId
                    Surface(
                        onClick = {
                            scope.launch { vm.prefsManager.setActiveModel(m.id) }
                            showModelSheet = false
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(m.displayName, style = MaterialTheme.typography.titleMedium)
                                    StatusPill(m.badge, MaterialTheme.colorScheme.primary)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    if (strings.isArabic) m.descriptionAr else m.descriptionEn,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // --- Prompts Library Sheet ---
    if (showPromptsSheet) {
        ModalBottomSheet(onDismissRequest = { showPromptsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.promptsLibrary, style = MaterialTheme.typography.titleLarge)
                    Button(onClick = { showAddPromptDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (strings.isArabic) "جديد" else "New")
                    }
                }
                LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DefaultPrompts.starterPrompts) { seed ->
                        Surface(
                            onClick = {
                                composerText = if (strings.isArabic) seed.bodyAr else seed.bodyEn
                                showPromptsSheet = false
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (strings.isArabic) seed.titleAr else seed.titleEn, style = MaterialTheme.typography.titleMedium)
                                    StatusPill(seed.shortcut, MaterialTheme.colorScheme.secondary)
                                }
                                Text(
                                    if (strings.isArabic) seed.bodyAr else seed.bodyEn,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    items(prompts, key = { it.id }) { p ->
                        Surface(
                            onClick = {
                                composerText = p.body
                                showPromptsSheet = false
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(p.title, style = MaterialTheme.typography.titleMedium)
                                        StatusPill(p.shortcut, MaterialTheme.colorScheme.primary)
                                    }
                                    Text(p.body, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { vm.deletePrompt(p.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddPromptDialog) {
        var title by remember { mutableStateOf("") }
        var shortcut by remember { mutableStateOf("/custom") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddPromptDialog = false },
            title = { Text(strings.promptsLibrary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text(if (strings.isArabic) "العنوان" else "Title") }, singleLine = true)
                    OutlinedTextField(shortcut, { shortcut = it }, label = { Text(if (strings.isArabic) "الاختصار" else "Shortcut") }, singleLine = true)
                    OutlinedTextField(body, { body = it }, label = { Text(if (strings.isArabic) "المطالبة" else "Prompt Body") }, minLines = 3)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (title.isNotBlank() && body.isNotBlank()) {
                        vm.addPrompt(title, shortcut, body, "Custom")
                        showAddPromptDialog = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showAddPromptDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun WelcomeEmptyChat(
    strings: AppStrings,
    onPickPrompt: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OfficialBrandAvatar(size = 86.dp, glowBorder = true)
        Spacer(Modifier.height(14.dp))
        Text(AppConstants.BRAND_DISPLAY, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(strings.emptyChatTitle, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        Text(strings.emptyChatSubtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(18.dp))
        DefaultPrompts.starterPrompts.forEach { seed ->
            Surface(
                onClick = { onPickPrompt(if (strings.isArabic) seed.bodyAr else seed.bodyEn) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (strings.isArabic) seed.titleAr else seed.titleEn, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    StatusPill(seed.shortcut, MaterialTheme.colorScheme.secondary)
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    strings: AppStrings,
    onSpeak: () -> Unit,
    onThumbUp: () -> Unit,
    onThumbDown: () -> Unit
) {
    val isUser = message.role == "user"
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            border = BorderStroke(
                1.dp,
                if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            ),
            modifier = Modifier.widthIn(max = 560.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                if (isUser) {
                    Text(message.content, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                } else {
                    RichMarkdownContent(
                        markdown = message.content,
                        copyLabel = strings.copyCode,
                        copiedLabel = strings.copied
                    )
                    if (!message.citationsText.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${strings.sources}: ${message.citationsText}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(message.modelId.take(20), MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = onSpeak) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Read aloud", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onThumbUp) {
                            Icon(
                                Icons.Rounded.ThumbUp,
                                contentDescription = "Thumbs up",
                                tint = if (message.rating > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onThumbDown) {
                            Icon(
                                Icons.Rounded.ThumbDown,
                                contentDescription = "Thumbs down",
                                tint = if (message.rating < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatHistoryRow(
    chat: ChatSession,
    selected: Boolean,
    strings: AppStrings,
    onSelect: () -> Unit,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (chat.pinned) Icon(Icons.Rounded.PushPin, contentDescription = strings.pinnedLabel, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(chat.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    "${chat.messageCount} msgs • ${if (chat.archived) strings.archivedLabel else chat.modelId.take(20)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onPin) {
                Icon(Icons.Rounded.PushPin, contentDescription = strings.pinChat, modifier = Modifier.size(18.dp), tint = if (chat.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onArchive) {
                Icon(Icons.Rounded.Archive, contentDescription = strings.archiveChat, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = strings.delete, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}
