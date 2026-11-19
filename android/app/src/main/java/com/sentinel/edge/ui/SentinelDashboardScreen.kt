package com.sentinel.edge.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.sentinel.edge.interceptor.SentinelDnsVpnService
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.ml.TFLiteEmbeddingEngine
import com.sentinel.edge.policy.PartnerWebhookManager
import com.sentinel.edge.policy.PolicyEnforcementManager
import com.sentinel.edge.policy.WebhookAlertEvent
import com.sentinel.edge.ui.accountability.AccountabilityPasscodeDialog
import com.sentinel.edge.ui.feedback.BlockedContentFeedbackDialog
import com.sentinel.edge.ui.screens.AdvancedTab
import com.sentinel.edge.ui.screens.FiltersTab
import com.sentinel.edge.ui.screens.PartnerTab
import com.sentinel.edge.ui.screens.ShieldTab
import com.sentinel.edge.ui.screens.capyOutlinedTextFieldColors
import com.sentinel.edge.ui.theme.CapyGuardColors
import com.sentinel.edge.worker.CommunityBlocklistWorker
import com.sentinel.edge.worker.PartnerHeartbeatWorker
import kotlinx.coroutines.launch

private enum class DashboardTab(val label: String, val icon: ImageVector) {
    SHIELD("Shield", Icons.Rounded.Home),
    FILTERS("Filters", Icons.Rounded.List),
    PARTNER("Partner", Icons.Rounded.Lock),
    ADVANCED("Advanced", Icons.Rounded.Settings)
}

