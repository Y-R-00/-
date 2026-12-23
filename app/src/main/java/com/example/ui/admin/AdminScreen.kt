package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppStrings
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.model.WorkGroup
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GlassSectionCard
import com.example.ui.components.StatusPill

@Composable
fun AdminScreen(
    vm: AppViewModel,
    strings: AppStrings,
    modifier: Modifier = Modifier
) {
    val profile by vm.userProfile.collectAsStateWithLifecycle()
    if (profile?.parsedRole() != UserRole.ADMIN) {
        EmptyStateView(
            title = strings.adminPanelTitle,
            subtitle = if (strings.isArabic) "هذه اللوحة مخصصة للمسؤولين (Admin) فقط." else "Restricted to Admin role accounts only.",
            icon = Icons.Rounded.Lock,
            modifier = modifier.fillMaxSize()
        )
        return
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        strings.tabUsers,
        strings.tabGroups,
        strings.tabPipelines,
        strings.tabGeneral,
        strings.tabConnections,
        strings.tabRag,
        strings.tabWebSearch,
        strings.tabMedia,
        strings.tabDatabase,
        strings.tabTheme
    )

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(strings.adminPanelTitle, style = MaterialTheme.typography.titleLarge)
                Text(
                    if (selectedTab <= 2) strings.adminOpSection else strings.adminSysSection,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            StatusPill("ADMIN", MaterialTheme.colorScheme.tertiary)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                FilterChip(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    label = { Text(label) },
                    modifier = Modifier.testTag("admin_tab_$idx")
                )
            }
        }

        when (selectedTab) {
            0 -> AdminUsersTab(vm, strings)
            1 -> AdminGroupsTab(vm, strings)
            2 -> AdminPipelinesTab(vm, strings)
            3 -> AdminGeneralTab(vm, strings)
            4 -> AdminModelsConnectionsTab(vm, strings)
            5 -> AdminRagTab(vm, strings)
            6 -> AdminWebSearchTab(vm, strings)
            7 -> AdminMediaTab(vm, strings)
            8 -> AdminDatabaseTab(vm, strings)
            9 -> AdminBrandingTab(vm, strings)
        }
    }
}

@Composable
private fun AdminUsersTab(vm: AppViewModel, strings: AppStrings) {
    val users by vm.allUsers.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    var editTarget by remember { mutableStateOf<UserProfile?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(users, key = { it.userId.ifBlank { it.id } }) { u ->
            Surface(
                onClick = { editTarget = u },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(u.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(u.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val roleColor = when (u.parsedRole()) {
                                UserRole.ADMIN -> MaterialTheme.colorScheme.tertiary
                                UserRole.PENDING -> MaterialTheme.colorScheme.error
                                UserRole.USER -> MaterialTheme.colorScheme.primary
                            }
                            StatusPill(u.role, roleColor)
                            StatusPill("${u.chatCount} chats", MaterialTheme.colorScheme.secondary)
                            if (u.groupIds.isNotEmpty()) StatusPill("${u.groupIds.size} grp")
                        }
                    }
                    IconButton(onClick = { vm.deleteUser(u.userId.ifBlank { u.id }) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    editTarget?.let { target ->
        var name by remember { mutableStateOf(target.displayName) }
        var role by remember { mutableStateOf(target.parsedRole()) }
        var chosenGroups by remember { mutableStateOf(target.groupIds.toSet()) }
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text(target.email) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Display Name") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        UserRole.entries.forEach { r ->
                            FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.name) })
                        }
                    }
                    if (groups.isNotEmpty()) {
                        Text(strings.tabGroups, style = MaterialTheme.typography.labelLarge)
                        groups.forEach { g ->
                            val gid = g.id
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = gid in chosenGroups,
                                    onCheckedChange = { checked ->
                                        chosenGroups = if (checked) chosenGroups + gid else chosenGroups - gid
                                    }
                                )
                                Text(g.name)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.updateUserRole(target.userId.ifBlank { target.id }, name, role, chosenGroups.toList())
                    editTarget = null
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { editTarget = null }) { Text(strings.cancel) } }
        )
    }
}

