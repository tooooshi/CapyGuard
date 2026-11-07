package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import com.sentinel.edge.ui.MainActivity

/**
 * BlockOverlayManager
 * 
 * Injects a zero-delay fullscreen overlay using WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY.
 * Because it runs within the AccessibilityService context, this overlay appears above all third-party
 * apps without requiring the standard SYSTEM_ALERT_WINDOW user toggle.
 */
class BlockOverlayManager(private val service: AccessibilityService) {

    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var overlayView: View? = null
    private var isOverlayShowing = false
    private val mainHandler = Handler(Looper.getMainLooper())

    fun showBlockOverlay(reason: String, sourcePackage: String) {
        mainHandler.post {
            if (isOverlayShowing) return@post

            val layoutInflater = LayoutInflater.from(service)
            val view = createOverlayProgrammaticView(reason, sourcePackage)
            overlayView = view

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                        WindowManager.LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }

            try {
                windowManager.addView(view, params)
                isOverlayShowing = true
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun dismissOverlay() {
        mainHandler.post {
            if (isOverlayShowing && overlayView != null) {
                try {
                    windowManager.removeView(overlayView)
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    overlayView = null
                    isOverlayShowing = false
                }
            }
        }
    }

    private fun createOverlayProgrammaticView(reason: String, sourcePackage: String): View {
        // High-contrast, clean dark shield UI matching SentinelEdge anti-tamper aesthetic
        val root = android.widget.LinearLayout(service).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFA090D16.toInt()) // Deep solid slate/black shield
            setPadding(64, 96, 64, 96)
        }

        // Shield Header Icon & Title
        val icon = android.widget.ImageView(service).apply {
            setImageResource(android.R.drawable.ic_lock_lock)
            setColorFilter(0xFFDC2626.toInt()) // Crimson alert
            layoutParams = android.widget.LinearLayout.LayoutParams(160, 160).apply {
                bottomMargin = 32
            }
        }
        root.addView(icon)

        val title = TextView(service).apply {
            text = "Content Blocked by SentinelEdge"
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        }
        root.addView(title)

        val desc = TextView(service).apply {
            text = "Prohibited visual or textual content was intercepted in real-time."
            textSize = 14f
            setTextColor(0xFF94A3B8.toInt())
            gravity = Gravity.CENTER
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
        }
        root.addView(desc)

        // Reason Card
        val detailBox = android.widget.LinearLayout(service).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setBackgroundColor(0xFF1E293B.toInt())
            setPadding(32, 24, 32, 24)
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 48 }
        }

        val reasonLabel = TextView(service).apply {
            text = "Trigger: $reason"
            textSize = 13f
            setTextColor(0xFFF87171.toInt())
            setTypeface(android.graphics.Typeface.MONOSPACE)
        }
        detailBox.addView(reasonLabel)

        val pkgLabel = TextView(service).apply {
            text = "Source: $sourcePackage"
            textSize = 12f
            setTextColor(0xFF64748B.toInt())
            setTypeface(android.graphics.Typeface.MONOSPACE)
        }
        detailBox.addView(pkgLabel)
        root.addView(detailBox)

        // Feedback / Action Buttons
        val buttonRow = android.widget.LinearLayout(service).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val feedbackBtn = Button(service).apply {
            text = "Review & Give Feedback"
            setBackgroundColor(0xFF2563EB.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setOnClickListener {
                dismissOverlay()
                val intent = Intent(service, MainActivity::class.java).apply {
                    action = "com.sentinel.edge.ACTION_FEEDBACK"
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                service.startActivity(intent)
            }
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                140
            ).apply { bottomMargin = 16 }
        }
        buttonRow.addView(feedbackBtn)

        val dismissBtn = Button(service).apply {
            text = "Return to Home"
            setBackgroundColor(0xFF334155.toInt())
            setTextColor(0xFFE2E8F0.toInt())
            setOnClickListener {
                dismissOverlay()
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                140
            )
        }
        buttonRow.addView(dismissBtn)

        root.addView(buttonRow)
        return root
    }
}
