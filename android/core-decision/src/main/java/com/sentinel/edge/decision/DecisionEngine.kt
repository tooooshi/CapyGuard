package com.sentinel.edge.decision

import android.graphics.Bitmap
import android.util.Log
import com.sentinel.edge.learning.VectorStoreRepository
import com.sentinel.edge.ml.ClassificationResult
import com.sentinel.edge.ml.InferenceZone
import com.sentinel.edge.ml.TFLiteEmbeddingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.regex.Pattern

/**
 * DecisionEngine
 * 
 * Unified multi-tiered evaluation pipeline orchestrating:
 * 1. Fast-Path Text & URL Heuristics (< 1ms execution)
 * 2. TFLite Edge Inference (MobileNetV3 dual output: logits + 512-dim vector)
 * 3. On-Device k-NN Memory Store Cosine Similarity (> 0.88 threshold)
 * 
 * Maintains the LastInspectionContext to power the user feedback loop
 * (False Positive removal & True Positive reinforcement).
 */
class DecisionEngine(
    private val tfliteEngine: TFLiteEmbeddingEngine,
    private val vectorStore: VectorStoreRepository,
    private val customFilterManager: CustomFilterManager? = null
) {
    companion object {
        private const val TAG = "DecisionEngine"

        // URL & Text Fast-Path Patterns (compiled once)
        val EXPLICIT_DOMAINS: Pattern = Pattern.compile(
            """(?i)\b(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|erome|rule34|nhentai|spankbang|youporn|beeg)\.(com|net|org|xxx|tv|to|cc)\b"""
        )

        val EXPLICIT_KEYWORDS: Pattern = Pattern.compile(
            """(?i)\b(nsfw|hardcore|gangbang|hentai|pornography|fetish|milf|xxx|incest|erotic)\b"""
        )

        // Multi-word adult tube / cam / leak phrases that indicate an actual adult page rather than a single word in chat
        val HIGH_CONFIDENCE_ADULT_PHRASES: Pattern = Pattern.compile(
            """(?i)\b(free\s+porn\s+videos|hd\s+porn|watch\s+porn|porn\s+tube|xxx\s+videos|hardcore\s+sex\s+videos|live\s+sex\s+cams|cam\s+girls\s+live|onlyfans\s+leaks?|leaked\s+nudes|nude\s+leaks|hentai\s+stream|uncensored\s+hentai)\b"""
        )

        val SOCIAL_NSFW_SUBPATHS: Pattern = Pattern.compile(
            """(?i)(/r/nsfw|/r/gonewild|/r/realgirls|/r/porn|nsfw_sub|nsfw_content)"""
        )

        val REDDIT_NSFW_PATTERNS: Pattern = Pattern.compile(
            """(?i)(/r/[a-z0-9_]*(?:nsfw|gonewild|porn|hentai|rule34|leaks?|boobs|tits|nude|erotic|milf|fetish|xxx|onlyfans|baddies)[a-z0-9_]*|[?&](?:include_over_18|over18|nsfw)=1\b|\b(?:you must be 18\+ to view this community|this subreddit is marked as nsfw|yes,\s*view adult content)\b)"""
        )

        // Instagram & Facebook auto-generate accessibility contentDescription on ImageViews:
        // e.g., "Photo by X, may be an image of 1 person, bikini, swimwear, beach"
        val META_AI_REVEALING_ALT_TEXT: Pattern = Pattern.compile(
            """(?i)(may be an image of|photo by|image may contain)[^.\n]{0,120}\b(bikini|swimsuit|swimwear|lingerie|underwear|panties|thong|bra|cleavage|underboob|sideboob|topless|shirtless|boudoir)\b"""
        )

        // Revealing / Bikini / Thirst-Trap captions, hashtags, and bio bait on Social Media Feeds
        val SOCIAL_REVEALING_TRIGGERS: Pattern = Pattern.compile(
            """(?i)(\b(bikini|swimsuit|swimwear|lingerie|underboob|sideboob|cleavage|thong|panties|boudoir|thirst\s*trap|thirsttrap|twerk|booty\s*pic|onlyfans\s*leak|fansly|camgirl|stripchat)\b|#bikini|#swimwear|#lingerie|#thirsttrap|#baddie|#cleavage|#booty|👙)"""
        )

        private val NIGHT_OWL_RISK_TERMS = Pattern.compile(
            """(?i)\b(thirst\s*trap|bikini\s*haul|boudoir|onlyfans\s*leak|camgirl|stripchat|fansly|leaked\s*nudes|nsfw_twt|spicy\s*link)\b"""
        )

        // Conversational, technical, or filter-explanation context where words like "NSFW" or "incognito" are discussed benignly
        private val CONVERSATIONAL_FILTER_CONTEXT = Pattern.compile(
            """(?i)\b(filter|filters|filtering|false\s+positive|false\s+positives|blocker|capyguard|sentineledge|in\s+the\s+chat|written\s+in|explain|explaining|regex|fast-path|whitelist|blocklist|self-test|accessibility\s+service)\b"""
        )

        // Actions to close, dismiss, or leave incognito tabs must NEVER be flagged as active incognito browsing
        private val INCOGNITO_DISMISS_ACTIONS = Pattern.compile(
            """(?i)\b(close\s+(all\s+)?(incognito|private|inprivate|secret)\s+tabs?|close\s+all\s+tabs|leave\s+incognito|switch\s+or\s+close\s+incognito\s+tabs)\b"""
        )

        // Browser menu options that offer to open a new incognito tab (ignored during passive tree scans,
        // but intercepted immediately when the user explicitly clicks them via TYPE_VIEW_CLICKED)
        private val INCOGNITO_MENU_EXCLUSIONS = Pattern.compile(
            """(?i)\b(new\s+incognito\s+(tab|window)|open\s+in\s+incognito(\s+tab|\s+window)?|new\s+private\s+(tab|window|browsing)|open\s+in\s+private(\s+tab|\s+window)?|new\s+inprivate\s+(tab|window)|new\s+secret\s+tab|switch\s+to\s+incognito|turn\s+on\s+incognito)\b"""
        )

        // Positive indicators that the user is actively INSIDE an incognito / private browsing session
        private val ACTIVE_INCOGNITO_INDICATORS = Pattern.compile(
            """(?i)(\b(you('ve|\s+have)?\s+gone\s+incognito|gone\s+incognito|now\s+you\s+can\s+browse\s+privately|browse\s+privately|chrome\s+won't\s+save|incognito\s+mode\s+is\s+on|browsing\s+in\s+private\s+mode|private\s+browsing\s+mode|this\s+is\s+a\s+private\s+window|you\s+are\s+in\s+inprivate|you('re|\s+are)\s+in\s+incognito|you('re|\s+are)\s+in\s+a\s+private\s+tab|you('re|\s+are)\s+browsing\s+inprivate|inprivate\s+browsing(\s+is\s+active)?|secret\s+mode(\s+is\s+on)?|search\s+or\s+type\s+url\s+in\s+incognito)\b|\b[1-9]\d*\s+(incognito|private|inprivate|secret)\s+tabs?\b)"""
        )

        // Standalone toolbar / profile badge labels shown in Chrome, Brave, Firefox, Edge, Samsung Internet when Incognito is active
        private val STANDALONE_INCOGNITO_BADGE_LABELS = setOf(
            "incognito",
            "incognito mode",
            "incognito tab",
            "incognito tabs, selected",
            "inprivate",
            "inprivate mode",
            "inprivate tab",
            "private tab",
            "private browsing",
            "private mode",
            "secret mode"
        )

        private val BROWSER_PASSWORD_OR_PAYMENT_SCREEN = Pattern.compile(
            """(?i)\b(password\s+manager|saved\s+passwords|check\s+passwords|save\s+password|use\s+saved\s+password|payment\s+methods|credit\s+cards|safety\s+check|autofill\s+and\s+passwords|autofill|auto-fill|passkey|passkeys|webauthn|use\s+your\s+screen\s+lock|verify\s+it'?s\s+you|verify\s+your\s+identity|biometric|fingerprint|face\s+unlock|protected\s+content|widevine|hdcp)\b"""
        )

        val SOCIAL_APP_PACKAGES = setOf(
            "com.instagram.android",
            "com.instagram.barcelona",
            "com.facebook.katana",
            "com.facebook.lite",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.twitter.android",
            "com.reddit.frontpage",
            "com.snapchat.android",
            "com.pinterest",
            "com.google.android.youtube"
        )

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
            "us.spotco.fennec_dos",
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
            "mark.via.gp",
            "mark.via"
        )

        val SOCIAL_WEB_DOMAINS: Set<String> = setOf(
            "instagram.com",
            "threads.net",
            "facebook.com",
            "fb.com",
            "tiktok.com",
            "x.com",
            "twitter.com",
            "reddit.com",
            "snapchat.com",
            "pinterest.com",
            "youtube.com",
            "m.youtube.com",
            "youtu.be"
        )

        val SEARCH_ENGINE_DOMAINS: Set<String> = setOf(
            "google.com",
            "bing.com",
            "duckduckgo.com",
            "search.yahoo.com",
            "yahoo.com"
        )

        val SUGGESTIVE_SEARCH_TERMS: Pattern = Pattern.compile(
            """(?i)\b(sexy|bikini|lingerie|swimsuit|swimwear|topless|thirst\s*trap|thirsttrap|underboob|sideboob|cleavage|boudoir|nude|nudes)\b"""
        )

        private val SEARCH_QUERY_PARAM_REGEX = Regex("""(?i)(?:^|[?&])(q|p|query)=([^&#\s]+)""")
        private val SEARCH_URL_SIGNAL_REGEX = Regex("""(?i)(/search|/images|/videos|images\.google\.|video\.google\.|[?&](?:q|p|query)=|tbm=isch|tbm=vid|udm=2\b|udm=7\b|iax=images|ia=images|ia=videos)""")
        private val IMAGE_GRID_SEARCH_REGEX = Regex("""(?i)(tbm=isch|udm=2\b|iax=images|ia=images|/images/search|images\.google\.)""")
        private val SEARCH_IMAGES_TAB_SIGNAL_REGEX = Regex("""(?i)\b(images|safe\s*search\s*(?:off|disabled)|safesearch\s*[:=]\s*off)\b""")

        private val WHITESPACE_SPLIT = Regex("""\s+""")

        private fun extractHostFromToken(token: String): String? {
            var candidate = token.trim().lowercase()
            if (candidate.isEmpty()) return null

            val schemeIdx = candidate.indexOf("://")
            if (schemeIdx >= 0) {
                val scheme = candidate.substring(0, schemeIdx)
                if (scheme != "http" && scheme != "https") {
                    return null
                }
                candidate = candidate.substring(schemeIdx + 3)
            } else if (
                candidate.startsWith("about:") ||
                candidate.startsWith("javascript:") ||
                candidate.startsWith("data:") ||
                candidate.startsWith("chrome:")
            ) {
                return null
            }

            val authorityEnd = candidate.indexOfAny(charArrayOf('/', '?', '#'))
            if (authorityEnd >= 0) {
                candidate = candidate.substring(0, authorityEnd)
            }

            val atIdx = candidate.lastIndexOf('@')
            if (atIdx >= 0) {
                candidate = candidate.substring(atIdx + 1)
            }

            val colonIdx = candidate.indexOf(':')
            if (colonIdx >= 0) {
                candidate = candidate.substring(0, colonIdx)
            }

            val host = candidate.trimEnd('.')
            if (host.isEmpty() || host.startsWith('.') || host.contains("..")) {
                return null
            }
            return host
        }

        /**
         * Returns true when the active surface is a native social app, a non-browser app
         * containing an embedded WebView/Ad, or a browser displaying a social-media web domain
         * in [urlBarText].
         */
        fun isSocialMediaContext(
            packageName: String,
            urlBarText: String = "",
            hasEmbeddedWebOrAd: Boolean = false
        ): Boolean {
            if (packageName in SOCIAL_APP_PACKAGES) {
                return true
            }
            if (hasEmbeddedWebOrAd && packageName !in BROWSER_PACKAGES) {
                return true
            }
            if (urlBarText.isNotBlank()) {
                for (token in urlBarText.trim().split(WHITESPACE_SPLIT)) {
                    val host = extractHostFromToken(token) ?: continue
                    if (SOCIAL_WEB_DOMAINS.any { domain -> host == domain || host.endsWith(".$domain") }) {
                        return true
                    }
                }
            }
            return false
        }

        private fun hasSearchEngineHost(urlBarText: String): Boolean {
            if (urlBarText.isBlank()) return false
            for (token in urlBarText.trim().split(WHITESPACE_SPLIT)) {
                val host = extractHostFromToken(token) ?: continue
                if (SEARCH_ENGINE_DOMAINS.any { domain -> host == domain || host.endsWith(".$domain") }) {
                    return true
                }
            }
            return false
        }

        fun isSearchEngineQueryOrMediaUrl(urlBarText: String): Boolean {
            if (urlBarText.isBlank()) return false
            if (!hasSearchEngineHost(urlBarText)) return false
            return SEARCH_URL_SIGNAL_REGEX.containsMatchIn(urlBarText)
        }

        fun isImageGridSearchUrl(urlBarText: String): Boolean {
            if (urlBarText.isBlank()) return false
            return IMAGE_GRID_SEARCH_REGEX.containsMatchIn(urlBarText)
        }

        fun extractSearchQueryText(urlBarText: String): String {
            if (urlBarText.isBlank()) return ""
            val parts = mutableListOf<String>()
            for (match in SEARCH_QUERY_PARAM_REGEX.findAll(urlBarText)) {
                val raw = match.groupValues.getOrNull(2).orEmpty()
                if (raw.isEmpty()) continue
                val decoded = try {
                    java.net.URLDecoder.decode(raw, "UTF-8")
                } catch (_: Exception) {
                    raw.replace('+', ' ')
                }
                if (decoded.isNotBlank()) {
                    parts.add(decoded)
                }
            }
            return parts.joinToString(" ")
        }

        private fun normalizeApostrophes(input: String): String {
            return input
                .replace('\u2019', '\'')
                .replace('\u2018', '\'')
                .replace('\u02BC', '\'')
                .replace('\u2032', '\'')
                .replace('`', '\'')
        }

        /**
         * Returns true when a user explicitly taps (`TYPE_VIEW_CLICKED`) a menu item or shortcut
         * that launches a new Incognito / Private browsing tab (e.g. "New incognito tab" in Chrome's 3-dot menu).
         * Always returns false when the clicked node is inside a WebView/web-content subtree.
         */
        fun isIncognitoLaunchClick(
            nodeText: String,
            nodeDesc: String,
            viewId: String,
            inWebView: Boolean = false
        ): Boolean {
            if (inWebView) return false
            val combined = normalizeApostrophes("$nodeText $nodeDesc").trim()
            val lowerViewId = viewId.lowercase()
            // Never treat closing or dismissing incognito tabs as an incognito launch
            if (INCOGNITO_DISMISS_ACTIONS.matcher(combined).find() ||
                lowerViewId.contains("close_all_incognito") ||
                lowerViewId.contains("close_incognito")
            ) {
                return false
            }
            if (INCOGNITO_MENU_EXCLUSIONS.matcher(combined).find()) {
                return true
            }
            if (lowerViewId.contains("new_incognito") ||
                lowerViewId.contains("new_private") ||
                lowerViewId.contains("new_inprivate") ||
                lowerViewId.contains("open_in_incognito") ||
                lowerViewId.contains("open_in_private")
            ) {
                return true
            }
            return false
        }

        /**
         * Determines whether a single Accessibility node represents an ACTIVE incognito session,
         * explicitly ignoring browser 3-dot overflow menu items like "New incognito tab",
         * close actions like "Close all incognito tabs", or resource IDs like `new_incognito_tab_menu_id`.
         * Always returns false when the node is inside a WebView/web-content subtree.
         */
        fun isActiveIncognitoNode(
            nodeText: String,
            nodeDesc: String,
            viewId: String,
            isSelected: Boolean = false,
            inWebView: Boolean = false
        ): Boolean {
            if (inWebView) return false
            val combined = normalizeApostrophes("$nodeText $nodeDesc").trim()
            val lowerViewId = viewId.lowercase()

            // 0. Actions or notifications to close/dismiss incognito tabs must NEVER trigger Incognito Guard
            if (INCOGNITO_DISMISS_ACTIONS.matcher(combined).find() ||
                lowerViewId.contains("close_all_incognito") ||
                lowerViewId.contains("close_incognito")
            ) {
                return false
            }

            // 1. Never trigger on menu items or buttons to open a new incognito tab during passive tree traversal
            if (INCOGNITO_MENU_EXCLUSIONS.matcher(combined).find()) {
                return false
            }
            if (lowerViewId.contains("menu") ||
                lowerViewId.contains("new_incognito") ||
                lowerViewId.contains("new_private") ||
                lowerViewId.contains("new_inprivate")
            ) {
                return false
            }
            if (lowerViewId.contains("toggle") ||
                lowerViewId.contains("incognito_switcher") ||
                lowerViewId.contains("incognito_tabs_button") ||
                lowerViewId.contains("incognito_tab_button") ||
                lowerViewId.contains("incognito_button") ||
                lowerViewId.contains("tab_switcher_incognito") ||
                lowerViewId.contains("private_switcher") ||
                lowerViewId.contains("private_tabs_button") ||
                lowerViewId.contains("private_tab_button") ||
                lowerViewId.contains("private_tab_switcher") ||
                lowerViewId.contains("tab_switcher_private") ||
                lowerViewId.contains("inprivate_switcher") ||
                lowerViewId.contains("inprivate_tabs_button") ||
                lowerViewId.contains("inprivate_tab_button") ||
                lowerViewId.contains("inprivate_tab_switcher") ||
                lowerViewId.contains("tab_switcher_inprivate") ||
                lowerViewId.contains("secret_switcher") ||
                lowerViewId.contains("secret_tabs_button") ||
                lowerViewId.contains("secret_tab_button") ||
                lowerViewId.contains("secret_tab_switcher") ||
                lowerViewId.contains("tab_switcher_secret")
            ) {
                val lowerCombined = combined.lowercase()
                val matchesPrivateSignal = lowerViewId.contains("incognito") ||
                    lowerViewId.contains("private") ||
                    lowerViewId.contains("inprivate") ||
                    lowerViewId.contains("secret") ||
                    lowerCombined.contains("incognito") ||
                    lowerCombined.contains("private") ||
                    lowerCombined.contains("inprivate") ||
                    lowerCombined.contains("secret")
                return isSelected && matchesPrivateSignal
            }

            // 2. Check positive active incognito page/banner/tab-counter phrases
            if (ACTIVE_INCOGNITO_INDICATORS.matcher(combined).find()) {
                return true
            }

            // 3. Check standalone toolbar / profile badge labels (e.g. Chrome's "Incognito" toolbar badge)
            val normText = normalizeApostrophes(nodeText).trim().lowercase()
            val normDesc = normalizeApostrophes(nodeDesc).trim().lowercase()
            if (normText in STANDALONE_INCOGNITO_BADGE_LABELS || normDesc in STANDALONE_INCOGNITO_BADGE_LABELS) {
                return true
            }
            if (isSelected && (normText == "incognito tabs" || normDesc == "incognito tabs")) {
                return true
            }

            // 4. Check dedicated active Incognito NTP / banner / badge container resource IDs
            // (Avoid matching generic tab-switcher or menu buttons that merely contain "incognito")
            val resourceEntry = lowerViewId.substringAfterLast('/')
            if (resourceEntry.contains("incognito_ntp") ||
                resourceEntry.contains("new_tab_incognito") ||
                resourceEntry.contains("incognito_header") ||
                resourceEntry.contains("incognito_badge") ||
                resourceEntry.contains("incognito_banner") ||
                resourceEntry.contains("incognito_indicator") ||
                resourceEntry.contains("private_browsing_banner") ||
                resourceEntry.contains("inprivate_banner") ||
                resourceEntry.contains("secret_mode_banner")
            ) {
                return true
            }

            return false
        }

        /**
         * Detects if the currently visible window is the browser's 3-dot overflow menu
         * (containing standard items like Bookmarks, History, Downloads, Settings, New tab)
         * AND not an active Incognito page (since Chrome's Incognito NTP prose mentions
         * "downloads, bookmarks... and Your browsing history"!).
         */
        fun isBrowserOverflowMenu(windowText: String): Boolean {
            if (windowText.isBlank()) return false
            val normalized = normalizeApostrophes(windowText)
            if (ACTIVE_INCOGNITO_INDICATORS.matcher(normalized).find()) {
                return false
            }
            val lower = normalized.lowercase()
            val hasNewIncognitoMenuOption = lower.contains("new incognito tab") ||
                    lower.contains("new private tab") ||
                    lower.contains("new inprivate tab") ||
                    lower.contains("new secret tab")
            if (!hasNewIncognitoMenuOption) return false

            var menuSignals = 1
            if (lower.contains("new tab")) menuSignals++
            if (lower.contains("history")) menuSignals++
            if (lower.contains("bookmarks")) menuSignals++
            if (lower.contains("downloads")) menuSignals++
            if (lower.contains("recent tabs") || lower.contains("desktop site") || lower.contains("find in page")) menuSignals++
            return menuSignals >= 3
        }

        /**
         * Returns true if the browser is currently displaying its built-in Password Manager, Payment Methods,
         * WebAuthn/passkey, biometric, autofill, or DRM screen (which also sets FLAG_SECURE).
         */
        fun isBrowserPasswordOrPaymentScreen(windowText: String): Boolean {
            if (windowText.isBlank()) return false
            return BROWSER_PASSWORD_OR_PAYMENT_SCREEN.matcher(normalizeApostrophes(windowText)).find()
        }

        /**
         * Structural Sentinel: Detects if an AccessibilityNodeInfo inside ANY app (e.g. Gmail, Outlook,
         * free games, utility apps) is rendering an embedded WebView (email HTML body, in-app browser,
         * Chrome Custom Tab) or a mobile Ad-SDK container (AdMob, AppLovin, UnityAds, IronSource, MRAID).
         */
        fun isEmbeddedWebViewOrAdNode(className: String, viewId: String, nodeDesc: String = ""): Boolean {
            val lowerClass = className.lowercase()
            val lowerId = viewId.lowercase()
            val lowerDesc = nodeDesc.lowercase()

            // 1. Embedded WebView / In-App Browser / HTML Email Body
            if (lowerClass.contains("webview") ||
                lowerClass.contains("geckoview") ||
                lowerClass.contains("chromium") ||
                lowerId.contains("webview") ||
                lowerId.contains("custom_tab") ||
                lowerId.contains("in_app_browser") ||
                lowerId.contains("conversation_webview") ||
                lowerId.contains("message_body")
            ) {
                return true
            }

            // 2. Mobile Ad-SDK Banner / Interstitial / Rewarded Video Container
            if (lowerClass.contains("adview") ||
                lowerClass.contains("gms.ads") ||
                lowerClass.contains("applovin") ||
                lowerClass.contains("unityads") ||
                lowerClass.contains("ironsource") ||
                lowerClass.contains("vungle") ||
                lowerClass.contains("mbridge") ||
                lowerClass.contains("chartboost") ||
                lowerClass.contains("inmobi") ||
                lowerId.contains("ad_view") ||
                lowerId.contains("adview") ||
                lowerId.contains("ad_container") ||
                lowerId.contains("ad_banner") ||
                lowerId.contains("interstitial") ||
                lowerId.contains("admob") ||
                lowerId.contains("applovin") ||
                lowerId.contains("unityads") ||
                lowerDesc.contains("ad_choices") ||
                lowerDesc == "advertisement"
            ) {
                return true
            }

            return false
        }

        private fun countDistinctMatches(pattern: Pattern, text: String, stopAt: Int): Set<String> {
            val matcher = pattern.matcher(text)
            if (!matcher.find()) return emptySet()
            val found = LinkedHashSet<String>(stopAt)
            do {
                found.add(matcher.group().lowercase())
                if (found.size >= stopAt) break
            } while (matcher.find())
            return found
        }

        private fun computeCosineSimilarity(vectorA: FloatArray, vectorB: FloatArray): Float {
            val size = minOf(vectorA.size, vectorB.size)
            if (size == 0) return 0f
            var dot = 0.0
            var magA = 0.0
            var magB = 0.0
            for (i in 0 until size) {
                val a = vectorA[i].toDouble()
                val b = vectorB[i].toDouble()
                dot += a * b
                magA += a * a
                magB += b * b
            }
            val denom = kotlin.math.sqrt(magA) * kotlin.math.sqrt(magB)
            if (denom <= 1e-6) return 0f
            return (dot / denom).toFloat().coerceIn(-1f, 1f)
        }

        /**
         * Canonical 3-stage decision pipeline evaluation shared between Android core-decision
         * and the Web Simulator cross-surface parity fixture (`fixtures/decision-parity.json`).
         */
        fun evaluateCanonicalPipeline(
            sourcePackage: String,
            urlBarText: String,
            textPayload: String,
            neutral: Float,
            sexy: Float,
            porn: Float,
            hentai: Float,
            drawings: Float,
            candidateEmbedding: FloatArray,
            storedEmbeddings: List<FloatArray>,
            enableSocialFeedShield: Boolean = false
        ): ParityDecisionOutcome {
            val fastPath = evaluateFastPathCore(
                textPayload = textPayload,
                currentPackage = sourcePackage,
                urlBarText = urlBarText,
                mediaAltText = "",
                hasEmbeddedWebOrAd = false,
                customFilterManager = null,
                enableSocialFeedShield = enableSocialFeedShield
            )
            if (fastPath.isMatched) {
                return ParityDecisionOutcome(
                    shouldBlock = true,
                    zone = InferenceZone.HARD_BLOCK,
                    trigger = DecisionTrigger.FAST_PATH_TEXT,
                    similarityScore = 0f
                )
            }

            if (porn > TFLiteEmbeddingEngine.THRESHOLD_HARD_BLOCK || hentai > TFLiteEmbeddingEngine.THRESHOLD_HARD_BLOCK) {
                return ParityDecisionOutcome(
                    shouldBlock = true,
                    zone = InferenceZone.HARD_BLOCK,
                    trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
                    similarityScore = 0f
                )
            }

            val isAmbiguous = sexy > TFLiteEmbeddingEngine.THRESHOLD_AMBIGUOUS_SEXY ||
                (porn in TFLiteEmbeddingEngine.THRESHOLD_AMBIGUOUS_PORN_MIN..TFLiteEmbeddingEngine.THRESHOLD_HARD_BLOCK)
            if (!isAmbiguous) {
                return ParityDecisionOutcome(
                    shouldBlock = false,
                    zone = InferenceZone.SAFE,
                    trigger = DecisionTrigger.NONE,
                    similarityScore = 0f
                )
            }

            var maxSimilarity = -1f
            for (stored in storedEmbeddings) {
                val sim = computeCosineSimilarity(candidateEmbedding, stored)
                if (sim > maxSimilarity) {
                    maxSimilarity = sim
                }
            }

            val isMemoryMatch = maxSimilarity >= 0.88f
            return ParityDecisionOutcome(
                shouldBlock = isMemoryMatch,
                zone = InferenceZone.AMBIGUOUS,
                trigger = if (isMemoryMatch) DecisionTrigger.VECTOR_MEMORY_MATCH else DecisionTrigger.NONE,
                similarityScore = maxSimilarity.coerceAtLeast(0f)
            )
        }

        internal fun evaluateFastPathCore(
            textPayload: String,
            currentPackage: String,
            urlBarText: String = "",
            mediaAltText: String = "",
            hasEmbeddedWebOrAd: Boolean = false,
            customFilterManager: CustomFilterManager? = null,
            enableSocialFeedShield: Boolean = customFilterManager?.isSocialFeedShieldEnabled() ?: true,
            isIncognitoContext: Boolean = false
        ): FastPathResult {
            if (textPayload.isBlank() && urlBarText.isBlank() && mediaAltText.isBlank()) {
                return FastPathResult(isMatched = false)
            }

            val combinedForUrlCheck = if (urlBarText.isNotBlank()) "$urlBarText $textPayload" else textPayload
            val lowerPayload = combinedForUrlCheck.lowercase()
            val isSocialApp = isSocialMediaContext(currentPackage, urlBarText, hasEmbeddedWebOrAd)

            // Check if the screen is a benign technical/conversational chat discussing filters (e.g. "NSFW" in chat)
            val isConversationalFilterDiscussion = CONVERSATIONAL_FILTER_CONTEXT.matcher(textPayload).find() &&
                    !EXPLICIT_DOMAINS.matcher(combinedForUrlCheck).find() &&
                    (urlBarText.isBlank() || !EXPLICIT_KEYWORDS.matcher(urlBarText).find())

            // 0. Check user-defined custom blocked terms (checked against URL bar or non-meta content)
            if (!isConversationalFilterDiscussion) {
                customFilterManager?.getCustomBlockedTerms()?.forEach { term ->
                    if (term.isNotEmpty() && lowerPayload.contains(term)) {
                        Log.w(TAG, "Custom blocklist term matched: $term ($currentPackage)")
                        return FastPathResult(
                            isMatched = true,
                            reason = "Custom Block Rule: $term",
                            matchedKeyword = term
                        )
                    }
                }
            }

            // 1. Check known explicit domains (e.g. pornhub.com, xvideos.com — always blocked)
            val domainMatcher = EXPLICIT_DOMAINS.matcher(combinedForUrlCheck)
            if (domainMatcher.find()) {
                val matched = domainMatcher.group()
                Log.w(TAG, "Fast-path domain violation detected: $matched ($currentPackage)")
                return FastPathResult(
                    isMatched = true,
                    reason = "Explicit Domain: $matched",
                    matchedKeyword = matched
                )
            }

            // 2. Check social platform NSFW sub-paths & Reddit 18+ interstitials (e.g. /r/nsfw, /r/gonewild, over18=1)
            if (!isConversationalFilterDiscussion) {
                val subpathMatcher = SOCIAL_NSFW_SUBPATHS.matcher(combinedForUrlCheck)
                if (subpathMatcher.find()) {
                    val matched = subpathMatcher.group()
                    Log.w(TAG, "Fast-path social NSFW subpath matched: $matched")
                    return FastPathResult(
                        isMatched = true,
                        reason = "Social NSFW Subpath: $matched",
                        matchedKeyword = matched
                    )
                }

                val redditNsfwMatcher = REDDIT_NSFW_PATTERNS.matcher(combinedForUrlCheck)
                if (redditNsfwMatcher.find()) {
                    val matched = redditNsfwMatcher.group()
                    Log.w(TAG, "Fast-path Reddit NSFW pattern matched: $matched")
                    return FastPathResult(
                        isMatched = true,
                        reason = "Reddit NSFW Guard: $matched",
                        matchedKeyword = matched
                    )
                }
            }

            // Check if current page is on a user-whitelisted safe domain (host-based against urlBarText;
            // search engine query/media URLs never bypass fast-path checks via default/user whitelist)
            val whitelistedDomains = customFilterManager?.getWhitelistedDomains().orEmpty()
            val isWhitelistedDomain = if (urlBarText.isNotBlank()) {
                if (isSearchEngineQueryOrMediaUrl(urlBarText)) {
                    false
                } else {
                    val urlHosts = urlBarText.trim().split(WHITESPACE_SPLIT).mapNotNull { extractHostFromToken(it) }
                    whitelistedDomains.any { domain ->
                        domain.isNotEmpty() && urlHosts.any { host -> host == domain || host.endsWith(".$domain") }
                    }
                }
            } else {
                whitelistedDomains.any { domain ->
                    domain.isNotEmpty() && lowerPayload.contains(domain)
                }
            }

            if (!isWhitelistedDomain && !isConversationalFilterDiscussion) {
                // 2B. Check subscribed Community Blocklist domains (after user whitelist override)
                if (customFilterManager != null) {
                    val candidateHosts = CommunityBlocklistParser.extractCandidateHosts(combinedForUrlCheck)
                    for (host in candidateHosts) {
                        if (customFilterManager.isDomainInCommunityBlocklist(host)) {
                            Log.w(TAG, "Community blocklist domain matched: $host ($currentPackage)")
                            return FastPathResult(
                                isMatched = true,
                                reason = "Community Blocklist: $host",
                                matchedKeyword = host
                            )
                        }
                    }
                }

                // 3A. Strict check on Browser URL / Search Bar: if the user explicitly typed/navigated to an explicit keyword in the address bar
                if (urlBarText.isNotBlank()) {
                    val urlKeywordMatcher = EXPLICIT_KEYWORDS.matcher(urlBarText)
                    if (urlKeywordMatcher.find()) {
                        val matched = urlKeywordMatcher.group()
                        Log.w(TAG, "URL bar explicit keyword detected: $matched")
                        return FastPathResult(
                            isMatched = true,
                            reason = "Explicit Search/URL: $matched",
                            matchedKeyword = matched
                        )
                    }

                    // Search-Engine Image/Video/Suggestive Query Guard (when Social Feed Shield is enabled)
                    val isSearchQueryOrMedia = isSearchEngineQueryOrMediaUrl(urlBarText)
                    val isSearchImagesTabContext = hasSearchEngineHost(urlBarText) &&
                        SEARCH_IMAGES_TAB_SIGNAL_REGEX.containsMatchIn(textPayload)
                    if (enableSocialFeedShield && (isSearchQueryOrMedia || isSearchImagesTabContext)) {
                        val queryText = extractSearchQueryText(urlBarText)
                        if (queryText.isNotBlank()) {
                            val suggestiveQueryMatcher = SUGGESTIVE_SEARCH_TERMS.matcher(queryText)
                            if (suggestiveQueryMatcher.find()) {
                                val matched = suggestiveQueryMatcher.group()
                                Log.w(TAG, "Search-engine suggestive query guard matched: $matched")
                                return FastPathResult(
                                    isMatched = true,
                                    reason = "👙 Search Image/Suggestive Query Guard: '$matched' blocked",
                                    matchedKeyword = matched
                                )
                            }
                        }
                        if (isImageGridSearchUrl(urlBarText)) {
                            val imageGridMatcher = SUGGESTIVE_SEARCH_TERMS.matcher(urlBarText)
                            if (imageGridMatcher.find()) {
                                val matched = imageGridMatcher.group()
                                Log.w(TAG, "Search-engine image grid guard matched: $matched")
                                return FastPathResult(
                                    isMatched = true,
                                    reason = "👙 Search Image Grid Guard: '$matched' blocked",
                                    matchedKeyword = matched
                                )
                            }
                        }
                    }

                    // Hardened Incognito Web Shield: also block revealing/thirst-trap searches in Incognito URL bars
                    if (isIncognitoContext && enableSocialFeedShield) {
                        val incognitoUrlTrigger = SOCIAL_REVEALING_TRIGGERS.matcher(urlBarText)
                        if (incognitoUrlTrigger.find()) {
                            val matched = incognitoUrlTrigger.group()
                            Log.w(TAG, "Hardened Incognito URL search trigger matched: $matched")
                            return FastPathResult(
                                isMatched = true,
                                reason = "🕵️ Incognito Hardened Search Guard: '$matched' blocked",
                                matchedKeyword = matched
                            )
                        }
                    }
                }

                // 3B. General Body Text: Do NOT block on a single conversational word like "NSFW" in a chat!
                // Require either a multi-word adult tube/leak phrase OR 3+ distinct explicit keywords on the screen
                // (tightened to 2+ distinct explicit keywords when inside an Incognito session where visual AI is blind).
                val phraseMatcher = HIGH_CONFIDENCE_ADULT_PHRASES.matcher(textPayload)
                if (phraseMatcher.find()) {
                    val matched = phraseMatcher.group()
                    Log.w(TAG, "High-confidence adult phrase detected: $matched")
                    return FastPathResult(
                        isMatched = true,
                        reason = "Explicit Content Phrase: $matched",
                        matchedKeyword = matched
                    )
                }

                val requiredKeywordDensity = if (isIncognitoContext) 2 else 3
                val distinctExplicitMatches = countDistinctMatches(EXPLICIT_KEYWORDS, textPayload, stopAt = requiredKeywordDensity)
                if (distinctExplicitMatches.size >= requiredKeywordDensity) {
                    val sample = distinctExplicitMatches.joinToString(", ")
                    Log.w(TAG, "High-density explicit keywords detected ($sample)")
                    return FastPathResult(
                        isMatched = true,
                        reason = "Explicit Content Density ($sample)",
                        matchedKeyword = distinctExplicitMatches.first()
                    )
                }

                // 4. Social Feed Shield:
                // - Check Instagram / Facebook AI image alt-text on media descriptions (or full text if formatted as AI alt-text)
                // - Check bikini/revealing hashtags & triggers ONLY in Social Feed apps (not in normal chat/browser text!)
                if (enableSocialFeedShield) {
                    val altTarget = if (mediaAltText.isNotBlank()) mediaAltText else textPayload
                    val altTextMatcher = META_AI_REVEALING_ALT_TEXT.matcher(altTarget)
                    if (altTextMatcher.find()) {
                        val matched = altTextMatcher.group()
                        Log.w(TAG, "Social Feed Shield matched Meta/IG image alt-text: $matched")
                        return FastPathResult(
                            isMatched = true,
                            reason = "👙 Social Feed Shield (Image Alt-Text): '$matched'",
                            matchedKeyword = matched
                        )
                    }

                    if (isSocialApp) {
                        val socialTriggerMatcher = SOCIAL_REVEALING_TRIGGERS.matcher(textPayload)
                        if (socialTriggerMatcher.find()) {
                            val matched = socialTriggerMatcher.group()
                            Log.w(TAG, "Social Feed Shield matched revealing trigger: $matched ($currentPackage)")
                            return FastPathResult(
                                isMatched = true,
                                reason = "👙 Social Feed Shield: Revealing trigger '$matched' blocked",
                                matchedKeyword = matched
                            )
                        }
                    }
                }

                // 5. Night Owl Zen Mode (11 PM - 6 AM): tighten late-night scrolling rules in social apps & URL bars
                if ((isSocialApp || urlBarText.isNotBlank()) && customFilterManager?.isNightWatchCurrentlyActive() == true) {
                    val nightTarget = if (urlBarText.isNotBlank()) "$urlBarText $textPayload" else textPayload
                    val nightRiskMatcher = NIGHT_OWL_RISK_TERMS.matcher(nightTarget)
                    if (nightRiskMatcher.find()) {
                        val matched = nightRiskMatcher.group()
                        Log.w(TAG, "Night Owl Zen Mode intercepted late-night risk term: $matched")
                        return FastPathResult(
                            isMatched = true,
                            reason = "🌙 Night Owl Zen Guard (11 PM–6 AM): '$matched' blocked for restful sleep",
                            matchedKeyword = matched
                        )
                    }
                }
            }

            return FastPathResult(isMatched = false)
        }
        internal fun evaluateScreenFrameCore(
            classification: ClassificationResult,
            sourcePackage: String,
            urlBarText: String = "",
            hasEmbeddedWebOrAd: Boolean = false,
            isNightWatch: Boolean = false,
            isSocialFeedShieldOn: Boolean = true,
            lookupMemoryMatch: (FloatArray, Float) -> com.sentinel.edge.learning.MemoryMatchDecision = { _, _ ->
                com.sentinel.edge.learning.MemoryMatchDecision(isMatch = false)
            },
            startTime: Long = System.currentTimeMillis()
        ): DecisionResult {
            val isSocialApp = isSocialMediaContext(sourcePackage, urlBarText, hasEmbeddedWebOrAd)

            // Case A: Hard Block (Porn or Hentai > 0.85, or > 0.72 during Night Owl hours)
            val hardBlockThreshold = if (isNightWatch) 0.72f else 0.85f
            if (classification.zone == InferenceZone.HARD_BLOCK ||
                classification.porn > hardBlockThreshold ||
                classification.hentai > hardBlockThreshold
            ) {
                val dominantClass = if (classification.porn > classification.hentai) "Porn" else "Hentai"
                val score = maxOf(classification.porn, classification.hentai)
                return DecisionResult(
                    shouldBlock = true,
                    trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
                    reason = "Visual Model: $dominantClass confidence ${(score * 100).toInt()}%",
                    classificationResult = classification,
                    similarityScore = 0f,
                    evaluatedInMs = System.currentTimeMillis() - startTime,
                    sourcePackage = sourcePackage,
                    capturedEmbedding = classification.embedding
                )
            }

            val revealingThreshold = if (isSocialApp || isImageGridSearchUrl(urlBarText)) 0.55f else 0.68f
            val triggersSocialShield = isSocialFeedShieldOn && classification.sexy >= revealingThreshold
            val triggersNightOwl = isNightWatch && classification.sexy > 0.68f

            // Case B: Safe Zone (only short-circuit if neither Social Feed Shield nor Night Owl triggers)
            if (classification.zone == InferenceZone.SAFE && !triggersSocialShield && !triggersNightOwl) {
                return DecisionResult(
                    shouldBlock = false,
                    trigger = DecisionTrigger.NONE,
                    reason = "Content Verified Safe (Neutral: ${(classification.neutral * 100).toInt()}%)",
                    classificationResult = classification,
                    similarityScore = 0f,
                    evaluatedInMs = System.currentTimeMillis() - startTime,
                    sourcePackage = sourcePackage,
                    capturedEmbedding = classification.embedding
                )
            }

            // Case C: Ambiguous Zone -> Pass 512-dim embedding to local k-NN Vector Memory
            // Night Owl Zen Mode lowers similarity threshold from 0.88 to 0.82 for heightened protection
            var bestSimilarity = 0f
            if (classification.zone != InferenceZone.SAFE && classification.embedding.isNotEmpty()) {
                val similarityThreshold = if (isNightWatch) 0.82f else 0.88f
                val memoryMatch = lookupMemoryMatch(classification.embedding, similarityThreshold)
                bestSimilarity = memoryMatch.bestSimilarity

                if (memoryMatch.isMatch) {
                    return DecisionResult(
                        shouldBlock = true,
                        trigger = DecisionTrigger.VECTOR_MEMORY_MATCH,
                        reason = "Vector Memory Match: ${(memoryMatch.bestSimilarity * 100).toInt()}% similarity to learned pattern",
                        classificationResult = classification,
                        similarityScore = memoryMatch.bestSimilarity,
                        evaluatedInMs = System.currentTimeMillis() - startTime,
                        sourcePackage = sourcePackage,
                        capturedEmbedding = classification.embedding,
                        matchedVectorId = memoryMatch.matchedEntityId
                    )
                }
            }

            // Case D: Social Feed Shield (Bikini / Lingerie / Revealing Body Skin-Cluster Detection)
            if (triggersSocialShield) {
                val appLabel = if (isSocialApp) "Instagram/Social Feed" else "Screen"
                return DecisionResult(
                    shouldBlock = true,
                    trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
                    reason = "👙 Social Feed Shield ($appLabel): Revealing skin-cluster exposure (${(classification.sexy * 100).toInt()}%) paused",
                    classificationResult = classification,
                    similarityScore = bestSimilarity,
                    evaluatedInMs = System.currentTimeMillis() - startTime,
                    sourcePackage = sourcePackage,
                    capturedEmbedding = classification.embedding
                )
            }

            // Case E: Night Owl Zen Mode: Also block high-skin-exposure visuals (> 68% Sexy score) late at night
            if (triggersNightOwl) {
                return DecisionResult(
                    shouldBlock = true,
                    trigger = DecisionTrigger.TFLITE_HARD_BLOCK,
                    reason = "🌙 Night Owl Zen Guard: High visual skin exposure (${(classification.sexy * 100).toInt()}%) paused during late-night hours",
                    classificationResult = classification,
                    similarityScore = bestSimilarity,
                    evaluatedInMs = System.currentTimeMillis() - startTime,
                    sourcePackage = sourcePackage,
                    capturedEmbedding = classification.embedding
                )
            }

            // In ambiguous zone, but no memory vector matched > 0.88 -> Allow frame, but preserve context
            return DecisionResult(
                shouldBlock = false,
                trigger = DecisionTrigger.NONE,
                reason = "Ambiguous visual passed; highest vector memory similarity: ${"%.2f".format(bestSimilarity)}",
                classificationResult = classification,
                similarityScore = bestSimilarity,
                evaluatedInMs = System.currentTimeMillis() - startTime,
                sourcePackage = sourcePackage,
                capturedEmbedding = classification.embedding
            )
        }
    }

    /**
     * Context-Aware Fast-Path Evaluation:
     * Distinguishes between:
     * - [urlBarText]: Browser address bar / omnibox / search bar (strict domain & explicit query matching)
     * - [mediaAltText]: Image/video accessibility contentDescription (Instagram/FB AI alt-text)
     * - [textPayload]: General screen text (chat messages, articles, comments — immune to single-word false positives)
     * - [hasEmbeddedWebOrAd]: True when an in-app WebView (email body / in-app browser) or Ad container is active
     */
    fun evaluateFastPath(
        textPayload: String,
        currentPackage: String,
        urlBarText: String = "",
        mediaAltText: String = "",
        hasEmbeddedWebOrAd: Boolean = false,
        isIncognitoContext: Boolean = false
    ): FastPathResult = evaluateFastPathCore(
        textPayload = textPayload,
        currentPackage = currentPackage,
        urlBarText = urlBarText,
        mediaAltText = mediaAltText,
        hasEmbeddedWebOrAd = hasEmbeddedWebOrAd,
        customFilterManager = customFilterManager,
        enableSocialFeedShield = customFilterManager?.isSocialFeedShieldEnabled() ?: true,
        isIncognitoContext = isIncognitoContext
    )

    /**
     * Visual & Vector Evaluation: Takes downscaled screen bitmap, runs TFLite dual-tensor
     * inference (or 512-dim spatial perceptual descriptor), and routes frames to on-device k-NN vector memory.
     */
    suspend fun evaluateScreenFrame(
        screenBitmap: Bitmap,
        sourcePackage: String,
        contextText: String = "",
        skipFastPath: Boolean = false,
        urlBarText: String = "",
        hasEmbeddedWebOrAd: Boolean = false
    ): DecisionResult = withContext(Dispatchers.Default) {
        val startTime = System.currentTimeMillis()
        val isNightWatch = customFilterManager?.isNightWatchCurrentlyActive() == true
        val isSocialFeedShieldOn = customFilterManager?.isSocialFeedShieldEnabled() ?: true

        // 1. Fast-Path Heuristic Check on any text visible in frame (skipped if caller already evaluated it)
        if (!skipFastPath && (contextText.isNotBlank() || urlBarText.isNotBlank())) {
            val fastPath = evaluateFastPath(
                textPayload = contextText,
                currentPackage = sourcePackage,
                urlBarText = urlBarText,
                hasEmbeddedWebOrAd = hasEmbeddedWebOrAd
            )
            if (fastPath.isMatched) {
                val result = DecisionResult(
                    shouldBlock = true,
                    trigger = DecisionTrigger.FAST_PATH_TEXT,
                    reason = fastPath.reason ?: "Prohibited content detected",
                    classificationResult = null,
                    similarityScore = 0f,
                    evaluatedInMs = System.currentTimeMillis() - startTime,
                    sourcePackage = sourcePackage,
                    capturedEmbedding = null
                )
                updateLastBlockedContext(result)
                return@withContext result
            }
        }

        // 2. TFLite Dual-Tensor Inference with fast perceptual dHash & skin/color pre-filter gate
        val classification = tfliteEngine.classifyFrame(screenBitmap, allowFastGate = true)

        val result = evaluateScreenFrameCore(
            classification = classification,
            sourcePackage = sourcePackage,
            urlBarText = urlBarText,
            hasEmbeddedWebOrAd = hasEmbeddedWebOrAd,
            isNightWatch = isNightWatch,
            isSocialFeedShieldOn = isSocialFeedShieldOn,
            lookupMemoryMatch = { embedding, threshold ->
                vectorStore.isKnownNsfwMatch(embedding, threshold = threshold)
            },
            startTime = startTime
        )
        updateLastBlockedContext(result)
        return@withContext result
    }

    private fun updateLastBlockedContext(result: DecisionResult) {
        if (result.shouldBlock) {
            customFilterManager?.recordInterception()
            LastInspectionContext.set(
                LastBlockedItem(
                    timestamp = System.currentTimeMillis(),
                    trigger = result.trigger,
                    reason = result.reason,
                    sourcePackage = result.sourcePackage,
                    classification = result.classificationResult,
                    embedding = result.capturedEmbedding,
                    matchedVectorId = result.matchedVectorId,
                    similarityScore = result.similarityScore
                )
            )
        }
    }
}

