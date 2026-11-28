package com.sentinel.edge.ui.accountability

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sentinel.edge.policy.AccountabilityPasscodeManager
import com.sentinel.edge.ui.theme.CapyGuardColors

/**
 * Offline Partner Token Generator dialog.
 * Allows an accountability partner to compute an 8-digit unlock token from a friend's
 * shared Remote Secret (CAPY-...) and Challenge Code (CG1-...) completely offline.
 */
@Composable
fun PartnerTokenGeneratorDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var secretInput by remember { mutableStateOf("") }
    var challengeInput by remember { mutableStateOf("") }
    var generatedToken by remember { mutableStateOf<String?>(null) }
    var statusInfo by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        focusedTextColor = MaterialTheme.colorScheme.onPrimary,
        unfocusedTextColor = MaterialTheme.colorScheme.onPrimary,
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    fun readClipboardText(): String? {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()?.trim()
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                    text = "Generate Offline Token",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Enter your friend's Shared Remote Secret and their current Challenge Code to compute an 8-digit one-time unlock token.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = secretInput,
                    onValueChange = {
                        secretInput = it
                        generatedToken = null
                        errorMessage = null
                    },
                    label = { Text("Friend's Remote Secret (CAPY-...)") },
                    singleLine = true,
                    trailingIcon = {
                        TextButton(
                            onClick = {
                                readClipboardText()?.let {
                                    secretInput = it
                                    generatedToken = null
                                    errorMessage = null
                                }
                            }
                        ) {
                            Text(
                                text = "Paste",
                                style = MaterialTheme.typography.labelMedium,
                                color = CapyGuardColors.WarningLight
                            )
                        }
                    },
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = challengeInput,
                    onValueChange = {
                        challengeInput = it
                        generatedToken = null
                        errorMessage = null
                    },
                    label = { Text("Friend's Challenge (CG1-...)") },
                    singleLine = true,
                    trailingIcon = {
                        TextButton(
                            onClick = {
                                readClipboardText()?.let {
                                    challengeInput = it
                                    generatedToken = null
                                    errorMessage = null
                                }
                            }
                        ) {
                            Text(
                                text = "Paste",
                                style = MaterialTheme.typography.labelMedium,
                                color = CapyGuardColors.WarningLight
                            )
                        }
                    },
                    colors = textFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                if (generatedToken != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = "8-Digit Unlock Token",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = generatedToken!!,
                                fontSize = 24.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Valid for the friend's current 10–20 minute challenge window.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CapyGuardColors.OnSurfaceSubtle
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(
                                onClick = {
                                    val clipboard =
                                        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(
                                        ClipData.newPlainText("CapyGuard Unlock Token", generatedToken!!)
                                    )
                                    statusInfo = "8-digit token copied to clipboard."
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = "Copy 8-Digit Token",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CapyGuardColors.SuccessText
                                )
                            }
                        }
                    }
                }

                if (statusInfo != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = statusInfo!!,
                        color = CapyGuardColors.SuccessText,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Close", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))

                    Button(
                        onClick = {
                            statusInfo = null
                            if (secretInput.trim().length < 8) {
                                errorMessage = "Enter a valid Remote Secret (at least 8 characters)."
                                return@Button
                            }
                            val token = AccountabilityPasscodeManager.generateUnlockToken(
                                secret = secretInput,
                                rawChallenge = challengeInput
                            )
                            if (token == null) {
                                errorMessage = "Invalid Challenge Code (expected CG1-XXXXXXXX-BUCKET)."
                                generatedToken = null
                            } else {
                                errorMessage = null
                                generatedToken = token
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Compute Token")
                    }
                }
            }
        }
    }
}
