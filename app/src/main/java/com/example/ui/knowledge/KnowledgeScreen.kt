package com.example.ui.knowledge

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppStrings
import com.example.data.model.KnowledgeBaseMeta
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GlassSectionCard
import com.example.ui.components.StatusPill

@Composable
fun KnowledgeScreen(
    vm: AppViewModel,
    strings: AppStrings,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val kbs by vm.knowledgeBases.collectAsStateWithLifecycle()
    val activeKbId by vm.activeKbId.collectAsStateWithLifecycle()
    val activeDocs by vm.activeKbDocs.collectAsStateWithLifecycle()
    val searchResults by vm.ragTestResults.collectAsStateWithLifecycle()

    var showCreateDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val selectedKb: KnowledgeBaseMeta? = kbs.firstOrNull { it.id == activeKbId } ?: kbs.firstOrNull()

    val docPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val kb = selectedKb
        if (uri != null && kb != null) {
            var name = "document.txt"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) {
                    name = cursor.getString(nameIndex) ?: name
                }
            }
            val mime = context.contentResolver.getType(uri) ?: "text/plain"
            vm.importDocumentUri(kb, uri, name, mime)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(strings.knowledgeTitle, style = MaterialTheme.typography.headlineMedium)
                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("create_kb_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (strings.isArabic) "جديد" else "New KB")
                }
            }
        }

        if (kbs.isEmpty()) {
            item {
                EmptyStateView(
                    title = strings.knowledgeTitle,
                    subtitle = strings.noKnowledgeHint,
                    icon = Icons.Rounded.FolderSpecial,
                    action = {
                        Button(onClick = { showCreateDialog = true }) { Text(strings.createKb) }
                    }
                )
            }
        } else {
            items(kbs, key = { it.id }) { kb ->
                val isSelected = selectedKb?.id == kb.id
                Surface(
                    onClick = { vm.selectKb(kb.id) },
                    shape = MaterialTheme.shapes.medium,
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(kb.name, style = MaterialTheme.typography.titleMedium)
                            if (kb.description.isNotBlank()) {
                                Text(kb.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill("${kb.docCount} docs")
                                StatusPill("${kb.chunkCount} chunks", MaterialTheme.colorScheme.secondary)
                                StatusPill("${kb.chunkSize}/${kb.chunkOverlap}", MaterialTheme.colorScheme.tertiary)
                            }
                        }
                        IconButton(onClick = { vm.deleteKb(kb.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            if (selectedKb != null) {
                item {
                    GlassSectionCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(selectedKb.name, style = MaterialTheme.typography.titleLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { docPicker.launch(arrayOf("text/*", "application/pdf", "application/json")) },
                                    modifier = Modifier.weight(1f).testTag("import_doc_button")
                                ) {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.importDocument)
                                }
                                OutlinedButton(
                                    onClick = { vm.rebuildRagIndex(selectedKb.id) },
                                    modifier = Modifier.testTag("rebuild_rag_button")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.rebuildIndex)
                                }
                            }
                            if (activeDocs.isEmpty()) {
                                Text(
                                    if (strings.isArabic) "لا توجد مستندات مفهرسة بعد" else "No documents indexed in this knowledge base yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                activeDocs.forEach { doc ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(doc.fileName, style = MaterialTheme.typography.labelLarge)
                                            Text("${doc.charCount} chars • ${doc.chunkCount} chunks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Hybrid Search Tester
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(strings.testSearch, style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(if (strings.isArabic) "اكتب عبارة للبحث الدلالي..." else "Query chunks...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("rag_search_input")
                        )
                        Button(onClick = { vm.runRagSearchTest(searchQuery) }, modifier = Modifier.testTag("rag_search_button")) {
                            Icon(Icons.Rounded.Search, contentDescription = strings.testSearch)
                        }
                    }
                    searchResults.forEach { res ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${res.chunk.documentName} #${res.chunk.chunkIndex + 1}", style = MaterialTheme.typography.labelLarge)
                                    StatusPill("Score ${(res.score * 100).toInt()}%", MaterialTheme.colorScheme.tertiary)
                                    StatusPill("KW ${(res.keywordScore * 100).toInt()}% / Vec ${(res.semanticScore * 100).toInt()}%", MaterialTheme.colorScheme.secondary)
                                }
                                Text(res.chunk.content, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(strings.createKb) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(if (strings.isArabic) "اسم القاعدة" else "Name") }, singleLine = true)
                    OutlinedTextField(desc, { desc = it }, label = { Text(if (strings.isArabic) "الوصف" else "Description") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        vm.createKb(name, desc)
                        showCreateDialog = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text(strings.cancel) } }
        )
    }
}
