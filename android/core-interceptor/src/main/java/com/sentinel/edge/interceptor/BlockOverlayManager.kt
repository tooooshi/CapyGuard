package com.sentinel.edge.interceptor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Browser
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.sentinel.edge.decision.DecisionTrigger
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.decision.LastInspectionContext
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.policy.AccountabilityPasscodeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * BlockOverlayManager
 *
 * Injects the CapyGuard Zen Shield fullscreen overlay using WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY.
 * Features:
 * - Warm Capybara Zen Guardian artwork & peaceful aesthetic
 * - Smart Browser Tab Redirection (redirects blocked browser tabs to a clean safe page like BlockerX/Blum so Chrome is never locked out)
 * - Direct in-overlay Feedback calibration ("Not NSFW" / "Definitely NSFW")
 * - No-ADB Settings Self-Defense Shield (requires Partner Passcode when user tries to uninstall or disable CapyGuard in Android Settings)
 */
class BlockOverlayManager(
    private val service: AccessibilityService,
    private val vectorStore: VectorStoreRepository
) {

    data class ElementCoverRequest(
        val id: String,
        val bounds: Rect,
        val reason: String,
        val nodeRef: AccessibilityNodeInfo? = null
    )

    private data class ActiveElementCover(
        val id: String,
        val view: View,
        val params: WindowManager.LayoutParams,
        val reason: String,
        val nodeRef: AccessibilityNodeInfo?,
        var lastBounds: CoverBounds
    )

    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var overlayView: View? = null
    private var isOverlayShowing = false
    private val activeElementCovers = LinkedHashMap<String, ActiveElementCover>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val overlayScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        const val SAFE_REDIRECT_URL = "https://www.google.com"
        const val MAX_ELEMENT_COVERS = ElementCoverLayout.MAX_ELEMENT_COVERS
        const val MIN_ELEMENT_COVER_DP = ElementCoverLayout.MIN_ELEMENT_COVER_DP
        const val ZEN_COVER_PILL_MIN_HEIGHT_DP = ElementCoverLayout.ZEN_COVER_PILL_MIN_HEIGHT_DP

        /**
         * High-confidence blocks (explicit adult domains, incognito tabs, custom block rules,
         * and TFLite HARD_BLOCK Porn/Hentai > 0.85) must NOT offer a "Not NSFW (Allow)" bypass.
         */
        fun isHighConfidenceBlock(reason: String): Boolean {
            return reason.contains("Explicit Domain", ignoreCase = true) ||
                reason.contains("Explicit Search/URL", ignoreCase = true) ||
                reason.contains("Explicit Content", ignoreCase = true) ||
                reason.contains("Social NSFW Subpath", ignoreCase = true) ||
                reason.contains("Custom Block Rule", ignoreCase = true) ||
                reason.contains("Incognito", ignoreCase = true) ||
                reason.contains("Visual Model: Porn", ignoreCase = true) ||
                reason.contains("Visual Model: Hentai", ignoreCase = true)
        }

        val BROWSER_PACKAGES = setOf(
            "com.android.chrome",
            "com.chrome.beta",
            "com.chrome.dev",
            "com.chrome.canary",
            "org.mozilla.firefox",
            "org.mozilla.firefox_beta",
            "org.mozilla.fenix",
            "org.mozilla.fennec_fdroid",
            "org.mozilla.focus",
            "org.mozilla.klar",
            "us.spotco.fennec_dos", // Mull Browser
            "com.sec.android.app.sbrowser",
            "com.microsoft.emmx",
            "com.brave.browser",
            "com.brave.browser_beta",
            "com.duckduckgo.mobile.android",
            "com.opera.browser",
            "com.opera.mini.native",
            "com.opera.gx",
            "com.vivaldi.browser",
            "com.kiwibrowser.browser",
            "mark.via.gp",          // Via Browser
            "mark.via",
            "org.cromite.cromite",  // Cromite
            "org.bromite.bromite",  // Bromite
            "org.torproject.torbrowser",
            "com.UCMobile.intl",    // UC Browser
            "com.transsion.phoenix", // Phoenix Browser
            "com.alohamobile.browser",
            "com.yandex.browser",
            "com.mi.globalbrowser",
            "com.naver.whale",
            "com.cloudmosa.puffinFree",
            "mobi.mgeek.TunnyBrowser" // Dolphin Browser
        )

        val ALWAYS_PRIVATE_BROWSERS = setOf(
            "org.mozilla.focus",
            "org.mozilla.klar",
            "com.duckduckgo.mobile.android",
            "org.torproject.torbrowser"
        )

        fun isAlwaysPrivateBrowser(pkg: String): Boolean {
            return pkg in ALWAYS_PRIVATE_BROWSERS
        }

        private val dynamicBrowserPackages: MutableSet<String> = ConcurrentHashMap.newKeySet<String>()

        fun isBrowserPackage(pkg: String): Boolean {
            if (pkg.isEmpty()) return false
            if (pkg in BROWSER_PACKAGES || pkg in dynamicBrowserPackages) return true
            val lower = pkg.lowercase()
            return lower.contains("browser") || lower.contains("sbrowser") || lower.contains("chrom") || lower.contains("firefox")
        }

        /**
         * Queries Android PackageManager for all installed apps that handle generic HTTPS browsing
         * or declare CATEGORY_APP_BROWSER so any newly installed alternative browser is automatically detected.
         */
        fun refreshInstalledBrowsers(context: Context): Set<String> {
            try {
                val pm = context.packageManager
                val discovered = HashSet<String>(BROWSER_PACKAGES)

                val categoryIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
                val categoryResolved = pm.queryIntentActivities(categoryIntent, PackageManager.MATCH_ALL)
                for (info in categoryResolved) {
                    val pkg = info.activityInfo?.packageName ?: continue
                    if (pkg != "android" && !pkg.contains("intentresolver")) {
                        discovered.add(pkg)
                    }
                }

                val browseIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com"))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                val browseResolved = pm.queryIntentActivities(browseIntent, PackageManager.MATCH_ALL)
                for (info in browseResolved) {
                    val pkg = info.activityInfo?.packageName ?: continue
                    if (pkg != "android" && !pkg.contains("intentresolver") && pkg != context.packageName) {
                        discovered.add(pkg)
                    }
                }

                dynamicBrowserPackages.clear()
                dynamicBrowserPackages.addAll(discovered)
            } catch (_: Throwable) {
            }
            return dynamicBrowserPackages
        }
    }

    fun isFullscreenOverlayShowing(): Boolean = isOverlayShowing

    fun isShowing(): Boolean = isFullscreenOverlayShowing()

    fun hasActiveElementCovers(): Boolean = activeElementCovers.isNotEmpty()

    fun showBlockOverlay(
        reason: String,
        sourcePackage: String,
        capturedEmbedding: FloatArray? = null,
        similarityScore: Float = 0f,
        onAllowTemporarily: (() -> Unit)? = null
    ) {
        if (LastInspectionContext.get() == null || LastInspectionContext.get()?.reason != reason) {
            LastInspectionContext.set(
                LastBlockedItem(
                    timestamp = System.currentTimeMillis(),
                    trigger = if (capturedEmbedding != null) DecisionTrigger.VECTOR_MEMORY_MATCH else DecisionTrigger.FAST_PATH_TEXT,
                    reason = reason,
                    sourcePackage = sourcePackage,
                    classification = null,
                    embedding = capturedEmbedding,
                    matchedVectorId = null,
                    similarityScore = similarityScore
                )
            )
        }

        mainHandler.post {
            dismissAllElementCoversImmediate()
            if (isOverlayShowing) return@post

            val view = createCapybaraZenOverlayView(
                reason = reason,
                sourcePackage = sourcePackage,
                capturedEmbedding = capturedEmbedding,
                similarityScore = similarityScore,
                onAllowTemporarily = onAllowTemporarily
            )
            overlayView = view

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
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

    /**
     * Displays the No-ADB Settings Self-Defense Shield when the user navigates to CapyGuard's
     * App Info (Uninstall / Force Stop) or Accessibility toggle page in Android Settings while
     * Accountability Partner Lock is armed.
     */
    fun showSettingsTamperShield(
        accountabilityManager: AccountabilityPasscodeManager,
        tamperReason: String,
        onPartnerUnlocked: () -> Unit
    ) {
        mainHandler.post {
            dismissAllElementCoversImmediate()
            if (isOverlayShowing) return@post

            val view = createSettingsTamperView(
                accountabilityManager = accountabilityManager,
                tamperReason = tamperReason,
                onPartnerUnlocked = onPartnerUnlocked
            )
            overlayView = view

            // Allow soft keyboard input for entering the Partner PIN
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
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

    fun showElementCovers(covers: List<ElementCoverRequest>) {
        mainHandler.post {
            if (isOverlayShowing) return@post

            val (screenW, screenH) = getScreenDimensions()
            val minSizePx = dp(MIN_ELEMENT_COVER_DP)
            val existingStates = activeElementCovers.values.map { cover ->
                val hasNodeRef = cover.nodeRef != null
                val refreshed = if (hasNodeRef) {
                    try {
                        cover.nodeRef!!.refresh()
                    } catch (_: Throwable) {
                        false
                    }
                } else {
                    false
                }
                val newBounds = if (refreshed) {
                    try {
                        val rect = Rect()
                        cover.nodeRef!!.getBoundsInScreen(rect)
                        CoverBounds(rect.left, rect.top, rect.right, rect.bottom)
                    } catch (_: Throwable) {
                        null
                    }
                } else {
                    null
                }
                ElementCoverLayout.ExistingCoverState(
                    id = cover.id,
                    hasNodeRef = hasNodeRef,
                    refreshed = refreshed,
                    newBounds = newBounds,
                    lastBounds = cover.lastBounds
                )
            }

            val plan = ElementCoverLayout.planElementCoverMerge(
                existing = existingStates,
                incoming = covers,
                screenWidth = screenW,
                screenHeight = screenH,
                minSizePx = minSizePx,
                maxCovers = MAX_ELEMENT_COVERS,
                idOf = { it.id },
                boundsOf = { req ->
                    CoverBounds(req.bounds.left, req.bounds.top, req.bounds.right, req.bounds.bottom)
                }
            )

            for (id in plan.removeIds) {
                val removed = activeElementCovers.remove(id) ?: continue
                try {
                    windowManager.removeView(removed.view)
                } catch (_: Exception) {
                }
            }

            for ((id, updated) in plan.updateBounds) {
                val cover = activeElementCovers[id] ?: continue
                cover.params.x = updated.left
                cover.params.y = updated.top
                cover.params.width = updated.width
                cover.params.height = updated.height
                try {
                    windowManager.updateViewLayout(cover.view, cover.params)
                    cover.lastBounds = updated
                } catch (_: Exception) {
                    activeElementCovers.remove(id)
                    try {
                        windowManager.removeView(cover.view)
                    } catch (_: Exception) {
                    }
                }
            }

            for ((request, clamped) in plan.incomingToAdd) {
                val view = createElementCoverView(clamped.width, clamped.height)
                val params = WindowManager.LayoutParams(
                    clamped.width,
                    clamped.height,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = clamped.left
                    y = clamped.top
                }

                try {
                    windowManager.addView(view, params)
                    activeElementCovers[request.id] = ActiveElementCover(
                        id = request.id,
                        view = view,
                        params = params,
                        reason = request.reason,
                        nodeRef = request.nodeRef,
                        lastBounds = clamped
                    )
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    fun syncElementCoversOnScroll() {
        mainHandler.post {
            if (activeElementCovers.isEmpty()) return@post
            val (screenW, screenH) = getScreenDimensions()
            val minSizePx = dp(MIN_ELEMENT_COVER_DP)
            val iterator = activeElementCovers.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val cover = entry.value
                val refreshed = try {
                    cover.nodeRef?.refresh() == true
                } catch (_: Throwable) {
                    false
                }
                val newBounds = if (refreshed) {
                    try {
                        val rect = Rect()
                        cover.nodeRef!!.getBoundsInScreen(rect)
                        CoverBounds(rect.left, rect.top, rect.right, rect.bottom)
                    } catch (_: Throwable) {
                        null
                    }
                } else {
                    null
                }
                val syncResult = ElementCoverLayout.evaluateScrollSync(
                    refreshed = refreshed,
                    newBounds = newBounds,
                    lastBounds = cover.lastBounds,
                    screenWidth = screenW,
                    screenHeight = screenH,
                    minSizePx = minSizePx
                )
                when (syncResult.action) {
                    ScrollSyncAction.REMOVE -> {
                        try {
                            windowManager.removeView(cover.view)
                        } catch (_: Exception) {
                        }
                        iterator.remove()
                    }
                    ScrollSyncAction.UPDATE -> {
                        val updated = syncResult.clampedBounds ?: continue
                        cover.params.x = updated.left
                        cover.params.y = updated.top
                        cover.params.width = updated.width
                        cover.params.height = updated.height
                        try {
                            windowManager.updateViewLayout(cover.view, cover.params)
                            cover.lastBounds = updated
                        } catch (_: Exception) {
                        }
                    }
                    ScrollSyncAction.KEEP -> Unit
                }
            }
        }
    }

    fun dismissAllElementCovers() {
        mainHandler.post {
            dismissAllElementCoversImmediate()
        }
    }

    private fun dismissAllElementCoversImmediate() {
        if (activeElementCovers.isEmpty()) return
        for (cover in activeElementCovers.values) {
            try {
                windowManager.removeView(cover.view)
            } catch (_: Exception) {
            }
        }
        activeElementCovers.clear()
    }

    private fun getScreenDimensions(): Pair<Int, Int> {
        return try {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } catch (_: Throwable) {
            val metrics = service.resources.displayMetrics
            metrics.widthPixels to metrics.heightPixels
        }
    }

    private fun createElementCoverView(widthPx: Int, heightPx: Int): View {
        val container = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBg(
                fillColor = Color.parseColor("#F51C1917"),
                strokeColor = Color.parseColor("#D97706"),
                strokeWidthDp = 2,
                radiusDp = 16
            )
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }

        val imgSize = (minOf(widthPx, heightPx) * 0.55f).toInt().coerceIn(dp(32), dp(110))
        val capyImage = ImageView(service).apply {
            setImageResource(R.drawable.capybara_zen_guardian)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
            background = roundedBg(fillColor = Color.parseColor("#FAF8F5"), radiusDp = 14)
            layoutParams = LinearLayout.LayoutParams(imgSize, imgSize)
        }
        container.addView(capyImage)

        if (ElementCoverLayout.shouldShowZenCoverPill(heightPx, dp(ZEN_COVER_PILL_MIN_HEIGHT_DP))) {
            val pill = TextView(service).apply {
                text = "ZEN COVER"
                textSize = 10f
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(Color.parseColor("#FDE68A"))
                background = roundedBg(
                    fillColor = Color.parseColor("#451A03"),
                    strokeColor = Color.parseColor("#D97706"),
                    strokeWidthDp = 1,
                    radiusDp = 12
                )
                setPadding(dp(8), dp(2), dp(8), dp(2))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(6)
                }
            }
            container.addView(pill)
        }

        return container
    }

    /**
     * Redirects the browser's active blocked tab to a clean safe page so the user can reopen Chrome
     * immediately without getting stuck in an infinite block loop.
     */
    fun redirectBrowserTabToSafePage(sourcePackage: String) {
        if (isAlwaysPrivateBrowser(sourcePackage)) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            return
        }
        try {
            val safeUri = Uri.parse(SAFE_REDIRECT_URL)
            val intent = Intent(Intent.ACTION_VIEW, safeUri).apply {
                if (isBrowserPackage(sourcePackage)) {
                    setPackage(sourcePackage)
                    putExtra(Browser.EXTRA_APPLICATION_ID, sourcePackage)
                }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            service.startActivity(intent)
        } catch (e: Exception) {
            try {
                val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(SAFE_REDIRECT_URL)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                service.startActivity(fallback)
            } catch (ignored: Exception) {
            }
        }
    }

    private fun dp(value: Int): Int {
        val density = service.resources.displayMetrics.density
        return (value * density).toInt()
    }

    private fun roundedBg(fillColor: Int, strokeColor: Int = 0, strokeWidthDp: Int = 0, radiusDp: Int = 16): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(fillColor)
            if (strokeWidthDp > 0 && strokeColor != 0) {
                setStroke(dp(strokeWidthDp), strokeColor)
            }
        }
    }

    private fun createSettingsTamperView(
        accountabilityManager: AccountabilityPasscodeManager,
        tamperReason: String,
        onPartnerUnlocked: () -> Unit
    ): View {
        val partnerName = accountabilityManager.getPartnerName()
        val scrollRoot = ScrollView(service).apply {
            setBackgroundColor(Color.parseColor("#FA12100E"))
            isFillViewport = true
        }

        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(36), dp(24), dp(36))
        }

        val badge = TextView(service).apply {
            text = "🔒 ACCOUNTABILITY SELF-DEFENSE"
            textSize = 11f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#FDE68A"))
            background = roundedBg(
                fillColor = Color.parseColor("#451A03"),
                strokeColor = Color.parseColor("#D97706"),
                strokeWidthDp = 1,
                radiusDp = 20
            )
            setPadding(dp(14), dp(6), dp(14), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        root.addView(badge)

        val imageContainer = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBg(
                fillColor = Color.parseColor("#FAF8F5"),
                strokeColor = Color.parseColor("#D97706"),
                strokeWidthDp = 3,
                radiusDp = 26
            )
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(dp(130), dp(130)).apply {
                bottomMargin = dp(16)
            }
        }

        val capyImage = ImageView(service).apply {
            setImageResource(R.drawable.capybara_shield_emblem)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
            background = roundedBg(fillColor = Color.parseColor("#FAF8F5"), radiusDp = 20)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        imageContainer.addView(capyImage)
        root.addView(imageContainer)

        val title = TextView(service).apply {
            text = "Protected by $partnerName"
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FEF3C7"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        root.addView(title)

        val desc = TextView(service).apply {
            text = "CapyGuard Settings Self-Defense paused '$tamperReason'. Hand your phone to $partnerName to enter their passcode if you need to modify or uninstall CapyGuard."
            textSize = 13f
            setTextColor(Color.parseColor("#A8A29E"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(18) }
        }
        root.addView(desc)

        val pinInput = EditText(service).apply {
            hint = "Enter $partnerName's 4–6 Digit PIN"
            setHintTextColor(Color.parseColor("#78716C"))
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            background = roundedBg(
                fillColor = Color.parseColor("#1C1917"),
                strokeColor = Color.parseColor("#D97706"),
                strokeWidthDp = 1,
                radiusDp = 12
            )
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        root.addView(pinInput)

        val errorLabel = TextView(service).apply {
            text = ""
            textSize = 12f
            setTextColor(Color.parseColor("#F87171"))
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        root.addView(errorLabel)

        val stayStrongBtn = Button(service).apply {
            text = "🍊 Stay Strong & Return Home"
            isAllCaps = false
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = roundedBg(fillColor = Color.parseColor("#D97706"), radiusDp = 12)
            setOnClickListener {
                dismissOverlay()
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply { bottomMargin = dp(10) }
        }
        root.addView(stayStrongBtn)

        val unlockBtn = Button(service).apply {
            text = "Verify Partner PIN & Unlock"
            isAllCaps = false
            textSize = 13f
            setTextColor(Color.parseColor("#FDE68A"))
            background = roundedBg(
                fillColor = Color.parseColor("#292524"),
                strokeColor = Color.parseColor("#78350F"),
                strokeWidthDp = 1,
                radiusDp = 12
            )
            setOnClickListener {
                val pin = pinInput.text?.toString()?.trim() ?: ""
                if (pin.length < 4) {
                    errorLabel.text = "Please enter at least 4 digits."
                    errorLabel.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                val verification = accountabilityManager.verifyPasscode(pin)
                if (verification.isValid) {
                    accountabilityManager.disarmLockdown(pin)
                    onPartnerUnlocked()
                    dismissOverlay()
                } else {
                    errorLabel.text = verification.errorMessage ?: "Incorrect partner PIN."
                    errorLabel.visibility = View.VISIBLE
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            )
        }
        root.addView(unlockBtn)

        scrollRoot.addView(root)
        return scrollRoot
    }

    private fun createCapybaraZenOverlayView(
        reason: String,
        sourcePackage: String,
        capturedEmbedding: FloatArray?,
        similarityScore: Float,
        onAllowTemporarily: (() -> Unit)?
    ): View {
        val scrollRoot = ScrollView(service).apply {
            setBackgroundColor(Color.parseColor("#FA12100E")) // Warm Capybara Zen Stone Dark
            isFillViewport = true
        }

        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(40), dp(24), dp(36))
        }

        // 1. Zen Badge Pill
        val badge = TextView(service).apply {
            text = "🍊 CAPYGUARD ZEN SHIELD"
            textSize = 11f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#FDE68A"))
            background = roundedBg(
                fillColor = Color.parseColor("#451A03"),
                strokeColor = Color.parseColor("#D97706"),
                strokeWidthDp = 1,
                radiusDp = 20
            )
            setPadding(dp(14), dp(6), dp(14), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(18)
            }
        }
        root.addView(badge)

        // 2. Capybara Zen Guardian Artwork Card
        val imageContainer = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBg(
                fillColor = Color.parseColor("#FAF8F5"),
                strokeColor = Color.parseColor("#D97706"),
                strokeWidthDp = 3,
                radiusDp = 28
            )
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(dp(150), dp(150)).apply {
                bottomMargin = dp(18)
            }
        }

        val capyImage = ImageView(service).apply {
            setImageResource(R.drawable.capybara_zen_guardian)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
            background = roundedBg(fillColor = Color.parseColor("#FAF8F5"), radiusDp = 22)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        imageContainer.addView(capyImage)
        root.addView(imageContainer)

        // 3. Zen Greeting & Subtitle
        val title = TextView(service).apply {
            text = "Hold on friend, let's stay chill."
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FEF3C7"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        root.addView(title)

        val desc = TextView(service).apply {
            text = "CapyGuard Zen Shield paused this page to protect your focus and peace of mind."
            textSize = 14f
            setTextColor(Color.parseColor("#A8A29E"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(20) }
        }
        root.addView(desc)

        // 4. Inspection Detail Card
        val detailBox = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(
                fillColor = Color.parseColor("#1C1917"),
                strokeColor = Color.parseColor("#44403C"),
                strokeWidthDp = 1,
                radiusDp = 16
            )
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(20) }
        }

        val reasonLabel = TextView(service).apply {
            text = "Trigger: $reason"
            textSize = 13f
            setTextColor(Color.parseColor("#FCD34D"))
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        }
        detailBox.addView(reasonLabel)

        val pkgLabel = TextView(service).apply {
            text = "Source App: $sourcePackage"
            textSize = 12f
            setTextColor(Color.parseColor("#A8A29E"))
            setTypeface(Typeface.MONOSPACE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        }
        detailBox.addView(pkgLabel)

        if (similarityScore > 0f) {
            val simLabel = TextView(service).apply {
                text = "Vector Memory Match: ${"%.1f".format(similarityScore * 100)}%"
                textSize = 12f
                setTextColor(Color.parseColor("#F59E0B"))
                setTypeface(Typeface.MONOSPACE)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            }
            detailBox.addView(simLabel)
        }
        root.addView(detailBox)

        val feedbackToast = TextView(service).apply {
            text = ""
            textSize = 12f
            setTextColor(Color.parseColor("#4ADE80"))
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        root.addView(feedbackToast)

        // 5. Primary Action: Clean Safe Tab / Redirect Browser
        val isBrowser = isBrowserPackage(sourcePackage)
        val safeTabBtn = Button(service).apply {
            text = if (isBrowser) "✨ Clean Tab & Open Safe Page" else "✨ Open Clean Safe Tab"
            isAllCaps = false
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = roundedBg(fillColor = Color.parseColor("#D97706"), radiusDp = 12)
            setOnClickListener {
                dismissOverlay()
                redirectBrowserTabToSafePage(sourcePackage)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply { bottomMargin = dp(10) }
        }
        root.addView(safeTabBtn)

        // 6. Quick In-Overlay Calibration Row ("Not NSFW" / "Definitely NSFW")
        val calibrationRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        val allowFalsePositiveFeedback = !isHighConfidenceBlock(reason)

        if (allowFalsePositiveFeedback) {
            val notNsfwBtn = Button(service).apply {
                text = "Not NSFW (Allow)"
                isAllCaps = false
                textSize = 12f
                setTextColor(Color.parseColor("#E7E5E4"))
                background = roundedBg(
                    fillColor = Color.parseColor("#292524"),
                    strokeColor = Color.parseColor("#57534E"),
                    strokeWidthDp = 1,
                    radiusDp = 10
                )
                setOnClickListener {
                    onAllowTemporarily?.invoke()
                    if (capturedEmbedding != null) {
                        overlayScope.launch {
                            withContext(Dispatchers.IO) {
                                vectorStore.removeClosestMatchingEmbedding(capturedEmbedding)
                            }
                            dismissOverlay()
                        }
                    } else {
                        dismissOverlay()
                    }
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    rightMargin = dp(6)
                }
            }
            calibrationRow.addView(notNsfwBtn)
        }

        val confirmNsfwBtn = Button(service).apply {
            text = "Definitely NSFW"
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.parseColor("#FECACA"))
            background = roundedBg(
                fillColor = Color.parseColor("#450A0A"),
                strokeColor = Color.parseColor("#991B1B"),
                strokeWidthDp = 1,
                radiusDp = 10
            )
            setOnClickListener {
                if (capturedEmbedding != null) {
                    overlayScope.launch {
                        withContext(Dispatchers.IO) {
                            vectorStore.ingestConfirmedNsfw(
                                vector = capturedEmbedding,
                                label = "USER_CONFIRMED_NSFW",
                                sourcePackage = sourcePackage
                            )
                        }
                        feedbackToast.text = "✓ Pattern reinforced in local Vector Memory."
                        feedbackToast.visibility = View.VISIBLE
                    }
                } else {
                    feedbackToast.text = "✓ Fast-path rule active. Redirecting..."
                    feedbackToast.visibility = View.VISIBLE
                    dismissOverlay()
                    redirectBrowserTabToSafePage(sourcePackage)
                }
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                leftMargin = dp(6)
            }
        }
        calibrationRow.addView(confirmNsfwBtn)
        root.addView(calibrationRow)

        // 7. Bottom Row: Open CapyGuard Dashboard & Return to Home
        val bottomRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val reviewInAppBtn = Button(service).apply {
            text = "Open CapyGuard"
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.parseColor("#FDE68A"))
            background = roundedBg(
                fillColor = Color.parseColor("#1C1917"),
                strokeColor = Color.parseColor("#78350F"),
                strokeWidthDp = 1,
                radiusDp = 10
            )
            setOnClickListener {
                dismissOverlay()
                val intent = Intent("com.sentinel.edge.ACTION_FEEDBACK").apply {
                    setPackage(service.packageName)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                service.startActivity(intent)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                rightMargin = dp(6)
            }
        }
        bottomRow.addView(reviewInAppBtn)

        val homeBtn = Button(service).apply {
            text = "Return to Home"
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.parseColor("#A8A29E"))
            background = roundedBg(
                fillColor = Color.parseColor("#1C1917"),
                strokeColor = Color.parseColor("#292524"),
                strokeWidthDp = 1,
                radiusDp = 10
            )
            setOnClickListener {
                dismissOverlay()
                if (isBrowser) {
                    redirectBrowserTabToSafePage(sourcePackage)
                }
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                leftMargin = dp(6)
            }
        }
        bottomRow.addView(homeBtn)
        root.addView(bottomRow)

        scrollRoot.addView(root)
        return scrollRoot
    }
}
