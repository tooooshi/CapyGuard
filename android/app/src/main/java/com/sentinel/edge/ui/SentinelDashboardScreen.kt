package com.sentinel.edge.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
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
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.decision.LastInspectionContext
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.policy.PolicyEnforcementManager
import com.sentinel.edge.ui.accountability.AccountabilityPasscodeDialog
import com.sentinel.edge.ui.feedback.BlockedContentFeedbackDialog
import kotlinx.coroutines.launch

/**
 * SentinelDashboardScreen (CapyGuard Zen Shield Dashboard)
 *
 * Production Jetpack Compose dashboard featuring:
 * - Warm Capybara Zen theme (#12100E / #1C1917 / Amber-500) & bundled Capybara artwork
 * - Zen Streak Counter & Daily Interception Stats
 * - One-tap Accessibility Screen Shield status & settings launcher
 * - Accountability Partner Passcode Lockout (with PBKDF2 hashing)
 * - Custom Blocklist & Whitelist Manager
 * - Recent Block Feedback Calibration & Edge k-NN Vector Memory Inspector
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
    var policyStatus by remember(resumeKey) { mutableStateOf(policyManager.getPolicyStatus()) }
    var zenStats by remember(resumeKey) { mutableStateOf(customFilterManager.getZenStats()) }
    var customBlockedTerms by remember(resumeKey) { mutableStateOf(customFilterManager.getCustomBlockedTerms()) }
    var whitelistedDomains by remember(resumeKey) { mutableStateOf(customFilterManager.getWhitelistedDomains()) }

    // Ingenious Guard Toggles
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

    // Custom filter inputs
    var newBlockedInput by remember { mutableStateOf("") }
    var newWhitelistInput by remember { mutableStateOf("") }
    var activeFilterTab by remember { mutableStateOf(0) } // 0 = Blocked, 1 = Whitelist
    var showAdvancedAdbSection by remember { mutableStateOf(false) }

    LaunchedEffect(resumeKey) {
        vectorCount = vectorStore.getCount()
        isA11yActive = isAccessibilityServiceEnabled(context)
        policyStatus = policyManager.getPolicyStatus()
        zenStats = customFilterManager.getZenStats()
        lastBlocked = LastInspectionContext.get()
        incognitoGuardEnabled = customFilterManager.isIncognitoGuardEnabled()
        settingsSelfDefenseEnabled = customFilterManager.isSettingsSelfDefenseEnabled()
        nightOwlModeEnabled = customFilterManager.isNightOwlModeEnabled()
        isNightWatchActiveNow = customFilterManager.isNightWatchCurrentlyActive()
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

                        // Built-in 512-dim Visual Descriptor Status Pill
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
                                        text = "🧠 512-Dim Spatial Perceptual Descriptor",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFFDE68A)
                                    )
                                    Text(
                                        text = "Extracts 8x8 YCbCr skin-tone & luminance vectors in < 2ms for instant local Room k-NN learning.",
                                        fontSize = 11.sp,
                                        color = Color(0xFFA8A29E)
                                    )
                                }
                                Text(
                                    text = "ACTIVE",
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

