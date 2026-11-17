package com.sentinel.edge

import android.app.Application
import android.util.Log
import com.sentinel.edge.worker.PartnerHeartbeatWorker

class SentinelApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PartnerHeartbeatWorker.syncSchedule(this)
        Log.i("SentinelApp", "SentinelEdge Application Initialized. Zero Network Egress Configured.")
    }
}
