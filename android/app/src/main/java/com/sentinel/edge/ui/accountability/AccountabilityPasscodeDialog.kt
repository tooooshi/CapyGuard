package com.sentinel.edge.ui.accountability

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sentinel.edge.policy.AccountabilityPasscodeManager

/**
 * AccountabilityPasscodeDialog
 * 
 * Jetpack Compose dialog requiring the trusted partner's passcode before any
 * anti-tamper restrictions can be relaxed, uninstalled, or disabled.
 */
@Composable
fun AccountabilityPasscodeDialog(
    accountabilityManager: AccountabilityPasscodeManager,
    isSettingNewPasscode: Boolean = false,
    onDismiss: () -> Unit,
    onPasscodeSuccess: () -> Unit
) {
    var passcodeInput by remember { mutableStateOf("") }
    var partnerNameInput by remember { mutableStateOf(if (isSettingNewPasscode) "Trusted Partner" else accountabilityManager.getPartnerName()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isProcessing by remember { mutableStateOf(false) }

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
                        "Have a trusted friend, spouse, or mentor set a 4–6 digit passcode. You will not be able to uninstall or reset the phone without them."
                    else
                        "This device is locked under Accountability by ${accountabilityManager.getPartnerName()}. Hand the phone to them to enter their passcode.",
                    fontSize = 12.sp,
                    color = Color(0xFFA8A29E),
                    lineHeight = 16.sp
                )

                Spacer(modifier = Modifier.height(16.dp))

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
                }

                OutlinedTextField(
                    value = passcodeInput,
                    onValueChange = { if (it.length <= 8) passcodeInput = it },
                    label = { Text(if (isSettingNewPasscode) "Set 4–6 Digit Passcode" else "Enter Partner Passcode") },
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
                            if (passcodeInput.length < 4) {
                                errorMessage = "Passcode must be at least 4 digits."
                                return@Button
                            }

                            if (isSettingNewPasscode) {
                                val success = accountabilityManager.armLockdown(passcodeInput, partnerNameInput)
                                if (success) {
                                    onPasscodeSuccess()
                                } else {
                                    errorMessage = "Failed to store passcode."
                                }
                            } else {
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