@Composable
private fun AdminGroupsTab(vm: AppViewModel, strings: AppStrings) {
    val groups by vm.groups.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Button(onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth().testTag("create_group_button")) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (strings.isArabic) "إنشاء مجموعة عمل" else "Create Work Group")
            }
        }
        if (groups.isEmpty()) {
            item {
                EmptyStateView(
                    title = strings.tabGroups,
                    subtitle = if (strings.isArabic) "أنشئ مجموعات مثل فريق البرمجة أو التسويق لتخصيص الصلاحيات." else "Create groups like Engineering or Marketing to assign granular permissions.",
                    icon = Icons.Rounded.Group
                )
            }
        } else {
            items(groups, key = { it.id }) { g ->
                GlassSectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(g.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { vm.deleteGroup(g.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        if (g.description.isNotBlank()) Text(g.description, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            if (g.canUseKnowledge) StatusPill("RAG")
                            if (g.canUseTools) StatusPill("Tools", MaterialTheme.colorScheme.secondary)
                            if (g.canUseNotes) StatusPill("Notes", MaterialTheme.colorScheme.tertiary)
                            if (g.canExport) StatusPill("Export")
                            if (g.canCreateModels) StatusPill("Custom Models", MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var rag by remember { mutableStateOf(true) }
        var tools by remember { mutableStateOf(true) }
        var notes by remember { mutableStateOf(true) }
        var export by remember { mutableStateOf(true) }
        var createModels by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text(if (strings.isArabic) "مجموعة عمل جديدة" else "New Work Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(desc, { desc = it }, label = { Text("Description") })
                    PermissionSwitchRow("Knowledge (RAG)", rag) { rag = it }
                    PermissionSwitchRow("Tools & Search", tools) { tools = it }
                    PermissionSwitchRow("Notes & Prompts", notes) { notes = it }
                    PermissionSwitchRow("Export & Share", export) { export = it }
                    PermissionSwitchRow("Create Custom Models", createModels) { createModels = it }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        vm.saveGroup(WorkGroup(name = name, description = desc, canUseKnowledge = rag, canUseTools = tools, canUseNotes = notes, canExport = export, canCreateModels = createModels))
                        showCreate = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text(strings.cancel) } }
        )
    }
}

@Composable
fun PermissionSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AdminPipelinesTab(vm: AppViewModel, strings: AppStrings) {
    val settings by vm.platformSettings.collectAsStateWithLifecycle()
    val logs by vm.appLogs.collectAsStateWithLifecycle()
    var pipesUrl by remember(settings.pipelinesUrl) { mutableStateOf(settings.pipelinesUrl) }
    var pipesOn by remember(settings.pipesEnabled) { mutableStateOf(settings.pipesEnabled) }
    var filtersOn by remember(settings.filtersEnabled) { mutableStateOf(settings.filtersEnabled) }
    var actionsOn by remember(settings.actionsEnabled) { mutableStateOf(settings.actionsEnabled) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Pipelines & Middleware Functions", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(pipesUrl, { pipesUrl = it }, label = { Text("External Pipelines URL (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    PermissionSwitchRow("Enable Pipes (Routing & Cost Logging)", pipesOn) { pipesOn = it }
                    PermissionSwitchRow("Enable Filters (PII Redaction & Policy)", filtersOn) { filtersOn = it }
                    PermissionSwitchRow("Enable Actions (Tool Invocations)", actionsOn) { actionsOn = it }
                    Button(
                        onClick = {
                            vm.saveSettings(settings.copy(pipelinesUrl = pipesUrl, pipesEnabled = pipesOn, filtersEnabled = filtersOn, actionsEnabled = actionsOn))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(strings.save) }
                }
            }
        }
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Runtime Logs (${logs.size})", style = MaterialTheme.typography.titleMedium)
                    if (logs.isEmpty()) Text("No events recorded yet.", style = MaterialTheme.typography.bodyMedium)
                    logs.take(15).forEach { log ->
                        Text("[${log.level}] ${log.tag}: ${log.message}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