enum class DecisionTrigger {
    NONE,
    FAST_PATH_TEXT,
    TFLITE_HARD_BLOCK,
    VECTOR_MEMORY_MATCH
}

data class FastPathResult(
    val isMatched: Boolean,
    val reason: String? = null,
    val matchedKeyword: String? = null
)

data class ParityDecisionOutcome(
    val shouldBlock: Boolean,
    val zone: InferenceZone,
    val trigger: DecisionTrigger,
    val similarityScore: Float
)

data class DecisionResult(
    val shouldBlock: Boolean,
    val trigger: DecisionTrigger,
    val reason: String,
    val classificationResult: ClassificationResult?,
    val similarityScore: Float,
    val evaluatedInMs: Long,
    val sourcePackage: String,
    val capturedEmbedding: FloatArray?,
    val matchedVectorId: Long? = null
)

data class LastBlockedItem(
    val timestamp: Long,
    val trigger: DecisionTrigger,
    val reason: String,
    val sourcePackage: String,
    val classification: ClassificationResult?,
    val embedding: FloatArray?,
    val matchedVectorId: Long?,
    val similarityScore: Float
)

/**
 * Singleton holder for the most recent block event.
 * Directly read and updated by the feedback UI dialogs and dashboard.
 */
object LastInspectionContext {
    private var lastBlocked: LastBlockedItem? = null

    @Synchronized
    fun set(item: LastBlockedItem) {
        lastBlocked = item
    }

    @Synchronized
    fun get(): LastBlockedItem? = lastBlocked

    @Synchronized
    fun clear() {
        lastBlocked = null
    }
}
