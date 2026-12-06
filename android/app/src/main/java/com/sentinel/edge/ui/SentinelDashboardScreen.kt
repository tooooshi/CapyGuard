package com.sentinel.edge.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.policy.PolicyEnforcementManager
import com.sentinel.edge.ui.accountability.AccountabilityPasscodeDialog
import com.sentinel.edge.ui.feedback.BlockedContentFeedbackDialog
import com.sentinel.edge.ui.screens.AdvancedTab
import com.sentinel.edge.ui.screens.DashboardBottomBar
import com.sentinel.edge.ui.screens.DashboardTab
import com.sentinel.edge.ui.screens.DashboardTopBar
import com.sentinel.edge.ui.screens.FiltersTab
import com.sentinel.edge.ui.screens.ImportPolicyDialog
import com.sentinel.edge.ui.screens.PartnerTab
import com.sentinel.edge.ui.screens.ScriptureLibraryActions
import com.sentinel.edge.ui.screens.ScriptureLibraryState
import com.sentinel.edge.ui.screens.ShieldTab
import com.sentinel.edge.ui.scripture.ScriptureReaderDialog

/**
 * SentinelDashboardScreen (CapyGuard Zen Shield Dashboard)
 *
 * Thin 4-tab Material 3 NavigationBar shell hosting Shield, Filters, Partner, and Advanced screens,
 * shared SnackbarHost feedback, and modal dialogs.
 */
