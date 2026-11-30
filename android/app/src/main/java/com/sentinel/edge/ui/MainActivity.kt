package com.sentinel.edge.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.policy.PolicyEnforcementManager
import com.sentinel.edge.ui.theme.CapyGuardTheme

class MainActivity : ComponentActivity() {

    private lateinit var policyManager: PolicyEnforcementManager
    private lateinit var vectorStore: VectorStoreRepository
    private lateinit var customFilterManager: CustomFilterManager
    private var showFeedbackState by mutableStateOf(false)
    private var scriptureGatePackageState by mutableStateOf<String?>(null)
    private var scriptureGateWebsiteState by mutableStateOf<String?>(null)
    private var scriptureGateTriggerNonce by mutableStateOf(0)
    private var resumeTrigger by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        policyManager = PolicyEnforcementManager(applicationContext)
        vectorStore = VectorStoreRepository.create(applicationContext)
        customFilterManager = CustomFilterManager(applicationContext)

        handleIntent(intent)

        setContent {
            CapyGuardTheme {
                SentinelDashboardScreen(
                    policyManager = policyManager,
                    vectorStore = vectorStore,
                    customFilterManager = customFilterManager,
                    initialShowFeedback = showFeedbackState,
                    initialScripturePackage = scriptureGatePackageState,
                    initialScriptureWebsite = scriptureGateWebsiteState,
                    scriptureGateTriggerNonce = scriptureGateTriggerNonce,
                    resumeKey = resumeTrigger
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
        resumeTrigger++
    }

    override fun onResume() {
        super.onResume()
        resumeTrigger++
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            "com.capyguard.app.ACTION_FEEDBACK" -> {
                showFeedbackState = true
            }
            "com.capyguard.app.ACTION_SCRIPTURE_GATE" -> {
                scriptureGatePackageState = intent.getStringExtra("extra_gated_package")
                scriptureGateWebsiteState = intent.getStringExtra("extra_gated_website")
                scriptureGateTriggerNonce++
            }
        }
    }
}
