package com.sentinel.edge.ui.feedback

import androidx.compose.foundation.BorderStroke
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
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.learning.VectorStoreRepository
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

/**
 * BlockedContentFeedbackDialog
 *
 * CapyGuard Zen Jetpack Compose dialog allowing users to calibrate the edge ML engine:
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
            containerColor = Color(0xFF1C1917),
            titleContentColor = Color(0xFFFEF3C7),
            textContentColor = Color(0xFFA8A29E),
            title = { Text("No Recent Interception", fontWeight = FontWeight.Bold) },
            text = { Text("There are no recent content blocks recorded in this session to review.") },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text("Close", color = Color(0xFFF59E0B))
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

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF1C1917) // Warm Capybara Stone Dark
            ),
            border = BorderStroke(1.dp, Color(0xFF78350F)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Text(
                    text = "🍊 Review Blocked Content",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFEF3C7)
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Your feedback calibrates on-device k-NN vector memory with zero cloud egress.",
                    fontSize = 12.sp,
                    color = Color(0xFFA8A29E)
                )

                Spacer(modifier = Modifier.height(16.dp))

                Surface(
                    color = Color(0xFF12100E),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFF292524)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "App: ${lastBlocked.sourcePackage}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFE7E5E4)
                            )
                            Text(
                                text = formattedTime,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF78716C)
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Trigger: ${lastBlocked.reason}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFFCD34D)
                        )

                        if (lastBlocked.similarityScore > 0f) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Vector Similarity: ${"%.1f".format(lastBlocked.similarityScore * 100)}%",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFF59E0B)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                if (feedbackStatus != null) {
                    Text(
                        text = feedbackStatus!!,
                        fontSize = 12.sp,
                        color = Color(0xFF4ADE80),
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                if (!isProcessing) {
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
                                        feedbackStatus = "Fast-path text rule triggered this block."
                                        onFeedbackProcessed("Fast-path text rule noted.")
                                    }
                                    isProcessing = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF292524),
                                contentColor = Color(0xFFE7E5E4)
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Not NSFW\n(Unlearn)",
                                fontSize = 12.sp,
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
                                containerColor = Color(0xFFD97706),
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
                        Text("Close", color = Color(0xFFA8A29E))
                    }
                } else {
                    CircularProgressIndicator(
                        color = Color(0xFFF59E0B),
                        modifier = Modifier
                            .size(36.dp)
                            .align(Alignment.CenterHorizontally)
                    )
                }
            }
        }
    }
}
