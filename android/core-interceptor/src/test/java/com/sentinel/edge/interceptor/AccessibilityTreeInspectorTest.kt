package com.sentinel.edge.interceptor

import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityTreeInspectorTest {

    private class FakeNode(
        override val text: String = "",
        override val contentDescription: String = "",
        override val viewIdResourceName: String = "",
        override val className: String = "android.view.View",
        override val isSelectedOrChecked: Boolean = false,
        override val isVisibleToUser: Boolean = true,
        private val bounds: CoverBounds? = null,
        private val children: MutableList<FakeNode> = mutableListOf()
    ) : InspectableNode {
        private var parentNode: FakeNode? = null

        override val childCount: Int get() = children.size
        override val parent: InspectableNode? get() = parentNode
        override val rawNodeRef: AccessibilityNodeInfo? get() = null

        override fun getChild(index: Int): InspectableNode? = children.getOrNull(index)
        override fun boundsInScreen(): CoverBounds? = bounds

        fun addChild(child: FakeNode): FakeNode {
            child.parentNode = this
            children.add(child)
            return child
        }
    }

    private fun node(
        text: String = "",
        desc: String = "",
        viewId: String = "",
        className: String = "android.view.View",
        selected: Boolean = false,
        visible: Boolean = true,
        bounds: CoverBounds? = null,
        block: FakeNode.() -> Unit = {}
    ): FakeNode = FakeNode(
        text = text,
        contentDescription = desc,
        viewIdResourceName = viewId,
        className = className,
        isSelectedOrChecked = selected,
        isVisibleToUser = visible,
        bounds = bounds
    ).apply(block)

    @Test
    fun chromeWindow_separatesUrlBarMediaAltAndBodyText() {
        val root = node(className = "android.widget.FrameLayout") {
            addChild(
                node(
                    text = "https://example.com/feed",
                    viewId = "com.android.chrome:id/url_bar",
                    className = "android.widget.EditText"
                )
            )
            addChild(
                node(
                    className = "android.webkit.WebView",
                    viewId = "com.android.chrome:id/web_contents"
                ) {
                    addChild(
                        node(
                            text = "Latest Tech Articles",
                            className = "android.widget.TextView"
                        )
                    )
                    addChild(
                        node(
                            desc = "Photo of a sunset over mountains",
                            viewId = "hero_image",
                            className = "android.widget.ImageView",
                            bounds = CoverBounds(0, 200, 600, 700)
                        )
                    )
                }
            )
        }

        val result = AccessibilityTreeInspector.inspectInspectableTree(
            roots = listOf(root),
            pkg = "com.android.chrome",
            isPrimaryVisualPkg = true,
            density = 1f
        )

        assertTrue(result.urlBarText.contains("https://example.com/feed"))
        assertFalse(result.urlBarText.contains("Latest Tech Articles"))
        assertTrue(result.extractedText.contains("Latest Tech Articles"))
        assertTrue(result.mediaAltText.contains("Photo of a sunset over mountains"))
        assertEquals(1, result.mediaCandidates.size)
        assertEquals(CoverBounds(0, 200, 600, 700), result.mediaCandidates.first().bounds)
        assertFalse(result.isIncognitoDetected)
        assertNull(result.settingsTamperReason)
    }

    @Test
    fun heavyWebViewDom_doesNotStarveNativeBrowserUrlBar() {
        val root = node(className = "android.widget.FrameLayout") {
            // Put a massive 600-node WebView BEFORE the native URL bar in tree order
            addChild(
                node(className = "android.webkit.WebView") {
                    repeat(600) { idx ->
                        addChild(node(text = "DOM paragraph $idx", className = "android.widget.TextView"))
                    }
                }
            )
            addChild(
                node(
                    text = "https://blocked-test.example",
                    viewId = "com.android.chrome:id/omnibox_text",
                    className = "android.widget.EditText"
                )
            )
        }

        val result = AccessibilityTreeInspector.inspectInspectableTree(
            roots = listOf(root),
            pkg = "com.android.chrome",
            isPrimaryVisualPkg = true
        )

        assertTrue(
            "Native browser chrome queue must be inspected before heavy WebView DOM",
            result.urlBarText.contains("https://blocked-test.example")
        )
    }

    @Test
    fun incognitoDetection_triggersOnNativeChromeTabButIgnoresWebViewAndOverflowMenu() {
        val activeIncognitoRoot = node(className = "android.widget.FrameLayout") {
            addChild(
                node(
                    desc = "You've gone incognito",
                    viewId = "com.android.chrome:id/incognito_tab_switcher_button",
                    selected = true
                )
            )
        }
        val activeResult = AccessibilityTreeInspector.inspectInspectableTree(
            roots = listOf(activeIncognitoRoot),
            pkg = "com.android.chrome",
            isPrimaryVisualPkg = true
        )
        assertTrue(activeResult.isIncognitoDetected)

        // Mentioning incognito inside a WebView page must NOT trigger Incognito Guard
        val webViewMentionRoot = node(className = "android.webkit.WebView") {
            addChild(node(text = "You've gone incognito", viewId = "article_header"))
        }
        val webViewResult = AccessibilityTreeInspector.inspectInspectableTree(
            roots = listOf(webViewMentionRoot),
            pkg = "com.android.chrome",
            isPrimaryVisualPkg = true
        )
        assertFalse(webViewResult.isIncognitoDetected)

        // Chrome 3-dot overflow menu listing "New incognito tab" alongside Bookmarks/History must NOT trigger
        val overflowMenuRoot = node(className = "android.widget.ListView") {
            addChild(node(text = "New tab"))
            addChild(node(text = "New incognito tab"))
            addChild(node(text = "Bookmarks"))
            addChild(node(text = "History"))
        }
        val overflowResult = AccessibilityTreeInspector.inspectInspectableTree(
            roots = listOf(overflowMenuRoot),
            pkg = "com.android.chrome",
            isPrimaryVisualPkg = true
        )
        assertFalse(overflowResult.isIncognitoDetected)
    }

    @Test
    fun socialMediaFeed_filtersSmallAndInvisibleMediaCandidates() {
        val root = node(className = "android.widget.FrameLayout") {
            // Large visible feed photo -> should be collected
            addChild(
                node(
                    desc = "May be an image of 1 person at the beach",
                    className = "android.widget.ImageView",
                    visible = true,
                    bounds = CoverBounds(0, 300, 1080, 1200)
                )
            )
            // Small avatar icon (< MIN_ELEMENT_COVER_DP * density) -> should be ignored as candidate
            addChild(
                node(
                    desc = "Profile picture",
                    className = "android.widget.ImageView",
                    visible = true,
                    bounds = CoverBounds(16, 16, 80, 80)
                )
            )
            // Invisible off-screen media node -> should be ignored as candidate
            addChild(
                node(
                    desc = "Offscreen carousel photo",
                    className = "android.widget.ImageView",
                    visible = false,
                    bounds = CoverBounds(0, 300, 1080, 1200)
                )
            )
        }

        val result = AccessibilityTreeInspector.inspectInspectableTree(
            roots = listOf(root),
            pkg = "com.instagram.android",
            isPrimaryVisualPkg = true,
            density = 2f
        )

        assertEquals(1, result.mediaCandidates.size)
        assertEquals("May be an image of 1 person at the beach", result.mediaCandidates.first().contentDesc)
        assertTrue(result.mediaAltText.contains("May be an image of 1 person at the beach"))
    }

    @Test
    fun nonBrowserAppWithEmbeddedWebView_setsFlagAndExtractsCustomTabUrl() {
        val root = node(className = "android.widget.LinearLayout") {
            addChild(
                node(
                    text = "https://promo.example.org/offer",
                    viewId = "com.google.android.gm:id/custom_tab_url",
                    className = "android.widget.TextView"
                )
            )
            addChild(
                node(className = "android.webkit.WebView") {
                    addChild(node(text = "Open in browser"))
                }
            )
        }

        val result = AccessibilityTreeInspector.inspectInspectableTree(
            roots = listOf(root),
            pkg = "com.google.android.gm",
            isPrimaryVisualPkg = false
        )

        assertTrue(result.hasEmbeddedWebOrAd)
        assertTrue(result.urlBarText.contains("https://promo.example.org/offer"))
    }

    @Test
    fun settingsApp_detectsTamperAttemptOnCapyGuard() {
        val root = node(className = "android.widget.LinearLayout") {
            addChild(
                node(
                    text = "CapyGuard",
                    viewId = "com.android.settings:id/entity_header_title"
                )
            )
            addChild(
                node(
                    text = "Force stop",
                    viewId = "com.android.settings:id/force_stop_button"
                )
            )
        }

        val result = AccessibilityTreeInspector.inspectInspectableTree(
            roots = listOf(root),
            pkg = "com.android.settings",
            isPrimaryVisualPkg = false
        )

        assertNotNull(result.settingsTamperReason)
    }

    @Test
    fun messagingApp_capturesComposeMediaNodeBeyondDefaultBudgetAndSkipsTextMessages() {
        val root = node(className = "android.widget.FrameLayout") {
            repeat(100) { idx ->
                addChild(
                    node(
                        text = "Chat message $idx",
                        className = "android.widget.TextView"
                    )
                )
            }
            addChild(
                node(
                    text = "send me a photo",
                    desc = "send me a photo",
                    className = "android.widget.TextView",
                    bounds = CoverBounds(80, 500, 620, 620)
                )
            )
            addChild(
                node(
                    text = "",
                    desc = "Photo attached",
                    className = "android.view.View",
                    bounds = CoverBounds(120, 900, 960, 1700)
                )
            )
        }

        val result = AccessibilityTreeInspector.inspectInspectableTree(
            roots = listOf(root),
            pkg = "com.google.android.apps.messaging",
            isPrimaryVisualPkg = true,
            density = 1f
        )

        assertEquals(1, result.mediaCandidates.size)
        assertEquals("Photo attached", result.mediaCandidates.first().contentDesc)
        assertEquals(CoverBounds(120, 900, 960, 1700), result.mediaCandidates.first().bounds)
    }
}
