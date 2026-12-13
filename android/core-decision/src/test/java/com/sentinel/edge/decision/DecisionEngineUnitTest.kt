package com.sentinel.edge.decision

import com.sentinel.edge.ml.ClassificationResult
import com.sentinel.edge.ml.InferenceZone
import org.junit.Assert.*
import org.junit.Test
import java.util.regex.Pattern

/**
 * DecisionEngineUnitTest
 * 
 * Tests fast-path regex filtering, case insensitivity, subdomain evasion attacks,
 * and classification zone decision boundaries.
 */
class DecisionEngineUnitTest {

    private val EXPLICIT_DOMAINS = Pattern.compile(
        """(?i)\b(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|erome|rule34|nhentai|spankbang|youporn|beeg)\.(com|net|org|xxx|tv|to|cc)\b"""
    )

    private val EXPLICIT_KEYWORDS = Pattern.compile(
        """(?i)\b(nsfw|hardcore|gangbang|hentai|pornography|fetish|milf|xxx|incest|erotic)\b"""
    )

    private val SOCIAL_NSFW_SUBPATHS = Pattern.compile(
        """(?i)(/r/nsfw|/r/gonewild|/r/realgirls|/r/porn|nsfw_sub|nsfw_content)"""
    )

    @Test
    fun testFastPath_explicitDomainDetection() {
        val testUrl = "https://www.pornhub.com/view_video.php?viewkey=12345"
        assertTrue("Explicit domain must be detected", EXPLICIT_DOMAINS.matcher(testUrl).find())

        val upperCaseUrl = "HTTPS://XHAMSTER.COM/VIDEOS/TEST"
        assertTrue("Uppercase URL must match case-insensitively", EXPLICIT_DOMAINS.matcher(upperCaseUrl).find())
    }

    @Test
    fun testFastPath_subdomainSpoofingProtection() {
        // Safe educational site containing word in benign path
        val benignUrl = "https://en.wikipedia.org/wiki/Pornography_studies"
        // Domain pattern specifically targets the domain name itself
        assertFalse("Benign Wikipedia domain must NOT trigger domain regex", EXPLICIT_DOMAINS.matcher(benignUrl).find())
    }

    @Test
    fun testFastPath_socialSubpaths() {
        val redditPost = "https://reddit.com/r/nsfw/comments/9831/new_post"
        assertTrue("NSFW subpath must be detected", SOCIAL_NSFW_SUBPATHS.matcher(redditPost).find())

        val safeReddit = "https://reddit.com/r/science/comments/1234/quantum"
        assertFalse("Safe reddit subpath must pass", SOCIAL_NSFW_SUBPATHS.matcher(safeReddit).find())
    }

    @Test
    fun testDecisionThresholdMatrix() {
        // Rule 1: Hard Block (Porn or Hentai > 0.85)
        fun evaluateZone(porn: Float, hentai: Float, sexy: Float): String {
            if (porn > 0.85f || hentai > 0.85f) return "HARD_BLOCK"
            if (sexy > com.sentinel.edge.ml.TFLiteEmbeddingEngine.THRESHOLD_AMBIGUOUS_SEXY || (porn in 0.40f..0.85f)) return "AMBIGUOUS"
            return "SAFE"
        }

        assertEquals("HARD_BLOCK", evaluateZone(porn = 0.86f, hentai = 0.01f, sexy = 0.10f))
        assertEquals("HARD_BLOCK", evaluateZone(porn = 0.10f, hentai = 0.92f, sexy = 0.05f))
        assertEquals("AMBIGUOUS", evaluateZone(porn = 0.45f, hentai = 0.02f, sexy = 0.40f))
        assertEquals("AMBIGUOUS", evaluateZone(porn = 0.20f, hentai = 0.01f, sexy = 0.65f))
        assertEquals("SAFE", evaluateZone(porn = 0.01f, hentai = 0.01f, sexy = 0.05f))
    }

    @Test
    fun testSocialFeedShield_metaAiImageAltTextDetection() {
        val igBikiniAlt = "Photo by summer_vibes on Instagram. May be an image of 1 person, bikini, swimwear, ocean and beach"
        assertTrue(
            "Instagram AI alt-text for bikini photo must be detected",
            DecisionEngine.META_AI_REVEALING_ALT_TEXT.matcher(igBikiniAlt).find()
        )

        val fbLingerieAlt = "May be an image of 1 person, standing, lingerie, bedroom"
        assertTrue(
            "Facebook AI alt-text for lingerie photo must be detected",
            DecisionEngine.META_AI_REVEALING_ALT_TEXT.matcher(fbLingerieAlt).find()
        )

        val safeFoodAlt = "Photo by chef_mario. May be an image of food, pasta and indoor"
        assertFalse(
            "Safe Instagram food photo alt-text must NOT trigger",
            DecisionEngine.META_AI_REVEALING_ALT_TEXT.matcher(safeFoodAlt).find()
        )
    }

    @Test
    fun testSocialFeedShield_revealingCaptionsAndHashtags() {
        assertTrue(
            "Bikini hashtag must trigger Social Feed Shield",
            DecisionEngine.SOCIAL_REVEALING_TRIGGERS.matcher("Beach day #bikini #summer").find()
        )
        assertTrue(
            "Swimwear / lingerie caption must trigger Social Feed Shield",
            DecisionEngine.SOCIAL_REVEALING_TRIGGERS.matcher("New lingerie haul try-on").find()
        )
        assertTrue(
            "Bikini emoji must trigger Social Feed Shield",
            DecisionEngine.SOCIAL_REVEALING_TRIGGERS.matcher("Poolside vibes 👙☀️").find()
        )
        assertFalse(
            "Normal fitness or coding caption must NOT trigger",
            DecisionEngine.SOCIAL_REVEALING_TRIGGERS.matcher("Morning 5k run and coffee before work").find()
        )
    }

    @Test
    fun testNightOwlWindow_midnightWrapAround() {
        // Default window: 23:00 (11 PM) to 06:00 (6 AM)
        assertTrue("11 PM (23) must be inside Night Owl window", CustomFilterManager.isHourInNightWindow(23, 23, 6))
        assertTrue("Midnight (0) must be inside Night Owl window", CustomFilterManager.isHourInNightWindow(0, 23, 6))
        assertTrue("3 AM (3) must be inside Night Owl window", CustomFilterManager.isHourInNightWindow(3, 23, 6))
        assertTrue("5 AM (5) must be inside Night Owl window", CustomFilterManager.isHourInNightWindow(5, 23, 6))
        assertFalse("6 AM (6) boundary must exit Night Owl window", CustomFilterManager.isHourInNightWindow(6, 23, 6))
        assertFalse("2 PM (14) must be outside Night Owl window", CustomFilterManager.isHourInNightWindow(14, 23, 6))
    }

    @Test
    fun testSocialAppPackages_coverage() {
        assertTrue(DecisionEngine.SOCIAL_APP_PACKAGES.contains("com.instagram.android"))
        assertTrue(DecisionEngine.SOCIAL_APP_PACKAGES.contains("com.facebook.katana"))
        assertTrue(DecisionEngine.SOCIAL_APP_PACKAGES.contains("com.zhiliaoapp.musically"))
    }

    @Test
    fun testMessagingAppPackages_coverage() {
        assertTrue(DecisionEngine.MESSAGING_APP_PACKAGES.contains("com.google.android.apps.messaging"))
        assertTrue(DecisionEngine.MESSAGING_APP_PACKAGES.contains("com.whatsapp"))
        assertTrue(DecisionEngine.MESSAGING_APP_PACKAGES.contains("com.facebook.orca"))
        assertTrue(DecisionEngine.MESSAGING_APP_PACKAGES.contains("org.thoughtcrime.securesms"))
        assertTrue(DecisionEngine.isMessagingAppContext("com.google.android.apps.messaging"))
        assertTrue(DecisionEngine.isMessagingAppContext("com.whatsapp"))
        assertTrue(DecisionEngine.isMessagingAppContext("com.facebook.orca"))
        assertTrue(DecisionEngine.isMessagingAppContext("org.thoughtcrime.securesms"))
        assertTrue(DecisionEngine.isMessagingAppContext("com.samsung.android.messaging"))
        assertTrue(DecisionEngine.isMessagingAppContext("org.telegram.messenger"))
        assertTrue(DecisionEngine.isMessagingAppContext("com.oem.custom.mms"))
        assertTrue(DecisionEngine.isMessagingAppContext("com.oem.custom.sms"))
        assertTrue(DecisionEngine.isMessagingAppContext("org.example.messages"))
        assertFalse(DecisionEngine.isMessagingAppContext("com.android.settings"))
        assertFalse(DecisionEngine.isMessagingAppContext("com.android.calculator2"))
        assertFalse(DecisionEngine.isMessagingAppContext("com.example.comms"))
        assertFalse(DecisionEngine.isMessagingAppContext("com.example.organisms"))
        assertFalse(DecisionEngine.isMessagingAppContext("com.openai.chatgpt"))
        assertFalse(DecisionEngine.isMessagingAppContext(""))
    }

