package com.sentinel.edge.ui.feedback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sentinel.edge.decision.DecisionTrigger
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.learning.RemovalResult
import com.sentinel.edge.learning.VectorStoreRepository
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

/**
 * BlockedContentFeedbackDialog
 * 
 * Production Jetpack Compose dialog allowing users to calibrate the edge ML engine:
 * - 'Not NSFW' (False Positive): Removes closest matching embedding from VectorMemoryDatabase.
 * - 'Definitely NSFW' (True Positive): Ingests current frame's 512-dim embedding with confirmation label.
 */
@Composable
fun BlockedContentFeedbackDialog(
    lastBlocked: LastBlockedItem?,
    vectorStore: VectorStoreRepository,
    onDismiss: () -> Unit,
    onFeedbackProcessed: (String) -> Unit
) {
    if (lastBlocked == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("No Recent Interception") },
            text = { Text("There are no recent content blocks recorded in memory to review.") },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("OK") }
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

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF0F172A) // Slate-900
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                // Header
                Text(
                    text = "Review Blocked Content",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Your feedback calibrates on-device k-NN vector memory with zero cloud egress.",
                    fontSize = 13.sp,
                    color = Color(0xFF94A3B8)
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Detail Box
                Surface(
                    color = Color(0xFF1E293B),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "App: ${lastBlocked.sourcePackage}",
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFE2E8F0)
                            )
                            Text(
                                text = formattedTime,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF64748B)
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Reason: ${lastBlocked.reason}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFF87171)
                        )

                        if (lastBlocked.similarityScore > 0f) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Vector Similarity: ${"%.3f".format(lastBlocked.similarityScore)}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF38BDF8)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                if (feedbackStatus != null) {
                    Text(
                        text = feedbackStatus!!,
                        fontSize = 13.sp,
                        color = Color(0xFF4ADE80),
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                // Action Buttons
                if (!isProcessing) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Option A: False Positive (Not NSFW)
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
                                            "No conflicting vector found in local memory (was TFLite/Fast-path block)."
                                        }
                                        feedbackStatus = msg
                                        onFeedbackProcessed(msg)
                                    } else {
                                        feedbackStatus = "Fast-path text block; no visual embedding stored."
                                        onFeedbackProcessed("Fast-path text block.")
                                    }
                                    isProcessing = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF334155),
                                contentColor = Color.White
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Not NSFW\n(False Positive)",
                                fontSize = 12.sp,
                                maxLines = 2
                            )
                        }

                        // Option B: True Positive (Definitely NSFW)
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
                                containerColor = Color(0xFFDC2626), // Alert Red
                                contentColor = Color.White
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Definitely NSFW\n(Reinforce)",
                                fontSize = 12.sp,
                                maxLines = 2
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Close", color = Color(0xFF94A3B8))
                    }
                } else {
                    CircularProgressIndicator(
                        color = Color(0xFF38BDF8),
                        modifier = Modifier
                            .size(36.dp)
                            .align(Alignment.CenterHorizontally)
                    )
                }
            }
        }
    }
}
