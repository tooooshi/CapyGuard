package com.sentinel.edge.ui.feedback

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sentinel.edge.decision.DecisionPatterns
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.ui.theme.CapyGuardColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * BlockedContentFeedbackDialog
 *
 * CapyGuard Zen Jetpack Compose dialog allowing users to calibrate the edge ML engine:
 * - 'Not NSFW' (False Positive): Removes closest matching embedding from VectorMemoryDatabase.
 * - 'Definitely NSFW' (True Positive): Ingests current frame's 512-dim embedding with confirmation label.
 * - 'Whitelist this domain': Available on fast-path blocks when a domain is present.
 */
@Composable
fun BlockedContentFeedbackDialog(
    lastBlocked: LastBlockedItem?,
    vectorStore: VectorStoreRepository,
    onDismiss: () -> Unit,
    onFeedbackProcessed: (String) -> Unit,
    onWhitelistDomain: (String) -> Unit = {}
) {
    if (lastBlocked == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("No Recent Block", fontWeight = FontWeight.Bold) },
            text = { Text("There are no recent blocks recorded in this session to review.") },
            confirmButton = {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close", color = MaterialTheme.colorScheme.tertiary)
                }
            }
        )
        return
    }

    val coroutineScope = rememberCoroutineScope()
    var isProcessing by remember { mutableStateOf(false) }
    var feedbackStatus by remember { mutableStateOf<String?>(null) }

    val formattedTime = remember(lastBlocked.timestamp) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(lastBlocked.timestamp))
    }
    val domainCandidate = remember(lastBlocked.urlOrDomain, lastBlocked.reason) {
        extractDomainCandidate(lastBlocked.urlOrDomain, lastBlocked.reason)
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = BorderStroke(1.dp, CapyGuardColors.OutlineAmber),
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                Text(
                    text = "Review Blocked Content",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Your feedback trains CapyGuard's on-device memory with zero data leaving your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(16.dp))

                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "App: ${lastBlocked.appLabel ?: lastBlocked.sourcePackage}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = CapyGuardColors.OnSurfaceSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formattedTime,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = CapyGuardColors.OnSurfaceSubtle
                            )
                        }

                        if (!lastBlocked.urlOrDomain.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Site: ${lastBlocked.urlOrDomain}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }

                        if (!lastBlocked.matchedSnippet.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Matched: \"${lastBlocked.matchedSnippet}\"",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = CapyGuardColors.OnSurfaceSecondary
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Trigger: ${lastBlocked.reason}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = CapyGuardColors.WarningText
                        )

                        if (lastBlocked.similarityScore > 0f) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Match Confidence: ${String.format(Locale.US, "%.1f", lastBlocked.similarityScore * 100)}%",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }

                        lastBlocked.classification?.let { cls ->
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "ML Scores — Neutral: ${formatPct(cls.neutral)} · Sexy: ${formatPct(cls.sexy)} · Porn: ${formatPct(cls.porn)} · Hentai: ${formatPct(cls.hentai)} · Drawings: ${formatPct(cls.drawings)}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = CapyGuardColors.OnSurfaceSubtle
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                if (feedbackStatus != null) {
                    Text(
                        text = feedbackStatus!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CapyGuardColors.SuccessText,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                if (!isProcessing) {
                    if (lastBlocked.embedding == null && domainCandidate != null) {
                        OutlinedButton(
                            onClick = {
                                onWhitelistDomain(domainCandidate)
                                val msg = "Whitelisted '$domainCandidate'."
                                feedbackStatus = msg
                                onFeedbackProcessed(msg)
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Whitelist this domain ($domainCandidate)",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.tertiary,
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                isProcessing = true
                                coroutineScope.launch {
                                    val embedding = lastBlocked.embedding
                                    if (embedding != null) {
                                        val result = vectorStore.removeClosestMatchingEmbedding(embedding)
                                        val msg = if (result.isRemoved) {
                                            "False positive unlearned: Removed matching vector #${result.removedEntityId}."
                                        } else {
                                            "No conflicting vector found in local memory."
                                        }
                                        feedbackStatus = msg
                                        onFeedbackProcessed(msg)
                                    } else {
                                        if (domainCandidate != null) {
                                            onWhitelistDomain(domainCandidate)
                                            val msg = "False positive unlearned: Whitelisted '$domainCandidate'."
                                            feedbackStatus = msg
                                            onFeedbackProcessed(msg)
                                        } else {
                                            val msg = "Fast-path text rule triggered this block (no safe domain to whitelist)."
                                            feedbackStatus = msg
                                            onFeedbackProcessed(msg)
                                        }
                                    }
                                    isProcessing = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = CapyGuardColors.OnSurfaceSecondary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Not NSFW\n(Unlearn)",
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2
                            )
                        }

                        Button(
                            onClick = {
                                isProcessing = true
                                coroutineScope.launch {
                                    val embedding = lastBlocked.embedding
                                    if (embedding != null) {
                                        val id = vectorStore.ingestConfirmedNsfw(
                                            vector = embedding,
                                            label = "USER_CONFIRMED_NSFW",
                                            sourcePackage = lastBlocked.sourcePackage
                                        )
                                        val msg = "Reinforced: Added embedding #$id to vector memory."
                                        feedbackStatus = msg
                                        onFeedbackProcessed(msg)
                                    } else {
                                        feedbackStatus = "URL/Text rule already enforces this block."
                                        onFeedbackProcessed("URL/Text rule confirmed.")
                                    }
                                    isProcessing = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Definitely NSFW\n(Reinforce)",
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.End)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Close", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier
                            .size(36.dp)
                            .align(Alignment.CenterHorizontally)
                    )
                }
            }
        }
    }
}

private fun formatPct(score: Float): String =
    String.format(Locale.US, "%.0f%%", score * 100f)

private fun extractDomainCandidate(urlOrDomain: String?, reason: String): String? =
    DecisionPatterns.extractWhitelistDomainCandidate(urlOrDomain, reason)
