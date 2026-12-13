package com.sentinel.edge.interceptor

import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.sentinel.edge.decision.DecisionEngine

internal data class MediaNodeCandidate(
    val bounds: CoverBounds,
    val nodeRef: AccessibilityNodeInfo? = null,
    val contentDesc: String = "",
    val viewId: String = ""
)

internal data class WindowInspectionResult(
    val extractedText: String,
    val urlBarText: String,
    val mediaAltText: String,
    val isIncognitoDetected: Boolean,
    val hasEmbeddedWebOrAd: Boolean,
    val settingsTamperReason: String?,
    val mediaCandidates: List<MediaNodeCandidate> = emptyList()
)

internal interface InspectableNode {
    val text: String
    val contentDescription: String
    val viewIdResourceName: String
    val className: String
    val isSelectedOrChecked: Boolean
    val isVisibleToUser: Boolean
    val childCount: Int
    val parent: InspectableNode?
    val rawNodeRef: AccessibilityNodeInfo?
    fun getChild(index: Int): InspectableNode?
    fun boundsInScreen(): CoverBounds?
}

private class AndroidInspectableNode(
    private val node: AccessibilityNodeInfo
) : InspectableNode {
    override val text: String get() = node.text?.toString() ?: ""
    override val contentDescription: String get() = node.contentDescription?.toString() ?: ""
    override val viewIdResourceName: String get() = node.viewIdResourceName ?: ""
    override val className: String get() = node.className?.toString() ?: ""
    override val isSelectedOrChecked: Boolean get() = node.isSelected || node.isChecked
    override val isVisibleToUser: Boolean
        get() = try { node.isVisibleToUser } catch (_: Throwable) { true }
    override val childCount: Int get() = node.childCount
    override val parent: InspectableNode?
        get() = try { node.parent?.let(::AndroidInspectableNode) } catch (_: Throwable) { null }
    override val rawNodeRef: AccessibilityNodeInfo get() = node

    override fun getChild(index: Int): InspectableNode? =
        node.getChild(index)?.let(::AndroidInspectableNode)

    override fun boundsInScreen(): CoverBounds? {
        val rect = Rect()
        return try {
            node.getBoundsInScreen(rect)
            if (rect.isEmpty) null else CoverBounds(rect.left, rect.top, rect.right, rect.bottom)
        } catch (_: Throwable) {
            null
        }
    }
}

internal object AccessibilityTreeInspector {
    private val MESSAGING_MEDIA_DESC_REGEX =
        Regex("""(?i)\b(photo|image|picture|attachment|gif|video|mms)\b""")

    fun isWebViewContainerNode(className: String, viewId: String): Boolean {
        val lowerClass = className.lowercase()
        val lowerId = viewId.lowercase()
        return lowerClass.contains("webview") ||
                lowerClass.contains("geckoview") ||
                lowerClass.startsWith("org.chromium.content") ||
                lowerId.contains("webview") ||
                lowerId.contains("web_contents")
    }

    fun isNodeInsideWebView(node: AccessibilityNodeInfo?): Boolean =
        isNodeInsideWebView(node?.let(::AndroidInspectableNode))

    internal fun isNodeInsideWebView(node: InspectableNode?): Boolean {
        var current: InspectableNode? = node
        var depth = 0
        while (current != null && depth < 64) {
            if (isWebViewContainerNode(current.className, current.viewIdResourceName)) {
                return true
            }
            current = current.parent
            depth++
        }
        return false
    }

    /**
     * Traverses the active AccessibilityNodeInfo trees in a single sub-millisecond pass, separating text
     * into semantic channels:
     * 1. [urlBarText]: Browser or Custom-Tab address bar / omnibox / search bar nodes ONLY
     * 2. [mediaAltText]: Image/video accessibility contentDescription (e.g. Instagram/FB AI alt-text)
     * 3. [extractedText]: General visible text
     * 4. [isIncognitoDetected]: Active incognito session state (immune to Chrome's 3-dot "New incognito tab" menu item
     *    and completely isolated from WebView/GeckoView DOM subtrees)
     * 5. [hasEmbeddedWebOrAd]: True if an embedded WebView (opened email body / in-app browser) or Ad-SDK container is present
     * 6. [settingsTamperReason]: Settings Self-Defense tamper attempts
     */
    fun inspectWindowTree(
        roots: List<AccessibilityNodeInfo>,
        pkg: String,
        isPrimaryVisualPkg: Boolean,
        event: AccessibilityEvent? = null,
        density: Float = 1f
    ): WindowInspectionResult = inspectInspectableTree(
        roots = roots.map(::AndroidInspectableNode),
        pkg = pkg,
        isPrimaryVisualPkg = isPrimaryVisualPkg,
        event = event,
        density = density
    )

