package com.sentinel.edge.ui.accountability

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sentinel.edge.policy.AccountabilityPasscodeManager
import com.sentinel.edge.ui.theme.CapyGuardColors
import java.security.SecureRandom
import java.util.Locale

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
    var confirmPasscodeInput by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    var partnerNameInput by remember {
        mutableStateOf(if (isSettingNewPasscode) "Trusted Partner" else accountabilityManager.getPartnerName())
    }
    var remoteSecretInput by remember { mutableStateOf("") }
    var secretSavedConfirmed by remember { mutableStateOf(false) }
    var useOfflineTokenMode by remember { mutableStateOf(false) }
    var challengeCode by remember { mutableStateOf(AccountabilityPasscodeManager.generateChallenge()) }
    var tokenInput by remember { mutableStateOf("") }
    var statusInfo by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val hasRemoteSecret = remember { accountabilityManager.hasRemoteSecret() }
    val pinVisualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation()

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        focusedTextColor = MaterialTheme.colorScheme.onPrimary,
        unfocusedTextColor = MaterialTheme.colorScheme.onPrimary,
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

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
                    text = if (isSettingNewPasscode) "Set Partner Lock" else "Partner PIN Required",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (isSettingNewPasscode) {
                        "Have a trusted friend, spouse, or mentor set a 4–6 digit PIN (and optional remote secret for offline unlock tokens)."
                    } else {
                        "This device is locked by ${accountabilityManager.getPartnerName()}. Enter their PIN${if (hasRemoteSecret) " or an offline unlock token" else ""}."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (isSettingNewPasscode) {
                    OutlinedTextField(
                        value = partnerNameInput,
                        onValueChange = { partnerNameInput = it },
                        label = { Text("Partner Name / Relationship") },
                        singleLine = true,
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = passcodeInput,
                        onValueChange = { raw ->
                            passcodeInput = raw.filter(Char::isDigit).take(6)
                            errorMessage = null
                        },
                        label = { Text("Set 4–6 Digit PIN") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = pinVisualTransformation,
                        trailingIcon = {
                            TextButton(onClick = { showPin = !showPin }) {
                                Text(
                                    text = if (showPin) "Hide" else "Show",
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
                        value = confirmPasscodeInput,
                        onValueChange = { raw ->
                            confirmPasscodeInput = raw.filter(Char::isDigit).take(6)
                            errorMessage = null
                        },
                        label = { Text("Confirm 4–6 Digit PIN") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = pinVisualTransformation,
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = remoteSecretInput,
                        onValueChange = {
                            remoteSecretInput = it
                            secretSavedConfirmed = false
                            errorMessage = null
                        },
                        label = { Text("Optional Remote Secret (min 8 chars)") },
                        singleLine = true,
                        colors = textFieldColors,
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
                            style = MaterialTheme.typography.bodySmall,
                            color = CapyGuardColors.OnSurfaceSubtle,
                            modifier = Modifier.weight(1f)
                        )
                        if (remoteSecretInput.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(
                                        ClipData.newPlainText("CapyGuard Remote Secret", remoteSecretInput.trim())
                                    )
                                    statusInfo = "Remote secret copied to clipboard."
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = "Copy",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CapyGuardColors.SuccessText
                                )
                            }
                        }
                        TextButton(
                            onClick = {
                                val bytes = ByteArray(6).apply { SecureRandom().nextBytes(this) }
                                val generated = "CAPY-${bytes.joinToString("") { String.format(Locale.US, "%02X", it) }}"
                                remoteSecretInput = generated
                                secretSavedConfirmed = false
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("CapyGuard Remote Secret", generated))
                                statusInfo = "Secret generated & copied to clipboard."
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Generate",
                                style = MaterialTheme.typography.labelMedium,
                                color = CapyGuardColors.WarningLight
                            )
                        }
                    }

                    if (remoteSecretInput.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { secretSavedConfirmed = !secretSavedConfirmed }
                        ) {
                            Checkbox(
                                checked = secretSavedConfirmed,
                                onCheckedChange = { secretSavedConfirmed = it }
                            )
                            Text(
                                text = "I shared or saved this secret with my partner (it won't be shown again)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
                                label = { Text("Partner PIN", style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                            FilterChip(
                                selected = useOfflineTokenMode,
                                onClick = {
                                    useOfflineTokenMode = true
                                    errorMessage = null
                                },
                                label = { Text("Offline Token", style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (!useOfflineTokenMode) {
                        OutlinedTextField(
                            value = passcodeInput,
                            onValueChange = { raw ->
                                passcodeInput = raw.filter(Char::isDigit).take(8)
                                errorMessage = null
                            },
                            label = { Text("Enter Partner PIN") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = pinVisualTransformation,
                            trailingIcon = {
                                TextButton(onClick = { showPin = !showPin }) {
                                    Text(
                                        text = if (showPin) "Hide" else "Show",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CapyGuardColors.WarningLight
                                    )
                                }
                            },
                            colors = textFieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "Challenge (send to partner):",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = challengeCode,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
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
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Copy", style = MaterialTheme.typography.labelMedium, color = CapyGuardColors.WarningLight)
                                    }
                                    TextButton(
                                        onClick = {
                                            challengeCode = AccountabilityPasscodeManager.generateChallenge()
                                            statusInfo = "Challenge refreshed."
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Refresh", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = tokenInput,
                            onValueChange = { raw ->
                                tokenInput = raw.filter(Char::isDigit).take(8)
                                errorMessage = null
                            },
                            label = { Text("8-Digit Offline Unlock Token") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = textFieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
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

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = {
                            if (isSettingNewPasscode) {
                                if (passcodeInput.length < 4) {
                                    errorMessage = "PIN must be at least 4 digits."
                                    return@Button
                                }
                                if (passcodeInput != confirmPasscodeInput) {
                                    errorMessage = "PINs do not match. Check both fields."
                                    return@Button
                                }
                                if (remoteSecretInput.isNotBlank() && remoteSecretInput.trim().length < 8) {
                                    errorMessage = "Remote secret must be at least 8 characters (or leave blank)."
                                    return@Button
                                }
                                if (remoteSecretInput.isNotBlank() && !secretSavedConfirmed) {
                                    errorMessage = "Confirm you saved or shared the Remote Secret first (or clear it)."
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
                                    errorMessage = "Failed to store PIN."
                                }
                            } else if (useOfflineTokenMode) {
                                if (tokenInput.length != 8) {
                                    errorMessage = "Enter an 8-digit unlock token."
                                    return@Button
                                }
                                val verification = accountabilityManager.verifyChallengeToken(challengeCode, tokenInput)
                                if (verification.isValid) {
                                    accountabilityManager.disarmLockdownWithToken(challengeCode, tokenInput)
                                    onPasscodeSuccess()
                                } else {
                                    errorMessage = verification.errorMessage ?: "Incorrect offline unlock token."
                                }
                            } else {
                                if (passcodeInput.length < 4) {
                                    errorMessage = "PIN must be at least 4 digits."
                                    return@Button
                                }
                                val verification = accountabilityManager.verifyPasscode(passcodeInput)
                                if (verification.isValid) {
                                    accountabilityManager.disarmLockdown(passcodeInput)
                                    onPasscodeSuccess()
                                } else {
                                    errorMessage = verification.errorMessage ?: "Incorrect partner PIN."
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (isSettingNewPasscode) "Arm Lock" else "Verify & Unlock")
                    }
                }
            }
        }
    }
}
