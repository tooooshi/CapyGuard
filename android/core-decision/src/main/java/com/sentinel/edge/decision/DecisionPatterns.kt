package com.sentinel.edge.decision

import java.util.regex.Pattern

object DecisionPatterns {
    // URL & Text Fast-Path Patterns (compiled once)
    val EXPLICIT_DOMAINS: Pattern = Pattern.compile(
        """(?i)\b(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|erome|rule34|nhentai|spankbang|youporn|beeg)\.(com|net|org|xxx|tv|to|cc)\b"""
    )

    private val EXPLICIT_DOMAIN_ROOTS = arrayOf(
        "pornhub", "xvideos", "xnxx", "redtube", "xhamster", "onlyfans",
        "chaturbate", "erome", "rule34", "nhentai", "spankbang", "youporn", "beeg"
    )
    private val EXPLICIT_DOMAIN_TLDS = arrayOf("com", "net", "org", "xxx", "tv", "to", "cc")

    // Pre-computed O(1) HashSet of all 91 explicit "<root>.<tld>" combinations in lowercase
    val EXPLICIT_DOMAIN_SET: HashSet<String> = HashSet<String>(
        EXPLICIT_DOMAIN_ROOTS.size * EXPLICIT_DOMAIN_TLDS.size * 2
    ).apply {
        for (root in EXPLICIT_DOMAIN_ROOTS) {
            for (tld in EXPLICIT_DOMAIN_TLDS) {
                add("$root.$tld")
            }
        }
    }

