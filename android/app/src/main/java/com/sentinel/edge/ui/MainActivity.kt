package com.sentinel.edge.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.policy.PolicyEnforcementManager

class MainActivity : ComponentActivity() {

    private lateinit var policyManager: PolicyEnforcementManager
    private lateinit var vectorStore: VectorStoreRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        policyManager = PolicyEnforcementManager(applicationContext)
        vectorStore = VectorStoreRepository.create(applicationContext)

        val launchedForFeedback = intent?.action == "com.sentinel.edge.ACTION_FEEDBACK"

        setContent {
            SentinelDashboardScreen(
                policyManager = policyManager,
                vectorStore = vectorStore,
                initialShowFeedback = launchedForFeedback
            )
        }
    }
}
