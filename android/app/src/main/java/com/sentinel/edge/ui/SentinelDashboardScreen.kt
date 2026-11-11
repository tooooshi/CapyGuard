package com.sentinel.edge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import androidx.compose.ui.platform.LocalContext
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.decision.LastInspectionContext
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.policy.PolicyEnforcementManager
import com.sentinel.edge.ui.feedback.BlockedContentFeedbackDialog
import kotlinx.coroutines.launch

/**
 * SentinelDashboardScreen
 * 
 * Production Jetpack Compose dashboard providing administrative oversight,
 * ADB provisioning instructions, vector memory stats, and the feedback loop UI.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SentinelDashboardScreen(
    policyManager: PolicyEnforcementManager,
    vectorStore: VectorStoreRepository,
    initialShowFeedback: Boolean = false
) {
    val coroutineScope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current

    var policyStatus by remember { mutableStateOf(policyManager.getPolicyStatus()) }
    var vectorCount by remember { mutableStateOf(0) }
    var showFeedbackDialog by remember { mutableStateOf(initialShowFeedback) }
    var lastBlocked by remember { mutableStateOf<LastBlockedItem?>(LastInspectionContext.get()) }
    var statusNotification by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        vectorCount = vectorStore.getCount()
    }

    if (showFeedbackDialog) {
        BlockedContentFeedbackDialog(
            lastBlocked = lastBlocked,
            vectorStore = vectorStore,
            onDismiss = { showFeedbackDialog = false },
            onFeedbackProcessed = { message ->
                statusNotification = message
                coroutineScope.launch {
                    vectorCount = vectorStore.getCount()
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "SentinelEdge",
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF090D16),
                    titleContentColor = Color.White
                )
            )
        },
        containerColor = Color(0xFF090D16)
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Notification Banner
            item {
                if (statusNotification != null) {
                    Surface(
                        color = Color(0xFF1E293B),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = statusNotification!!,
                                fontSize = 12.sp,
                                color = Color(0xFF38BDF8)
                            )
                            TextButton(onClick = { statusNotification = null }) {
                                Text("Dismiss", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Section 0: Screen Inspection Shield (Standard Accessibility Mode)
            item {
                val context = LocalContext.current
                val isA11yActive = remember { isAccessibilityServiceEnabled(context) }
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Screen Inspection Shield",
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                fontSize = 16.sp
                            )
                            Text(
                                text = if (isA11yActive) "PROTECTING" else "OFFLINE",
                                color = if (isA11yActive) Color(0xFF4ADE80) else Color(0xFFFACC15),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = if (isA11yActive)
                                "Real-time accessibility screen inspection is active (1.0 - 1.5 FPS). Fast-path heuristics and on-device k-NN vector memory are actively guarding this device."
                            else
                                "Accessibility service is currently turned off. To begin real-time protection on this phone without wiping accounts or setting Device Owner, enable SentinelEdge Screen Shield in Android Accessibility Settings.",
                            fontSize = 12.sp,
                            color = Color(0xFF94A3B8)
                        )

                        if (!isA11yActive) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    context.startActivity(intent)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Open Accessibility Settings to Enable", fontSize = 13.sp, color = Color.White)
                            }
                        }
                    }
                }
            }

            // Section 1: Device Owner & Anti-Tamper Status
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Anti-Tamper & Policy Guard",
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                fontSize = 16.sp
                            )
                            Text(
                                text = if (policyStatus.isDeviceOwner) "ACTIVE" else "UNPROVISIONED",
                                color = if (policyStatus.isDeviceOwner) Color(0xFF4ADE80) else Color(0xFFFACC15),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        PolicyRow(label = "Device Owner Status", active = policyStatus.isDeviceOwner)
                        PolicyRow(label = "Uninstall Restricted", active = policyStatus.isUninstallBlocked)
                        PolicyRow(label = "Factory Reset Blocked", active = policyStatus.isFactoryResetBlocked)
                        PolicyRow(label = "Safe Boot Disabled", active = policyStatus.isSafeBootBlocked)
                        PolicyRow(label = "Accessibility Locked", active = policyStatus.isAccessibilityLocked)

                        Spacer(modifier = Modifier.height(14.dp))

                        if (!policyStatus.isDeviceOwner) {
                            Button(
                                onClick = {
                                    val result = policyManager.enforceStrictLockdown()
                                    policyStatus = policyManager.getPolicyStatus()
                                    statusNotification = if (result.isSuccess) {
                                        "Lockdown restrictions applied."
                                    } else {
                                        result.errorMessage ?: "Requires ADB Device Owner setup."
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Attempt Policy Enforcement", fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            // Section 2: Recent Block & Immediate Feedback Loop
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Content Shield & Feedback Loop",
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            fontSize = 16.sp
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        val currentBlocked = lastBlocked
                        if (currentBlocked != null) {
                            Text(
                                text = "Last Blocked: ${currentBlocked.sourcePackage}",
                                fontSize = 13.sp,
                                color = Color(0xFFF87171),
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = currentBlocked.reason,
                                fontSize = 12.sp,
                                color = Color(0xFF94A3B8)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { showFeedbackDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Provide Feedback (Not NSFW / Definitely NSFW)")
                            }
                        } else {
                            Text(
                                text = "No active blocks recorded during this session.",
                                fontSize = 13.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }
                }
            }

            // Section 3: On-Device Vector Memory Store (Module 4)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Edge k-NN Vector Memory",
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            fontSize = 16.sp
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "Stores 512-dimensional embeddings directly in local SQLite/Room. Adapts immediately without GPU backpropagation or network calls.",
                            fontSize = 12.sp,
                            color = Color(0xFF94A3B8)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Stored Vectors:", color = Color(0xFFE2E8F0), fontSize = 13.sp)
                            Text("$vectorCount records", color = Color(0xFF38BDF8), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                        }

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Cosine Threshold:", color = Color(0xFFE2E8F0), fontSize = 13.sp)
                            Text("0.88", color = Color(0xFF38BDF8), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                        }
                    }
                }
            }

            // Section 4: ADB Device Owner Setup Guide
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Device Owner Provisioning (ADB)",
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            fontSize = 16.sp
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "Run from your development machine over USB to anchor SentinelEdge with unbypassable system privileges:",
                            fontSize = 12.sp,
                            color = Color(0xFF94A3B8)
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        val adbCmd = "adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver"
                        Surface(
                            color = Color(0xFF020617),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = adbCmd,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFF4ADE80),
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(adbCmd))
                                        statusNotification = "ADB command copied to clipboard."
                                    }
                                ) {
                                    Text("Copy", color = Color(0xFF38BDF8), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PolicyRow(label: String, active: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = Color(0xFFCBD5E1), fontSize = 13.sp)
        Text(
            text = if (active) "LOCKED" else "UNENFORCED",
            color = if (active) Color(0xFF4ADE80) else Color(0xFF64748B),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium
        )
    }
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val expectedName = "SentinelAccessibilityService"
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val splitter = TextUtils.SimpleStringSplitter(':')
    splitter.setString(enabledServices)
    while (splitter.hasNext()) {
        val next = splitter.next()
        if (next.contains(expectedName)) {
            return true
        }
    }
    return false
}