/**
 * SentinelDashboardScreen (CapyGuard Zen Shield Dashboard)
 *
 * 4-tab Material 3 NavigationBar shell hosting Shield, Filters, Partner, and Advanced screens,
 * shared SnackbarHost feedback, and modal dialogs.
 */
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
    val snackbarHostState = remember { SnackbarHostState() }

    fun showStatus(message: String) {
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    var selectedTab by rememberSaveable { mutableStateOf(DashboardTab.SHIELD) }
    val saveableStateHolder = rememberSaveableStateHolder()

    var isA11yActive by remember(resumeKey) { mutableStateOf(isAccessibilityServiceEnabled(context)) }
    var isBatteryUnrestricted by remember(resumeKey) { mutableStateOf(isBatteryOptimizationIgnored(context)) }
    var isDnsVpnActive by remember(resumeKey) { mutableStateOf(SentinelDnsVpnService.isRunning) }
    var dnsBlockedCount by remember(resumeKey) { mutableStateOf(SentinelDnsVpnService.getBlockedDnsCount()) }
    var policyStatus by remember(resumeKey) { mutableStateOf(policyManager.getPolicyStatus()) }
    var zenStats by remember(resumeKey) { mutableStateOf(customFilterManager.getZenStats()) }
    var customBlockedTerms by remember(resumeKey) { mutableStateOf(customFilterManager.getCustomBlockedTerms()) }
    var whitelistedDomains by remember(resumeKey) { mutableStateOf(customFilterManager.getWhitelistedDomains()) }

    var socialFeedShieldEnabled by remember(resumeKey) { mutableStateOf(customFilterManager.isSocialFeedShieldEnabled()) }
    var targetedElementCoverEnabled by remember(resumeKey) { mutableStateOf(customFilterManager.isTargetedElementCoverEnabled()) }
    var incognitoGuardEnabled by remember(resumeKey) { mutableStateOf(customFilterManager.isIncognitoGuardEnabled()) }
    var settingsSelfDefenseEnabled by remember(resumeKey) { mutableStateOf(customFilterManager.isSettingsSelfDefenseEnabled()) }
    var nightOwlModeEnabled by remember(resumeKey) { mutableStateOf(customFilterManager.isNightOwlModeEnabled()) }
    var isNightWatchActiveNow by remember(resumeKey) { mutableStateOf(customFilterManager.isNightWatchCurrentlyActive()) }

    var vectorCount by remember { mutableStateOf(0) }
    var showFeedbackDialog by remember(initialShowFeedback) { mutableStateOf(initialShowFeedback) }
    var showAccountabilityDialog by remember { mutableStateOf(false) }
    var isSettingNewPasscode by remember { mutableStateOf(false) }
    var lastBlocked by remember(resumeKey) { mutableStateOf<LastBlockedItem?>(LastInspectionContext.get()) }
    var selfTestChecks by remember { mutableStateOf<List<Pair<String, Boolean>>>(emptyList()) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startDnsVpnService(context)
            isDnsVpnActive = true
            showStatus("Local DNS Shield started!")
        } else {
            showStatus("VPN permission cancelled. Local DNS Shield remains off.")
        }
    }

    var showImportPolicyDialog by remember { mutableStateOf(false) }
    var importPolicyText by remember { mutableStateOf("") }

    val webhookManager = remember { PartnerWebhookManager(context) }
    var webhookEnabled by remember(resumeKey) { mutableStateOf(webhookManager.isEnabled()) }
    var webhookUrlInput by remember(resumeKey) { mutableStateOf(webhookManager.getWebhookUrl()) }
    var webhookLastStatus by remember(resumeKey) { mutableStateOf(webhookManager.getLastDispatchStatus()) }

    var selectedCommunityPreset by remember(resumeKey) { mutableStateOf(customFilterManager.getCommunityPreset()) }
    var communityCustomUrl by remember(resumeKey) { mutableStateOf(customFilterManager.getCommunityCustomUrl()) }
    var communityAutoRefresh by remember(resumeKey) { mutableStateOf(customFilterManager.isCommunityAutoRefreshEnabled()) }
    var communityDomainCount by remember(resumeKey) { mutableStateOf(customFilterManager.getCommunityDomainCount()) }
    var communityLastUpdatedMs by remember(resumeKey) { mutableStateOf(customFilterManager.getCommunityLastUpdatedMs()) }
    var isRefreshingCommunity by remember { mutableStateOf(false) }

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
        targetedElementCoverEnabled = customFilterManager.isTargetedElementCoverEnabled()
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
                showStatus(message)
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
                policyStatus = policyManager.getPolicyStatus()
                if (!isSettingNewPasscode) {
                    showStatus("Partner PIN verified!")
                } else {
                    showStatus("Accountability Partner Lock armed by ${policyStatus.partnerName}!")
                }
            }
        )
    }

    if (showImportPolicyDialog) {
        AlertDialog(
            onDismissRequest = { showImportPolicyDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "Restore Rules Backup",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste a rules backup exported from CapyGuard or the Web Partner Portal.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = importPolicyText,
                        onValueChange = { importPolicyText = it },
                        placeholder = {
                            Text(
                                text = "{\"schema\":\"capyguard-policy-v1\", ...}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        minLines = 5,
                        maxLines = 8,
                        colors = capyOutlinedTextFieldColors(),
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
                            targetedElementCoverEnabled = customFilterManager.isTargetedElementCoverEnabled()
                            incognitoGuardEnabled = customFilterManager.isIncognitoGuardEnabled()
                            settingsSelfDefenseEnabled = customFilterManager.isSettingsSelfDefenseEnabled()
                            nightOwlModeEnabled = customFilterManager.isNightOwlModeEnabled()
                            isNightWatchActiveNow = customFilterManager.isNightWatchCurrentlyActive()
                            showImportPolicyDialog = false
                            importPolicyText = ""
                            showStatus("Restored rules and protection settings!")
                        } else {
                            showStatus("Invalid rules backup format.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Restore", color = MaterialTheme.colorScheme.onPrimary)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showImportPolicyDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    Scaffold(
        topBar = {
            Surface(
                color = CapyGuardColors.TopBarBackground,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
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
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                ) {
                                    Text(
                                        text = "ZEN SHIELD",
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = CapyGuardColors.WarningText,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "100% On-Device · Private",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        color = if (isA11yActive) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isA11yActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(
                            text = if (isA11yActive) "PROTECTED" else "SETUP",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isA11yActive) CapyGuardColors.SuccessLight else CapyGuardColors.WarningText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = CapyGuardColors.TopBarBackground,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                DashboardTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    actionColor = MaterialTheme.colorScheme.tertiary
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            saveableStateHolder.SaveableStateProvider(selectedTab) {
                when (selectedTab) {
                DashboardTab.SHIELD -> {
                    ShieldTab(
                        context = context,
                        isA11yActive = isA11yActive,
                        isBatteryUnrestricted = isBatteryUnrestricted,
                        zenStats = zenStats,
                        vectorCount = vectorCount,
                        socialFeedShieldEnabled = socialFeedShieldEnabled,
                        targetedElementCoverEnabled = targetedElementCoverEnabled,
                        incognitoGuardEnabled = incognitoGuardEnabled,
                        settingsSelfDefenseEnabled = settingsSelfDefenseEnabled,
                        nightOwlModeEnabled = nightOwlModeEnabled,
                        isNightWatchActiveNow = isNightWatchActiveNow,
                        lastBlocked = lastBlocked,
                        onToggleSocialFeedShield = { wantEnabled ->
                            if (!wantEnabled && policyStatus.isAccountabilityArmed) {
                                showStatus("Locked by ${policyStatus.partnerName}! Partner PIN required to turn off filter.")
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                            } else {
                                customFilterManager.setSocialFeedShieldEnabled(wantEnabled)
                                socialFeedShieldEnabled = wantEnabled
                            }
                        },
                        onToggleTargetedElementCover = { wantEnabled ->
                            if (!wantEnabled && policyStatus.isAccountabilityArmed) {
                                showStatus("Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Targeted Capybara Cover.")
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                            } else {
                                customFilterManager.setTargetedElementCoverEnabled(wantEnabled)
                                targetedElementCoverEnabled = wantEnabled
                            }
                        },
                        onToggleIncognitoGuard = { wantEnabled ->
                            if (!wantEnabled && policyStatus.isAccountabilityArmed) {
                                showStatus("Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Incognito Guard.")
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                            } else {
                                customFilterManager.setIncognitoGuardEnabled(wantEnabled)
                                incognitoGuardEnabled = wantEnabled
                            }
                        },
                        onToggleSettingsSelfDefense = { wantEnabled ->
                            if (!wantEnabled && policyStatus.isAccountabilityArmed) {
                                showStatus("Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Settings Lock.")
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                            } else {
                                customFilterManager.setSettingsSelfDefenseEnabled(wantEnabled)
                                settingsSelfDefenseEnabled = wantEnabled
                            }
                        },
                        onToggleNightOwlMode = { wantEnabled ->
                            if (!wantEnabled && policyStatus.isAccountabilityArmed) {
                                showStatus("Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Night Owl Mode.")
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                            } else {
                                customFilterManager.setNightOwlModeEnabled(wantEnabled)
                                nightOwlModeEnabled = wantEnabled
                                isNightWatchActiveNow = customFilterManager.isNightWatchCurrentlyActive()
                            }
                        },
                        onOpenFeedbackDialog = { showFeedbackDialog = true },
                        onShowMessage = ::showStatus
                    )
                }

                DashboardTab.FILTERS -> {
                    FiltersTab(
                        context = context,
                        clipboardManager = clipboardManager,
                        customBlockedTerms = customBlockedTerms,
                        whitelistedDomains = whitelistedDomains,
                        selectedCommunityPreset = selectedCommunityPreset,
                        communityCustomUrl = communityCustomUrl,
                        communityAutoRefresh = communityAutoRefresh,
                        communityDomainCount = communityDomainCount,
                        communityLastUpdatedMs = communityLastUpdatedMs,
                        isRefreshingCommunity = isRefreshingCommunity,
                        vpnCoexistenceMode = vpnCoexistenceMode,
                        isDnsVpnActive = isDnsVpnActive,
                        dnsBlockedCount = dnsBlockedCount,
                        selectedDnsTransport = selectedDnsTransport,
                        selectedDnsProvider = selectedDnsProvider,
                        nextDnsProfileId = nextDnsProfileId,
                        onAddBlockedTerm = { term ->
                            customFilterManager.addCustomBlockedTerm(term)
                            customBlockedTerms = customFilterManager.getCustomBlockedTerms()
                            showStatus("Added '${term.trim()}' to custom blocklist.")
                        },
                        onRemoveBlockedTerm = { term ->
                            if (policyStatus.isAccountabilityArmed) {
                                showStatus("Locked by ${policyStatus.partnerName}! Unlock partner lock first to remove blocked rules.")
                            } else {
                                customFilterManager.removeCustomBlockedTerm(term)
                                customBlockedTerms = customFilterManager.getCustomBlockedTerms()
                            }
                        },
                        onAddWhitelistedDomain = { domain ->
                            customFilterManager.addWhitelistedDomain(domain)
                            whitelistedDomains = customFilterManager.getWhitelistedDomains()
                            showStatus("Whitelisted '${domain.trim()}'.")
                        },
                        onRemoveWhitelistedDomain = { domain ->
                            customFilterManager.removeWhitelistedDomain(domain)
                            whitelistedDomains = customFilterManager.getWhitelistedDomains()
                        },
                        onSelectCommunityPreset = { preset ->
                            if (preset == CommunityBlocklistPreset.NONE && policyStatus.isAccountabilityArmed) {
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                                showStatus("Partner PIN required to disable community blocklist.")
                            } else {
                                selectedCommunityPreset = preset
                                customFilterManager.setCommunityPreset(preset)
                                communityDomainCount = customFilterManager.getCommunityDomainCount()
                                communityLastUpdatedMs = customFilterManager.getCommunityLastUpdatedMs()
                            }
                        },
                        onUpdateCommunityCustomUrl = { url ->
                            communityCustomUrl = url
                            customFilterManager.setCommunityCustomUrl(url)
                        },
                        onToggleCommunityAutoRefresh = { enabled ->
                            if (!enabled && policyStatus.isAccountabilityArmed) {
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                                showStatus("Partner PIN required to disable auto-refresh.")
                            } else {
                                communityAutoRefresh = enabled
                                customFilterManager.setCommunityAutoRefreshEnabled(enabled)
                                if (enabled) {
                                    CommunityBlocklistWorker.scheduleWeekly(context)
                                } else {
                                    CommunityBlocklistWorker.cancel(context)
                                }
                            }
                        },
                        onRefreshCommunityNow = {
                            if (!isRefreshingCommunity) {
                                isRefreshingCommunity = true
                                coroutineScope.launch {
                                    val res = customFilterManager.refreshCommunityBlocklist()
                                    isRefreshingCommunity = false
                                    communityDomainCount = customFilterManager.getCommunityDomainCount()
                                    communityLastUpdatedMs = customFilterManager.getCommunityLastUpdatedMs()
                                    res.onSuccess { count ->
                                        showStatus("Loaded $count community blocklist domains.")
                                    }.onFailure { err ->
                                        showStatus("Blocklist refresh failed: ${err.message}")
                                    }
                                }
                            }
                        },
                        onToggleVpnCoexistence = { wantCoexistence ->
                            if (wantCoexistence && policyStatus.isAccountabilityArmed) {
                                showStatus("Locked by ${policyStatus.partnerName}! Partner PIN required to enable VPN Coexistence Mode.")
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                            } else {
                                customFilterManager.setVpnCoexistenceModeEnabled(wantCoexistence)
                                vpnCoexistenceMode = wantCoexistence
                                if (wantCoexistence) {
                                    stopDnsVpnService(context)
                                    isDnsVpnActive = false
                                    showStatus("VPN Coexistence Mode enabled. Configure System Private DNS below.")
                                } else {
                                    showStatus("VPN Coexistence Mode disabled. You can start Local DNS Shield.")
                                }
                            }
                        },
                        onToggleDnsVpn = { wantEnabled ->
                            if (!wantEnabled && policyStatus.isAccountabilityArmed) {
                                showStatus("Locked by ${policyStatus.partnerName}! Partner PIN required to turn off DNS Shield.")
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                            } else if (wantEnabled) {
                                val prepareIntent = VpnService.prepare(context)
                                if (prepareIntent != null) {
                                    vpnPermissionLauncher.launch(prepareIntent)
                                } else {
                                    startDnsVpnService(context)
                                    isDnsVpnActive = true
                                    showStatus("Local DNS Shield (${selectedDnsProvider.label}) started!")
                                }
                            } else {
                                stopDnsVpnService(context)
                                isDnsVpnActive = false
                                showStatus("Local DNS Shield stopped.")
                            }
                        },
                        onSelectDnsTransport = { transport ->
                            customFilterManager.setUpstreamDnsTransport(transport)
                            selectedDnsTransport = transport
                        },
                        onSelectDnsProvider = { provider ->
                            customFilterManager.setUpstreamDnsProvider(provider)
                            selectedDnsProvider = provider
                        },
                        onUpdateNextDnsProfileId = { raw ->
                            nextDnsProfileId = raw
                            customFilterManager.setNextDnsProfileId(raw)
                        },
                        onShowMessage = ::showStatus
                    )
                }

                DashboardTab.PARTNER -> {
                    PartnerTab(
                        policyStatus = policyStatus,
                        webhookEnabled = webhookEnabled,
                        webhookUrlInput = webhookUrlInput,
                        webhookLastStatus = webhookLastStatus,
                        onOpenAccountabilityDialog = {
                            isSettingNewPasscode = !policyStatus.isAccountabilityArmed
                            showAccountabilityDialog = true
                        },
                        onToggleWebhook = { next ->
                            if (!next && policyStatus.isAccountabilityArmed) {
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                                showStatus("Partner PIN required to disable webhook alerts.")
                            } else {
                                webhookEnabled = next
                                webhookManager.saveConfig(next, webhookUrlInput)
                                PartnerHeartbeatWorker.syncSchedule(context)
                            }
                        },
                        onUpdateWebhookUrl = { webhookUrlInput = it },
                        onSaveAndTestWebhook = {
                            if (policyStatus.isAccountabilityArmed && webhookUrlInput.trim() != webhookManager.getWebhookUrl()) {
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                                showStatus("Partner PIN required to change webhook URL.")
                            } else {
                                webhookManager.saveConfig(webhookEnabled, webhookUrlInput)
                                PartnerHeartbeatWorker.syncSchedule(context)
                                coroutineScope.launch {
                                    val res = webhookManager.dispatchEvent(WebhookAlertEvent.TEST_PING, force = true)
                                    webhookLastStatus = webhookManager.getLastDispatchStatus()
                                    showStatus(
                                        if (res.success) {
                                            "Webhook test ping succeeded (HTTP ${res.statusCode ?: 200})."
                                        } else {
                                            "Webhook test ping failed: ${res.error ?: "unknown"}"
                                        }
                                    )
                                }
                            }
                        },
                        onExportRules = {
                            val exported = customFilterManager.exportPolicyJson()
                            clipboardManager.setText(AnnotatedString(exported))
                            showStatus("Copied rules backup to clipboard.")
                        },
                        onImportRules = {
                            if (policyStatus.isAccountabilityArmed) {
                                isSettingNewPasscode = false
                                showAccountabilityDialog = true
                                showStatus("Partner PIN required to import rules while locked.")
                            } else {
                                showImportPolicyDialog = true
                            }
                        }
                    )
                }

                DashboardTab.ADVANCED -> {
                    AdvancedTab(
                        clipboardManager = clipboardManager,
                        vectorCount = vectorCount,
                        selfTestChecks = selfTestChecks,
                        policyStatus = policyStatus,
                        onRunSevenPointSelfTest = {
                            coroutineScope.launch {
                                val testEngine = TFLiteEmbeddingEngine(context)
                                val decisionEngine = DecisionEngine(testEngine, vectorStore, customFilterManager)
                                val checks = mutableListOf<Pair<String, Boolean>>()

                                val a11yOk = isAccessibilityServiceEnabled(context)
                                isA11yActive = a11yOk
                                checks.add("1. Screen Shield Service (${if (a11yOk) "Active" else "Enable in Shield tab"})" to a11yOk)

                                val explicitBlocked = decisionEngine.evaluateFastPath("https://pornhub.com/video", "com.android.chrome").isMatched
                                val wikiAllowed = !decisionEngine.evaluateFastPath("https://en.wikipedia.org/wiki/Bikini_history", "com.android.chrome").isMatched
                                val chatNsfwAllowed = !decisionEngine.evaluateFastPath("In these chats when you explain the filters in which NSFW is written in the chat", "com.android.chrome").isMatched
                                val menuIncognitoAllowed = !DecisionEngine.isActiveIncognitoNode("New incognito tab", "", "com.android.chrome:id/new_incognito_tab_menu_id")
                                val closeIncognitoAllowed = !DecisionEngine.isActiveIncognitoNode("Close all Incognito tabs", "", "")
                                val chromeIncognitoNtpText = "You’ve gone Incognito Now you can browse privately. However, downloads, bookmarks and reading list items will be saved. Your browsing history"
                                val activeIncognitoCaught = DecisionEngine.isActiveIncognitoNode("You’ve gone Incognito", "", "com.android.chrome:id/new_tab_incognito_title") &&
                                    !DecisionEngine.isBrowserOverflowMenu(chromeIncognitoNtpText)
                                checks.add("2. Fast-Path, Whitelist & Incognito Guard" to (explicitBlocked && wikiAllowed && chatNsfwAllowed && menuIncognitoAllowed && closeIncognitoAllowed && activeIncognitoCaught))

                                val igAltMatch = DecisionEngine.META_AI_REVEALING_ALT_TEXT.matcher(
                                    "Photo by @user, may be an image of 1 person, bikini, swimwear, beach"
                                ).find()
                                checks.add("3. Instagram/FB AI Image Alt-Text Bikini Guard" to igAltMatch)

                                val cnnLoaded = testEngine.isRealModelLoaded()
                                val synthBitmap = createSyntheticBikiniFeedBitmap()
                                val visualResult = try {
                                    testEngine.classifyFrame(synthBitmap)
                                } finally {
                                    synthBitmap.recycle()
                                    testEngine.close()
                                }
                                val mlOk = cnnLoaded && visualResult.embedding.size == 512
                                checks.add("4. MobileNetV2 NSFW CNN + 512-Dim (${visualResult.inferenceTimeMs}ms)" to mlOk)

                                val dbCount = vectorStore.getCount()
                                vectorCount = dbCount
                                val knnQuery = vectorStore.isKnownNsfwMatch(visualResult.embedding, threshold = 0.88f)
                                checks.add("5. Room SQLite k-NN Vector Query ($dbCount stored)" to (knnQuery.bestSimilarity in 0f..1.01f))

                                val nightMathOk = CustomFilterManager.isHourInNightWindow(23, 23, 6) &&
                                    CustomFilterManager.isHourInNightWindow(2, 23, 6) &&
                                    !CustomFilterManager.isHourInNightWindow(14, 23, 6)
                                checks.add("6. Night Owl Schedule Math (11 PM – 6 AM)" to nightMathOk)

                                val dnsRuleOk = SentinelDnsVpnService.shouldBlockDomain("pornhub.com", customFilterManager) &&
                                    !SentinelDnsVpnService.shouldBlockDomain("wikipedia.org", customFilterManager)
                                checks.add("7. Local DNS Sinkhole Rules (${if (isDnsVpnActive) "VPN Active" else "Ready"})" to dnsRuleOk)

                                selfTestChecks = checks
                            }
                        },
                        onSimulateIgBikiniBlock = {
                            coroutineScope.launch {
                                val testEngine = TFLiteEmbeddingEngine(context)
                                val synthBitmap = createSyntheticBikiniFeedBitmap()
                                val visualResult = try {
                                    testEngine.classifyFrame(synthBitmap)
                                } finally {
                                    synthBitmap.recycle()
                                    testEngine.close()
                                }

                                val simulatedBlock = LastBlockedItem(
                                    timestamp = System.currentTimeMillis(),
                                    trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
                                    reason = "Simulated IG Feed Post: Bikini skin-cluster (${(visualResult.sexy * 100).toInt()}% sexy, ${visualResult.inferenceTimeMs}ms)",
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
                        onOpenFeedbackDialog = { showFeedbackDialog = true },
                        onShowMessage = ::showStatus
                    )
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
                y < 28 || y >= 196 -> darkChrome
                x in 42..182 && y in 36..188 -> {
                    if (y in 82..90 || y in 138..146) bikiniStrap else warmSkin
                }
                else -> oceanBg
            }
            pixels[y * width + x] = color
        }
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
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