    val EXPLICIT_KEYWORDS: Pattern = Pattern.compile(
        """(?i)\b(nsfw|porn|hardcore|gangbang|hentai|pornography|fetish|milf|xxx|incest|erotic)\b"""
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

    val NIGHT_OWL_RISK_TERMS = Pattern.compile(
        """(?i)\b(thirst\s*trap|bikini\s*haul|boudoir|onlyfans\s*leak|camgirl|stripchat|fansly|leaked\s*nudes|nsfw_twt|spicy\s*link)\b"""
    )

    // Conversational, technical, or filter-explanation context where words like "NSFW" or "incognito" are discussed benignly
    val CONVERSATIONAL_FILTER_CONTEXT = Pattern.compile(
        """(?i)\b(filter|filters|filtering|false\s+positive|false\s+positives|blocker|capyguard|sentineledge|in\s+the\s+chat|written\s+in|explain|explaining|regex|fast-path|whitelist|blocklist|self-test|accessibility\s+service)\b"""
    )

    // Actions to close, dismiss, or leave incognito tabs must NEVER be flagged as active incognito browsing
    private val INCOGNITO_DISMISS_ACTIONS = Pattern.compile(
        """(?i)\b(close\s+(all\s+)?(incognito|private|inprivate|secret)\s+tabs?|close\s+all\s+tabs|leave\s+incognito|switch\s+or\s+close\s+incognito\s+tabs)\b"""
    )

    // Browser menu options that offer to open a new incognito tab (ignored during passive tree scans,
    // but intercepted immediately when the user explicitly clicks them via TYPE_VIEW_CLICKED)
    private val INCOGNITO_MENU_EXCLUSIONS = Pattern.compile(
        """(?i)\b(new\s+incognito\s+(tab|window)|open\s+in\s+incognito(\s+tab|\s+window)?|new\s+private\s+(tab|window|browsing)|open\s+in\s+private(\s+tab|\s+window)?|new\s+inprivate\s+(tab|window)|new\s+secret\s+tab|switch\s+to\s+(incognito|private(\s+browsing|\s+mode|\s+tabs?)?)|turn\s+on\s+(incognito|private(\s+browsing|\s+mode)?)|enable\s+private\s+(browsing|mode))\b"""
    )

    // Positive indicators that the user is actively INSIDE an incognito / private browsing session
    private val ACTIVE_INCOGNITO_INDICATORS = Pattern.compile(
        """(?i)(\b(you('ve|\s+have)?\s+gone\s+incognito|gone\s+incognito|now\s+you\s+can\s+browse\s+privately|browse\s+privately|chrome\s+won't\s+save|firefox\s+clears\s+your\s+search\s+and\s+browsing\s+history|deletes\s+your\s+cookies,\s+history,\s+and\s+site\s+data|leave\s+no\s+traces\s+on\s+this\s+device|private\s+browsing\s+session|incognito\s+mode\s+is\s+on|browsing\s+in\s+private\s+mode|private\s+browsing\s+mode\s+is\s+(on|active)|this\s+is\s+a\s+private\s+window|you\s+are\s+in\s+inprivate|you('re|\s+are)\s+in\s+incognito|you('re|\s+are)\s+in\s+a\s+private\s+tab|you('re|\s+are)\s+browsing\s+inprivate|inprivate\s+browsing(\s+is\s+active)?|secret\s+mode(\s+is\s+on)?|search\s+or\s+type\s+url\s+in\s+incognito)\b|\b[1-9]\d*\s+(incognito|private|inprivate|secret)\s+tabs?\b)"""
    )

    // Standalone toolbar / profile badge labels shown in Chrome, Brave, Firefox, Edge, Samsung Internet when Incognito is active
    private val STANDALONE_INCOGNITO_BADGE_LABELS = setOf(
        "incognito",
        "incognito mode",
        "incognito tabs, selected",
        "inprivate",
        "inprivate mode",
        "secret mode"
    )

    private val BROWSER_PASSWORD_OR_PAYMENT_SCREEN = Pattern.compile(
        """(?i)\b(password\s+manager|saved\s+passwords|check\s+passwords|save\s+password|use\s+saved\s+password|payment\s+methods|credit\s+cards|safety\s+check|autofill\s+and\s+passwords|autofill|auto-fill|passkey|passkeys|webauthn|use\s+your\s+screen\s+lock|verify\s+it'?s\s+you|verify\s+your\s+identity|biometric|fingerprint|face\s+unlock|protected\s+content|widevine|hdcp)\b"""
    )

    val SOCIAL_APP_PACKAGES = hashSetOf(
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

    val BROWSER_PACKAGES = hashSetOf(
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

    val MESSAGING_APP_PACKAGES: HashSet<String> = hashSetOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.messaging",
        "com.android.mms",
        "com.verizon.messaging.vzmsgs",
        "com.sonyericsson.conversations",
        "com.lge.message",
        "com.asus.message",
        "com.textra",
        "xyz.klinker.messenger",
        "com.moez.QKSMS",
        "dev.octoshrimpy.quik",
        "com.p1.chompsms",
        "com.handcent.app.nextsms",
        "org.fossify.messages",
        "com.simplemobiletools.smsmessenger",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.facebook.orca",
        "com.facebook.mlite",
        "org.thoughtcrime.securesms",
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.thunderdog.challegram",
        "com.discord",
        "com.tencent.mm",
        "jp.naver.line.android",
        "jp.naver.line.android.lite",
        "com.viber.voip",
        "kik.android",
        "com.skype.raider",
        "com.skype.m2",
        "com.google.android.apps.dynamite",
        "com.microsoft.teams",
        "com.groupme.android",
        "network.loki.messenger",
        "ch.threema.app",
        "ch.threema.app.work",
        "im.vector.app",
        "io.element.android.x",
        "com.kakao.talk",
        "com.beeper.chat",
        "com.slack",
        "com.Slack",
        "com.wire",
        "com.zing.zalo",
        "com.imo.android.imoim"
    )

    private val PACKAGE_SEGMENT_SPLIT = Regex("[._-]")
    private val MESSAGING_PACKAGE_SEGMENTS = setOf(
        "sms",
        "mms",
        "messages",
        "messaging",
        "messenger",
        "securesms"
    )

    val VIDEO_STREAMING_PACKAGES: HashSet<String> = hashSetOf(
        "com.google.android.youtube",
        "tv.twitch.android.app"
    )

    val VIDEO_STREAMING_WEB_DOMAINS: HashSet<String> = hashSetOf(
        "youtube.com",
        "m.youtube.com",
        "youtu.be",
        "twitch.tv",
        "m.twitch.tv"
    )

    val SOCIAL_WEB_DOMAINS: HashSet<String> = hashSetOf(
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

    val SEARCH_ENGINE_DOMAINS: HashSet<String> = hashSetOf(
        "google.com",
        "bing.com",
        "duckduckgo.com",
        "search.yahoo.com",
        "yahoo.com"
    )

    val SUGGESTIVE_SEARCH_TERMS: Pattern = Pattern.compile(
        """(?i)\b(sexy|bikini|lingerie|swimsuit|swimwear|topless|thirst\s*trap|thirsttrap|underboob|sideboob|cleavage|boudoir|nude|nudes|breast|breasts|breastfeeding|boob|boobs|tits|titties)\b"""
    )

    private val SEARCH_QUERY_PARAM_REGEX = Regex("""(?i)(?:^|[?&])(q|p|query)=([^&#\s]+)""")
    private val SEARCH_URL_SIGNAL_REGEX = Regex("""(?i)(/search|/images|/videos|images\.google\.|video\.google\.|[?&](?:q|p|query)=|tbm=isch|tbm=vid|udm=2\b|udm=7\b|iax=images|ia=images|ia=videos)""")
    private val IMAGE_GRID_SEARCH_REGEX = Regex("""(?i)(tbm=isch|udm=2\b|iax=images|ia=images|/images/search|images\.google\.)""")
    val SEARCH_IMAGES_TAB_SIGNAL_REGEX = Regex("""(?i)\b(images|safe\s*search\s*(?:off|disabled)|safesearch\s*[:=]\s*off)\b""")

    val WHITESPACE_SPLIT = Regex("""\s+""")

    fun extractHostFromToken(token: String, isLowercase: Boolean = false): String? {
        var candidate = if (isLowercase) token.trim() else token.trim().lowercase()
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
     * Single-pass candidate authority host extraction across whitespace-delimited tokens.
     * Avoids redundant lowercasing when [isLowercase] is true.
     */
    fun extractHostsFromText(text: String, isLowercase: Boolean = false): List<String> {
        if (text.isBlank()) return emptyList()
        val normalized = if (isLowercase) text.trim() else text.trim().lowercase()
        if (normalized.isEmpty()) return emptyList()
        val tokens = normalized.split(WHITESPACE_SPLIT)
        val hosts = ArrayList<String>(tokens.size)
        for (token in tokens) {
            val host = extractHostFromToken(token, isLowercase = true)
            if (host != null) {
                hosts.add(host)
            }
        }
        return hosts
    }

    /**
     * O(1) dot-boundary label-walking lookup against [domainSet].
     * Returns the matched domain entry from [domainSet] (exact match or parent suffix match),
     * or null if no label suffix matches.
     */
    fun findMatchingDomainInSet(host: String, domainSet: Set<String>): String? {
        if (host.isEmpty() || domainSet.isEmpty()) return null
        var candidate = host
        while (true) {
            if (candidate in domainSet) return candidate
            val dotIdx = candidate.indexOf('.')
            if (dotIdx < 0) break
            candidate = candidate.substring(dotIdx + 1)
            if (!candidate.contains('.')) break
        }
        return null
    }

    fun hostMatchesDomainSet(host: String, domainSet: Set<String>): Boolean =
        findMatchingDomainInSet(host, domainSet) != null

    /**
     * Fast-path explicit domain matcher: checks pre-extracted [candidateHosts] via O(1)
     * [EXPLICIT_DOMAIN_SET] lookup first before falling back to [EXPLICIT_DOMAINS] regex scanning.
     */
    fun findExplicitDomainMatch(
        lowerPayload: String,
        candidateHosts: List<String> = extractHostsFromText(lowerPayload, isLowercase = true)
    ): String? {
        for (host in candidateHosts) {
            val matched = findMatchingDomainInSet(host, EXPLICIT_DOMAIN_SET)
            if (matched != null) return matched
        }
        val matcher = EXPLICIT_DOMAINS.matcher(lowerPayload)
        return if (matcher.find()) matcher.group() else null
    }

    /**
     * Returns true when the active surface is a native social app or a browser / Custom Tab
     * displaying a social-media web domain in [urlBarText].
     * Non-social apps with an embedded Ad-SDK / WebView are NOT escalated to social photo-feed
     * thresholds unless their toolbar URL belongs to [SOCIAL_WEB_DOMAINS].
     */
    fun isSocialMediaContext(
        packageName: String,
        urlBarText: String = "",
        @Suppress("UNUSED_PARAMETER") hasEmbeddedWebOrAd: Boolean = false,
        urlHosts: List<String>? = null
    ): Boolean {
        if (packageName in SOCIAL_APP_PACKAGES) {
            return true
        }
        val hosts = urlHosts ?: extractHostsFromText(urlBarText)
        for (host in hosts) {
            if (hostMatchesDomainSet(host, SOCIAL_WEB_DOMAINS)) {
                return true
            }
        }
        return false
    }

    /**
     * Returns true when the active surface is a video-streaming platform (YouTube / Twitch native or web)
     * whose titles/comments/transient frames should not use photo-feed social-shield thresholds.
     */
    fun isVideoStreamingContext(
        packageName: String,
        urlBarText: String = ""
    ): Boolean {
        if (packageName in VIDEO_STREAMING_PACKAGES) {
            return true
        }
        for (host in extractHostsFromText(urlBarText)) {
            if (hostMatchesDomainSet(host, VIDEO_STREAMING_WEB_DOMAINS)) {
                return true
            }
        }
        return false
    }

    /**
     * Returns true when the active surface is a direct messaging or chat application
     * where users can receive image attachments or media.
     */
    fun isMessagingAppContext(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        if (packageName in MESSAGING_APP_PACKAGES) {
            return true
        }
        val lower = packageName.lowercase()
        if (lower.contains("messaging") ||
            lower.contains("messenger") ||
            lower.contains("whatsapp") ||
            lower.contains("securesms") ||
            lower.contains("telegram") ||
            lower.contains("discord")
        ) {
            return true
        }
        return lower.split(PACKAGE_SEGMENT_SPLIT).any { it in MESSAGING_PACKAGE_SEGMENTS }
    }

    /**
     * Returns true for dynamic video-streaming surfaces (YouTube/Shorts, Twitch) or non-primary
     * apps scanned solely because an embedded Ad-SDK / playable ad / WebView container was detected.
     * These surfaces use 2-frame visual confirmation instead of aggressive 1-frame quadrant slicing.
     */
    fun isDynamicVideoOrPlayableAdContext(
        packageName: String,
        urlBarText: String = "",
        isPrimaryVisualPkg: Boolean = false,
        hasEmbeddedWebOrAd: Boolean = false
    ): Boolean {
        if (isVideoStreamingContext(packageName, urlBarText)) {
            return true
        }
        return !isPrimaryVisualPkg && hasEmbeddedWebOrAd
    }

    fun hasSearchEngineHost(
        urlBarText: String,
        urlHosts: List<String>? = null
    ): Boolean {
        val hosts = urlHosts ?: extractHostsFromText(urlBarText)
        for (host in hosts) {
            if (hostMatchesDomainSet(host, SEARCH_ENGINE_DOMAINS)) {
                return true
            }
        }
        return false
    }

    fun isSearchEngineQueryOrMediaUrl(
        urlBarText: String,
        urlHosts: List<String>? = null
    ): Boolean {
        if (urlBarText.isBlank()) return false
        if (!hasSearchEngineHost(urlBarText, urlHosts)) return false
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
        if ((INCOGNITO_DISMISS_ACTIONS.matcher(combined).find() &&
                !combined.lowercase().contains("firefox clears your search and browsing history")) ||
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
            lowerViewId.contains("privatebrowsingbutton") ||
            lowerViewId.contains("private_browsing_button") ||
            lowerViewId.contains("private.browsing") ||
            lowerViewId.contains("privatetabspagebutton") ||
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
        if (isSelected && (normText == "incognito tabs" || normDesc == "incognito tabs" ||
                normText == "private browsing" || normDesc == "private browsing" ||
                normText == "private mode" || normDesc == "private mode" ||
                normText == "private browsing mode" || normDesc == "private browsing mode")) {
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

    fun countDistinctMatches(pattern: Pattern, text: String, stopAt: Int): Set<String> {
        val matcher = pattern.matcher(text)
        if (!matcher.find()) return emptySet()
        val found = LinkedHashSet<String>(stopAt)
        do {
            found.add(matcher.group().lowercase())
            if (found.size >= stopAt) break
        } while (matcher.find())
        return found
    }

    fun computeCosineSimilarity(vectorA: FloatArray, vectorB: FloatArray): Float {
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

    private val VALID_DOMAIN_HOSTNAME_REGEX = Regex("""^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$""")

    fun isValidDomainHostname(host: String): Boolean {
        val normalized = host.trim().lowercase(java.util.Locale.ROOT)
        if (normalized.length !in 1..253 || !VALID_DOMAIN_HOSTNAME_REGEX.matches(normalized)) return false
        val tld = normalized.substringAfterLast('.')
        return tld.length >= 2 && tld.any { it in 'a'..'z' }
    }

    fun extractWhitelistDomainCandidate(urlOrDomain: String?, reason: String): String? {
        val isEligibleCandidate = { host: String ->
            isValidDomainHostname(host) && findExplicitDomainMatch(host, listOf(host)) == null
        }
        return urlOrDomain?.takeIf { it.isNotBlank() }?.let { extractHostsFromText(it).firstOrNull(isEligibleCandidate) }
            ?: extractHostsFromText(reason).firstOrNull(isEligibleCandidate)
    }
}
