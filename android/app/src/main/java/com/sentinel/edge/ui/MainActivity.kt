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
    private var resumeTrigger by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        policyManager = PolicyEnforcementManager(applicationContext)
        vectorStore = VectorStoreRepository.create(applicationContext)
        customFilterManager = CustomFilterManager(applicationContext)

        showFeedbackState = intent?.action == "com.sentinel.edge.ACTION_FEEDBACK"

        setContent {
            CapyGuardTheme {
                SentinelDashboardScreen(
                    policyManager = policyManager,
                    vectorStore = vectorStore,
                    customFilterManager = customFilterManager,
                    initialShowFeedback = showFeedbackState,
                    resumeKey = resumeTrigger
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.action == "com.sentinel.edge.ACTION_FEEDBACK") {
            showFeedbackState = true
        }
        resumeTrigger++
    }

    override fun onResume() {
        super.onResume()
        resumeTrigger++
    }
}
