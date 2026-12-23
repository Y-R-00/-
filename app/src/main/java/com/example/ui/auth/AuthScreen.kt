package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.core.AppConstants
import com.example.core.AppStrings
import com.example.ui.components.OfficialBrandAvatar
import com.example.ui.components.StatusPill
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val AUTH_TAG = "GlockAuth"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun isFirebaseReady(context: Context): Boolean = runCatching {
    FirebaseApp.getApps(context).isNotEmpty()
}.getOrDefault(false)

private fun resolveWebClientId(context: Context): String? = runCatching {
    context.getString(R.string.default_web_client_id).trim().takeIf { it.isNotBlank() }
}.onFailure { e ->
    Log.e(AUTH_TAG, "default_web_client_id resource missing or invalid: ${e.message}", e)
}.getOrNull()

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager?,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (!isFirebaseReady(context)) {
        Log.w(AUTH_TAG, "Skipping auto sign-in: FirebaseApp is not initialized.")
        onUnauthenticated()
        return
    }
    if (runCatching { Firebase.auth.currentUser != null }.getOrDefault(false)) {
        onAuthSuccess()
        return
    }
    val cm = credentialManager ?: run {
        onUnauthenticated()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = resolveWebClientId(context) ?: run {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = cm.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                Log.d(AUTH_TAG, "Silent auto sign-in succeeded.")
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(AUTH_TAG, "Silent auto sign-in unavailable (${e.javaClass.simpleName}): ${e.message}")
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager?,
    strings: AppStrings,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: (String) -> Unit = {}
) {
    Log.d(AUTH_TAG, "Google Sign-In button clicked.")
    val activity = context.findActivity() ?: run {
        val msg = if (strings.isArabic) {
            "تعذر فتح نافذة تسجيل الدخول: سياق الشاشة (Activity) غير متاح."
        } else {
            "Unable to launch Google Sign-In without an Activity context."
        }
        Log.e(AUTH_TAG, msg)
        onAuthError(msg)
        return
    }
    if (!isFirebaseReady(context)) {
        val msg = if (strings.isArabic) {
            "Firebase غير مهيأ في هذا الإصدار (تحقق من ملف google-services.json أو سر GOOGLE_SERVICES_JSON في GitHub). يمكنك استخدام الدخول كضيف."
        } else {
            "Firebase is not initialized in this build (check google-services.json / GOOGLE_SERVICES_JSON secret). You can continue in Guest Mode."
        }
        Log.e(AUTH_TAG, msg)
        onAuthError(msg)
        return
    }
    val clientId = resolveWebClientId(context) ?: run {
        val msg = if (strings.isArabic) {
            "معرّف Web Client ID غير موجود (default_web_client_id). تحقق من google-services.json ومطابقة SHA-1 في Firebase، أو استخدم الدخول عبر المتصفح / الضيف."
        } else {
            "Missing Web Client ID (default_web_client_id). Verify google-services.json & SHA-1 in Firebase, or use Browser OAuth / Guest Mode."
        }
        Log.e(AUTH_TAG, msg)
        onAuthError(msg)
        return
    }
    val cm = credentialManager ?: run {
        val msg = if (strings.isArabic) {
            "خدمة Credential Manager غير متوفرة على هذا الجهاز. جرّب الدخول عبر المتصفح أو كضيف."
        } else {
            "Credential Manager is unavailable on this device. Try Browser OAuth or Guest Mode."
        }
        Log.e(AUTH_TAG, msg)
        onAuthError(msg)
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            Log.d(AUTH_TAG, "Launching CredentialManager bottom sheet...")
            val cred = cm.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Log.d(AUTH_TAG, "Google ID token received; authenticating with Firebase Auth...")
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                Log.d(AUTH_TAG, "Firebase Google Sign-In succeeded.")
                onAuthSuccess()
            } else {
                val msg = if (strings.isArabic) {
                    "نوع بيانات الاعتماد غير متوقع (${cred.type}). جرّب الدخول عبر المتصفح."
                } else {
                    "Unexpected credential type (${cred.type}). Try Browser OAuth."
                }
                Log.e(AUTH_TAG, msg)
                onAuthError(msg)
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(AUTH_TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
            onAuthCancelled(strings.authCancelledHint)
        } catch (e: NoCredentialException) {
            Log.e(AUTH_TAG, "No Google credential available: ${e.message}", e)
            val msg = if (strings.isArabic) {
                "لا يوجد حساب Google جاهز أو مفتاح التوقيع (SHA-1) غير مسجل في Firebase: ${e.localizedMessage ?: "NoCredentialException"}. جرّب المتصفح أو وضع الضيف."
            } else {
                "No Google account available or signing SHA-1 mismatch in Firebase: ${e.localizedMessage ?: "NoCredentialException"}. Try Browser OAuth or Guest Mode."
            }
            onAuthError(msg)
        } catch (e: GetCredentialException) {
            Log.e(AUTH_TAG, "Credential Manager error (${e.type}): ${e.message}", e)
            val msg = if (strings.isArabic) {
                "فشل Google Sign-In (${e.type}): ${e.localizedMessage ?: e.message ?: "تحقق من SHA-1 في Firebase"}"
            } else {
                "Google Sign-In failed (${e.type}): ${e.localizedMessage ?: e.message ?: "Check SHA-1 in Firebase"}"
            }
            onAuthError(msg)
        } catch (e: FirebaseAuthException) {
            Log.e(AUTH_TAG, "FirebaseAuth error (${e.errorCode}): ${e.message}", e)
            val msg = if (strings.isArabic) {
                "خطأ Firebase Auth (${e.errorCode}): ${e.localizedMessage ?: e.message}"
            } else {
                "Firebase Auth error (${e.errorCode}): ${e.localizedMessage ?: e.message}"
            }
            onAuthError(msg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Unexpected Google Sign-In error", e)
            val msg = if (strings.isArabic) {
                "حدث خطأ أثناء تسجيل الدخول: ${e.localizedMessage ?: e.javaClass.simpleName}"
            } else {
                "Sign-in failed: ${e.localizedMessage ?: e.javaClass.simpleName}"
            }
            onAuthError(msg)
        }
    }
}

fun onGoogleWebOAuthClicked(
    context: Context,
    strings: AppStrings,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val activity = context.findActivity() ?: run {
        onAuthError(if (strings.isArabic) "سياق الشاشة غير متاح." else "Activity context unavailable.")
        return
    }
    if (!isFirebaseReady(context)) {
        val msg = if (strings.isArabic) {
            "Firebase غير مهيأ. استخدم الدخول كضيف أو أضف google-services.json."
        } else {
            "Firebase is not initialized. Use Guest Mode or add google-services.json."
        }
        onAuthError(msg)
        return
    }
    try {
        Log.d(AUTH_TAG, "Starting Firebase Web OAuth flow for google.com...")
        val provider = OAuthProvider.newBuilder("google.com")
            .addCustomParameter("prompt", "select_account")
            .build()
        val auth = Firebase.auth
        val pending = auth.pendingAuthResult
        val task = pending ?: auth.startActivityForSignInWithProvider(activity, provider)
        task.addOnSuccessListener {
            Log.d(AUTH_TAG, "Firebase Web OAuth succeeded.")
            onAuthSuccess()
        }.addOnFailureListener { e ->
            Log.e(AUTH_TAG, "Firebase Web OAuth failed: ${e.message}", e)
            val msg = if (strings.isArabic) {
                "فشل الدخول عبر المتصفح: ${e.localizedMessage ?: e.javaClass.simpleName}. تأكد من تفعيل Google في Firebase Console أو استخدم وضع الضيف."
            } else {
                "Browser OAuth failed: ${e.localizedMessage ?: e.javaClass.simpleName}. Verify Google provider in Firebase Console or use Guest Mode."
            }
            onAuthError(msg)
        }
    } catch (e: Exception) {
        Log.e(AUTH_TAG, "Failed to launch Web OAuth intent", e)
        onAuthError(e.localizedMessage ?: "Web OAuth unavailable")
    }
}

fun performSignOut(
    credentialManager: CredentialManager?,
    scope: CoroutineScope,
    onComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager?.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(AUTH_TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                runCatching { Firebase.auth.signOut() }
                onComplete()
            }
        }
    }
}