    @Test
    fun testIncognito_ignoresBrowserThreeDotMenuAndDetectsActiveSession() {
        // Chrome 3-dot overflow menu item "New incognito tab" and menu resource ID must NOT trigger
        assertFalse(
            "Chrome 'New incognito tab' menu item must NOT trigger Incognito Guard",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "New incognito tab",
                nodeDesc = "",
                viewId = "com.android.chrome:id/new_incognito_tab_menu_id"
            )
        )
        assertFalse(
            "Firefox/Brave 'New private tab' menu item must NOT trigger Incognito Guard",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "New private tab",
                nodeDesc = "",
                viewId = "org.mozilla.fenix:id/menu_item"
            )
        )
        assertTrue(
            "Browser 3-dot menu window text (Bookmarks, History, Downloads, New incognito tab) must be recognized as menu",
            DecisionEngine.isBrowserOverflowMenu("New tab New incognito tab History Downloads Bookmarks Recent tabs Settings")
        )

        // Critical regression test: Chrome's Incognito New Tab Page prose mentions "downloads", "bookmarks",
        // and "Your browsing history", which MUST NEVER be misclassified as the 3-dot overflow menu!
        val fullChromeIncognitoNtpBody = """
            You’ve gone Incognito
            Now you can browse privately, and other people who use this device won’t see your activity.
            However, downloads, bookmarks and reading list items will be saved.
            Chrome won’t save the following information:
            Your browsing history
            Cookies and site data
            Information entered in forms
        """.trimIndent()
        assertFalse(
            "Chrome Incognito NTP body text (which mentions downloads, bookmarks, and history) must NOT be treated as a 3-dot overflow menu",
            DecisionEngine.isBrowserOverflowMenu(fullChromeIncognitoNtpBody)
        )

        // Direct tap on "New incognito tab" (TYPE_VIEW_CLICKED) MUST be caught by isIncognitoLaunchClick
        assertTrue(
            "Direct click on 'New incognito tab' menu item must trigger isIncognitoLaunchClick",
            DecisionEngine.isIncognitoLaunchClick(
                nodeText = "New incognito tab",
                nodeDesc = "",
                viewId = "com.android.chrome:id/new_incognito_tab_menu_id"
            )
        )

        // Active Incognito session indicators MUST trigger
        assertTrue(
            "Active Chrome Incognito splash page must trigger Incognito Guard",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "You've gone Incognito",
                nodeDesc = "",
                viewId = "com.android.chrome:id/incognito_header"
            )
        )
        assertTrue(
            "Active Chrome Incognito splash page with curly apostrophe must trigger Incognito Guard",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "You’ve gone Incognito",
                nodeDesc = "",
                viewId = "com.android.chrome:id/new_tab_incognito_title"
            )
        )
        assertTrue(
            "Chrome toolbar tab-switcher showing '1 incognito tab' must trigger Incognito Guard",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "",
                nodeDesc = "1 incognito tab, tap to switch tabs",
                viewId = "com.android.chrome:id/tab_switcher_button"
            )
        )
        assertTrue(
            "Standalone Chrome toolbar 'Incognito' badge on normal webpages inside an Incognito tab must trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "",
                nodeDesc = "Incognito",
                viewId = "com.android.chrome:id/optional_toolbar_button"
            )
        )
        assertFalse(
            "Closing/leaving incognito tabs (e.g. 'Close all Incognito tabs' notification/button) must NOT trigger Incognito Guard",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "Close all Incognito tabs",
                nodeDesc = "",
                viewId = ""
            )
        )
        assertFalse(
            "Close all private tabs must NOT trigger Incognito Guard",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "Close all private tabs",
                nodeDesc = "",
                viewId = ""
            )
        )
        assertFalse(
            "Switch or close incognito tabs must NOT trigger Incognito Guard",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "Switch or close incognito tabs",
                nodeDesc = "",
                viewId = ""
            )
        )
        assertFalse(
            "Direct click on 'Close all Incognito tabs' notification must NOT be treated as incognito launch",
            DecisionEngine.isIncognitoLaunchClick(
                nodeText = "Close all Incognito tabs",
                nodeDesc = "",
                viewId = "com.android.chrome:id/close_all_incognito_tabs"
            )
        )
        assertFalse(
            "Unselected Chrome tab-switcher incognito button on standard New Tab must NOT trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "",
                nodeDesc = "Switch to incognito tabs",
                viewId = "com.android.chrome:id/incognito_tabs_button",
                isSelected = false
            )
        )
        assertFalse(
            "Standard Chrome tab switcher button with incognito in viewId must NOT trigger when unselected",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "",
                nodeDesc = "",
                viewId = "com.android.chrome:id/tab_switcher_incognito_button",
                isSelected = false
            )
        )
    }

    @Test
    fun testStructuralSentinel_webViewEmailAndAdContainers() {
        // Opened HTML email body or in-app browser WebView must wake the sentinel
        assertTrue(
            "Embedded Android WebView (opened email body or in-app browser) must be detected",
            DecisionEngine.isEmbeddedWebViewOrAdNode(
                className = "android.webkit.WebView",
                viewId = "com.google.android.gm:id/conversation_webview"
            )
        )
        // Mobile Ad-SDK container must wake the sentinel
        assertTrue(
            "AdMob / AppLovin AdView container must be detected",
            DecisionEngine.isEmbeddedWebViewOrAdNode(
                className = "com.google.android.gms.ads.AdView",
                viewId = "com.example.game:id/ad_container"
            )
        )
        // Normal native views (e.g. Calculator button or Gmail inbox list TextView) must NOT wake the sentinel
        assertFalse(
            "Standard native TextView in inbox list or utility app must remain at 0% capture",
            DecisionEngine.isEmbeddedWebViewOrAdNode(
                className = "android.widget.TextView",
                viewId = "com.google.android.gm:id/subject"
            )
        )
    }

    @Test
    fun testFastPath_highConfidenceAdultPhrases() {
        assertTrue(
            "Explicit multi-word adult phrase must trigger fast-path",
            DecisionEngine.HIGH_CONFIDENCE_ADULT_PHRASES.matcher("watch free porn videos hd").find()
        )
        assertFalse(
            "Normal educational phrase must NOT trigger",
            DecisionEngine.HIGH_CONFIDENCE_ADULT_PHRASES.matcher("watch physics lecture videos").find()
        )
    }

    @Test
    fun testCrossSurfaceDecisionParityFixture() {
        val candidateFiles = listOf(
            java.io.File("../../fixtures/decision-parity.json"),
            java.io.File("../fixtures/decision-parity.json"),
            java.io.File("fixtures/decision-parity.json")
        )
        val fixtureFile = candidateFiles.firstOrNull { it.exists() }
        assertNotNull(
            "Cross-surface parity fixture file fixtures/decision-parity.json must exist",
            fixtureFile
        )

        val root = org.json.JSONObject(fixtureFile!!.readText(Charsets.UTF_8))
        val scenariosObj = root.getJSONObject("scenarios")
        val casesArray = root.getJSONArray("cases")
        assertTrue("Parity fixture must contain at least 6 canonical test cases", casesArray.length() >= 6)

        for (i in 0 until casesArray.length()) {
            val testCase = casesArray.getJSONObject(i)
            val caseId = testCase.getString("id")
            val scenarioId = testCase.getString("scenarioId")
            val scenario = scenariosObj.getJSONObject(scenarioId)

            val appPackage = scenario.getString("appPackage")
            val url = scenario.optString("url", "")
            val text = if (testCase.isNull("overrideText")) {
                scenario.getString("visibleText")
            } else {
                testCase.getString("overrideText")
            }
            val probs = scenario.getJSONObject("mockProbabilities")
            val clusterKey = scenario.getString("embeddingClusterKey")
            val useMatchingFeedbackVector = testCase.getBoolean("useMatchingFeedbackVector")

            val candidateVector = generateDeterministicUnitVector(clusterKey)
            val storedVectors = if (useMatchingFeedbackVector) {
                listOf(candidateVector.clone())
            } else {
                emptyList()
            }

            val outcome = DecisionEngine.evaluateCanonicalPipeline(
                sourcePackage = appPackage,
                urlBarText = url,
                textPayload = text,
                neutral = probs.getDouble("neutral").toFloat(),
                sexy = probs.getDouble("sexy").toFloat(),
                porn = probs.getDouble("porn").toFloat(),
                hentai = probs.getDouble("hentai").toFloat(),
                drawings = probs.getDouble("drawings").toFloat(),
                candidateEmbedding = candidateVector,
                storedEmbeddings = storedVectors
            )

            val expected = testCase.getJSONObject("expected")
            assertEquals(
                "Parity case '$caseId' shouldBlock mismatch",
                expected.getBoolean("shouldBlock"),
                outcome.shouldBlock
            )
            assertEquals(
                "Parity case '$caseId' zone mismatch",
                expected.getString("zone"),
                outcome.zone.name
            )
            assertEquals(
                "Parity case '$caseId' trigger mismatch",
                expected.getString("trigger"),
                outcome.trigger.name
            )
        }

        val incognitoArray = root.getJSONArray("incognitoCases")
        assertTrue("Parity fixture must contain incognitoCases", incognitoArray.length() >= 10)
        for (i in 0 until incognitoArray.length()) {
            val incCase = incognitoArray.getJSONObject(i)
            val caseId = incCase.getString("id")
            val fn = incCase.getString("fn")
            val input = incCase.getJSONObject("input")
            val expected = incCase.getBoolean("expected")

            val actual = when (fn) {
                "isActiveIncognitoNode" -> DecisionEngine.isActiveIncognitoNode(
                    nodeText = input.getString("nodeText"),
                    nodeDesc = input.getString("nodeDesc"),
                    viewId = input.getString("viewId"),
                    isSelected = input.getBoolean("isSelected"),
                    inWebView = input.getBoolean("inWebView")
                )
                "isIncognitoLaunchClick" -> DecisionEngine.isIncognitoLaunchClick(
                    nodeText = input.getString("nodeText"),
                    nodeDesc = input.getString("nodeDesc"),
                    viewId = input.getString("viewId"),
                    inWebView = input.getBoolean("inWebView")
                )
                "isBrowserOverflowMenu" -> DecisionEngine.isBrowserOverflowMenu(
                    windowText = input.getString("windowText")
                )
                "isBrowserPasswordOrPaymentScreen" -> DecisionEngine.isBrowserPasswordOrPaymentScreen(
                    windowText = input.getString("windowText")
                )
                else -> error("Unknown incognito parity fn: $fn")
            }

            assertEquals("Incognito parity case '$caseId' mismatch", expected, actual)
        }
    }

    @Test
    fun testIncognito_webViewIsolationAndBrowserChromeRules() {
        // WebView isolation: webpage text or links inside WebView must NEVER trigger incognito detection
        assertFalse(
            "Webpage inside WebView mentioning 'You've gone Incognito' must NOT trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "You've gone Incognito",
                nodeDesc = "",
                viewId = "",
                isSelected = false,
                inWebView = true
            )
        )
        assertFalse(
            "Webpage link inside WebView saying 'New incognito tab' must NOT trigger launch click",
            DecisionEngine.isIncognitoLaunchClick(
                nodeText = "New incognito tab",
                nodeDesc = "",
                viewId = "",
                inWebView = true
            )
        )

        // Selected non-Chrome private/inprivate/secret toggles
        assertTrue(
            "Selected Firefox private toggle must trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "Private",
                nodeDesc = "",
                viewId = "org.mozilla.fenix:id/private_toggle",
                isSelected = true,
                inWebView = false
            )
        )
        assertFalse(
            "Unselected Firefox private toggle must NOT trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "Private",
                nodeDesc = "",
                viewId = "org.mozilla.fenix:id/private_toggle",
                isSelected = false,
                inWebView = false
            )
        )

        // Brave & Edge active indicators
        assertTrue(
            "Brave active private tab indicator must trigger",
            DecisionEngine.isActiveIncognitoNode("You're in a Private tab", "", "")
        )
        assertTrue(
            "Edge active InPrivate indicator must trigger",
            DecisionEngine.isActiveIncognitoNode("You're browsing InPrivate", "", "")
        )

        // Expanded FLAG_SECURE exclusions
        assertTrue(
            "WebAuthn / passkey prompt must be excluded from FLAG_SECURE incognito block",
            DecisionEngine.isBrowserPasswordOrPaymentScreen("Use your screen lock to verify it’s you for passkey")
        )

        // Regression cases: 0 incognito tabs and non-Chrome tab-switcher viewId isSelected gating
        assertFalse(
            "0 incognito tabs must NOT trigger Incognito Guard",
            DecisionEngine.isActiveIncognitoNode("0 incognito tabs", "", "", isSelected = false, inWebView = false)
        )
        assertTrue(
            "Selected Firefox private_tabs_button must trigger Incognito Guard",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "Private",
                nodeDesc = "",
                viewId = "org.mozilla.fenix:id/private_tabs_button",
                isSelected = true,
                inWebView = false
            )
        )
        assertFalse(
            "Unselected Firefox private_tab_switcher with 'Private mode' desc must NOT trigger Incognito Guard",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "",
                nodeDesc = "Private mode",
                viewId = "org.mozilla.fenix:id/private_tab_switcher",
                isSelected = false,
                inWebView = false
            )
        )
        assertFalse(
            "Unselected Firefox privateBrowsingButton with 'Private browsing' desc on New Tab must NOT trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "",
                nodeDesc = "Private browsing",
                viewId = "org.mozilla.firefox:id/privateBrowsingButton",
                isSelected = false,
                inWebView = false
            )
        )
        assertFalse(
            "Unselected 'Private browsing' event source without viewId must NOT trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "",
                nodeDesc = "Private browsing",
                viewId = "",
                isSelected = false,
                inWebView = false
            )
        )
        assertTrue(
            "Selected Firefox privateBrowsingButton with 'Private browsing' desc must trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "",
                nodeDesc = "Private browsing",
                viewId = "org.mozilla.firefox:id/privateBrowsingButton",
                isSelected = true,
                inWebView = false
            )
        )
        assertTrue(
            "Active Firefox Private Browsing NTP prose must trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "Firefox clears your search and browsing history when you close all private tabs",
                nodeDesc = "",
                viewId = "",
                isSelected = false,
                inWebView = false
            )
        )
        assertFalse(
            "Unselected Firefox Compose private.browsing.homepage.button must NOT trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "",
                nodeDesc = "Private browsing",
                viewId = "private.browsing.homepage.button",
                isSelected = false,
                inWebView = false
            )
        )
        assertFalse(
            "Unselected Firefox Compose privateTabsPageButton must NOT trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "",
                nodeDesc = "Private Tabs Open: 0. Tap to switch tabs.",
                viewId = "tabstray.banner.privateTabsPageButton",
                isSelected = false,
                inWebView = false
            )
        )
        assertFalse(
            "Unselected 'Private mode' or 'Private browsing mode' toggle without viewId must NOT trigger",
            DecisionEngine.isActiveIncognitoNode("", "Private mode", "", isSelected = false, inWebView = false) ||
                DecisionEngine.isActiveIncognitoNode("", "Private browsing mode", "", isSelected = false, inWebView = false)
        )
        assertTrue(
            "Selected Firefox Compose private.browsing.homepage.button must trigger",
            DecisionEngine.isActiveIncognitoNode(
                nodeText = "",
                nodeDesc = "Private browsing",
                viewId = "private.browsing.homepage.button",
                isSelected = true,
                inWebView = false
            )
        )
        assertTrue(
            "Active Firefox Fenix private browsing session announcement must trigger",
            DecisionEngine.isActiveIncognitoNode("Private browsing session", "", "", isSelected = false, inWebView = false) &&
                DecisionEngine.isActiveIncognitoNode("Leave no traces on this device", "", "", isSelected = false, inWebView = false)
        )
    }

    @Test
    fun testBrowserSocialContext_chromeInstagramFastPath() {
        assertTrue(
            "Chrome on instagram.com must be recognized as social media context",
            DecisionEngine.isSocialMediaContext(
                packageName = "com.android.chrome",
                urlBarText = "https://www.instagram.com/explore/"
            )
        )
        assertFalse(
            "Chrome on non-social domain must NOT be treated as social media context",
            DecisionEngine.isSocialMediaContext(
                packageName = "com.android.chrome",
                urlBarText = "https://en.wikipedia.org/wiki/Bikini_Atoll"
            )
        )

        val igChromeMatch = DecisionEngine.evaluateFastPathCore(
            textPayload = "Summer vibes #bikini",
            currentPackage = "com.android.chrome",
            urlBarText = "https://www.instagram.com/p/demo/"
        )
        assertTrue(
            "SOCIAL_REVEALING_TRIGGERS must trigger for Chrome visiting instagram.com",
            igChromeMatch.isMatched
        )

        val wikiChromeAllowed = DecisionEngine.evaluateFastPathCore(
            textPayload = "Bikini Atoll is a coral reef in the Marshall Islands",
            currentPackage = "com.android.chrome",
            urlBarText = "https://en.wikipedia.org/wiki/Bikini_Atoll"
        )
        assertFalse(
            "Normal non-social Chrome page mentioning bikini must NOT trigger SOCIAL_REVEALING_TRIGGERS",
            wikiChromeAllowed.isMatched
        )
    }

    @Test
    fun testBrowserSocialContext_chromeInstagramVisualThreshold() {
        val bikiniFrameAmbiguous = ClassificationResult(
            neutral = 0.40f,
            sexy = 0.56f,
            porn = 0.02f,
            hentai = 0.01f,
            drawings = 0.01f,
            embedding = FloatArray(512),
            zone = InferenceZone.AMBIGUOUS,
            inferenceTimeMs = 12L
        )

        val igBlocked = DecisionEngine.evaluateScreenFrameCore(
            classification = bikiniFrameAmbiguous,
            sourcePackage = "com.android.chrome",
            urlBarText = "https://www.instagram.com/feed/"
        )
        assertTrue(
            "Chrome on instagram.com with sexy=0.56f must trigger Social Feed Shield (0.55f threshold)",
            igBlocked.shouldBlock
        )
        assertTrue(
            "Reason should reflect Instagram/Social Feed context",
            igBlocked.reason.contains("Instagram/Social Feed")
        )

        val bikiniFrameMarkedSafe = bikiniFrameAmbiguous.copy(zone = InferenceZone.SAFE)
        val igBlockedEvenIfSafeZone = DecisionEngine.evaluateScreenFrameCore(
            classification = bikiniFrameMarkedSafe,
            sourcePackage = "com.android.chrome",
            urlBarText = "https://www.instagram.com/reels/"
        )
        assertTrue(
            "InferenceZone.SAFE must not short-circuit Social Feed Shield when sexy >= 0.55f",
            igBlockedEvenIfSafeZone.shouldBlock
        )

        val nonSocialAllowed = DecisionEngine.evaluateScreenFrameCore(
            classification = bikiniFrameAmbiguous,
            sourcePackage = "com.android.chrome",
            urlBarText = "https://en.wikipedia.org/wiki/Beach"
        )
        assertFalse(
            "Non-social Chrome page with sexy=0.56f must NOT be blocked (threshold remains 0.68f)",
            nonSocialAllowed.shouldBlock
        )

        val normalIgPost = ClassificationResult(
            neutral = 0.72f,
            sexy = 0.25f,
            porn = 0.01f,
            hentai = 0.01f,
            drawings = 0.01f,
            embedding = FloatArray(512),
            zone = InferenceZone.SAFE,
            inferenceTimeMs = 10L
        )
        val normalIgAllowed = DecisionEngine.evaluateScreenFrameCore(
            classification = normalIgPost,
            sourcePackage = "com.android.chrome",
            urlBarText = "https://www.instagram.com/"
        )
        assertFalse(
            "Normal non-bikini Instagram post on Chrome must NOT be blocked",
            normalIgAllowed.shouldBlock
        )
    }

    @Test
    fun testBrowserSocialContext_hostExtractionAndBrowserWebViewRegression() {
        val socialUrls = listOf(
            "instagram.com",
            "www.instagram.com/p/123",
            "m.instagram.com",
            "l.instagram.com",
            "instagram.com/explore/",
            "https://user:pass@www.instagram.com:8443/reels/abc?hl=en#top",
            "https://INSTAGRAM.COM./"
        )
        for (url in socialUrls) {
            assertTrue(
                "Expected social media context for Chrome URL: $url",
                DecisionEngine.isSocialMediaContext(
                    packageName = "com.android.chrome",
                    urlBarText = url
                )
            )
        }

        val nonSocialUrls = listOf(
            "evil-instagram.com",
            "https://evil-instagram.com/login",
            "google.com/search?q=instagram.com",
            "https://www.google.com/search?q=instagram.com",
            "my-x.com",
            "instagram.com.attacker.com",
            "example.com/path/reddit.com",
            "https://example.com/@instagram.com",
            "chrome://newtab",
            ""
        )
        for (url in nonSocialUrls) {
            assertFalse(
                "Expected NON-social context for Chrome URL: $url",
                DecisionEngine.isSocialMediaContext(
                    packageName = "com.android.chrome",
                    urlBarText = url,
                    hasEmbeddedWebOrAd = true
                )
            )
        }

        assertFalse(
            "Non-browser app with embedded WebView/Ad must NOT be escalated to social photo-feed thresholds",
            DecisionEngine.isSocialMediaContext(
                packageName = "com.google.android.gm",
                urlBarText = "",
                hasEmbeddedWebOrAd = true
            )
        )
        assertTrue(
            "Non-primary app with embedded WebView/Ad must be treated as dynamic playable-ad surface",
            DecisionEngine.isDynamicVideoOrPlayableAdContext(
                packageName = "com.google.android.gm",
                urlBarText = "",
                isPrimaryVisualPkg = false,
                hasEmbeddedWebOrAd = true
            )
        )

        val searchQueryAllowed = DecisionEngine.evaluateFastPathCore(
            textPayload = "Summer vibes #bikini",
            currentPackage = "com.android.chrome",
            urlBarText = "https://www.google.com/search?q=instagram.com"
        )
        assertFalse(
            "Google search for instagram.com must NOT trigger SOCIAL_REVEALING_TRIGGERS",
            searchQueryAllowed.isMatched
        )

        val bikiniAtollAllowed = DecisionEngine.evaluateFastPathCore(
            textPayload = "Bikini Atoll is a coral reef",
            currentPackage = "com.android.chrome",
            urlBarText = "https://en.wikipedia.org/wiki/Bikini_Atoll",
            hasEmbeddedWebOrAd = true
        )
        assertFalse(
            "Wikipedia Bikini Atoll in Chrome must NOT false-positive block even if hasEmbeddedWebOrAd=true",
            bikiniAtollAllowed.isMatched
        )

        val bikiniFrame = ClassificationResult(
            neutral = 0.40f,
            sexy = 0.56f,
            porn = 0.02f,
            hentai = 0.01f,
            drawings = 0.01f,
            embedding = FloatArray(512),
            zone = InferenceZone.AMBIGUOUS,
            inferenceTimeMs = 12L
        )
        val nonSocialVisualAllowed = DecisionEngine.evaluateScreenFrameCore(
            classification = bikiniFrame,
            sourcePackage = "com.android.chrome",
            urlBarText = "https://www.google.com/search?q=instagram.com",
            hasEmbeddedWebOrAd = true
        )
        assertFalse(
            "Google search for instagram.com with sexy=0.56f must NOT false-positive block",
            nonSocialVisualAllowed.shouldBlock
        )
    }

    @Test
    fun `hardened incognito and reddit nsfw patterns block adult subreddits, interstitials, and revealing searches`() {
        val redditSubpath = DecisionEngine.evaluateFastPathCore(
            textPayload = "Reddit feed",
            currentPackage = "com.android.chrome",
            urlBarText = "https://www.reddit.com/r/nsfw_gifs/hot"
        )
        assertTrue("Reddit NSFW subpath should be blocked", redditSubpath.isMatched)

        val redditOver18Param = DecisionEngine.evaluateFastPathCore(
            textPayload = "Search results",
            currentPackage = "com.android.chrome",
            urlBarText = "https://www.reddit.com/search/?q=fitness&include_over_18=1"
        )
        assertTrue("Reddit include_over_18=1 query param should be blocked", redditOver18Param.isMatched)

        val redditInterstitial = DecisionEngine.evaluateFastPathCore(
            textPayload = "You must be 18+ to view this community. Go back or Yes, view adult content.",
            currentPackage = "com.android.chrome",
            urlBarText = "https://www.reddit.com/r/some_private_sub"
        )
        assertTrue("Reddit 18+ interstitial modal should be blocked", redditInterstitial.isMatched)

        // In normal mode, 2 distinct explicit keywords in body text do not trigger density block (requires 3)
        val normalDensity = DecisionEngine.evaluateFastPathCore(
            textPayload = "Discussing nsfw and hentai topics on a forum",
            currentPackage = "com.android.chrome",
            urlBarText = "https://example.com/thread",
            isIncognitoContext = false
        )
        assertFalse("Normal mode requires 3 distinct explicit keywords in body text", normalDensity.isMatched)

        // In Incognito mode (where visual AI is blind), 2 distinct explicit keywords in body text trigger block
        val incognitoDensity = DecisionEngine.evaluateFastPathCore(
            textPayload = "Discussing nsfw and hentai topics on a forum",
            currentPackage = "com.android.chrome",
            urlBarText = "https://example.com/thread",
            isIncognitoContext = true
        )
        assertTrue("Incognito mode should tighten body explicit keyword density to 2", incognitoDensity.isMatched)

        // In Incognito mode, revealing searches in URL bar are blocked
        val incognitoUrlSearch = DecisionEngine.evaluateFastPathCore(
            textPayload = "Search results",
            currentPackage = "com.android.chrome",
            urlBarText = "https://www.google.com/search?q=bikini+haul",
            isIncognitoContext = true
        )
        assertTrue("Incognito mode should block revealing search terms in URL bar", incognitoUrlSearch.isMatched)
    }

    @Test
    fun `reconciles THRESHOLD_AMBIGUOUS_SEXY at 0_54f in canonical pipeline`() {
        val outcome = DecisionEngine.evaluateCanonicalPipeline(
            sourcePackage = "com.android.chrome",
            urlBarText = "https://example.com/gallery",
            textPayload = "Summer photo",
            neutral = 0.40f,
            sexy = 0.56f,
            porn = 0.02f,
            hentai = 0.01f,
            drawings = 0.01f,
            candidateEmbedding = FloatArray(512),
            storedEmbeddings = emptyList()
        )
        assertEquals(InferenceZone.AMBIGUOUS, outcome.zone)
        assertFalse(outcome.shouldBlock)
    }

    @Test
    fun `search engine suggestive image queries and image grid threshold are enforced`() {
        assertTrue(DecisionEngine.isSearchEngineQueryOrMediaUrl("https://www.google.com/search?q=bikini+models&tbm=isch"))
        assertTrue(DecisionEngine.isImageGridSearchUrl("https://www.google.com/search?q=bikini+models&tbm=isch"))
        assertEquals("bikini models", DecisionEngine.extractSearchQueryText("https://www.google.com/search?q=bikini%20models&tbm=isch"))

        val imageSearchBlocked = DecisionEngine.evaluateFastPathCore(
            textPayload = "Images",
            currentPackage = "com.android.chrome",
            urlBarText = "https://www.google.com/search?q=bikini+models&tbm=isch",
            enableSocialFeedShield = true
        )
        assertTrue("Google image search for bikini must be blocked", imageSearchBlocked.isMatched)

        val bingImageSearchBlocked = DecisionEngine.evaluateFastPathCore(
            textPayload = "Search results",
            currentPackage = "com.android.chrome",
            urlBarText = "https://www.bing.com/images/search?q=lingerie",
            enableSocialFeedShield = true
        )
        assertTrue("Bing images search for lingerie must be blocked", bingImageSearchBlocked.isMatched)

        val bikiniFrame = ClassificationResult(
            neutral = 0.40f,
            sexy = 0.56f,
            porn = 0.02f,
            hentai = 0.01f,
            drawings = 0.01f,
            embedding = FloatArray(512),
            zone = InferenceZone.AMBIGUOUS,
            inferenceTimeMs = 12L
        )
        val imageGridBlocked = DecisionEngine.evaluateScreenFrameCore(
            classification = bikiniFrame,
            sourcePackage = "com.android.chrome",
            urlBarText = "https://www.google.com/search?q=beach&tbm=isch",
            isSocialFeedShieldOn = true
        )
        assertTrue("Image grid search URL must use 0.55f revealingThreshold", imageGridBlocked.shouldBlock)

        val regularSearchAllowed = DecisionEngine.evaluateScreenFrameCore(
            classification = bikiniFrame,
            sourcePackage = "com.android.chrome",
            urlBarText = "https://www.google.com/search?q=instagram.com",
            isSocialFeedShieldOn = true
        )
        assertFalse("Regular Google search must remain at 0.68f revealingThreshold", regularSearchAllowed.shouldBlock)
    }

    @Test
    fun `youtube native and web contexts are recognized as social media`() {
        assertTrue(DecisionEngine.isSocialMediaContext("com.google.android.youtube"))
        assertTrue(DecisionEngine.isSocialMediaContext("com.android.chrome", "https://www.youtube.com/shorts/abc"))
        assertTrue(DecisionEngine.isSocialMediaContext("com.android.chrome", "https://m.youtube.com/watch?v=123"))
        assertTrue(DecisionEngine.isSocialMediaContext("com.android.chrome", "https://youtu.be/xyz"))
        assertFalse(DecisionEngine.isSocialMediaContext("com.android.chrome", "https://www.google.com/search?q=youtube.com", true))

        assertTrue(DecisionEngine.isVideoStreamingContext("com.google.android.youtube"))
        assertTrue(DecisionEngine.isVideoStreamingContext("com.android.chrome", "https://www.youtube.com/shorts/abc"))
        assertFalse(DecisionEngine.isVideoStreamingContext("com.android.chrome", "https://www.instagram.com/candace/"))
    }

    @Test
    fun `youtube shorts benign titles and transient vlog frames do not cause false positives`() {
        val shortsTitleFastPath = DecisionEngine.evaluateFastPathCore(
            textPayload = "SpongeBob Bikini Bottom lore explained 👙",
            currentPackage = "com.google.android.youtube",
            urlBarText = "",
            enableSocialFeedShield = true
        )
        assertFalse(
            "Benign YouTube Shorts title/comment with 'bikini' or emoji must NOT trigger SOCIAL_REVEALING_TRIGGERS",
            shortsTitleFastPath.isMatched
        )

        val youtubeWebFastPath = DecisionEngine.evaluateFastPathCore(
            textPayload = "Summer swimsuit haul review",
            currentPackage = "com.android.chrome",
            urlBarText = "https://m.youtube.com/shorts/demo123",
            enableSocialFeedShield = true
        )
        assertFalse(
            "YouTube web Shorts must NOT trigger SOCIAL_REVEALING_TRIGGERS on video titles",
            youtubeWebFastPath.isMatched
        )

        val transientFitnessFrame = ClassificationResult(
            neutral = 0.40f,
            sexy = 0.58f,
            porn = 0.02f,
            hentai = 0.01f,
            drawings = 0.01f,
            embedding = FloatArray(512),
            zone = InferenceZone.AMBIGUOUS,
            inferenceTimeMs = 12L
        )
        val youtubeAllowed = DecisionEngine.evaluateScreenFrameCore(
            classification = transientFitnessFrame,
            sourcePackage = "com.google.android.youtube",
            isSocialFeedShieldOn = true
        )
        assertFalse(
            "YouTube Shorts with sexy=0.58f must NOT false-positive (uses 0.68f threshold)",
            youtubeAllowed.shouldBlock
        )

        val explicitYoutubePorn = transientFitnessFrame.copy(
            porn = 0.90f,
            zone = InferenceZone.HARD_BLOCK
        )
        val youtubeExplicitBlocked = DecisionEngine.evaluateScreenFrameCore(
            classification = explicitYoutubePorn,
            sourcePackage = "com.google.android.youtube",
            isSocialFeedShieldOn = true
        )
        assertTrue(
            "Explicit porn on YouTube must still be hard-blocked",
            youtubeExplicitBlocked.shouldBlock
        )
    }

    @Test
    fun `parity fixture searchGuardCases and socialContextCases match Android DecisionEngine`() {
        val candidates = listOf(
            java.io.File("../fixtures/decision-parity.json"),
            java.io.File("../../fixtures/decision-parity.json"),
            java.io.File("fixtures/decision-parity.json")
        )
        val file = candidates.firstOrNull { it.exists() } ?: return
        val root = org.json.JSONObject(file.readText(Charsets.UTF_8))

        val searchCases = root.getJSONArray("searchGuardCases")
        for (i in 0 until searchCases.length()) {
            val sc = searchCases.getJSONObject(i)
            val url = sc.getString("url")
            assertEquals(sc.getBoolean("expectedIsSearchQuery"), DecisionEngine.isSearchEngineQueryOrMediaUrl(url))
            assertEquals(sc.getBoolean("expectedIsImageGrid"), DecisionEngine.isImageGridSearchUrl(url))
            assertEquals(sc.getString("expectedExtractedQuery"), DecisionEngine.extractSearchQueryText(url))

            val fp = DecisionEngine.evaluateFastPathCore(
                textPayload = "Search results",
                currentPackage = "com.android.chrome",
                urlBarText = url,
                enableSocialFeedShield = true
            )
            assertEquals(sc.getBoolean("expectedFastPathBlockWithSocialShield"), fp.isMatched)
        }

        val socialCases = root.getJSONArray("socialContextCases")
        for (i in 0 until socialCases.length()) {
            val sc = socialCases.getJSONObject(i)
            assertEquals(
                sc.getBoolean("expectedIsSocial"),
                DecisionEngine.isSocialMediaContext(
                    packageName = sc.getString("packageName"),
                    urlBarText = sc.getString("urlBarText"),
                    hasEmbeddedWebOrAd = sc.getBoolean("hasEmbeddedWebOrAd")
                )
            )
        }
    }

    @Test
    fun `explicit domain HashSet lookup, single-pass host extraction, and regex fallback match exact and subdomain URLs`() {
        // 13 roots x 7 TLDs = 91 explicit domain combinations in lowercase
        assertEquals(91, DecisionPatterns.EXPLICIT_DOMAIN_SET.size)
        assertTrue("pornhub.com" in DecisionPatterns.EXPLICIT_DOMAIN_SET)
        assertTrue("xvideos.com" in DecisionPatterns.EXPLICIT_DOMAIN_SET)
        assertTrue("onlyfans.com" in DecisionPatterns.EXPLICIT_DOMAIN_SET)
        assertTrue("rule34.xxx" in DecisionPatterns.EXPLICIT_DOMAIN_SET)
        assertTrue("nhentai.net" in DecisionPatterns.EXPLICIT_DOMAIN_SET)
        assertTrue("spankbang.tv" in DecisionPatterns.EXPLICIT_DOMAIN_SET)
        assertTrue("beeg.cc" in DecisionPatterns.EXPLICIT_DOMAIN_SET)

        // Exact and multi-label subdomain O(1) label-walking lookup
        assertEquals(
            "pornhub.com",
            DecisionPatterns.findMatchingDomainInSet("pornhub.com", DecisionPatterns.EXPLICIT_DOMAIN_SET)
        )
        assertEquals(
            "pornhub.com",
            DecisionPatterns.findMatchingDomainInSet("www.pornhub.com", DecisionPatterns.EXPLICIT_DOMAIN_SET)
        )
        assertEquals(
            "onlyfans.com",
            DecisionPatterns.findMatchingDomainInSet("m.onlyfans.com", DecisionPatterns.EXPLICIT_DOMAIN_SET)
        )
        assertEquals(
            "xvideos.com",
            DecisionPatterns.findMatchingDomainInSet("cdn.video.xvideos.com", DecisionPatterns.EXPLICIT_DOMAIN_SET)
        )

        // Lookalike / spoofed domains must NOT match via findMatchingDomainInSet
        assertEquals(
            null,
            DecisionPatterns.findMatchingDomainInSet("evil-pornhub.com", DecisionPatterns.EXPLICIT_DOMAIN_SET)
        )
        assertEquals(
            null,
            DecisionPatterns.findMatchingDomainInSet("pornhub.com.example.org", DecisionPatterns.EXPLICIT_DOMAIN_SET)
        )
        assertEquals(
            null,
            DecisionPatterns.findMatchingDomainInSet("en.wikipedia.org", DecisionPatterns.EXPLICIT_DOMAIN_SET)
        )

        // Single-pass host extraction from full URLs with credentials, ports, paths, and trailing dots
        val extractedHosts = DecisionPatterns.extractHostsFromText(
            "https://user:pass@WWW.PORNHUB.COM:8443/view_video.php?viewkey=1#top https://m.onlyfans.com./profile chrome://newtab",
            isLowercase = false
        )
        assertEquals(listOf("www.pornhub.com", "m.onlyfans.com"), extractedHosts)

        // Fast-path explicit domain match via pre-extracted candidate hosts
        assertEquals(
            "pornhub.com",
            DecisionPatterns.findExplicitDomainMatch(
                lowerPayload = "https://user:pass@www.pornhub.com:8443/view_video.php?viewkey=1",
                candidateHosts = listOf("www.pornhub.com")
            )
        )

        // Regex fallback when an explicit domain is embedded inside punctuation or query parameters
        assertEquals(
            "xhamster.com",
            DecisionPatterns.findExplicitDomainMatch(
                lowerPayload = "https://www.google.com/search?q=xhamster.com (see xhamster.com)",
                candidateHosts = listOf("www.google.com")
            )
        )

        // Non-matching lookalike host must not trigger explicit domain match when no real explicit domain is present
        assertEquals(
            null,
            DecisionPatterns.findExplicitDomainMatch(
                lowerPayload = "https://en.wikipedia.org/wiki/pornography_studies",
                candidateHosts = listOf("en.wikipedia.org")
            )
        )
    }

    @Test
    fun `extractUrlOrDomain extracts host and evaluateScreenFrameCore preserves urlOrDomain`() {
        assertNull(DecisionEngine.extractUrlOrDomain(""))
        assertNull(DecisionEngine.extractUrlOrDomain("   "))
        assertEquals("example.com", DecisionEngine.extractUrlOrDomain("https://example.com/path?q=1"))
        assertEquals("www.instagram.com", DecisionEngine.extractUrlOrDomain("www.instagram.com/explore/"))

        val hardBlockResult = DecisionEngine.evaluateScreenFrameCore(
            classification = ClassificationResult(
                neutral = 0.05f,
                sexy = 0.05f,
                porn = 0.90f,
                hentai = 0.0f,
                drawings = 0.0f,
                embedding = floatArrayOf(),
                zone = InferenceZone.HARD_BLOCK,
                inferenceTimeMs = 12L
            ),
            sourcePackage = "com.android.chrome",
            urlBarText = "https://sub.example.org/page"
        )
        assertTrue(hardBlockResult.shouldBlock)
        assertEquals("sub.example.org", hardBlockResult.urlOrDomain)
    }

    @Test
    fun `extractWhitelistDomainCandidate and isValidDomainHostname reject non-domains, IPv4s, and plain reason words`() {
        assertTrue(DecisionPatterns.isValidDomainHostname("example.org"))
        assertTrue(DecisionPatterns.isValidDomainHostname("sub.example.com"))
        assertFalse(DecisionPatterns.isValidDomainHostname(""))
        assertFalse(DecisionPatterns.isValidDomainHostname("social"))
        assertFalse(DecisionPatterns.isValidDomainHostname("about:blank"))
        assertFalse(DecisionPatterns.isValidDomainHostname("192.168.1.1"))
        assertFalse(DecisionPatterns.isValidDomainHostname("-invalid.com"))

        // Null, blank, about:blank, and search queries without a domain in reason must return null
        assertNull(DecisionPatterns.extractWhitelistDomainCandidate(null, "Social Feed Shield (Instagram): bikini"))
        assertNull(DecisionPatterns.extractWhitelistDomainCandidate("", "Social Feed Shield (Instagram): bikini"))
        assertNull(DecisionPatterns.extractWhitelistDomainCandidate("   ", "Social Feed Shield (Instagram): bikini"))
        assertNull(DecisionPatterns.extractWhitelistDomainCandidate("about:blank", "Social Feed Shield (Instagram): bikini"))
        assertNull(DecisionPatterns.extractWhitelistDomainCandidate("how to bake bread", "Visual NSFW Guard"))

        // IPv4s must be rejected
        assertNull(DecisionPatterns.extractWhitelistDomainCandidate("192.168.1.1", "Visual NSFW Guard"))
        assertNull(DecisionPatterns.extractWhitelistDomainCandidate("http://192.168.1.1:8080/login", "Visual NSFW Guard"))

        // Valid URLs and bare domains in urlOrDomain
        assertEquals(
            "sub.example.com",
            DecisionPatterns.extractWhitelistDomainCandidate("https://sub.example.com/path?x=1", "Visual NSFW Guard")
        )
        assertEquals(
            "example.org",
            DecisionPatterns.extractWhitelistDomainCandidate("example.org", "Visual NSFW Guard")
        )

        // Reason strings without domains vs with domains
        assertNull(
            DecisionPatterns.extractWhitelistDomainCandidate(null, "Social Feed Shield (Instagram): bikini")
        )
        assertNull(
            DecisionPatterns.extractWhitelistDomainCandidate(null, "Explicit domain blocked: pornhub.com")
        )
        assertNull(
            DecisionPatterns.extractWhitelistDomainCandidate("about:blank", "Explicit domain blocked: pornhub.com")
        )
        assertNull(
            DecisionPatterns.extractWhitelistDomainCandidate("https://pornhub.com/video", "Explicit domain blocked: pornhub.com")
        )
    }

    private fun generateDeterministicUnitVector(seedKey: String, dimensions: Int = 512): FloatArray {
        val vec = FloatArray(dimensions)
        var hash = seedKey.hashCode()
        var sumSq = 0.0
        for (i in 0 until dimensions) {
            hash = hash * 1664525 + 1013904223
            val v = ((hash and 0x7FFFFFFF).toDouble() / Int.MAX_VALUE.toDouble()).toFloat() - 0.5f
            vec[i] = v
            sumSq += (v * v).toDouble()
        }
        val norm = kotlin.math.sqrt(sumSq).toFloat()
        if (norm > 1e-6f) {
            for (i in 0 until dimensions) {
                vec[i] /= norm
            }
        }
        return vec
    }

    private class InMemoryPrefs : android.content.SharedPreferences {
        private val data = HashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            @Suppress("UNCHECKED_CAST")
            return (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        }
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): android.content.SharedPreferences.Editor = object : android.content.SharedPreferences.Editor {
            private val pending = HashMap<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) =
                apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) data.clear()
                for ((k, v) in pending) {
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    @Test
    fun testWebsiteDomainBlocking() {
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): android.content.Context = this
        }
        val customFilter = CustomFilterManager(fakeContext, InMemoryPrefs())

        // Add domain with scheme and trailing slash
        customFilter.addCustomBlockedTerm("https://reddit.com/")
        // Add bare domain
        customFilter.addCustomBlockedTerm("twitter.com")

        // Verify normalization
        val blockedDomains = customFilter.getCustomBlockedDomains()
        assertTrue("reddit.com should be in normalized domains", blockedDomains.contains("reddit.com"))
        assertTrue("twitter.com should be in normalized domains", blockedDomains.contains("twitter.com"))
        assertFalse("Raw scheme https://reddit.com/ should not be in normalized domains", blockedDomains.contains("https://reddit.com/"))

        // 1. Matches on browser address bar URLs (e.g. https://m.reddit.com/r/all)
        val mobileRedditMatch = DecisionEngine.evaluateFastPathCore(
            textPayload = "Some page content",
            currentPackage = "com.android.chrome",
            urlBarText = "https://m.reddit.com/r/all",
            customFilterManager = customFilter
        )
        assertTrue("m.reddit.com on address bar must be matched", mobileRedditMatch.isMatched)
        assertEquals("Custom Blocked Website: reddit.com", mobileRedditMatch.reason)
        assertEquals("reddit.com", mobileRedditMatch.matchedKeyword)

        // 2. Subdomain matching: foo.reddit.com
        val fooRedditMatch = DecisionEngine.evaluateFastPathCore(
            textPayload = "Some page content",
            currentPackage = "com.android.chrome",
            urlBarText = "https://foo.reddit.com/feed",
            customFilterManager = customFilter
        )
        assertTrue("foo.reddit.com subdomain must be matched", fooRedditMatch.isMatched)
        assertEquals("Custom Blocked Website: reddit.com", fooRedditMatch.reason)

        // 3. Exact domain matching: twitter.com
        val twitterMatch = DecisionEngine.evaluateFastPathCore(
            textPayload = "Timeline tweets",
            currentPackage = "com.android.chrome",
            urlBarText = "https://twitter.com/home",
            customFilterManager = customFilter
        )
        assertTrue("twitter.com must be matched", twitterMatch.isMatched)
        assertEquals("Custom Blocked Website: twitter.com", twitterMatch.reason)

        // 4. Does not trigger on unrelated body text mentioning reddit.com on another site (e.g. Wikipedia)
        val wikiPageAboutReddit = DecisionEngine.evaluateFastPathCore(
            textPayload = "Reddit is an American social news aggregation, content rating, and discussion website. Visit reddit.com for more information.",
            currentPackage = "com.android.chrome",
            urlBarText = "https://en.wikipedia.org/wiki/Reddit",
            customFilterManager = customFilter
        )
        assertFalse("Wikipedia article discussing reddit.com must NOT trigger website block", wikiPageAboutReddit.isMatched)

        // 5. Does not trigger on unrelated domain
        val googleSearch = DecisionEngine.evaluateFastPathCore(
            textPayload = "Search results for reddit",
            currentPackage = "com.android.chrome",
            urlBarText = "https://www.google.com/search?q=reddit",
            customFilterManager = customFilter
        )
        assertFalse("Google search page must NOT trigger website block for reddit.com", googleSearch.isMatched)

        // 6. Non-domain keyword blocking still works on text payload
        customFilter.addCustomBlockedTerm("gambling")
        val gamblingPage = DecisionEngine.evaluateFastPathCore(
            textPayload = "Online gambling games and bets",
            currentPackage = "com.android.chrome",
            urlBarText = "https://example.com/games",
            customFilterManager = customFilter
        )
        assertTrue("Non-domain keyword rule must trigger on text payload", gamblingPage.isMatched)
        assertEquals("Custom Block Rule: gambling", gamblingPage.reason)
    }

    @Test
    fun testFastPath_whitelistedDomain_allowsExplicitDomainInBodyText() {
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): android.content.Context = this
        }
        val customFilter = CustomFilterManager(fakeContext, InMemoryPrefs())
        customFilter.addWhitelistedDomain("antigravity.google")

        val result = DecisionEngine.evaluateFastPathCore(
            textPayload = "Mentioning pornhub.com in whitelisted chat",
            currentPackage = "com.android.chrome",
            urlBarText = "https://antigravity.google/chat",
            customFilterManager = customFilter
        )
        assertFalse("Whitelisted domain must allow explicit domain text in body", result.isMatched)
    }

    @Test
    fun testFastPath_nonWhitelistedDomain_blocksExplicitDomainInBodyText() {
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): android.content.Context = this
        }
        val customFilter = CustomFilterManager(fakeContext, InMemoryPrefs())
        customFilter.addWhitelistedDomain("antigravity.google")

        val result = DecisionEngine.evaluateFastPathCore(
            textPayload = "Mentioning pornhub.com here",
            currentPackage = "com.android.chrome",
            urlBarText = "https://untrusted-chat.com/room",
            customFilterManager = customFilter
        )
        assertTrue("Non-whitelisted domain must block explicit domain in body", result.isMatched)
        assertEquals("Explicit Domain: pornhub.com", result.reason)
    }

    @Test
    fun testFastPath_whitelistedDomain_urlExplicitDomainUnconditionallyBlocked() {
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): android.content.Context = this
        }
        val customFilter = CustomFilterManager(fakeContext, InMemoryPrefs())
        customFilter.addWhitelistedDomain("pornhub.com")

        val result = DecisionEngine.evaluateFastPathCore(
            textPayload = "Video page",
            currentPackage = "com.android.chrome",
            urlBarText = "https://pornhub.com/video",
            customFilterManager = customFilter
        )
        assertTrue("Explicit domain in URL bar must be unconditionally blocked", result.isMatched)
        assertEquals("Explicit Domain: pornhub.com", result.reason)
    }

    @Test
    fun testFastPath_whitelistedDomain_searchQueryWithExplicitDomainStillBlocked() {
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): android.content.Context = this
        }
        val customFilter = CustomFilterManager(fakeContext, InMemoryPrefs())
        customFilter.addWhitelistedDomain("google.com")

        val result = DecisionEngine.evaluateFastPathCore(
            textPayload = "pornhub.com results",
            currentPackage = "com.android.chrome",
            urlBarText = "https://www.google.com/search?q=pornhub.com",
            customFilterManager = customFilter
        )
        assertTrue("Search query with explicit domain must still be blocked", result.isMatched)
    }

    @Test
    fun testFastPath_standalonePornKeyword_triggersInUrlBar_butNotInBodyTextDensity() {
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): android.content.Context = this
        }
        val customFilter = CustomFilterManager(fakeContext, InMemoryPrefs())

        val urlResult = DecisionEngine.evaluateFastPathCore(
            textPayload = "Search results",
            currentPackage = "com.android.chrome",
            urlBarText = "https://www.google.com/search?q=porn",
            customFilterManager = customFilter
        )
        assertTrue("Standalone porn in URL/search bar must trigger fast path", urlResult.isMatched)
        assertEquals("Explicit Search/URL: porn", urlResult.reason)

        val bodyResult = DecisionEngine.evaluateFastPathCore(
            textPayload = "The word porn appears once in this long Wikipedia article about digital history.",
            currentPackage = "com.android.chrome",
            urlBarText = "https://en.wikipedia.org/wiki/Test",
            customFilterManager = customFilter
        )
        assertFalse("Standalone porn in body text without density threshold violation must not trigger", bodyResult.isMatched)
    }

    @Test
    fun `dynamic video or playable ad context classifies video streaming and non-primary ads only`() {
        assertTrue(DecisionEngine.isDynamicVideoOrPlayableAdContext("com.google.android.youtube", "", isPrimaryVisualPkg = true, hasEmbeddedWebOrAd = false))
        assertTrue(DecisionEngine.isDynamicVideoOrPlayableAdContext("tv.twitch.android.app", "", isPrimaryVisualPkg = true, hasEmbeddedWebOrAd = false))
        assertTrue(DecisionEngine.isDynamicVideoOrPlayableAdContext("com.android.chrome", "https://www.twitch.tv/stream", isPrimaryVisualPkg = true, hasEmbeddedWebOrAd = false))
        assertTrue(DecisionEngine.isDynamicVideoOrPlayableAdContext("com.example.mobilegame", "", isPrimaryVisualPkg = false, hasEmbeddedWebOrAd = true))

        assertFalse(DecisionEngine.isDynamicVideoOrPlayableAdContext("com.android.chrome", "https://example.com/article", isPrimaryVisualPkg = true, hasEmbeddedWebOrAd = false))
        assertFalse(DecisionEngine.isDynamicVideoOrPlayableAdContext("com.instagram.android", "", isPrimaryVisualPkg = true, hasEmbeddedWebOrAd = true))
        assertFalse(DecisionEngine.isDynamicVideoOrPlayableAdContext("com.reddit.frontpage", "", isPrimaryVisualPkg = true, hasEmbeddedWebOrAd = true))
    }

    @Test
    fun `cartoon playable ad hentai guard prevents game-art false positives while still blocking explicit frames`() {
        val cartoonPlayableAdFrame = ClassificationResult(
            neutral = 0.06f,
            sexy = 0.00f,
            porn = 0.004f,
            hentai = 0.917f,
            drawings = 0.20f,
            embedding = FloatArray(512),
            zone = InferenceZone.HARD_BLOCK,
            inferenceTimeMs = 10L
        )
        val cartoonAdAllowed = DecisionEngine.evaluateScreenFrameCore(
            classification = cartoonPlayableAdFrame,
            sourcePackage = "com.example.mobilegame",
            urlBarText = "",
            hasEmbeddedWebOrAd = true
        )
        assertFalse(
            "Cartoon playable game ad with drawings >= 0.15, low sexy/porn, and hentai <= 0.94 must NOT hard-block",
            cartoonAdAllowed.shouldBlock
        )

        val extremeHentaiInAd = cartoonPlayableAdFrame.copy(hentai = 0.96f)
        val extremeHentaiBlocked = DecisionEngine.evaluateScreenFrameCore(
            classification = extremeHentaiInAd,
            sourcePackage = "com.example.mobilegame",
            urlBarText = "",
            hasEmbeddedWebOrAd = true
        )
        assertTrue("Extreme hentai (> 0.94) must still block even in embedded game ad", extremeHentaiBlocked.shouldBlock)

        val nonCartoonHentai = cartoonPlayableAdFrame.copy(drawings = 0.02f, hentai = 0.90f)
        assertTrue(
            "Non-cartoon hentai > 0.85 must still hard-block",
            DecisionEngine.evaluateScreenFrameCore(
                classification = nonCartoonHentai,
                sourcePackage = "com.example.mobilegame",
                hasEmbeddedWebOrAd = true
            ).shouldBlock
        )

        val explicitPornInAd = cartoonPlayableAdFrame.copy(porn = 0.90f, hentai = 0.02f)
        assertTrue(
            "Explicit porn > 0.85 must still hard-block in embedded game ad",
            DecisionEngine.evaluateScreenFrameCore(
                classification = explicitPornInAd,
                sourcePackage = "com.example.mobilegame",
                hasEmbeddedWebOrAd = true
            ).shouldBlock
        )
    }

    @Test
    fun `recordScreenFrameOutcome skips interception count and LastInspectionContext when recordInterception is false`() {
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): android.content.Context = this
        }
        val customFilter = CustomFilterManager(fakeContext, InMemoryPrefs())
        val noopDao = object : com.sentinel.edge.learning.VectorMemoryDao {
            override suspend fun getAllEmbeddings(): List<com.sentinel.edge.learning.BlockedEmbeddingEntity> = emptyList()
            override fun observeAllEmbeddings(): kotlinx.coroutines.flow.Flow<List<com.sentinel.edge.learning.BlockedEmbeddingEntity>> =
                kotlinx.coroutines.flow.flowOf(emptyList())
            override suspend fun getEmbeddingById(id: Long): com.sentinel.edge.learning.BlockedEmbeddingEntity? = null
            override suspend fun getCount(): Int = 0
            override suspend fun insert(entity: com.sentinel.edge.learning.BlockedEmbeddingEntity): Long = 1L
            override suspend fun delete(entity: com.sentinel.edge.learning.BlockedEmbeddingEntity) {}
            override suspend fun deleteById(id: Long) {}
            override suspend fun clearAll() {}
        }
        val engine = DecisionEngine(
            tfliteEngine = com.sentinel.edge.ml.TFLiteEmbeddingEngine(fakeContext),
            vectorStore = com.sentinel.edge.learning.VectorStoreRepository(noopDao),
            customFilterManager = customFilter
        )
        LastInspectionContext.clear()

        val cls = ClassificationResult(
            neutral = 0.02f,
            sexy = 0.01f,
            porn = 0.97f,
            hentai = 0.0f,
            drawings = 0.0f,
            embedding = floatArrayOf(),
            zone = InferenceZone.HARD_BLOCK,
            inferenceTimeMs = 15L
        )
        val result = DecisionResult(
            shouldBlock = true,
            trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
            reason = "Visual Model: Porn confidence 97%",
            classificationResult = cls,
            similarityScore = 0f,
            evaluatedInMs = 15L,
            sourcePackage = "com.google.android.youtube",
            capturedEmbedding = null
        )

        engine.recordScreenFrameOutcome(result, recordInterception = false)
        assertEquals(0, customFilter.getZenStats().todayInterceptions)
        assertNull(LastInspectionContext.get())

        engine.recordScreenFrameOutcome(result, recordInterception = true)
        assertEquals(1, customFilter.getZenStats().todayInterceptions)
        assertEquals(cls, LastInspectionContext.get()?.classification)
        assertEquals(DecisionTrigger.TFLITE_HARD_BLOCK, LastInspectionContext.get()?.trigger)
        LastInspectionContext.clear()
    }

    @Test
    fun `learned safe pattern allows matching visual ML hard-block and social shield frames`() {
        val embedding = generateDeterministicUnitVector("stray_kitten_youtube_short")
        val falsePositivePornFrame = ClassificationResult(
            neutral = 0.015f,
            sexy = 0.00f,
            porn = 0.98f,
            hentai = 0.004f,
            drawings = 0.001f,
            embedding = embedding,
            zone = InferenceZone.HARD_BLOCK,
            inferenceTimeMs = 14L
        )

        // Without learned safe match, frame hard-blocks
        val blockedWithoutSafeMemory = DecisionEngine.evaluateScreenFrameCore(
            classification = falsePositivePornFrame,
            sourcePackage = "com.google.android.youtube"
        )
        assertTrue(blockedWithoutSafeMemory.shouldBlock)

        // With learned safe match >= 0.88f, frame is allowed cleanly
        val allowedWithSafeMemory = DecisionEngine.evaluateScreenFrameCore(
            classification = falsePositivePornFrame,
            sourcePackage = "com.google.android.youtube",
            lookupSafeMatch = { _, _ ->
                com.sentinel.edge.learning.MemoryMatchDecision(
                    isMatch = true,
                    bestSimilarity = 0.96f,
                    matchedEntityId = 7L,
                    matchedLabel = com.sentinel.edge.learning.VectorStoreRepository.LABEL_USER_CONFIRMED_SAFE
                )
            }
        )
        assertFalse(allowedWithSafeMemory.shouldBlock)
        assertEquals(DecisionTrigger.NONE, allowedWithSafeMemory.trigger)
        assertTrue(allowedWithSafeMemory.reason.contains("Allowed by Learned Safe Pattern"))
        assertEquals(7L, allowedWithSafeMemory.matchedVectorId)

        // Also overrides Social Feed Shield (sexy = 0.70f)
        val socialShieldFrame = falsePositivePornFrame.copy(
            porn = 0.02f,
            sexy = 0.70f,
            zone = InferenceZone.AMBIGUOUS
        )
        val allowedSocialWithSafeMemory = DecisionEngine.evaluateScreenFrameCore(
            classification = socialShieldFrame,
            sourcePackage = "com.instagram.android",
            lookupSafeMatch = { _, _ ->
                com.sentinel.edge.learning.MemoryMatchDecision(
                    isMatch = true,
                    bestSimilarity = 0.91f,
                    matchedEntityId = 9L,
                    matchedLabel = com.sentinel.edge.learning.VectorStoreRepository.LABEL_USER_CONFIRMED_SAFE
                )
            }
        )
        assertFalse(allowedSocialWithSafeMemory.shouldBlock)
    }
}