    internal fun inspectInspectableTree(
        roots: List<InspectableNode>,
        pkg: String,
        isPrimaryVisualPkg: Boolean,
        event: AccessibilityEvent? = null,
        density: Float = 1f
    ): WindowInspectionResult {
        val bodyBuilder = StringBuilder()
        val urlBarBuilder = StringBuilder()
        val mediaAltBuilder = StringBuilder()

        // Prioritize native browser chrome nodes before WebView/GeckoView subtrees so the node budget is never starved
        val chromeQueue = ArrayDeque<Pair<InspectableNode, Boolean>>()
        val webViewQueue = ArrayDeque<Pair<InspectableNode, Boolean>>()
        for (r in roots) {
            if (isWebViewContainerNode(r.className, r.viewIdResourceName) || isNodeInsideWebView(r)) {
                webViewQueue.add(r to true)
            } else {
                chromeQueue.add(r to false)
            }
        }

        val isBrowser = BlockOverlayManager.isBrowserPackage(pkg)
        val isMessaging = MessagingPackageRegistry.isMessagingPackage(pkg)
        val isSettings = SettingsTamperDetector.isSettingsOrInstallerPackage(pkg)

        var isIncognitoNodeFound = false
        var hasEmbeddedWebOrAd = false
        val settingsTracker = if (isSettings) SettingsTamperDetector.Tracker(pkg) else null
        val mediaCandidates = ArrayList<MediaNodeCandidate>(ElementCoverLayout.MAX_RAW_MEDIA_CANDIDATES)
        val minMediaPx = (BlockOverlayManager.MIN_ELEMENT_COVER_DP * density)
            .toInt()
            .coerceAtLeast(BlockOverlayManager.MIN_ELEMENT_COVER_DP)

        // Check top-level AccessibilityEvent text/contentDescription as well (e.g. window transition announcements)
        if (event != null && event.eventType != AccessibilityEvent.TYPE_VIEW_CLICKED) {
            val evtText = event.text?.joinToString(" ") ?: ""
            val evtDesc = event.contentDescription?.toString() ?: ""
            if (evtText.isNotBlank()) bodyBuilder.append(evtText).append(" ")
            if (evtDesc.isNotBlank()) bodyBuilder.append(evtDesc).append(" ")
            val evtInWebView = try { isNodeInsideWebView(event.source) } catch (_: Throwable) { false }
            if (isBrowser && DecisionEngine.isActiveIncognitoNode(evtText, evtDesc, "", inWebView = evtInWebView)) {
                isIncognitoNodeFound = true
            }
        }

        var inspectedNodes = 0
        val maxNodesToInspect = when {
            isSettings -> 120
            !isPrimaryVisualPkg -> 45
            isBrowser -> 500
            isMessaging -> 220
            else -> 85
        }

        while ((chromeQueue.isNotEmpty() || webViewQueue.isNotEmpty()) && inspectedNodes < maxNodesToInspect) {
            val (node, parentInWebView) = if (chromeQueue.isNotEmpty()) {
                chromeQueue.removeFirst()
            } else {
                webViewQueue.removeFirst()
            }
            inspectedNodes++

            val nodeText = node.text
            val nodeDesc = node.contentDescription
            val viewId = node.viewIdResourceName
            val className = node.className
            val isNodeSelected = node.isSelectedOrChecked
            val nodeInWebView = parentInWebView || isWebViewContainerNode(className, viewId)

            if (!isBrowser && !hasEmbeddedWebOrAd && DecisionEngine.isEmbeddedWebViewOrAdNode(className, viewId, nodeDesc)) {
                hasEmbeddedWebOrAd = true
            }

            // Detect URL bars in both standalone browsers AND in-app Custom Tabs / WebView toolbars
            val isUrlOrSearchNode = (isBrowser || hasEmbeddedWebOrAd) && (
                    viewId.contains("url", ignoreCase = true) ||
                            viewId.contains("location_bar", ignoreCase = true) ||
                            viewId.contains("omnibox", ignoreCase = true) ||
                            viewId.contains("address_bar", ignoreCase = true) ||
                            viewId.contains("mozac_browser_toolbar", ignoreCase = true) ||
                            viewId.contains("custom_tab", ignoreCase = true) ||
                            viewId.contains("search_box", ignoreCase = true)
                    )

            val isImageOrMediaNode = className.contains("Image", ignoreCase = true) ||
                    className.contains("VideoView", ignoreCase = true) ||
                    className.contains("PlayerView", ignoreCase = true) ||
                    className.contains("TextureView", ignoreCase = true) ||
                    className.contains("SurfaceView", ignoreCase = true) ||
                    viewId.contains("image", ignoreCase = true) ||
                    viewId.contains("photo", ignoreCase = true) ||
                    viewId.contains("media", ignoreCase = true) ||
                    viewId.contains("thumbnail", ignoreCase = true) ||
                    viewId.contains("attachment", ignoreCase = true) ||
                    viewId.contains("picture", ignoreCase = true) ||
                    viewId.contains("gif", ignoreCase = true) ||
                    (isMessaging &&
                        nodeText.isBlank() &&
                        nodeDesc.isNotBlank() &&
                        MESSAGING_MEDIA_DESC_REGEX.containsMatchIn(nodeDesc))

            if (isUrlOrSearchNode && nodeText.isNotBlank()) {
                urlBarBuilder.append(nodeText).append(" ")
            }

            if (isImageOrMediaNode && nodeDesc.isNotBlank()) {
                mediaAltBuilder.append(nodeDesc).append(" ")
            }

            if (isImageOrMediaNode &&
                (isPrimaryVisualPkg || hasEmbeddedWebOrAd) &&
                mediaCandidates.size < ElementCoverLayout.MAX_RAW_MEDIA_CANDIDATES &&
                node.isVisibleToUser
            ) {
                val bounds = node.boundsInScreen()
                if (bounds != null && bounds.width >= minMediaPx && bounds.height >= minMediaPx) {
                    mediaCandidates.add(
                        MediaNodeCandidate(
                            bounds = bounds,
                            nodeRef = node.rawNodeRef,
                            contentDesc = nodeDesc,
                            viewId = viewId
                        )
                    )
                }
            }

            if (nodeText.isNotBlank()) bodyBuilder.append(nodeText).append(" ")
            if (nodeDesc.isNotBlank()) bodyBuilder.append(nodeDesc).append(" ")

            // Detect Active Incognito / Private Browsing ONLY in native browser chrome (never inside WebView DOM)
            if (isBrowser && !isIncognitoNodeFound &&
                DecisionEngine.isActiveIncognitoNode(
                    nodeText = nodeText,
                    nodeDesc = nodeDesc,
                    viewId = viewId,
                    isSelected = isNodeSelected,
                    inWebView = nodeInWebView
                )
            ) {
                isIncognitoNodeFound = true
            }

            // Detect Tamper Attempts on CapyGuard inside Android Settings / Package Installer
            settingsTracker?.inspectNode(nodeText, nodeDesc, viewId)

            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                if (nodeInWebView) {
                    webViewQueue.add(child to true)
                } else {
                    if (isWebViewContainerNode(child.className, child.viewIdResourceName)) {
                        webViewQueue.add(child to true)
                    } else {
                        chromeQueue.add(child to false)
                    }
                }
            }
        }

        val fullBodyText = bodyBuilder.toString()

        // Extra safeguard: If the browser's 3-dot overflow menu is currently open (Bookmarks, History, New tab, etc.),
        // never trigger Incognito Guard on the menu list.
        val isIncognito = isIncognitoNodeFound && !DecisionEngine.isBrowserOverflowMenu(fullBodyText)

        val tamperReason = settingsTracker?.buildTamperReason()

        return WindowInspectionResult(
            extractedText = fullBodyText,
            urlBarText = urlBarBuilder.toString(),
            mediaAltText = mediaAltBuilder.toString(),
            isIncognitoDetected = isIncognito,
            hasEmbeddedWebOrAd = hasEmbeddedWebOrAd,
            settingsTamperReason = tamperReason,
            mediaCandidates = mediaCandidates
        )
    }
}