@Composable
fun SentinelDashboardScreen(
    policyManager: PolicyEnforcementManager,
    vectorStore: VectorStoreRepository,
    customFilterManager: CustomFilterManager,
    initialShowFeedback: Boolean = false,
    initialScripturePackage: String? = null,
    initialScriptureWebsite: String? = null,
    scriptureGateTriggerNonce: Int = 0,
    resumeKey: Int = 0
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val state = rememberDashboardStateHolder(
        context = context,
        policyManager = policyManager,
        vectorStore = vectorStore,
        customFilterManager = customFilterManager,
        initialShowFeedback = initialShowFeedback
    )

    var selectedTab by rememberSaveable { mutableStateOf(DashboardTab.SHIELD) }
    val saveableStateHolder = rememberSaveableStateHolder()

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        state.onVpnPermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(initialShowFeedback) {
        if (initialShowFeedback) {
            state.showFeedbackDialog = true
        }
    }

    LaunchedEffect(scriptureGateTriggerNonce) {
        if (scriptureGateTriggerNonce > 0) {
            state.scriptureGate.openReader(initialScripturePackage, initialScriptureWebsite)
        }
    }

    LaunchedEffect(resumeKey) {
        state.refreshFromStores()
    }

    if (state.showFeedbackDialog) {
        BlockedContentFeedbackDialog(
            lastBlocked = state.lastBlocked,
            vectorStore = vectorStore,
            onDismiss = { state.showFeedbackDialog = false },
            onFeedbackProcessed = state::onFeedbackProcessed,
            onWhitelistDomain = state::addWhitelistedDomain
        )
    }

    if (state.showAccountabilityDialog) {
        AccountabilityPasscodeDialog(
            accountabilityManager = policyManager.getAccountabilityManager(),
            isSettingNewPasscode = state.isSettingNewPasscode,
            onDismiss = { state.showAccountabilityDialog = false },
            onPasscodeSuccess = state::onPasscodeDialogSuccess
        )
    }

    if (state.showImportPolicyDialog) {
        ImportPolicyDialog(
            importPolicyText = state.importPolicyText,
            onTextChange = { state.importPolicyText = it },
            onConfirm = state::onConfirmImportPolicy,
            onDismiss = { state.showImportPolicyDialog = false }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        topBar = { DashboardTopBar(isA11yActive = state.isA11yActive) },
        bottomBar = {
            DashboardBottomBar(
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it }
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = state.snackbarHostState) { data ->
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
                    DashboardTab.SHIELD -> ShieldTab(
                        context = context,
                        isA11yActive = state.isA11yActive,
                        isBatteryUnrestricted = state.isBatteryUnrestricted,
                        zenStats = state.zenStats,
                        vectorCount = state.vectorCount,
                        socialFeedShieldEnabled = state.socialFeedShieldEnabled,
                        targetedElementCoverEnabled = state.targetedElementCoverEnabled,
                        incognitoGuardEnabled = state.incognitoGuardEnabled,
                        settingsSelfDefenseEnabled = state.settingsSelfDefenseEnabled,
                        nightOwlModeEnabled = state.nightOwlModeEnabled,
                        isNightWatchActiveNow = state.isNightWatchActiveNow,
                        lastBlocked = state.lastBlocked,
                        scriptureGateEnabled = state.scriptureGate.enabled,
                        scriptureGatedPackages = state.scriptureGate.gatedPackages,
                        scriptureGatedWebsites = state.scriptureGate.gatedWebsites,
                        scripturePassDurationMinutes = state.scriptureGate.passDurationMinutes,
                        scriptureMinReadSeconds = state.scriptureGate.minReadSeconds,
                        scriptureTodayPassages = state.scriptureGate.todayPassages,
                        scriptureTotalPassages = state.scriptureGate.totalPassages,
                        onToggleSocialFeedShield = state::toggleSocialFeedShield,
                        onToggleTargetedElementCover = state::toggleTargetedElementCover,
                        onToggleIncognitoGuard = state::toggleIncognitoGuard,
                        onToggleSettingsSelfDefense = state::toggleSettingsSelfDefense,
                        onToggleNightOwlMode = state::toggleNightOwlMode,
                        onToggleScriptureGate = state.scriptureGate::toggleEnabled,
                        onToggleScriptureGatedPackage = state.scriptureGate::toggleGatedPackage,
                        onToggleScriptureGatedWebsite = state.scriptureGate::toggleGatedWebsite,
                        onSelectScripturePassDuration = state.scriptureGate::selectPassDuration,
                        onSelectScriptureMinReadSeconds = state.scriptureGate::selectMinReadSeconds,
                        onOpenScriptureReader = { state.scriptureGate.openReader(null) },
                        onRevokeAllScripturePasses = state.scriptureGate::revokeAllPasses,
                        onOpenFeedbackDialog = { state.showFeedbackDialog = true },
                        onShowMessage = state::showStatus,
                        scriptureLibraryState = ScriptureLibraryState(
                            selectedTranslationId = state.scriptureGate.selectedTranslationId,
                            downloadedTranslations = state.scriptureGate.downloadedTranslations,
                            esvApiKey = state.scriptureGate.esvApiKey,
                            esvCachedVerses = state.scriptureGate.esvCachedVerses,
                            selectedDevotionalId = state.scriptureGate.selectedDevotionalId,
                            installedDevotionals = state.scriptureGate.installedDevotionals,
                            isLibraryBusy = state.scriptureGate.isLibraryBusy,
                            downloadProgressText = state.scriptureGate.downloadProgressText
                        ),
                        scriptureLibraryActions = ScriptureLibraryActions(
                            onSelectTranslation = state.scriptureGate::selectTranslation,
                            onDownloadTranslation = state.scriptureGate::downloadTranslation,
                            onRemoveTranslation = state.scriptureGate::removeTranslation,
                            onSaveEsvApiKey = state.scriptureGate::saveEsvApiKey,
                            onClearEsvCache = state.scriptureGate::clearEsvCache,
                            onSelectDevotional = state.scriptureGate::selectDevotional,
                            onDownloadCuratedDevotional = state.scriptureGate::downloadCuratedDevotional,
                            onImportDevotionalUrl = state.scriptureGate::importDevotionalUrl,
                            onImportDevotionalJson = state.scriptureGate::importDevotionalJson,
                            onRemoveDevotional = state.scriptureGate::removeDevotional
                        )
                    )

                    DashboardTab.FILTERS -> FiltersTab(
                        context = context,
                        clipboardManager = clipboardManager,
                        customBlockedTerms = state.customBlockedTerms,
                        whitelistedDomains = state.whitelistedDomains,
                        vpnCoexistenceMode = state.vpnCoexistenceMode,
                        isDnsVpnActive = state.isDnsVpnActive,
                        dnsBlockedCount = state.dnsBlockedCount,
                        selectedDnsTransport = state.selectedDnsTransport,
                        selectedDnsProvider = state.selectedDnsProvider,
                        nextDnsProfileId = state.nextDnsProfileId,
                        onAddBlockedTerm = state::addBlockedTerm,
                        onRemoveBlockedTerm = state::removeBlockedTerm,
                        onAddWhitelistedDomain = state::addWhitelistedDomain,
                        onRemoveWhitelistedDomain = state::removeWhitelistedDomain,
                        onToggleVpnCoexistence = state::toggleVpnCoexistence,
                        onToggleDnsVpn = { wantEnabled ->
                            state.toggleDnsVpn(wantEnabled) { prepareIntent ->
                                vpnPermissionLauncher.launch(prepareIntent)
                            }
                        },
                        onSelectDnsTransport = state::selectDnsTransport,
                        onSelectDnsProvider = state::selectDnsProvider,
                        onUpdateNextDnsProfileId = state::updateNextDnsProfileId,
                        onShowMessage = state::showStatus
                    )

                    DashboardTab.PARTNER -> PartnerTab(
                        policyStatus = state.policyStatus,
                        webhookEnabled = state.webhookEnabled,
                        webhookUrlInput = state.webhookUrlInput,
                        webhookLastStatus = state.webhookLastStatus,
                        onOpenAccountabilityDialog = state::openAccountabilityDialog,
                        onToggleWebhook = state::toggleWebhook,
                        onUpdateWebhookUrl = { state.webhookUrlInput = it },
                        onSaveAndTestWebhook = state::saveAndTestWebhook,
                        onExportRules = { state.exportRules(clipboardManager) },
                        onImportRules = state::requestImportRules
                    )

                    DashboardTab.ADVANCED -> AdvancedTab(
                        vectorCount = state.vectorCount,
                        selfTestChecks = state.selfTestChecks,
                        onRunSevenPointSelfTest = state::runSevenPointSelfTest,
                        onSimulateIgBikiniBlock = state::simulateIgBikiniBlock,
                        onOpenUrl = { url ->
                            if (!DashboardSystemUtils.openWebUrl(context, url)) {
                                state.showStatus("Unable to open web browser.")
                            }
                        }
                    )
                }
            }
        }
    }

    if (state.scriptureGate.showReaderDialog) {
        ScriptureReaderDialog(
            targetPackage = state.scriptureGate.readerTargetPackage,
            targetWebsite = state.scriptureGate.readerTargetWebsite,
            bibleRepository = state.bibleRepository,
            scriptureGateManager = state.scriptureGateManager,
            devotionalRepository = state.devotionalRepository,
            onDismiss = state.scriptureGate::dismissReader,
            onCompleted = state.scriptureGate::onReaderCompleted
        )
    }
    }
}
