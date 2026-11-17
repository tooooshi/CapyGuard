package com.sentinel.edge.ui.accountability

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sentinel.edge.policy.AccountabilityPasscodeManager
import java.security.SecureRandom

/**
 * AccountabilityPasscodeDialog
 *
 * Jetpack Compose dialog requiring the trusted partner's passcode or offline HMAC-SHA256
 * unlock token before any anti-tamper restrictions can be relaxed, uninstalled, or disabled.
 */
@Composable
fun AccountabilityPasscodeDialog(
    accountabilityManager: AccountabilityPasscodeManager,
    isSettingNewPasscode: Boolean = false,
    onDismiss: () -> Unit,
    onPasscodeSuccess: () -> Unit
) {
    val context = LocalContext.current
    var passcodeInput by remember { mutableStateOf("") }
    var partnerNameInput by remember { mutableStateOf(if (isSettingNewPasscode) "Trusted Partner" else accountabilityManager.getPartnerName()) }
    var remoteSecretInput by remember { mutableStateOf("") }
    var useOfflineTokenMode by remember { mutableStateOf(false) }
    var challengeCode by remember { mutableStateOf(AccountabilityPasscodeManager.generateChallenge()) }
    var tokenInput by remember { mutableStateOf("") }
    var statusInfo by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val hasRemoteSecret = remember { accountabilityManager.hasRemoteSecret() }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1917)), // Warm Stone / Capybara Dark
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
                    text = if (isSettingNewPasscode) "Arm Accountability Partner Lock" else "Partner Passcode Required",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFEF3C7) // Warm cream
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (isSettingNewPasscode)
                        "Have a trusted friend, spouse, or mentor set a 4–6 digit passcode (and optional remote secret for offline Partner Portal unlock tokens)."
                    else
                        "This device is locked under Accountability by ${accountabilityManager.getPartnerName()}. Enter their PIN or an offline Partner Portal unlock token.",
                    fontSize = 12.sp,
                    color = Color(0xFFA8A29E),
                    lineHeight = 16.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (isSettingNewPasscode) {
                    OutlinedTextField(
                        value = partnerNameInput,
                        onValueChange = { partnerNameInput = it },
                        label = { Text("Partner Name / Relationship") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFD97706),
                            unfocusedBorderColor = Color(0xFF44403C),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = passcodeInput,
                        onValueChange = { if (it.length <= 8) passcodeInput = it },
                        label = { Text("Set 4–6 Digit Passcode") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFD97706),
                            unfocusedBorderColor = Color(0xFF44403C),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = remoteSecretInput,
                        onValueChange = { remoteSecretInput = it },
                        label = { Text("Optional Remote Secret (min 8 chars)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFD97706),
                            unfocusedBorderColor = Color(0xFF44403C),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Share secret with partner for offline unlock",
                            fontSize = 11.sp,
                            color = Color(0xFF78716C)
                        )
                        TextButton(
                            onClick = {
                                val bytes = ByteArray(6).apply { SecureRandom().nextBytes(this) }
                                remoteSecretInput = "CAPY-${bytes.joinToString("") { "%02X".format(it) }}"
                            }
                        ) {
                            Text("Generate", fontSize = 11.sp, color = Color(0xFFFBBF24))
                        }
                    }
                } else {
                    if (hasRemoteSecret) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilterChip(
                                selected = !useOfflineTokenMode,
                                onClick = {
                                    useOfflineTokenMode = false
                                    errorMessage = null
                                },
                                label = { Text("Partner PIN", fontSize = 12.sp) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = useOfflineTokenMode,
                                onClick = {
                                    useOfflineTokenMode = true
                                    errorMessage = null
                                },
                                label = { Text("Offline Token", fontSize = 12.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (!useOfflineTokenMode) {
                        OutlinedTextField(
                            value = passcodeInput,
                            onValueChange = { if (it.length <= 8) passcodeInput = it },
                            label = { Text("Enter Partner Passcode") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFFD97706),
                                unfocusedBorderColor = Color(0xFF44403C),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Surface(
                            color = Color(0xFF12100E),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "Challenge (send to partner):",
                                    fontSize = 11.sp,
                                    color = Color(0xFFA8A29E)
                                )
                                Text(
                                    text = challengeCode,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFDE68A)
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    TextButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("CapyGuard Challenge", challengeCode))
                                            statusInfo = "Challenge copied to clipboard."
                                        }
                                    ) {
                                        Text("Copy", fontSize = 11.sp, color = Color(0xFFFBBF24))
                                    }
                                    TextButton(
                                        onClick = {
                                            challengeCode = AccountabilityPasscodeManager.generateChallenge()
                                            statusInfo = "Challenge refreshed."
                                        }
                                    ) {
                                        Text("Refresh", fontSize = 11.sp, color = Color(0xFFA8A29E))
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = tokenInput,
                            onValueChange = { if (it.length <= 12) tokenInput = it },
                            label = { Text("8-Digit Offline Unlock Token") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFFD97706),
                                unfocusedBorderColor = Color(0xFF44403C),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (statusInfo != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = statusInfo!!,
                        color = Color(0xFF6EE7B7),
                        fontSize = 11.sp
                    )
                }

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorMessage!!,
                        color = Color(0xFFF87171),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = Color(0xFFA8A29E))
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = {
                            if (isSettingNewPasscode) {
                                if (passcodeInput.length < 4) {
                                    errorMessage = "Passcode must be at least 4 digits."
                                    return@Button
                                }
                                if (remoteSecretInput.isNotBlank() && remoteSecretInput.trim().length < 8) {
                                    errorMessage = "Remote secret must be at least 8 characters (or leave blank)."
                                    return@Button
                                }
                                val success = accountabilityManager.armLockdown(
                                    passcode = passcodeInput,
                                    partnerName = partnerNameInput,
                                    remoteSecret = remoteSecretInput.takeIf { it.isNotBlank() }
                                )
                                if (success) {
                                    onPasscodeSuccess()
                                } else {
                                    errorMessage = "Failed to store passcode."
                                }
                            } else if (useOfflineTokenMode) {
                                val verification = accountabilityManager.verifyChallengeToken(challengeCode, tokenInput)
                                if (verification.isValid) {
                                    accountabilityManager.disarmLockdownWithToken(challengeCode, tokenInput)
                                    onPasscodeSuccess()
                                } else {
                                    errorMessage = verification.errorMessage ?: "Incorrect offline unlock token."
                                }
                            } else {
                                if (passcodeInput.length < 4) {
                                    errorMessage = "Passcode must be at least 4 digits."
                                    return@Button
                                }
                                val verification = accountabilityManager.verifyPasscode(passcodeInput)
                                if (verification.isValid) {
                                    accountabilityManager.disarmLockdown(passcodeInput)
                                    onPasscodeSuccess()
                                } else {
                                    errorMessage = verification.errorMessage ?: "Incorrect partner passcode."
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)) // Warm Amber
                    ) {
                        Text(if (isSettingNewPasscode) "Arm Lockdown" else "Verify & Unlock")
                    }
                }
            }
        }
    }
}
