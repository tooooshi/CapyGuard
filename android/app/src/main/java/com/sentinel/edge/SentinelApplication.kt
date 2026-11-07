package com.sentinel.edge

import android.app.Application
import android.util.Log

class SentinelApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Log.i("SentinelApp", "SentinelEdge Application Initialized. Zero Network Egress Configured.")
    }
}
