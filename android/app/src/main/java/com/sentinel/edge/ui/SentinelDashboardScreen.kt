package com.sentinel.edge.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sentinel.edge.R
import com.sentinel.edge.decision.CommunityBlocklistPreset
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.DecisionEngine
import com.sentinel.edge.decision.DecisionTrigger
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.decision.LastInspectionContext
import com.sentinel.edge.decision.UpstreamDnsProvider
import com.sentinel.edge.decision.UpstreamDnsResolver
import com.sentinel.edge.decision.UpstreamDnsTransport
import com.sentinel.edge.interceptor.SentinelDnsVpnService
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.ml.TFLiteEmbeddingEngine
import com.sentinel.edge.policy.PartnerWebhookManager
import com.sentinel.edge.policy.PolicyEnforcementManager
import com.sentinel.edge.policy.WebhookAlertEvent
import com.sentinel.edge.policy.WebhookPayloadFormatter
import com.sentinel.edge.ui.accountability.AccountabilityPasscodeDialog
import com.sentinel.edge.ui.feedback.BlockedContentFeedbackDialog
import com.sentinel.edge.worker.CommunityBlocklistWorker
import com.sentinel.edge.worker.PartnerHeartbeatWorker
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * SentinelDashboardScreen (CapyGuard Zen Shield Dashboard)
 *
 * Production Jetpack Compose dashboard featuring:
 * - Warm Capybara Zen theme (#12100E / #1C1917 / Amber-500) & bundled Capybara artwork
 * - Zen Streak Counter & Daily Interception Stats
 * - One-tap Accessibility Screen Shield & Battery Optimization Exemption
 * - Accountability Partner Passcode Lockout (with PBKDF2 hashing)
 * - Smart Zen Guards (Local DNS Sinkhole VPN, Social Feed Bikini Shield, Incognito Guard, Settings Self-Defense, Night Owl Mode)
 * - Custom Blocklist & Whitelist Manager
 * - Recent Block Feedback Calibration & Edge k-NN Vector Memory Inspector
 * - 6-Point Self-Test & Edge-to-Edge Simulator
 * - Collapsible Optional Advanced Anti-Tamper (ADB Device Owner) section
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SentinelDashboardScreen(
    policyManager: PolicyEnforcementManager,
    vectorStore: VectorStoreRepository,
    customFilterManager: CustomFilterManager,
    initialShowFeedback: Boolean = false,
    resumeKey: Int = 0
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current

    var isA11yActive by remember(resumeKey) { mutableStateOf(isAccessibilityServiceEnabled(context)) }
    var isBatteryUnrestricted by remember(resumeKey) { mutableStateOf(isBatteryOptimizationIgnored(context)) }
    var isDnsVpnActive by remember(resumeKey) { mutableStateOf(SentinelDnsVpnService.isRunning) }
    var dnsBlockedCount by remember(resumeKey) { mutableStateOf(SentinelDnsVpnService.getBlockedDnsCount()) }
    var policyStatus by remember(resumeKey) { mutableStateOf(policyManager.getPolicyStatus()) }
    var zenStats by remember(resumeKey) { mutableStateOf(customFilterManager.getZenStats()) }
    var customBlockedTerms by remember(resumeKey) { mutableStateOf(customFilterManager.getCustomBlockedTerms()) }
    var whitelistedDomains by remember(resumeKey) { mutableStateOf(customFilterManager.getWhitelistedDomains()) }

    // Ingenious Guard Toggles
    var socialFeedShieldEnabled by remember(resumeKey) { mutableStateOf(customFilterManager.isSocialFeedShieldEnabled()) }
    var incognitoGuardEnabled by remember(resumeKey) { mutableStateOf(customFilterManager.isIncognitoGuardEnabled()) }
    var settingsSelfDefenseEnabled by remember(resumeKey) { mutableStateOf(customFilterManager.isSettingsSelfDefenseEnabled()) }
    var nightOwlModeEnabled by remember(resumeKey) { mutableStateOf(customFilterManager.isNightOwlModeEnabled()) }
    var isNightWatchActiveNow by remember(resumeKey) { mutableStateOf(customFilterManager.isNightWatchCurrentlyActive()) }

    var vectorCount by remember { mutableStateOf(0) }
    var showFeedbackDialog by remember(initialShowFeedback) { mutableStateOf(initialShowFeedback) }
    var showAccountabilityDialog by remember { mutableStateOf(false) }
    var isSettingNewPasscode by remember { mutableStateOf(false) }
    var lastBlocked by remember(resumeKey) { mutableStateOf<LastBlockedItem?>(LastInspectionContext.get()) }
    var statusNotification by remember { mutableStateOf<String?>(null) }
    var selfTestChecks by remember { mutableStateOf<List<Pair<String, Boolean>>>(emptyList()) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startDnsVpnService(context)
            isDnsVpnActive = true
            statusNotification = "Local DNS Sinkhole Shield (1.1.1.3) started!"
        } else {
            statusNotification = "VPN permission cancelled. DNS Sinkhole remains off."
        }
    }

    // Custom filter inputs
    var newBlockedInput by remember { mutableStateOf("") }
    var newWhitelistInput by remember { mutableStateOf("") }
    var activeFilterTab by remember { mutableStateOf(0) } // 0 = Blocked, 1 = Whitelist
    var showAdvancedAdbSection by remember { mutableStateOf(false) }

    // P1.1 Policy Import Dialog
    var showImportPolicyDialog by remember { mutableStateOf(false) }
    var importPolicyText by remember { mutableStateOf("") }

    // P1.2 Partner Webhook State
    val webhookManager = remember { PartnerWebhookManager(context) }
    var webhookEnabled by remember(resumeKey) { mutableStateOf(webhookManager.isEnabled()) }
    var webhookUrlInput by remember(resumeKey) { mutableStateOf(webhookManager.getWebhookUrl()) }
    var webhookLastStatus by remember(resumeKey) { mutableStateOf(webhookManager.getLastDispatchStatus()) }

    // P1.3 Community Blocklist State
    var selectedCommunityPreset by remember(resumeKey) { mutableStateOf(customFilterManager.getCommunityPreset()) }
    var communityCustomUrl by remember(resumeKey) { mutableStateOf(customFilterManager.getCommunityCustomUrl()) }
    var communityAutoRefresh by remember(resumeKey) { mutableStateOf(customFilterManager.isCommunityAutoRefreshEnabled()) }
    var communityDomainCount by remember(resumeKey) { mutableStateOf(customFilterManager.getCommunityDomainCount()) }
    var communityLastUpdatedMs by remember(resumeKey) { mutableStateOf(customFilterManager.getCommunityLastUpdatedMs()) }
    var isRefreshingCommunity by remember { mutableStateOf(false) }

    // P2.1 Encrypted Upstream DNS & VPN Coexistence State
    var vpnCoexistenceMode by remember(resumeKey) { mutableStateOf(customFilterManager.isVpnCoexistenceModeEnabled()) }
    var selectedDnsProvider by remember(resumeKey) { mutableStateOf(customFilterManager.getUpstreamDnsProvider()) }
    var selectedDnsTransport by remember(resumeKey) { mutableStateOf(customFilterManager.getUpstreamDnsTransport()) }
    var nextDnsProfileId by remember(resumeKey) { mutableStateOf(customFilterManager.getNextDnsProfileId()) }

    LaunchedEffect(resumeKey) {
        vectorCount = vectorStore.getCount()
        isA11yActive = isAccessibilityServiceEnabled(context)
        isBatteryUnrestricted = isBatteryOptimizationIgnored(context)
        isDnsVpnActive = SentinelDnsVpnService.isRunning
        dnsBlockedCount = SentinelDnsVpnService.getBlockedDnsCount()
        policyStatus = policyManager.getPolicyStatus()
        zenStats = customFilterManager.getZenStats()
        lastBlocked = LastInspectionContext.get()
        socialFeedShieldEnabled = customFilterManager.isSocialFeedShieldEnabled()
        incognitoGuardEnabled = customFilterManager.isIncognitoGuardEnabled()
        settingsSelfDefenseEnabled = customFilterManager.isSettingsSelfDefenseEnabled()
        nightOwlModeEnabled = customFilterManager.isNightOwlModeEnabled()
        isNightWatchActiveNow = customFilterManager.isNightWatchCurrentlyActive()
        webhookEnabled = webhookManager.isEnabled()
        webhookUrlInput = webhookManager.getWebhookUrl()
        webhookLastStatus = webhookManager.getLastDispatchStatus()
        selectedCommunityPreset = customFilterManager.getCommunityPreset()
        communityCustomUrl = customFilterManager.getCommunityCustomUrl()
        communityAutoRefresh = customFilterManager.isCommunityAutoRefreshEnabled()
        communityDomainCount = customFilterManager.getCommunityDomainCount()
        communityLastUpdatedMs = customFilterManager.getCommunityLastUpdatedMs()
        vpnCoexistenceMode = customFilterManager.isVpnCoexistenceModeEnabled()
        selectedDnsProvider = customFilterManager.getUpstreamDnsProvider()
        selectedDnsTransport = customFilterManager.getUpstreamDnsTransport()
        nextDnsProfileId = customFilterManager.getNextDnsProfileId()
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

    if (showAccountabilityDialog) {
        AccountabilityPasscodeDialog(
            accountabilityManager = policyManager.getAccountabilityManager(),
            isSettingNewPasscode = isSettingNewPasscode,
            onDismiss = { showAccountabilityDialog = false },
            onPasscodeSuccess = {
                showAccountabilityDialog = false
                if (!isSettingNewPasscode) {
                    // Unlock/disarm when verified
                    policyStatus = policyManager.getPolicyStatus()
                    statusNotification = "Partner passcode verified!"
                } else {
                    policyStatus = policyManager.getPolicyStatus()
                    statusNotification = "Accountability Partner Lock armed by ${policyStatus.partnerName}!"
                }
            }
        )
    }

    if (showImportPolicyDialog) {
        AlertDialog(
            onDismissRequest = { showImportPolicyDialog = false },
            containerColor = Color(0xFF1C1917),
            title = {
                Text(
                    text = "Import Policy JSON (capyguard-policy-v1)",
                    color = Color(0xFFFEF3C7),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste a capyguard-policy-v1 JSON snapshot exported from CapyGuard or the Web Partner Portal.",
                        color = Color(0xFFA8A29E),
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = importPolicyText,
                        onValueChange = { importPolicyText = it },
                        placeholder = { Text("{\"schema\":\"capyguard-policy-v1\", ...}", fontSize = 11.sp) },
                        minLines = 5,
                        maxLines = 8,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFD97706),
                            unfocusedBorderColor = Color(0xFF44403C),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (customFilterManager.importPolicyJson(importPolicyText)) {
                            customBlockedTerms = customFilterManager.getCustomBlockedTerms()
                            whitelistedDomains = customFilterManager.getWhitelistedDomains()
                            socialFeedShieldEnabled = customFilterManager.isSocialFeedShieldEnabled()
                            incognitoGuardEnabled = customFilterManager.isIncognitoGuardEnabled()
                            settingsSelfDefenseEnabled = customFilterManager.isSettingsSelfDefenseEnabled()
                            nightOwlModeEnabled = customFilterManager.isNightOwlModeEnabled()
                            isNightWatchActiveNow = customFilterManager.isNightWatchCurrentlyActive()
                            showImportPolicyDialog = false
                            importPolicyText = ""
                            statusNotification = "Imported capyguard-policy-v1 rules & guards!"
                        } else {
                            statusNotification = "Invalid capyguard-policy-v1 JSON."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706))
                ) {
                    Text("Import", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportPolicyDialog = false }) {
                    Text("Cancel", color = Color(0xFFA8A29E))
                }
            }
        )
    }

    Scaffold(
        topBar = {
            Surface(
                color = Color(0xFF0C0A09),
                border = BorderStroke(1.dp, Color(0xFF292524))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.capybara_shield_emblem),
                            contentDescription = "CapyGuard Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "CapyGuard",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = Color(0xFFFEF3C7)
                                )
                                Surface(
                                    color = Color(0xFF451A03),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color(0xFFD97706))
                                ) {
                                    Text(
                                        text = "ZEN SHIELD",
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFCD34D),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "On-Device ML · Zero Network Egress",
                                fontSize = 11.sp,
                                color = Color(0xFFA8A29E),
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Surface(
                        color = if (isA11yActive) Color(0xFF064E3B) else Color(0xFF451A03),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isA11yActive) Color(0xFF10B981) else Color(0xFFD97706)
                        )
                    ) {
                        Text(
                            text = if (isA11yActive) "PROTECTED" else "SETUP",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = if (isA11yActive) Color(0xFF34D399) else Color(0xFFFCD34D),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        },
        containerColor = Color(0xFF12100E) // Warm Capybara Zen Stone Dark
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Status Toast Banner
            if (statusNotification != null) {
                item {
                    Surface(
                        color = Color(0xFF292524),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFFD97706)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = statusNotification!!,
                                fontSize = 12.sp,
                                color = Color(0xFFFDE68A),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { statusNotification = null }) {
                                Text("OK", color = Color(0xFFF59E0B), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 1. Capybara Zen Hero Banner & Streak Stats
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1917)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF78350F)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.capybara_zen_guardian),
                                contentDescription = "Capybara Zen Guardian",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "🍊 Peace & Focus Mode",
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFEF3C7),
                                    fontSize = 16.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Staying chill and mindful. Blocked browser tabs automatically redirect to a clean safe page so your apps never lock up.",
                                    fontSize = 12.sp,
                                    color = Color(0xFFA8A29E),
                                    lineHeight = 16.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // 3-Column Zen Metrics
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ZenStatPill(
                                label = "Zen Streak",
                                value = "Day ${zenStats.streakDays}",
                                accentColor = Color(0xFFFBBF24),
                                modifier = Modifier.weight(1f)
                            )
                            ZenStatPill(
                                label = "Blocked Today",
                                value = "${zenStats.todayInterceptions}",
                                accentColor = Color(0xFFF87171),
                                modifier = Modifier.weight(1f)
                            )
                            ZenStatPill(
                                label = "Vector Memory",
                                value = "$vectorCount",
                                accentColor = Color(0xFF34D399),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 2. Real-Time Screen Inspection Shield (Accessibility Status)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1917)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isA11yActive) Color(0xFF065F46) else Color(0xFFD97706)
                    ),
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
                                color = Color(0xFFFEF3C7),
                                fontSize = 15.sp
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isA11yActive) Color(0xFF34D399) else Color(0xFFFBBF24))
                                )
                                Text(
                                    text = if (isA11yActive) "ACTIVE (1.5 FPS)" else "ACTION NEEDED",
                                    color = if (isA11yActive) Color(0xFF34D399) else Color(0xFFFBBF24),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = if (isA11yActive)
                                "CapyGuard Zen Shield is actively guarding your screen. Explicit URLs and visuals in Chrome or social apps are intercepted in real time."
                            else
                                "Enable 'CapyGuard Zen Shield' in Android Accessibility Settings to turn on real-time browser tab redirection and visual protection.",
                            fontSize = 12.sp,
                            color = Color(0xFFA8A29E),
                            lineHeight = 17.sp
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = {
                                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                                context.startActivity(intent)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isA11yActive) Color(0xFF292524) else Color(0xFFD97706)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isA11yActive) "Manage Accessibility Shield Settings" else "Enable CapyGuard Zen Shield in Settings",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = {
                                if (!isBatteryUnrestricted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    try {
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                        context.startActivity(fallback)
                                    }
                                } else {
                                    statusNotification = "Battery is already set to Unrestricted — CapyGuard stays awake 24/7."
                                }
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isBatteryUnrestricted) Color(0xFF065F46) else Color(0xFFF59E0B)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isBatteryUnrestricted)
                                    "🔋 Battery Unrestricted (Anti-Sleep Active ✓)"
                                else
                                    "🔋 Tap to Keep Shield Alive (Unrestricted Battery)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (isBatteryUnrestricted) Color(0xFF34D399) else Color(0xFFFCD34D)
                            )
                        }
                    }
                }
            }

            // 3. Accountability Partner Lockout Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1917)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF44403C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Accountability Partner Lock",
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFFEF3C7),
                                fontSize = 15.sp
                            )
                            Text(
                                text = if (policyStatus.isAccountabilityArmed) "LOCKED: ${policyStatus.partnerName.uppercase()}" else "UNARMED",
                                color = if (policyStatus.isAccountabilityArmed) Color(0xFFFBBF24) else Color(0xFF78716C),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = if (policyStatus.isAccountabilityArmed)
                                "Protected by ${policyStatus.partnerName}'s salted PBKDF2 passcode. Settings and filter rules cannot be weakened without their PIN."
                            else
                                "Have a trusted friend, partner, or mentor set a 4–6 digit PIN so you stay accountable to your goals.",
                            fontSize = 12.sp,
                            color = Color(0xFFA8A29E),
                            lineHeight = 17.sp
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = {
                                isSettingNewPasscode = !policyStatus.isAccountabilityArmed
                                showAccountabilityDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (policyStatus.isAccountabilityArmed) Color(0xFF451A03) else Color(0xFFD97706)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (policyStatus.isAccountabilityArmed) "🔒 Verify Partner Passcode / Unlock" else "🔒 Set Accountability Partner Lock",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (policyStatus.isAccountabilityArmed) Color(0xFFFDE68A) else Color.White
                            )
                        }
                    }
                }
            }

            // 3A. Partner Webhook Alerts (Optional, Metadata-Only)
            item {
                val detectedWebhookFormat = WebhookPayloadFormatter.detectFormat(webhookUrlInput)
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1917)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF44403C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Partner Webhook Alerts (Optional)",
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFFEF3C7),
                                fontSize = 15.sp
                            )
                            Text(
                                text = if (webhookEnabled) detectedWebhookFormat.name else "OFF",
                                color = if (webhookEnabled) Color(0xFF34D399) else Color(0xFF78716C),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Metadata-only: sends only event type + UTC timestamp to your own ntfy, Discord, Slack, or JSON webhook. Zero URLs, screen text, or images ever leave your device.",
                            fontSize = 11.sp,
                            color = Color(0xFFA8A29E),
                            lineHeight = 16.sp
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Enable Tamper & 12h Heartbeat Alerts",
                                fontSize = 12.sp,
                                color = Color(0xFFE7E5E4)
                            )
                            Switch(
                                checked = webhookEnabled,
                                onCheckedChange = { next ->
                                    if (!next && policyStatus.isAccountabilityArmed) {
                                        isSettingNewPasscode = false
                                        showAccountabilityDialog = true
                                        statusNotification = "Partner PIN required to disable webhook alerts."
                                    } else {
                                        webhookEnabled = next
                                        webhookManager.saveConfig(next, webhookUrlInput)
                                        PartnerHeartbeatWorker.syncSchedule(context)
                                    }
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        OutlinedTextField(
                            value = webhookUrlInput,
                            onValueChange = { webhookUrlInput = it },
                            label = { Text("Webhook URL (ntfy.sh, Discord, Slack, HTTPS)", fontSize = 11.sp) },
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

                        Button(
                            onClick = {
                                if (policyStatus.isAccountabilityArmed && webhookUrlInput.trim() != webhookManager.getWebhookUrl()) {
                                    isSettingNewPasscode = false
                                    showAccountabilityDialog = true
                                    statusNotification = "Partner PIN required to change webhook URL."
                                    return@Button
                                }
                                webhookManager.saveConfig(webhookEnabled, webhookUrlInput)
                                PartnerHeartbeatWorker.syncSchedule(context)
                                coroutineScope.launch {
                                    val res = webhookManager.dispatchEvent(WebhookAlertEvent.TEST_PING, force = true)
                                    webhookLastStatus = webhookManager.getLastDispatchStatus()
                                    statusNotification = if (res.success) {
                                        "Webhook test ping succeeded (HTTP ${res.statusCode ?: 200})."
                                    } else {
                                        "Webhook test ping failed: ${res.error ?: "unknown"}"
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292524)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save & Send Test Ping", fontSize = 12.sp, color = Color(0xFFFDE68A))
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Last status: $webhookLastStatus",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF78716C)
                        )
                    }
                }
            }

            // 3B. Smart Zen Guards (Incognito, Settings Self-Defense, Night Owl, Visual Memory)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1917)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF78350F)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Smart Zen Guards",
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFFEF3C7),
                                fontSize = 15.sp
                            )
                            Text(
                                text = if (isNightWatchActiveNow) "🌙 NIGHT WATCH ON" else "ACTIVE",
                                color = if (isNightWatchActiveNow) Color(0xFFFCD34D) else Color(0xFF34D399),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Proactive OS-level guards that run 100% offline. When Partner Lock is armed, disabling these requires your partner's PIN.",
                            fontSize = 12.sp,
                            color = Color(0xFFA8A29E)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Toggle 00A: VPN Coexistence Mode (Use with WireGuard / Mullvad / Tailscale)
                        GuardToggleRow(
                            title = "🔀 VPN Coexistence Mode (WireGuard / Mullvad / Tailscale)",
                            subtitle = "Pauses CapyGuard's local VpnService so external VPNs can run, while keeping Accessibility, TFLite, k-NN & Private DNS guidance active.",
                            checked = vpnCoexistenceMode,
                            onCheckedChange = { wantCoexistence ->
                                if (wantCoexistence && policyStatus.isAccountabilityArmed) {
                                    statusNotification = "Locked by ${policyStatus.partnerName}! Partner PIN required to enable VPN Coexistence Mode."
                                    isSettingNewPasscode = false
                                    showAccountabilityDialog = true
                                } else {
                                    customFilterManager.setVpnCoexistenceModeEnabled(wantCoexistence)
                                    vpnCoexistenceMode = wantCoexistence
                                    if (wantCoexistence) {
                                        stopDnsVpnService(context)
                                        isDnsVpnActive = false
                                        statusNotification = "VPN Coexistence Mode enabled. Configure System Private DNS below."
                                    } else {
                                        statusNotification = "VPN Coexistence Mode disabled. You can start Local DNS Sinkhole VPN."
                                    }
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        if (!vpnCoexistenceMode) {
                            val activeTransportShort = when (selectedDnsTransport) {
                                UpstreamDnsTransport.DOH -> "DoH"
                                UpstreamDnsTransport.DOT -> "DoT"
                                UpstreamDnsTransport.UDP -> "UDP"
                            }
                            // Toggle 00: Local Zero-Telemetry DNS Sinkhole VPN (DoH / DoT / UDP + Offline Blocklist)
                            GuardToggleRow(
                                title = "🌐 Local DNS Sinkhole VPN (${if (isDnsVpnActive) "$dnsBlockedCount blocked · $activeTransportShort" else "$activeTransportShort · ${selectedDnsProvider.label}"})",
                                subtitle = "Blocks 100+ adult domains & custom blocklist at the DNS layer—even inside FLAG_SECURE browsers & WebViews—with encrypted upstream forwarding.",
                                checked = isDnsVpnActive,
                                onCheckedChange = { wantEnabled ->
                                    if (!wantEnabled && policyStatus.isAccountabilityArmed) {
                                        statusNotification = "Locked by ${policyStatus.partnerName}! Partner PIN required to turn off DNS Sinkhole."
                                        isSettingNewPasscode = false
                                        showAccountabilityDialog = true
                                    } else if (wantEnabled) {
                                        val prepareIntent = VpnService.prepare(context)
                                        if (prepareIntent != null) {
                                            vpnPermissionLauncher.launch(prepareIntent)
                                        } else {
                                            startDnsVpnService(context)
                                            isDnsVpnActive = true
                                            statusNotification = "Local DNS Sinkhole ($activeTransportShort · ${selectedDnsProvider.label}) started!"
                                        }
                                    } else {
                                        stopDnsVpnService(context)
                                        isDnsVpnActive = false
                                        statusNotification = "Local DNS Sinkhole Shield stopped."
                                    }
                                }
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = "Encrypted Upstream Transport",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFD6D3D1)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                UpstreamDnsTransport.values().forEach { transport ->
                                    val selected = selectedDnsTransport == transport
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                customFilterManager.setUpstreamDnsTransport(transport)
                                                selectedDnsTransport = transport
                                            },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (selected) Color(0xFF14532D) else Color(0xFF292524),
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) Color(0xFF22C55E) else Color(0xFF44403C)
                                        )
                                    ) {
                                        Text(
                                            text = when (transport) {
                                                UpstreamDnsTransport.DOH -> "DoH"
                                                UpstreamDnsTransport.DOT -> "DoT :853"
                                                UpstreamDnsTransport.UDP -> "UDP :53"
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (selected) Color(0xFFDCFCE7) else Color(0xFFA8A29E),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = "Upstream DNS Provider",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFD6D3D1)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                UpstreamDnsProvider.values().toList().chunked(2).forEach { rowProviders ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        rowProviders.forEach { provider ->
                                            val selected = selectedDnsProvider == provider
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        customFilterManager.setUpstreamDnsProvider(provider)
                                                        selectedDnsProvider = provider
                                                    },
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (selected) Color(0xFF1E3A8A) else Color(0xFF292524),
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (selected) Color(0xFF60A5FA) else Color(0xFF44403C)
                                                )
                                            ) {
                                                Text(
                                                    text = provider.label,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (selected) Color(0xFFDBEAFE) else Color(0xFFA8A29E),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (selectedDnsProvider == UpstreamDnsProvider.NEXTDNS) {
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = nextDnsProfileId,
                                    onValueChange = { raw ->
                                        nextDnsProfileId = raw
                                        customFilterManager.setNextDnsProfileId(raw)
                                    },
                                    label = { Text("NextDNS Profile ID (e.g. abc123)", fontSize = 12.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            val privateDnsHost = UpstreamDnsResolver.getPrivateDnsHostname(
                                provider = selectedDnsProvider,
                                nextDnsProfileId = nextDnsProfileId
                            )
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                                border = BorderStroke(1.dp, Color(0xFF38BDF8)),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "🛡️ Private DNS Coexistence Setup",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFE0F2FE)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Local VpnService is paused so WireGuard / Mullvad / Tailscale can run. Accessibility + TFLite + k-NN + Community Blocklist remain active. Set Android System Private DNS to:",
                                        fontSize = 11.sp,
                                        color = Color(0xFFCBD5E1)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xFF0F172A),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = privateDnsHost,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            color = Color(0xFF38BDF8),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                clipboardManager.setText(AnnotatedString(privateDnsHost))
                                                statusNotification = "Copied Private DNS hostname: $privateDnsHost"
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Copy Hostname", fontSize = 11.sp)
                                        }
                                        Button(
                                            onClick = {
                                                val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                                try {
                                                    context.startActivity(intent)
                                                } catch (_: Exception) {
                                                    context.startActivity(
                                                        Intent(Settings.ACTION_SETTINGS).apply {
                                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        }
                                                    )
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Private DNS Settings", fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Toggle 0: Social Feed Shield (Instagram / FB / TikTok Bikini & Revealing Post Filter)
                        GuardToggleRow(
                            title = "👙 Social Feed Shield (Instagram, FB & TikTok)",
                            subtitle = "Detects bikini, lingerie & thirst-trap posts via Meta AI image alt-text, captions, and center-viewport torso skin clusters.",
                            checked = socialFeedShieldEnabled,
                            onCheckedChange = { wantEnabled ->
                                if (!wantEnabled && policyStatus.isAccountabilityArmed) {
                                    statusNotification = "Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Social Feed Shield."
                                    isSettingNewPasscode = false
                                    showAccountabilityDialog = true
                                } else {
                                    customFilterManager.setSocialFeedShieldEnabled(wantEnabled)
                                    socialFeedShieldEnabled = wantEnabled
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Toggle 1: Incognito / Private Browsing Guard
                        GuardToggleRow(
                            title = "🕵️ Block Incognito & Private Tabs",
                            subtitle = "Detects Chrome, Brave, Firefox & Samsung Secret tabs and redirects to a normal safe tab.",
                            checked = incognitoGuardEnabled,
                            onCheckedChange = { wantEnabled ->
                                if (!wantEnabled && policyStatus.isAccountabilityArmed) {
                                    statusNotification = "Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Incognito Guard."
                                    isSettingNewPasscode = false
                                    showAccountabilityDialog = true
                                } else {
                                    customFilterManager.setIncognitoGuardEnabled(wantEnabled)
                                    incognitoGuardEnabled = wantEnabled
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Toggle 2: No-ADB Settings Self-Defense
                        GuardToggleRow(
                            title = "🛡️ Settings Self-Defense (No ADB Needed)",
                            subtitle = "Blocks uninstalling or turning off CapyGuard in Android Settings unless your Partner enters their PIN.",
                            checked = settingsSelfDefenseEnabled,
                            onCheckedChange = { wantEnabled ->
                                if (!wantEnabled && policyStatus.isAccountabilityArmed) {
                                    statusNotification = "Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Self-Defense."
                                    isSettingNewPasscode = false
                                    showAccountabilityDialog = true
                                } else {
                                    customFilterManager.setSettingsSelfDefenseEnabled(wantEnabled)
                                    settingsSelfDefenseEnabled = wantEnabled
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Toggle 3: Night Owl Zen Mode (11 PM - 6 AM)
                        GuardToggleRow(
                            title = "🌙 Night Owl Zen Mode (11 PM – 6 AM)",
                            subtitle = "Tightens visual & keyword sensitivity late at night when willpower is lowest.",
                            checked = nightOwlModeEnabled,
                            onCheckedChange = { wantEnabled ->
                                if (!wantEnabled && policyStatus.isAccountabilityArmed) {
                                    statusNotification = "Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Night Owl Mode."
                                    isSettingNewPasscode = false
                                    showAccountabilityDialog = true
                                } else {
                                    customFilterManager.setNightOwlModeEnabled(wantEnabled)
                                    nightOwlModeEnabled = wantEnabled
                                    isNightWatchActiveNow = customFilterManager.isNightWatchCurrentlyActive()
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Bundled MobileNetV2 NSFW CNN + 512-dim Visual Descriptor Status Pill
                        Surface(
                            color = Color(0xFF12100E),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFF292524)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "🧠 MobileNetV2 NSFW CNN + 512-Dim Vector",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFFDE68A)
                                    )
                                    Text(
                                        text = "On-device neural classifier (5 classes) paired with 8x8 spatial k-NN embeddings in Room SQLite.",
                                        fontSize = 11.sp,
                                        color = Color(0xFFA8A29E)
                                    )
                                }
                                Text(
                                    text = "CNN + kNN",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF34D399),
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 4. Custom Blocklist & Whitelist Manager
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1917)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF44403C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Custom Blocklist & Safe Whitelist",
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFEF3C7),
                            fontSize = 15.sp
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Add custom websites or keywords to block immediately, or whitelist trusted domains to prevent false-positive keyword blocks.",
                            fontSize = 12.sp,
                            color = Color(0xFFA8A29E)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Tab selector
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { activeFilterTab = 0 },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (activeFilterTab == 0) Color(0xFFD97706) else Color(0xFF292524)
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "Blocked (${customBlockedTerms.size})",
                                    fontSize = 12.sp,
                                    color = Color.White
                                )
                            }
                            Button(
                                onClick = { activeFilterTab = 1 },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (activeFilterTab == 1) Color(0xFF059669) else Color(0xFF292524)
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "Whitelisted (${whitelistedDomains.size})",
                                    fontSize = 12.sp,
                                    color = Color.White
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (activeFilterTab == 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = newBlockedInput,
                                    onValueChange = { newBlockedInput = it },
                                    placeholder = { Text("e.g. badsite.com or keyword", fontSize = 12.sp, color = Color(0xFF78716C)) },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = Color(0xFFD97706),
                                        unfocusedBorderColor = Color(0xFF44403C),
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        if (newBlockedInput.isNotBlank()) {
                                            customFilterManager.addCustomBlockedTerm(newBlockedInput)
                                            customBlockedTerms = customFilterManager.getCustomBlockedTerms()
                                            statusNotification = "Added '${newBlockedInput.trim()}' to custom blocklist."
                                            newBlockedInput = ""
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("Add", fontSize = 12.sp, color = Color.White)
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            if (customBlockedTerms.isEmpty()) {
                                Text(
                                    text = "No custom blocked terms yet. Built-in adult domain & keyword rules are always active.",
                                    fontSize = 11.sp,
                                    color = Color(0xFF78716C)
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    customBlockedTerms.forEach { term ->
                                        Surface(
                                            color = Color(0xFF12100E),
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, Color(0xFF292524)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = term,
                                                    fontSize = 12.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = Color(0xFFFCA5A5)
                                                )
                                                TextButton(
                                                    onClick = {
                                                        if (policyStatus.isAccountabilityArmed) {
                                                            statusNotification = "Locked by ${policyStatus.partnerName}! Unlock partner lock first to remove blocked rules."
                                                        } else {
                                                            customFilterManager.removeCustomBlockedTerm(term)
                                                            customBlockedTerms = customFilterManager.getCustomBlockedTerms()
                                                        }
                                                    }
                                                ) {
                                                    Text("Remove", fontSize = 11.sp, color = Color(0xFFA8A29E))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = newWhitelistInput,
                                    onValueChange = { newWhitelistInput = it },
                                    placeholder = { Text("e.g. wikipedia.org", fontSize = 12.sp, color = Color(0xFF78716C)) },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = Color(0xFF10B981),
                                        unfocusedBorderColor = Color(0xFF44403C),
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        if (newWhitelistInput.isNotBlank()) {
                                            customFilterManager.addWhitelistedDomain(newWhitelistInput)
                                            whitelistedDomains = customFilterManager.getWhitelistedDomains()
                                            statusNotification = "Whitelisted '${newWhitelistInput.trim()}'."
                                            newWhitelistInput = ""
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("Add", fontSize = 12.sp, color = Color.White)
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                whitelistedDomains.forEach { domain ->
                                    Surface(
                                        color = Color(0xFF12100E),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, Color(0xFF292524)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = domain,
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = Color(0xFF6EE7B7)
                                            )
                                            TextButton(
                                                onClick = {
                                                    customFilterManager.removeWhitelistedDomain(domain)
                                                    whitelistedDomains = customFilterManager.getWhitelistedDomains()
                                                }
                                            ) {
                                                Text("Remove", fontSize = 11.sp, color = Color(0xFFA8A29E))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = Color(0xFF292524))
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val exported = customFilterManager.exportPolicyJson()
                                    clipboardManager.setText(AnnotatedString(exported))
                                    statusNotification = "Copied capyguard-policy-v1 JSON to clipboard."
                                },
                                border = BorderStroke(1.dp, Color(0xFF44403C)),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Export Policy JSON", fontSize = 11.sp, color = Color(0xFFFDE68A))
                            }
                            OutlinedButton(
                                onClick = {
                                    if (policyStatus.isAccountabilityArmed) {
                                        isSettingNewPasscode = false
                                        showAccountabilityDialog = true
                                        statusNotification = "Partner PIN required to import policy while armed."
                                    } else {
                                        showImportPolicyDialog = true
                                    }
                                },
                                border = BorderStroke(1.dp, Color(0xFF44403C)),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Import Policy JSON", fontSize = 11.sp, color = Color(0xFF6EE7B7))
                            }
                        }
                    }
                }
            }

            // 4B. Community Blocklist Subscriptions (P1.3)
            item {
                val formattedLastUpdated = remember(communityLastUpdatedMs) {
                    if (communityLastUpdatedMs <= 0L) {
                        "Never"
                    } else {
                        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(communityLastUpdatedMs))
                    }
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1917)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF44403C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Community Blocklist Subscriptions",
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFFEF3C7),
                                fontSize = 15.sp
                            )
                            Text(
                                text = "$communityDomainCount DOMAINS",
                                color = if (communityDomainCount > 0) Color(0xFF34D399) else Color(0xFF78716C),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Optional open-source adult/ad blocklists (HaGeZi, StevenBlack, or custom HTTPS URL) enforced in both the Local DNS Sinkhole and Accessibility Fast-Path.",
                            fontSize = 11.sp,
                            color = Color(0xFFA8A29E),
                            lineHeight = 16.sp
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CommunityBlocklistPreset.entries.forEach { preset ->
                                val isSelected = selectedCommunityPreset == preset
                                Surface(
                                    color = if (isSelected) Color(0xFF292524) else Color(0xFF12100E),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) Color(0xFFD97706) else Color(0xFF292524)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (preset == CommunityBlocklistPreset.NONE && policyStatus.isAccountabilityArmed) {
                                                isSettingNewPasscode = false
                                                showAccountabilityDialog = true
                                                statusNotification = "Partner PIN required to disable community blocklist."
                                            } else {
                                                selectedCommunityPreset = preset
                                                customFilterManager.setCommunityPreset(preset)
                                                communityDomainCount = customFilterManager.getCommunityDomainCount()
                                                communityLastUpdatedMs = customFilterManager.getCommunityLastUpdatedMs()
                                            }
                                        }
                                ) {
                                    Text(
                                        text = if (isSelected) "● ${preset.label}" else "○ ${preset.label}",
                                        fontSize = 12.sp,
                                        color = if (isSelected) Color(0xFFFDE68A) else Color(0xFFD6D3D1),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }

                        if (selectedCommunityPreset == CommunityBlocklistPreset.CUSTOM) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = communityCustomUrl,
                                onValueChange = {
                                    communityCustomUrl = it
                                    customFilterManager.setCommunityCustomUrl(it)
                                },
                                label = { Text("Custom HTTPS Blocklist URL", fontSize = 11.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color(0xFFD97706),
                                    unfocusedBorderColor = Color(0xFF44403C),
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Weekly Auto-Refresh (Wi-Fi/Connected)",
                                fontSize = 12.sp,
                                color = Color(0xFFE7E5E4)
                            )
                            Switch(
                                checked = communityAutoRefresh,
                                onCheckedChange = { enabled ->
                                    if (!enabled && policyStatus.isAccountabilityArmed) {
                                        isSettingNewPasscode = false
                                        showAccountabilityDialog = true
                                        statusNotification = "Partner PIN required to disable auto-refresh."
                                    } else {
                                        communityAutoRefresh = enabled
                                        customFilterManager.setCommunityAutoRefreshEnabled(enabled)
                                        if (enabled) {
                                            CommunityBlocklistWorker.scheduleWeekly(context)
                                        } else {
                                            CommunityBlocklistWorker.cancel(context)
                                        }
                                    }
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Button(
                            onClick = {
                                if (isRefreshingCommunity) return@Button
                                isRefreshingCommunity = true
                                coroutineScope.launch {
                                    val res = customFilterManager.refreshCommunityBlocklist()
                                    isRefreshingCommunity = false
                                    communityDomainCount = customFilterManager.getCommunityDomainCount()
                                    communityLastUpdatedMs = customFilterManager.getCommunityLastUpdatedMs()
                                    res.onSuccess { count ->
                                        statusNotification = "Loaded $count community blocklist domains."
                                    }.onFailure { err ->
                                        statusNotification = "Blocklist refresh failed: ${err.message}"
                                    }
                                }
                            },
                            enabled = !isRefreshingCommunity && selectedCommunityPreset != CommunityBlocklistPreset.NONE,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isRefreshingCommunity) "Downloading & Parsing..." else "Refresh Now",
                                fontSize = 12.sp,
                                color = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "$communityDomainCount domains loaded · Last updated: $formattedLastUpdated",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF78716C)
                        )
                    }
                }
            }

            // 5. Recent Block & Immediate Feedback Loop
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1917)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF44403C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Recent Interception & Vector Calibration",
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFEF3C7),
                            fontSize = 15.sp
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        val currentBlocked = lastBlocked
                        if (currentBlocked != null) {
                            Surface(
                                color = Color(0xFF12100E),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color(0xFF292524)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Source: ${currentBlocked.sourcePackage}",
                                        fontSize = 12.sp,
                                        color = Color(0xFFFCD34D),
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = currentBlocked.reason,
                                        fontSize = 12.sp,
                                        color = Color(0xFFA8A29E)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = { showFeedbackDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF292524)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Calibrate Vector Memory (Not NSFW / Definitely NSFW)",
                                    fontSize = 12.sp,
                                    color = Color(0xFFFEF3C7)
                                )
                            }
                        } else {
                            Text(
                                text = "No blocks recorded yet during this session. Your browsing is clear and chill!",
                                fontSize = 12.sp,
                                color = Color(0xFFA8A29E)
                            )
                        }
                    }
                }
            }

            // 5B. Zen Shield Self-Test & Edge-to-Edge Simulator
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1917)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF44403C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "🧪 Edge-to-Edge Self-Test & Simulator",
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFFEF3C7),
                                fontSize = 15.sp
                            )
                            if (selfTestChecks.isNotEmpty()) {
                                val passed = selfTestChecks.count { it.second }
                                Text(
                                    text = "$passed/${selfTestChecks.size} PASSED",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = if (passed == selfTestChecks.size) Color(0xFF34D399) else Color(0xFFFBBF24)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Safely verify all detection layers on your phone (Instagram/FB AI alt-text, 512-dim bikini skin-cluster vision, Whitelist priority & Room k-NN memory) without opening NSFW content.",
                            fontSize = 12.sp,
                            color = Color(0xFFA8A29E)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    coroutineScope.launch {
                                        val testEngine = TFLiteEmbeddingEngine(context)
                                        val decisionEngine = DecisionEngine(testEngine, vectorStore, customFilterManager)
                                        val checks = mutableListOf<Pair<String, Boolean>>()

                                        // 1. Accessibility Service Check
                                        val a11yOk = isAccessibilityServiceEnabled(context)
                                        isA11yActive = a11yOk
                                        checks.add("1. Screen Shield Service (${if (a11yOk) "Active" else "Enable above"})" to a11yOk)

                                        // 2. Fast-Path Explicit, Whitelist & Chat/Menu/Incognito Check
                                        val explicitBlocked = decisionEngine.evaluateFastPath("https://pornhub.com/video", "com.android.chrome").isMatched
                                        val wikiAllowed = !decisionEngine.evaluateFastPath("https://en.wikipedia.org/wiki/Bikini_history", "com.android.chrome").isMatched
                                        val chatNsfwAllowed = !decisionEngine.evaluateFastPath("In these chats when you explain the filters in which NSFW is written in the chat", "com.android.chrome").isMatched
                                        val menuIncognitoAllowed = !DecisionEngine.isActiveIncognitoNode("New incognito tab", "", "com.android.chrome:id/new_incognito_tab_menu_id")
                                        val closeIncognitoAllowed = !DecisionEngine.isActiveIncognitoNode("Close all Incognito tabs", "", "")
                                        val chromeIncognitoNtpText = "You’ve gone Incognito Now you can browse privately. However, downloads, bookmarks and reading list items will be saved. Your browsing history"
                                        val activeIncognitoCaught = DecisionEngine.isActiveIncognitoNode("You’ve gone Incognito", "", "com.android.chrome:id/new_tab_incognito_title") &&
                                                !DecisionEngine.isBrowserOverflowMenu(chromeIncognitoNtpText)
                                        checks.add("2. Fast-Path, Whitelist & Incognito Guard" to (explicitBlocked && wikiAllowed && chatNsfwAllowed && menuIncognitoAllowed && closeIncognitoAllowed && activeIncognitoCaught))

                                        // 3. Instagram / Facebook AI Alt-Text Bikini Check
                                        val igAltMatch = DecisionEngine.META_AI_REVEALING_ALT_TEXT.matcher(
                                            "Photo by @user, may be an image of 1 person, bikini, swimwear, beach"
                                        ).find()
                                        checks.add("3. Instagram/FB AI Image Alt-Text Bikini Guard" to igAltMatch)

                                        // 4. MobileNetV2 NSFW CNN + 512-Dim Embedding Check
                                        val cnnLoaded = testEngine.isRealModelLoaded()
                                        val synthBitmap = createSyntheticBikiniFeedBitmap()
                                        val visualResult = testEngine.classifyFrame(synthBitmap)
                                        synthBitmap.recycle()
                                        testEngine.close()
                                        val mlOk = cnnLoaded && visualResult.embedding.size == 512
                                        checks.add(
                                            "4. MobileNetV2 NSFW CNN + 512-Dim (${visualResult.inferenceTimeMs}ms)" to mlOk
                                        )

                                        // 5. Room SQLite k-NN Vector Memory Check
                                        val dbCount = vectorStore.getCount()
                                        vectorCount = dbCount
                                        val knnQuery = vectorStore.isKnownNsfwMatch(visualResult.embedding, threshold = 0.88f)
                                        checks.add("5. Room SQLite k-NN Vector Query ($dbCount stored)" to (knnQuery.bestSimilarity in 0f..1.01f))

                                        // 6. Night Owl Midnight Window Math Check
                                        val nightMathOk = CustomFilterManager.isHourInNightWindow(23, 23, 6) &&
                                                CustomFilterManager.isHourInNightWindow(2, 23, 6) &&
                                                !CustomFilterManager.isHourInNightWindow(14, 23, 6)
                                        checks.add("6. Night Owl Schedule Math (11 PM – 6 AM)" to nightMathOk)

                                        // 7. Local DNS Sinkhole Rule Engine Check
                                        val dnsRuleOk = SentinelDnsVpnService.shouldBlockDomain("pornhub.com", customFilterManager) &&
                                                !SentinelDnsVpnService.shouldBlockDomain("wikipedia.org", customFilterManager)
                                        checks.add("7. Local DNS Sinkhole Rules (${if (isDnsVpnActive) "VPN Active" else "Ready"})" to dnsRuleOk)

                                        selfTestChecks = checks
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Run 7-Point Self-Test", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }

                            OutlinedButton(
                                onClick = {
                                    coroutineScope.launch {
                                        val testEngine = TFLiteEmbeddingEngine(context)
                                        val synthBitmap = createSyntheticBikiniFeedBitmap()
                                        val visualResult = testEngine.classifyFrame(synthBitmap)
                                        synthBitmap.recycle()
                                        testEngine.close()

                                        val simulatedBlock = LastBlockedItem(
                                            timestamp = System.currentTimeMillis(),
                                            trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
                                            reason = "👙 Simulated IG Feed Post: Bikini skin-cluster (${(visualResult.sexy * 100).toInt()}% sexy, ${visualResult.inferenceTimeMs}ms)",
                                            sourcePackage = "com.instagram.android (Simulated)",
                                            classification = visualResult,
                                            embedding = visualResult.embedding,
                                            matchedVectorId = null,
                                            similarityScore = 0f
                                        )
                                        LastInspectionContext.set(simulatedBlock)
                                        lastBlocked = simulatedBlock
                                        showFeedbackDialog = true
                                    }
                                },
                                border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Simulate IG Bikini Block", fontSize = 12.sp, color = Color(0xFFFCD34D))
                            }
                        }

                        if (selfTestChecks.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                color = Color(0xFF12100E),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color(0xFF292524)),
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
                                                fontSize = 11.sp,
                                                color = Color(0xFFE7E5E4),
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = if (passed) "PASS ✓" else "CHECK !",
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                color = if (passed) Color(0xFF34D399) else Color(0xFFFBBF24)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Optional Collapsible Advanced Hardware Lockdown (ADB Device Owner)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF171412)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF292524)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showAdvancedAdbSection = !showAdvancedAdbSection }
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Advanced Hardware Lockdown (Optional)",
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFD6D3D1),
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = if (policyStatus.isDeviceOwner)
                                        "Device Owner active — OS uninstall & reset blocked"
                                    else
                                        "Optional USB/ADB setup to prevent app uninstallation",
                                    fontSize = 11.sp,
                                    color = Color(0xFF78716C)
                                )
                            }
                            Text(
                                text = if (showAdvancedAdbSection) "Hide ▲" else "Show ▼",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFF59E0B)
                            )
                        }

                        if (showAdvancedAdbSection) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Note: CapyGuard already works 100% on your phone using the Screen Inspection Shield above! You only need this optional USB/ADB step if you want Android OS to block uninstalling CapyGuard.",
                                fontSize = 11.sp,
                                color = Color(0xFFA8A29E),
                                lineHeight = 16.sp
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            PolicyRow(label = "Device Owner Status", active = policyStatus.isDeviceOwner)
                            PolicyRow(label = "Uninstall Restricted", active = policyStatus.isUninstallBlocked)
                            PolicyRow(label = "Factory Reset Blocked", active = policyStatus.isFactoryResetBlocked)
                            PolicyRow(label = "Safe Boot Disabled", active = policyStatus.isSafeBootBlocked)

                            Spacer(modifier = Modifier.height(10.dp))

                            val adbCmd = "adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver"
                            Surface(
                                color = Color(0xFF0C0A09),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color(0xFF292524)),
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
                                        color = Color(0xFFFCD34D),
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = {
                                            clipboardManager.setText(AnnotatedString(adbCmd))
                                            statusNotification = "Optional ADB command copied to clipboard."
                                        }
                                    ) {
                                        Text("Copy", color = Color(0xFFF59E0B), fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Generates a synthetic 224x224 mobile feed frame mimicking an Instagram/Facebook feed post:
 * - Dark top/bottom app chrome bars (rows 0 and 7)
 * - Center 6x6 feed viewport with a vertical warm skin-tone torso/limb cluster and high-contrast bikini straps
 * Used for safe, 100% offline self-testing of the 512-dim perceptual descriptor & k-NN calibration loop.
 */
private fun createSyntheticBikiniFeedBitmap(): Bitmap {
    val width = 224
    val height = 224
    val pixels = IntArray(width * height)
    val darkChrome = (0xFF shl 24) or (18 shl 16) or (18 shl 8) or 18
    val warmSkin = (0xFF shl 24) or (218 shl 16) or (152 shl 8) or 122
    val bikiniStrap = (0xFF shl 24) or (25 shl 16) or (25 shl 8) or 30
    val oceanBg = (0xFF shl 24) or (60 shl 16) or (130 shl 8) or 175

    for (y in 0 until height) {
        for (x in 0 until width) {
            val color = when {
                y < 28 || y >= 196 -> darkChrome // Top & bottom social app UI bars
                x in 42..182 && y in 36..188 -> {
                    // Alternating high-contrast bikini strap lines across torso skin cluster
                    if (y in 82..90 || y in 138..146) bikiniStrap else warmSkin
                }
                else -> oceanBg
            }
            pixels[y * width + x] = color
        }
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

@Composable
private fun ZenStatPill(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF12100E),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFF292524)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = accentColor
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 10.sp,
                color = Color(0xFFA8A29E)
            )
        }
    }
}

@Composable
private fun GuardToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        color = Color(0xFF12100E),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (checked) Color(0xFF78350F) else Color(0xFF292524)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (checked) Color(0xFFFEF3C7) else Color(0xFFA8A29E)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = Color(0xFF78716C),
                    lineHeight = 15.sp
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = Color(0xFFD97706),
                    uncheckedThumbColor = Color(0xFFA8A29E),
                    uncheckedTrackColor = Color(0xFF292524)
                )
            )
        }
    }
}

@Composable
private fun PolicyRow(label: String, active: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = Color(0xFFA8A29E), fontSize = 12.sp)
        Text(
            text = if (active) "LOCKED" else "OPTIONAL",
            color = if (active) Color(0xFF34D399) else Color(0xFF78716C),
            fontSize = 10.sp,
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

private fun isBatteryOptimizationIgnored(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun startDnsVpnService(context: Context) {
    val intent = Intent(context, SentinelDnsVpnService::class.java).apply {
        action = SentinelDnsVpnService.ACTION_START
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}

private fun stopDnsVpnService(context: Context) {
    val intent = Intent(context, SentinelDnsVpnService::class.java).apply {
        action = SentinelDnsVpnService.ACTION_STOP
    }
    context.startService(intent)
}



