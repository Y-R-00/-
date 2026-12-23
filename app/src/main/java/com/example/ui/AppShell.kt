package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppConstants
import com.example.core.AppStrings
import com.example.data.model.UserRole
import com.example.ui.admin.AdminScreen
import com.example.ui.auth.PendingApprovalScreen
import com.example.ui.chat.ChatScreen
import com.example.ui.components.AnnouncementBannerBar
import com.example.ui.components.OfficialBrandAvatar
import com.example.ui.developer.DeveloperInfoScreen
import com.example.ui.evaluations.EvaluationsScreen
import com.example.ui.knowledge.KnowledgeScreen
import kotlinx.coroutines.launch

enum class AppDestination(val icon: ImageVector, val testTag: String) {
    CHAT(Icons.Rounded.ChatBubble, "nav_chat"),
    KNOWLEDGE(Icons.Rounded.FolderSpecial, "nav_knowledge"),
    EVALUATIONS(Icons.Rounded.EmojiEvents, "nav_evaluations"),
    ADMIN(Icons.Rounded.AdminPanelSettings, "nav_admin"),
    DEVELOPER(Icons.Rounded.Person, "nav_developer")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppShell(
    vm: AppViewModel,
    strings: AppStrings,
    onSignOut: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val profile by vm.userProfile.collectAsStateWithLifecycle()
    val settings by vm.platformSettings.collectAsStateWithLifecycle()
    val toast by vm.toastMessage.collectAsStateWithLifecycle()
    val bannerDismissed by vm.bannerDismissed.collectAsStateWithLifecycle()

    var currentDest by remember { mutableStateOf(AppDestination.CHAT) }

    LaunchedEffect(toast) {
        toast?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearToast()
        }
    }

    // Pending approval gate (cloud accounts only)
    if (!vm.isGuestMode && profile?.parsedRole() == UserRole.PENDING) {
        PendingApprovalScreen(
            strings = strings,
            email = profile?.email.orEmpty(),
            onRefresh = { vm.refreshUserProfile() },
            onSignOut = onSignOut
        )
        return
    }

    val isAdmin = !vm.isGuestMode && profile?.parsedRole() == UserRole.ADMIN
    val destinations = remember(isAdmin) {
        buildList {
            add(AppDestination.CHAT)
            add(AppDestination.KNOWLEDGE)
            add(AppDestination.EVALUATIONS)
            if (isAdmin) add(AppDestination.ADMIN)
            add(AppDestination.DEVELOPER)
        }
    }

    if (currentDest != AppDestination.CHAT) {
        BackHandler { currentDest = AppDestination.CHAT }
    }

    fun labelFor(d: AppDestination) = when (d) {
        AppDestination.CHAT -> strings.navChat
        AppDestination.KNOWLEDGE -> strings.navKnowledge
        AppDestination.EVALUATIONS -> strings.navEvaluations
        AppDestination.ADMIN -> strings.navAdmin
        AppDestination.DEVELOPER -> if (strings.isArabic) "المطور" else "Developer"
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OfficialBrandAvatar(size = 32.dp, glowBorder = true)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = AppConstants.BRAND_DISPLAY,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (vm.isGuestMode) {
                                    Text(
                                        text = strings.guestModeBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { scope.launch { vm.prefsManager.setArabic(!prefs.isArabic) } },
                            modifier = Modifier.testTag("top_language_toggle")
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = strings.languageLabel)
                        }
                        IconButton(
                            onClick = { scope.launch { vm.prefsManager.setDarkMode(!prefs.darkMode) } },
                            modifier = Modifier.testTag("top_theme_toggle")
                        ) {
                            Icon(
                                if (prefs.darkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = strings.darkModeLabel
                            )
                        }
                        IconButton(
                            onClick = onSignOut,
                            modifier = Modifier.testTag("top_signout_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = if (vm.isGuestMode) strings.signInWithGoogle else strings.signOut
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        destinations.forEach { d ->
                            NavigationBarItem(
                                selected = currentDest == d,
                                onClick = { currentDest = d },
                                icon = { Icon(d.icon, contentDescription = labelFor(d)) },
                                label = { Text(labelFor(d), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.testTag(d.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        destinations.forEach { d ->
                            NavigationRailItem(
                                selected = currentDest == d,
                                onClick = { currentDest = d },
                                icon = { Icon(d.icon, contentDescription = labelFor(d)) },
                                label = { Text(labelFor(d), maxLines = 1) },
                                modifier = Modifier.testTag(d.testTag)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedVisibility(visible = settings.bannerEnabled && settings.bannerText.isNotBlank() && !bannerDismissed) {
                        AnnouncementBannerBar(
                            text = settings.bannerText,
                            severityRaw = settings.bannerSeverity,
                            onDismiss = { vm.dismissBanner() }
                        )
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (currentDest) {
                            AppDestination.CHAT -> ChatScreen(vm = vm, strings = strings)
                            AppDestination.KNOWLEDGE -> KnowledgeScreen(vm = vm, strings = strings)
                            AppDestination.EVALUATIONS -> EvaluationsScreen(vm = vm, strings = strings)
                            AppDestination.ADMIN -> AdminScreen(vm = vm, strings = strings)
                            AppDestination.DEVELOPER -> DeveloperInfoScreen(
                                strings = strings,
                                prefs = prefs,
                                onToast = { vm.showToast(it) }
                            )
                        }
                    }
                }
            }
        }
    }
}
