package com.example

import android.os.Bundle
import android.util.Log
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
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check safely before UI or ViewModels
        configureAppCheck(this, intent)

        // STEP 2: Enable Edge-to-Edge layout
        enableEdgeToEdge()

        val prefsManager = PreferencesManager(applicationContext)

        setContent {
            val scope = rememberCoroutineScope()
            val prefs by prefsManager.prefsFlow.collectAsStateWithLifecycle(initialValue = LocalAppPrefs())
            val strings = remember(prefs.isArabic) { AppStrings(isArabic = prefs.isArabic) }
            val firebaseReady = remember {
                runCatching { FirebaseApp.getApps(applicationContext).isNotEmpty() }.getOrDefault(false)
            }

            GlockYousivarTheme(
                darkTheme = prefs.darkMode,
                isArabic = prefs.isArabic,
                accentPreset = prefs.accentPreset
            ) {
                var currentUser by remember {
                    mutableStateOf<FirebaseUser?>(
                        if (firebaseReady) runCatching { Firebase.auth.currentUser }.getOrNull() else null
                    )
                }
                var isGuestMode by remember { mutableStateOf(false) }

                DisposableEffect(firebaseReady) {
                    if (!firebaseReady) return@DisposableEffect onDispose {}
                    val auth = runCatching { Firebase.auth }
                        .onFailure { Log.e("MainActivity", "FirebaseAuth unavailable", it) }
                        .getOrNull() ?: return@DisposableEffect onDispose {}
                    val listener = FirebaseAuth.AuthStateListener { fa ->
                        currentUser = fa.currentUser
                        if (fa.currentUser != null) isGuestMode = false
                    }
                    auth.addAuthStateListener(listener)
                    onDispose { auth.removeAuthStateListener(listener) }
                }

                val activeUser = currentUser
                when {
                    activeUser == null && !isGuestMode -> {
                        AuthScreen(
                            strings = strings,
                            darkTheme = prefs.darkMode,
                            onToggleTheme = { scope.launch { prefsManager.setDarkMode(!prefs.darkMode) } },
                            onToggleLanguage = { scope.launch { prefsManager.setArabic(!prefs.isArabic) } },
                            onAuthSuccess = {
                                currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
                                isGuestMode = false
                            },
                            onContinueAsGuest = {
                                isGuestMode = true
                            }
                        )
                    }
                    else -> {
                        val sessionUid = activeUser?.uid ?: "local_guest"
                        val guestActive = activeUser == null && isGuestMode
                        key(sessionUid, guestActive) {
                            val vm: AppViewModel = viewModel(
                                key = "$sessionUid:$guestActive",
                                factory = viewModelFactory {
                                    initializer {
                                        AppViewModel(
                                            context = applicationContext,
                                            currentUserId = sessionUid,
                                            prefsManager = prefsManager,
                                            isGuestMode = guestActive
                                        )
                                    }
                                }
                            )
                            val credentialManager = remember {
                                runCatching { CredentialManager.create(this@MainActivity) }.getOrNull()
                            }
                            AppShell(
                                vm = vm,
                                strings = strings,
                                onSignOut = {
                                    if (guestActive) {
                                        isGuestMode = false
                                    } else {
                                        performSignOut(
                                            credentialManager = credentialManager,
                                            scope = scope
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