@Composable
fun AuthScreen(
    strings: AppStrings,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onAuthSuccess: () -> Unit,
    onContinueAsGuest: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }
            .onFailure { Log.e(AUTH_TAG, "CredentialManager.create failed: ${it.message}", it) }
            .getOrNull()
    }
    var isLoading by remember { mutableStateOf(false) }
    var isWebLoading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun reportError(message: String) {
        errorText = message
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.hero_neural_backdrop_1798004257363),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            alpha = if (darkTheme) 0.55f else 0.14f
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.background.copy(alpha = 0.7f),
                            MaterialTheme.colorScheme.background.copy(alpha = 0.94f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(label = "AI • RAG • ON-DEVICE", accent = MaterialTheme.colorScheme.primary)
                Row {
                    IconButton(onClick = onToggleLanguage, modifier = Modifier.testTag("auth_language_toggle")) {
                        Icon(Icons.Rounded.Language, contentDescription = strings.languageLabel)
                    }
                    IconButton(onClick = onToggleTheme, modifier = Modifier.testTag("auth_theme_toggle")) {
                        Icon(
                            if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = strings.darkModeLabel
                        )
                    }
                }
            }

            Spacer(Modifier.height(32.dp))

            OfficialBrandAvatar(size = 112.dp, glowBorder = true)

            Spacer(Modifier.height(20.dp))

            Text(
                text = strings.signInTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = AppConstants.BRAND_DISPLAY,
                style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = strings.signInSubtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 460.dp)
            )

            Spacer(Modifier.height(28.dp))

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        FeatureBadge(Icons.Rounded.AutoAwesome, if (strings.isArabic) "ذكاء متعدد" else "Multi-AI")
                        FeatureBadge(Icons.Rounded.Security, if (strings.isArabic) "صلاحيات RBAC" else "Secure RBAC")
                        FeatureBadge(Icons.Rounded.Language, if (strings.isArabic) "عربي / EN" else "AR / EN RTL")
                    }

                    Spacer(Modifier.height(4.dp))

                    Button(
                        onClick = {
                            errorText = null
                            isLoading = true
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                strings = strings,
                                onAuthSuccess = {
                                    isLoading = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isLoading = false
                                    reportError(msg)
                                },
                                scope = scope,
                                onAuthCancelled = { hint ->
                                    isLoading = false
                                    reportError(hint)
                                }
                            )
                        },
                        enabled = !isLoading && !isWebLoading,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("google_sign_in_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Text(strings.signInWithGoogle, style = MaterialTheme.typography.titleMedium)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            errorText = null
                            isWebLoading = true
                            onGoogleWebOAuthClicked(
                                context = context,
                                strings = strings,
                                onAuthSuccess = {
                                    isWebLoading = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isWebLoading = false
                                    reportError(msg)
                                }
                            )
                        },
                        enabled = !isLoading && !isWebLoading,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("google_web_oauth_button")
                    ) {
                        if (isWebLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.signInViaBrowser, style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    errorText?.let { msg ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = msg,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    TextButton(
                        onClick = {
                            Log.d(AUTH_TAG, "Entering local Guest Mode (offline, no Firebase Auth).")
                            onContinueAsGuest()
                        },
                        modifier = Modifier.testTag("continue_as_guest_button")
                    ) {
                        Icon(Icons.Rounded.PersonOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.continueAsGuest)
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureBadge(icon: ImageVector, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun PendingApprovalScreen(
    strings: AppStrings,
    email: String,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.HourglassTop, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(48.dp))
                Text(strings.pendingTitle, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Text(email, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(strings.pendingDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Button(onClick = onRefresh, modifier = Modifier.fillMaxWidth().testTag("pending_refresh_button")) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.refreshStatus)
                }
                OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth().testTag("pending_signout_button")) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.signOut)
                }
            }
        }
    }
}
