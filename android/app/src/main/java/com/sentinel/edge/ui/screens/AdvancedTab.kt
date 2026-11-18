package com.sentinel.edge.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sentinel.edge.policy.PolicyStatus
import com.sentinel.edge.ui.theme.CapyGuardColors

@Composable
fun AdvancedTab(
    clipboardManager: ClipboardManager,
    vectorCount: Int,
    selfTestChecks: List<Pair<String, Boolean>>,
    policyStatus: PolicyStatus,
    onRunSevenPointSelfTest: () -> Unit,
    onSimulateIgBikiniBlock: () -> Unit,
    onOpenFeedbackDialog: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    var showAdvancedAdbSection by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Self-Test & Simulator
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
                        SectionHeader(title = "Self-Test & Simulator")
                        if (selfTestChecks.isNotEmpty()) {
                            val passed = selfTestChecks.count { it.second }
                            Text(
                                text = "$passed/${selfTestChecks.size} PASSED",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (passed == selfTestChecks.size) {
                                    CapyGuardColors.SuccessLight
                                } else {
                                    CapyGuardColors.WarningLight
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Safely verify all detection layers on your phone (Instagram/FB AI alt-text, 512-dim bikini skin-cluster vision, Whitelist priority & Room k-NN memory) without opening NSFW content.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRunSevenPointSelfTest,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Run 7-Point Self-Test",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                textAlign = TextAlign.Center
                            )
                        }

                        OutlinedButton(
                            onClick = onSimulateIgBikiniBlock,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Simulate IG Bikini Block",
                                style = MaterialTheme.typography.labelMedium,
                                color = CapyGuardColors.WarningText,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    if (selfTestChecks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                selfTestChecks.forEach { (label, passed) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = CapyGuardColors.OnSurfaceSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (passed) "PASS ✓" else "CHECK !",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (passed) CapyGuardColors.SuccessLight else CapyGuardColors.WarningLight
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. AI & Vector Memory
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
                        SectionHeader(title = "AI & Vector Memory")
                        Text(
                            text = "$vectorCount STORED",
                            style = MaterialTheme.typography.labelSmall,
                            color = CapyGuardColors.SuccessLight
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "MobileNetV2 NSFW CNN + 512-Dim Vector",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "On-device neural classifier (5 classes) paired with 8x8 spatial k-NN embeddings in Room SQLite.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "CNN + kNN",
                                style = MaterialTheme.typography.labelSmall,
                                color = CapyGuardColors.SuccessLight,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = onOpenFeedbackDialog,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "Calibrate Recent Block",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // 3. Device Owner (USB/ADB) Setup
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CapyGuardColors.SurfaceSubtle),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(
                                role = Role.Button,
                                onClick = { showAdvancedAdbSection = !showAdvancedAdbSection }
                            )
                            .semantics {
                                contentDescription = if (showAdvancedAdbSection) {
                                    "Collapse Device Owner setup"
                                } else {
                                    "Expand Device Owner setup"
                                }
                            }
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            SectionHeader(
                                title = "Device Owner (USB/ADB)",
                                color = CapyGuardColors.OnSurfaceMuted
                            )
                            Text(
                                text = if (policyStatus.isDeviceOwner) {
                                    "Device Owner active — OS uninstall & reset blocked"
                                } else {
                                    "Optional USB/ADB setup to prevent app uninstallation"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = CapyGuardColors.OnSurfaceSubtle
                            )
                        }
                        Icon(
                            imageVector = if (showAdvancedAdbSection) {
                                Icons.Rounded.KeyboardArrowUp
                            } else {
                                Icons.Rounded.KeyboardArrowDown
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }

                    if (showAdvancedAdbSection) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Note: CapyGuard already works 100% on your phone using the Screen Inspection Shield! You only need this optional USB/ADB step if you want Android OS to block uninstalling CapyGuard.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        PolicyRow(label = "Device Owner Status", active = policyStatus.isDeviceOwner)
                        PolicyRow(label = "Uninstall Restricted", active = policyStatus.isUninstallBlocked)
                        PolicyRow(label = "Factory Reset Blocked", active = policyStatus.isFactoryResetBlocked)
                        PolicyRow(label = "Safe Boot Disabled", active = policyStatus.isSafeBootBlocked)

                        Spacer(modifier = Modifier.height(10.dp))

                        val adbCmd = "adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver"
                        Surface(
                            color = CapyGuardColors.TopBarBackground,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = adbCmd,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = CapyGuardColors.WarningText,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(adbCmd))
                                        onShowMessage("Optional ADB command copied to clipboard.")
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(
                                        text = "Copy",
                                        color = MaterialTheme.colorScheme.tertiary,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
