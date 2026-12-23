package com.example.ui.evaluations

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppConstants
import com.example.core.AppStrings
import com.example.ui.AppViewModel
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GlassSectionCard
import com.example.ui.components.RichMarkdownContent
import com.example.ui.components.StatusPill

@Composable
fun EvaluationsScreen(
    vm: AppViewModel,
    strings: AppStrings,
    modifier: Modifier = Modifier
) {
    var tabIndex by remember { mutableIntStateOf(0) }
    val leaderboard by vm.leaderboard.collectAsStateWithLifecycle()
    val feedbacks by vm.evaluations.collectAsStateWithLifecycle()
    val arena by vm.arenaState.collectAsStateWithLifecycle()
    var arenaPrompt by remember { mutableStateOf("") }

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tabIndex) {
            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text(strings.leaderboardTab) }, icon = { Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(18.dp)) })
            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text(strings.arenaTab) }, icon = { Icon(Icons.Rounded.CompareArrows, null, Modifier.size(18.dp)) })
            Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text(strings.feedbacksTab) }, icon = { Icon(Icons.Rounded.RateReview, null, Modifier.size(18.dp)) })
        }

        when (tabIndex) {
            0 -> {
                val sorted = leaderboard.sortedByDescending { (it.upVotes - it.downVotes) + it.arenaWins * 2 }
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (sorted.isEmpty()) {
                        item {
                            EmptyStateView(
                                title = strings.leaderboardTab,
                                subtitle = if (strings.isArabic) "قيّم إجابات النماذج أو شغّل مقارنة Arena لبناء لوحة المتصدرين." else "Rate chat replies or run an Arena battle to populate the live Leaderboard.",
                                icon = Icons.Rounded.EmojiEvents
                            )
                        }
                    } else {
                        itemsIndexed(sorted, key = { _, it -> it.id }) { idx, stat ->
                            GlassSectionCard {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        "#${idx + 1}",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = if (idx == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.width(44.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(stat.modelName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(4.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StatusPill("👍 ${stat.upVotes}", MaterialTheme.colorScheme.tertiary)
                                            StatusPill("👎 ${stat.downVotes}", MaterialTheme.colorScheme.error)
                                            StatusPill("🏆 ${stat.arenaWins}/${stat.arenaMatches}", MaterialTheme.colorScheme.secondary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        GlassSectionCard {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Arena: ${AppConstants.GEMINI_PRIMARY_MODEL} vs ${AppConstants.GEMINI_FALLBACK_MODEL}", style = MaterialTheme.typography.titleMedium)
                                OutlinedTextField(
                                    value = arenaPrompt,
                                    onValueChange = { arenaPrompt = it },
                                    label = { Text(if (strings.isArabic) "أدخل سؤال المقارنة" else "Enter comparison prompt") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth().testTag("arena_prompt_input")
                                )
                                Button(
                                    onClick = { vm.runArenaBattle(arenaPrompt, AppConstants.GEMINI_PRIMARY_MODEL, AppConstants.GEMINI_FALLBACK_MODEL) },
                                    enabled = !arena.running && arenaPrompt.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth().testTag("arena_run_button")
                                ) {
                                    if (arena.running) {
                                        CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Rounded.CompareArrows, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.runArena)
                                    }
                                }
                            }
                        }
                    }

                    if (arena.responseA.isNotBlank() || arena.responseB.isNotBlank()) {
                        item {
                            GlassSectionCard {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatusPill("Model A: ${arena.modelAId}", MaterialTheme.colorScheme.primary)
                                    RichMarkdownContent(arena.responseA, copyLabel = strings.copyCode, copiedLabel = strings.copied)
                                    if (!arena.running && !arena.voted) {
                                        Button(onClick = { vm.voteArenaWinner(arena.modelAId) }, modifier = Modifier.fillMaxWidth()) {
                                            Text(strings.voteLeft)
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            GlassSectionCard {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatusPill("Model B: ${arena.modelBId}", MaterialTheme.colorScheme.secondary)
                                    RichMarkdownContent(arena.responseB, copyLabel = strings.copyCode, copiedLabel = strings.copied)
                                    if (!arena.running && !arena.voted) {
                                        OutlinedButton(onClick = { vm.voteArenaWinner(arena.modelBId) }, modifier = Modifier.fillMaxWidth()) {
                                            Text(strings.voteRight)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            2 -> {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (feedbacks.isEmpty()) {
                        item {
                            EmptyStateView(
                                title = strings.feedbacksTab,
                                subtitle = if (strings.isArabic) "لا توجد تقييمات مسجلة بعد." else "No evaluations submitted yet.",
                                icon = Icons.Rounded.RateReview
                            )
                        }
                    } else {
                        items(feedbacks.sortedByDescending { it.createdAt?.seconds ?: 0L }, key = { it.id }) { fb ->
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (fb.rating >= 0) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbDown,
                                        contentDescription = null,
                                        tint = if (fb.rating >= 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(fb.modelId, style = MaterialTheme.typography.titleMedium)
                                        if (fb.comment.isNotBlank()) Text(fb.comment, style = MaterialTheme.typography.bodyMedium)
                                        if (fb.tags.isNotEmpty()) {
                                            Spacer(Modifier.height(4.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                fb.tags.forEach { t -> StatusPill(t, MaterialTheme.colorScheme.secondary) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
