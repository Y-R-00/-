package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AppStrings
import com.example.core.LocalAppPrefs
import com.example.core.PreferencesManager
import com.example.core.configureAppCheck
import com.example.ui.AppShell
import com.example.ui.AppViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.performSignOut
import com.example.ui.theme.GlockYousivarTheme
import com.example.ui.welcome.WelcomeVideoScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)

        // STEP 2: Enable Edge-to-Edge layout
        enableEdgeToEdge()

        val prefsManager = PreferencesManager(applicationContext)

        setContent {
            val scope = rememberCoroutineScope()
            val prefs by prefsManager.prefsFlow.collectAsStateWithLifecycle(initialValue = LocalAppPrefs())
            val strings = remember(prefs.isArabic) { AppStrings(isArabic = prefs.isArabic) }
            var showWelcomeVideo by remember { mutableStateOf<Boolean?>(null) }

            val shouldShowVideo = showWelcomeVideo ?: !prefs.welcomeVideoSeen

            GlockYousivarTheme(
                darkTheme = prefs.darkMode,
                isArabic = prefs.isArabic,
                accentPreset = prefs.accentPreset
            ) {
                var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
                DisposableEffect(Unit) {
                    val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
                    Firebase.auth.addAuthStateListener(listener)
                    onDispose { Firebase.auth.removeAuthStateListener(listener) }
                }

                when {
                    shouldShowVideo -> {
                        WelcomeVideoScreen(
                            strings = strings,
                            onContinue = {
                                showWelcomeVideo = false
                                scope.launch { prefsManager.setWelcomeVideoSeen(true) }
                            }
                        )
                    }
                    currentUser == null -> {
                        AuthScreen(
                            strings = strings,
                            darkTheme = prefs.darkMode,
                            onToggleTheme = { scope.launch { prefsManager.setDarkMode(!prefs.darkMode) } },
                            onToggleLanguage = { scope.launch { prefsManager.setArabic(!prefs.isArabic) } },
                            onReplayVideo = { showWelcomeVideo = true },
                            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
                        )
                    }
                    else -> {
                        val uid = currentUser!!.uid
                        key(uid) {
                            val vm: AppViewModel = viewModel(
                                key = uid,
                                factory = viewModelFactory {
                                    initializer {
                                        AppViewModel(
                                            context = applicationContext,
                                            currentUserId = uid,
                                            prefsManager = prefsManager
                                        )
                                    }
                                }
                            )
                            val credentialManager = remember { CredentialManager.create(this@MainActivity) }
                            AppShell(
                                vm = vm,
                                strings = strings,
                                onReplayVideo = { showWelcomeVideo = true },
                                onSignOut = {
                                    performSignOut(
                                        credentialManager = credentialManager,
                                        scope = scope
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
