package com.sentinel.edge.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sentinel.edge.policy.PartnerWebhookManager
import com.sentinel.edge.policy.WebhookAlertEvent
import java.util.concurrent.TimeUnit

class PartnerHeartbeatWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val manager = PartnerWebhookManager(applicationContext)
        if (!manager.isEnabledAndConfigured()) {
            return Result.success()
        }
        val result = manager.dispatchEvent(WebhookAlertEvent.HEARTBEAT_OK)
        return if (result.success) {
            Result.success()
        } else if (result.statusCode == null) {
            Result.retry()
        } else {
            Result.failure()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "capyguard_partner_heartbeat"

        fun syncSchedule(context: Context) {
            val manager = PartnerWebhookManager(context.applicationContext)
            val workManager = WorkManager.getInstance(context.applicationContext)
            if (!manager.isEnabledAndConfigured()) {
                workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<PartnerHeartbeatWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
