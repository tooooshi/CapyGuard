package com.sentinel.edge.ui

import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.sentinel.edge.decision.CommunityBlocklistPreset
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.decision.LastInspectionContext
import com.sentinel.edge.decision.UpstreamDnsProvider
import com.sentinel.edge.decision.UpstreamDnsTransport
import com.sentinel.edge.interceptor.SentinelDnsVpnService
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.policy.PartnerWebhookManager
import com.sentinel.edge.policy.PolicyEnforcementManager
import com.sentinel.edge.policy.WebhookAlertEvent
import com.sentinel.edge.worker.CommunityBlocklistWorker
import com.sentinel.edge.worker.PartnerHeartbeatWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * State holder and action coordinator for [SentinelDashboardScreen].
 * Centralizes Compose state, store synchronization, and Partner PIN lockdown guards.
 */
internal class DashboardStateHolder(
    private val context: Context,
    private val policyManager: PolicyEnforcementManager,
    private val vectorStore: VectorStoreRepository,
    private val customFilterManager: CustomFilterManager,
    private val webhookManager: PartnerWebhookManager,
    private val coroutineScope: CoroutineScope,
    val snackbarHostState: SnackbarHostState,
    initialShowFeedback: Boolean
) {
    var isA11yActive by mutableStateOf(DashboardSystemUtils.isAccessibilityServiceEnabled(context))
    var isBatteryUnrestricted by mutableStateOf(DashboardSystemUtils.isBatteryOptimizationIgnored(context))
    var isDnsVpnActive by mutableStateOf(SentinelDnsVpnService.isRunning)
    var dnsBlockedCount by mutableStateOf(SentinelDnsVpnService.getBlockedDnsCount())
    var policyStatus by mutableStateOf(policyManager.getPolicyStatus())
    var zenStats by mutableStateOf(customFilterManager.getZenStats())
    var customBlockedTerms by mutableStateOf(customFilterManager.getCustomBlockedTerms())
    var whitelistedDomains by mutableStateOf(customFilterManager.getWhitelistedDomains())

    var socialFeedShieldEnabled by mutableStateOf(customFilterManager.isSocialFeedShieldEnabled())
    var targetedElementCoverEnabled by mutableStateOf(customFilterManager.isTargetedElementCoverEnabled())
    var incognitoGuardEnabled by mutableStateOf(customFilterManager.isIncognitoGuardEnabled())
    var settingsSelfDefenseEnabled by mutableStateOf(customFilterManager.isSettingsSelfDefenseEnabled())
    var nightOwlModeEnabled by mutableStateOf(customFilterManager.isNightOwlModeEnabled())
    var isNightWatchActiveNow by mutableStateOf(customFilterManager.isNightWatchCurrentlyActive())

    var vectorCount by mutableStateOf(0)
    var showFeedbackDialog by mutableStateOf(initialShowFeedback)
    var showAccountabilityDialog by mutableStateOf(false)
    var isSettingNewPasscode by mutableStateOf(false)
    var lastBlocked by mutableStateOf<LastBlockedItem?>(LastInspectionContext.get())
    var selfTestChecks by mutableStateOf<List<Pair<String, Boolean>>>(emptyList())

    var showImportPolicyDialog by mutableStateOf(false)
    var importPolicyText by mutableStateOf("")

    var webhookEnabled by mutableStateOf(webhookManager.isEnabled())
    var webhookUrlInput by mutableStateOf(webhookManager.getWebhookUrl())
    var webhookLastStatus by mutableStateOf(webhookManager.getLastDispatchStatus())

    var selectedCommunityPreset by mutableStateOf(customFilterManager.getCommunityPreset())
    var communityCustomUrl by mutableStateOf(customFilterManager.getCommunityCustomUrl())
    var communityAutoRefresh by mutableStateOf(customFilterManager.isCommunityAutoRefreshEnabled())
    var communityDomainCount by mutableStateOf(customFilterManager.getCommunityDomainCount())
    var communityLastUpdatedMs by mutableStateOf(customFilterManager.getCommunityLastUpdatedMs())
    var isRefreshingCommunity by mutableStateOf(false)

    var vpnCoexistenceMode by mutableStateOf(customFilterManager.isVpnCoexistenceModeEnabled())
    var selectedDnsProvider by mutableStateOf(customFilterManager.getUpstreamDnsProvider())
    var selectedDnsTransport by mutableStateOf(customFilterManager.getUpstreamDnsTransport())
    var nextDnsProfileId by mutableStateOf(customFilterManager.getNextDnsProfileId())

    fun showStatus(message: String) {
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    suspend fun refreshFromStores() {
        vectorCount = vectorStore.getCount()
        isA11yActive = DashboardSystemUtils.isAccessibilityServiceEnabled(context)
        isBatteryUnrestricted = DashboardSystemUtils.isBatteryOptimizationIgnored(context)
        isDnsVpnActive = SentinelDnsVpnService.isRunning
        dnsBlockedCount = SentinelDnsVpnService.getBlockedDnsCount()
        policyStatus = policyManager.getPolicyStatus()
        zenStats = customFilterManager.getZenStats()
        customBlockedTerms = customFilterManager.getCustomBlockedTerms()
        whitelistedDomains = customFilterManager.getWhitelistedDomains()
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

    private fun requirePartnerUnlockOrRun(
        condition: Boolean,
        lockedMessage: String,
        openPinDialog: Boolean = true,
        action: () -> Unit
    ) {
        if (condition && policyStatus.isAccountabilityArmed) {
            if (openPinDialog) {
                isSettingNewPasscode = false
                showAccountabilityDialog = true
            }
            showStatus(lockedMessage)
        } else {
            action()
        }
    }

    fun onVpnPermissionResult(granted: Boolean) {
        if (granted) {
            DashboardSystemUtils.startDnsVpnService(context)
            isDnsVpnActive = true
            showStatus("Local DNS Shield started!")
        } else {
            showStatus("VPN permission cancelled. Local DNS Shield remains off.")
        }
    }

    fun onFeedbackProcessed(message: String) {
        showStatus(message)
        coroutineScope.launch {
            vectorCount = vectorStore.getCount()
        }
    }

    fun onPasscodeDialogSuccess() {
        showAccountabilityDialog = false
        policyStatus = policyManager.getPolicyStatus()
        if (!isSettingNewPasscode) {
            showStatus("Partner PIN verified!")
        } else {
            showStatus("Accountability Partner Lock armed by ${policyStatus.partnerName}!")
        }
    }

    fun onConfirmImportPolicy() {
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
    }

    fun toggleSocialFeedShield(wantEnabled: Boolean) {
        requirePartnerUnlockOrRun(
            condition = !wantEnabled,
            lockedMessage = "Locked by ${policyStatus.partnerName}! Partner PIN required to turn off filter."
        ) {
            customFilterManager.setSocialFeedShieldEnabled(wantEnabled)
            socialFeedShieldEnabled = wantEnabled
        }
    }

    fun toggleTargetedElementCover(wantEnabled: Boolean) {
        requirePartnerUnlockOrRun(
            condition = !wantEnabled,
            lockedMessage = "Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Targeted Capybara Cover."
        ) {
            customFilterManager.setTargetedElementCoverEnabled(wantEnabled)
            targetedElementCoverEnabled = wantEnabled
        }
    }

    fun toggleIncognitoGuard(wantEnabled: Boolean) {
        requirePartnerUnlockOrRun(
            condition = !wantEnabled,
            lockedMessage = "Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Incognito Guard."
        ) {
            customFilterManager.setIncognitoGuardEnabled(wantEnabled)
            incognitoGuardEnabled = wantEnabled
        }
    }

    fun toggleSettingsSelfDefense(wantEnabled: Boolean) {
        requirePartnerUnlockOrRun(
            condition = !wantEnabled,
            lockedMessage = "Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Settings Lock."
        ) {
            customFilterManager.setSettingsSelfDefenseEnabled(wantEnabled)
            settingsSelfDefenseEnabled = wantEnabled
        }
    }

    fun toggleNightOwlMode(wantEnabled: Boolean) {
        requirePartnerUnlockOrRun(
            condition = !wantEnabled,
            lockedMessage = "Locked by ${policyStatus.partnerName}! Partner PIN required to turn off Night Owl Mode."
        ) {
            customFilterManager.setNightOwlModeEnabled(wantEnabled)
            nightOwlModeEnabled = wantEnabled
            isNightWatchActiveNow = customFilterManager.isNightWatchCurrentlyActive()
        }
    }

    fun addBlockedTerm(term: String) {
        customFilterManager.addCustomBlockedTerm(term)
        customBlockedTerms = customFilterManager.getCustomBlockedTerms()
        showStatus("Added '${term.trim()}' to custom blocklist.")
    }

    fun removeBlockedTerm(term: String) {
        requirePartnerUnlockOrRun(
            condition = true,
            lockedMessage = "Locked by ${policyStatus.partnerName}! Unlock partner lock first to remove blocked rules.",
            openPinDialog = false
        ) {
            customFilterManager.removeCustomBlockedTerm(term)
            customBlockedTerms = customFilterManager.getCustomBlockedTerms()
        }
    }

    fun addWhitelistedDomain(domain: String) {
        customFilterManager.addWhitelistedDomain(domain)
        whitelistedDomains = customFilterManager.getWhitelistedDomains()
        showStatus("Whitelisted '${domain.trim()}'.")
    }

    fun removeWhitelistedDomain(domain: String) {
        customFilterManager.removeWhitelistedDomain(domain)
        whitelistedDomains = customFilterManager.getWhitelistedDomains()
    }

    fun selectCommunityPreset(preset: CommunityBlocklistPreset) {
        requirePartnerUnlockOrRun(
            condition = preset == CommunityBlocklistPreset.NONE,
            lockedMessage = "Partner PIN required to disable community blocklist."
        ) {
            selectedCommunityPreset = preset
            customFilterManager.setCommunityPreset(preset)
            communityDomainCount = customFilterManager.getCommunityDomainCount()
            communityLastUpdatedMs = customFilterManager.getCommunityLastUpdatedMs()
        }
    }

    fun updateCommunityCustomUrl(url: String) {
        communityCustomUrl = url
        customFilterManager.setCommunityCustomUrl(url)
    }

    fun toggleCommunityAutoRefresh(enabled: Boolean) {
        requirePartnerUnlockOrRun(
            condition = !enabled,
            lockedMessage = "Partner PIN required to disable auto-refresh."
        ) {
            communityAutoRefresh = enabled
            customFilterManager.setCommunityAutoRefreshEnabled(enabled)
            if (enabled) {
                CommunityBlocklistWorker.scheduleWeekly(context)
            } else {
                CommunityBlocklistWorker.cancel(context)
            }
        }
    }

    fun refreshCommunityNow() {
        if (isRefreshingCommunity) return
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

    fun toggleVpnCoexistence(wantCoexistence: Boolean) {
        requirePartnerUnlockOrRun(
            condition = wantCoexistence,
            lockedMessage = "Locked by ${policyStatus.partnerName}! Partner PIN required to enable VPN Coexistence Mode."
        ) {
            customFilterManager.setVpnCoexistenceModeEnabled(wantCoexistence)
            vpnCoexistenceMode = wantCoexistence
            if (wantCoexistence) {
                DashboardSystemUtils.stopDnsVpnService(context)
                isDnsVpnActive = false
                showStatus("VPN Coexistence Mode enabled. Configure System Private DNS below.")
            } else {
                showStatus("VPN Coexistence Mode disabled. You can start Local DNS Shield.")
            }
        }
    }

    fun toggleDnsVpn(wantEnabled: Boolean, launchVpnPermission: (Intent) -> Unit) {
        requirePartnerUnlockOrRun(
            condition = !wantEnabled,
            lockedMessage = "Locked by ${policyStatus.partnerName}! Partner PIN required to turn off DNS Shield."
        ) {
            if (wantEnabled) {
                val prepareIntent = VpnService.prepare(context)
                if (prepareIntent != null) {
                    launchVpnPermission(prepareIntent)
                } else {
                    DashboardSystemUtils.startDnsVpnService(context)
                    isDnsVpnActive = true
                    showStatus("Local DNS Shield (${selectedDnsProvider.label}) started!")
                }
            } else {
                DashboardSystemUtils.stopDnsVpnService(context)
                isDnsVpnActive = false
                showStatus("Local DNS Shield stopped.")
            }
        }
    }

    fun selectDnsTransport(transport: UpstreamDnsTransport) {
        customFilterManager.setUpstreamDnsTransport(transport)
        selectedDnsTransport = transport
    }

    fun selectDnsProvider(provider: UpstreamDnsProvider) {
        customFilterManager.setUpstreamDnsProvider(provider)
        selectedDnsProvider = provider
    }

    fun updateNextDnsProfileId(raw: String) {
        nextDnsProfileId = raw
        customFilterManager.setNextDnsProfileId(raw)
    }

    fun openAccountabilityDialog() {
        isSettingNewPasscode = !policyStatus.isAccountabilityArmed
        showAccountabilityDialog = true
    }

    fun toggleWebhook(next: Boolean) {
        requirePartnerUnlockOrRun(
            condition = !next,
            lockedMessage = "Partner PIN required to disable webhook alerts."
        ) {
            webhookEnabled = next
            webhookManager.saveConfig(next, webhookUrlInput)
            PartnerHeartbeatWorker.syncSchedule(context)
        }
    }

    fun saveAndTestWebhook() {
        requirePartnerUnlockOrRun(
            condition = webhookUrlInput.trim() != webhookManager.getWebhookUrl(),
            lockedMessage = "Partner PIN required to change webhook URL."
        ) {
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
    }

    fun exportRules(clipboardManager: ClipboardManager) {
        val exported = customFilterManager.exportPolicyJson()
        clipboardManager.setText(AnnotatedString(exported))
        showStatus("Copied rules backup to clipboard.")
    }

    fun requestImportRules() {
        requirePartnerUnlockOrRun(
            condition = true,
            lockedMessage = "Partner PIN required to import rules while locked."
        ) {
            showImportPolicyDialog = true
        }
    }

    fun runSevenPointSelfTest() {
        coroutineScope.launch {
            val result = DashboardSelfTestRunner.runSevenPointSelfTest(
                context = context,
                vectorStore = vectorStore,
                customFilterManager = customFilterManager,
                isDnsVpnActive = isDnsVpnActive
            )
            isA11yActive = result.isA11yActive
            vectorCount = result.vectorCount
            selfTestChecks = result.checks
        }
    }

    fun simulateIgBikiniBlock() {
        coroutineScope.launch {
            lastBlocked = DashboardSelfTestRunner.simulateIgBikiniBlock(context)
            showFeedbackDialog = true
        }
    }
}

@Composable
internal fun rememberDashboardStateHolder(
    context: Context,
    policyManager: PolicyEnforcementManager,
    vectorStore: VectorStoreRepository,
    customFilterManager: CustomFilterManager,
    initialShowFeedback: Boolean
): DashboardStateHolder {
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val webhookManager = remember(context) { PartnerWebhookManager(context) }
    return remember(context, policyManager, vectorStore, customFilterManager) {
        DashboardStateHolder(
            context = context,
            policyManager = policyManager,
            vectorStore = vectorStore,
            customFilterManager = customFilterManager,
            webhookManager = webhookManager,
            coroutineScope = coroutineScope,
            snackbarHostState = snackbarHostState,
            initialShowFeedback = initialShowFeedback
        )
    }
}
