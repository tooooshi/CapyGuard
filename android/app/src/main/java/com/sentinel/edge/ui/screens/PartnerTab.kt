package com.sentinel.edge.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sentinel.edge.policy.PolicyStatus
import com.sentinel.edge.policy.WebhookPayloadFormatter
import com.sentinel.edge.ui.accountability.PartnerTokenGeneratorDialog
import com.sentinel.edge.ui.theme.CapyGuardColors

@Composable
fun PartnerTab(
    policyStatus: PolicyStatus,
    webhookEnabled: Boolean,
    webhookUrlInput: String,
    webhookLastStatus: String,
    onOpenAccountabilityDialog: () -> Unit,
    onToggleWebhook: (Boolean) -> Unit,
    onUpdateWebhookUrl: (String) -> Unit,
    onSaveAndTestWebhook: () -> Unit,
    onExportRules: () -> Unit,
    onImportRules: () -> Unit
) {
    val detectedWebhookFormat = WebhookPayloadFormatter.detectFormat(webhookUrlInput)
    var showTokenGeneratorDialog by remember { mutableStateOf(false) }

    if (showTokenGeneratorDialog) {
        PartnerTokenGeneratorDialog(onDismiss = { showTokenGeneratorDialog = false })
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Accountability Partner Lock
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SectionHeader(title = "Accountability Partner Lock")
                        Text(
                            text = if (policyStatus.isAccountabilityArmed) {
                                "LOCKED: ${policyStatus.partnerName.uppercase()}"
                            } else {
                                "UNARMED"
                            },
                            color = if (policyStatus.isAccountabilityArmed) {
                                CapyGuardColors.WarningLight
                            } else {
                                CapyGuardColors.OnSurfaceSubtle
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = if (policyStatus.isAccountabilityArmed) {
                            "Partner PIN active (${policyStatus.partnerName}). Settings and filter rules cannot be weakened without their PIN."
                        } else {
                            "Have a trusted friend, partner, or mentor set a 4–6 digit PIN so you stay accountable to your goals."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = onOpenAccountabilityDialog,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (policyStatus.isAccountabilityArmed) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (policyStatus.isAccountabilityArmed) {
                                "Verify Partner PIN / Unlock"
                            } else {
                                "Set Accountability Partner Lock"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (policyStatus.isAccountabilityArmed) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = { showTokenGeneratorDialog = true },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "Generate Offline Token for a Friend",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        // 2. Partner Alerts (Optional)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SectionHeader(title = "Partner Alerts (Optional)")
                        Text(
                            text = if (webhookEnabled) detectedWebhookFormat.name else "OFF",
                            color = if (webhookEnabled) CapyGuardColors.SuccessLight else CapyGuardColors.OnSurfaceSubtle,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Private status pings only: sends event type and time to your ntfy, Discord, Slack, or webhook URL. No URLs, text, or images ever leave your phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "Enable Tamper & 12h Heartbeat Alerts",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CapyGuardColors.OnSurfaceSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = webhookEnabled,
                            onCheckedChange = onToggleWebhook,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary,
                                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = webhookUrlInput,
                        onValueChange = onUpdateWebhookUrl,
                        label = {
                            Text(
                                text = "Webhook URL (ntfy.sh, Discord, Slack, HTTPS)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        singleLine = true,
                        colors = capyOutlinedTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = onSaveAndTestWebhook,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "Save & Send Test Ping",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Last status: $webhookLastStatus",
                        style = MaterialTheme.typography.labelSmall,
                        color = CapyGuardColors.OnSurfaceSubtle
                    )
                }
            }
        }

        // 3. Backup / Restore Rules
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    SectionHeader(title = "Backup / Restore Rules")
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Save a copy of your blocked terms, safe sites, and protection toggles, or restore from a backup.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onExportRules,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Export Rules",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        OutlinedButton(
                            onClick = onImportRules,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Import Rules",
                                style = MaterialTheme.typography.labelMedium,
                                color = CapyGuardColors.SuccessText
                            )
                        }
                    }
                }
            }
        }
    }
}
