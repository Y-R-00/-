package com.example.ui.developer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.OnDeviceAiManager
import com.example.core.AppConstants
import com.example.core.AppStrings
import com.example.core.LocalAppPrefs
import com.example.ui.components.GlassSectionCard
import com.example.ui.components.OfficialBrandAvatar
import com.example.ui.components.StatusPill

@Composable
fun DeveloperInfoScreen(
    strings: AppStrings,
    prefs: LocalAppPrefs,
    onReplayVideo: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val aiCoreDiag = remember { OnDeviceAiManager.inspectAiCore(context) }
    val llamaDiag = remember(prefs.llamaUseMmap, prefs.llamaModelPath, prefs.llamaContextSize, prefs.llamaThreads) {
        OnDeviceAiManager.inspectLlamaCpp(context, prefs.llamaUseMmap, prefs.llamaModelPath, prefs.llamaContextSize, prefs.llamaThreads)
    }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure { onToast("Unable to open link") }
    }

    fun copyText(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        onToast("${strings.copied}: $text")
    }

    fun sendEmail(address: String) {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$address"))
        runCatching { context.startActivity(intent) }
            .onFailure { onToast("No email app found") }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Card
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box {
                    Image(
                        painter = painterResource(R.drawable.hero_neural_backdrop_1798004257363),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                        alpha = 0.55f
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surface.copy(alpha = 0.4f), MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))))
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OfficialBrandAvatar(size = 96.dp, glowBorder = true)
                        Text(AppConstants.BRAND_DISPLAY, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(AppConstants.DEVELOPER_NAME, style = MaterialTheme.typography.titleMedium)
                        }
                        StatusPill("v1.0 • MIT License • AR / EN RTL", MaterialTheme.colorScheme.secondary)
                        OutlinedButton(onClick = onReplayVideo, modifier = Modifier.testTag("dev_replay_video_button")) {
                            Icon(Icons.Rounded.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.replayVideo)
                        }
                    }
                }
            }
        }

        // Developer Emails
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(strings.developerEmailsTitle, style = MaterialTheme.typography.titleMedium)
                    EmailCardRow("Gmail", AppConstants.DEVELOPER_EMAIL_GMAIL, strings, { copyText("Gmail", AppConstants.DEVELOPER_EMAIL_GMAIL) }, { sendEmail(AppConstants.DEVELOPER_EMAIL_GMAIL) })
                    EmailCardRow("Yahoo", AppConstants.DEVELOPER_EMAIL_YAHOO, strings, { copyText("Yahoo", AppConstants.DEVELOPER_EMAIL_YAHOO) }, { sendEmail(AppConstants.DEVELOPER_EMAIL_YAHOO) })
                }
            }
        }

        // Official Social Accounts
        item {
            Text(strings.socialAccountsTitle, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp))
        }
        items(AppConstants.SOCIAL_ACCOUNTS, key = { it.id }) { acc ->
            Surface(
                onClick = { openUrl(acc.url) },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("social_${acc.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (strings.isArabic) acc.labelAr else acc.labelEn, style = MaterialTheme.typography.titleMedium)
                        Text(acc.handle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = acc.labelEn, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // On-Device AI Diagnostics
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(strings.onDeviceStatusTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    StatusPill("AICore: ${if (aiCoreDiag.eligible) "READY" else "FALLBACK"} (API ${aiCoreDiag.apiLevel})", if (aiCoreDiag.eligible) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary)
                    Text(if (strings.isArabic) aiCoreDiag.statusMessageAr else aiCoreDiag.statusMessageEn, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(4.dp))
                    StatusPill("llama.cpp • use_mmap = ${llamaDiag.useMmap} • ${llamaDiag.primaryAbi}", MaterialTheme.colorScheme.primary)
                    Text("${llamaDiag.modelName} • RAM: ${llamaDiag.availableRamMb}/${llamaDiag.totalRamMb} MB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (strings.isArabic) llamaDiag.statusAr else llamaDiag.statusEn, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // License Summary
        item {
            GlassSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(strings.licenseTitle, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (strings.isArabic) "مرخص بموجب رخصة MIT — جميع الحقوق محفوظة لـ ${AppConstants.DEVELOPER_NAME} (𝐆𝑳𝐎𝐂𝐊 𝐘𝐎𝐔𝐒𝐈𝐕𝐀𝐑)."
                        else "Licensed under MIT License — Copyright © 2026 ${AppConstants.DEVELOPER_NAME} (${AppConstants.BRAND_ASCII}).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun EmailCardRow(
    provider: String,
    address: String,
    strings: AppStrings,
    onCopy: () -> Unit,
    onSend: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Email, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(provider, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(address, style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = onCopy) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = strings.copyEmail, modifier = Modifier.size(18.dp))
            }
            Button(onClick = onSend, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                Text(strings.sendEmail, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
