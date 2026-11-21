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

        val EXPLICIT_DOMAINS: Pattern get() = DecisionPatterns.EXPLICIT_DOMAINS
        val EXPLICIT_KEYWORDS: Pattern get() = DecisionPatterns.EXPLICIT_KEYWORDS
        val HIGH_CONFIDENCE_ADULT_PHRASES: Pattern get() = DecisionPatterns.HIGH_CONFIDENCE_ADULT_PHRASES
        val SOCIAL_NSFW_SUBPATHS: Pattern get() = DecisionPatterns.SOCIAL_NSFW_SUBPATHS
        val REDDIT_NSFW_PATTERNS: Pattern get() = DecisionPatterns.REDDIT_NSFW_PATTERNS
        val META_AI_REVEALING_ALT_TEXT: Pattern get() = DecisionPatterns.META_AI_REVEALING_ALT_TEXT
        val SOCIAL_REVEALING_TRIGGERS: Pattern get() = DecisionPatterns.SOCIAL_REVEALING_TRIGGERS
        val SOCIAL_APP_PACKAGES: Set<String> get() = DecisionPatterns.SOCIAL_APP_PACKAGES
        val BROWSER_PACKAGES: Set<String> get() = DecisionPatterns.BROWSER_PACKAGES
        val SOCIAL_WEB_DOMAINS: Set<String> get() = DecisionPatterns.SOCIAL_WEB_DOMAINS
        val VIDEO_STREAMING_PACKAGES: Set<String> get() = DecisionPatterns.VIDEO_STREAMING_PACKAGES
        val VIDEO_STREAMING_WEB_DOMAINS: Set<String> get() = DecisionPatterns.VIDEO_STREAMING_WEB_DOMAINS
        val SEARCH_ENGINE_DOMAINS: Set<String> get() = DecisionPatterns.SEARCH_ENGINE_DOMAINS
        val SUGGESTIVE_SEARCH_TERMS: Pattern get() = DecisionPatterns.SUGGESTIVE_SEARCH_TERMS

        private val NIGHT_OWL_RISK_TERMS: Pattern get() = DecisionPatterns.NIGHT_OWL_RISK_TERMS
        private val CONVERSATIONAL_FILTER_CONTEXT: Pattern get() = DecisionPatterns.CONVERSATIONAL_FILTER_CONTEXT
        private val SEARCH_IMAGES_TAB_SIGNAL_REGEX: Regex get() = DecisionPatterns.SEARCH_IMAGES_TAB_SIGNAL_REGEX
        private val WHITESPACE_SPLIT: Regex get() = DecisionPatterns.WHITESPACE_SPLIT

        private fun extractHostFromToken(token: String): String? =
            DecisionPatterns.extractHostFromToken(token)

        private fun hasSearchEngineHost(urlBarText: String): Boolean =
            DecisionPatterns.hasSearchEngineHost(urlBarText)

        fun isSocialMediaContext(
            packageName: String,
            urlBarText: String = "",
            hasEmbeddedWebOrAd: Boolean = false
        ): Boolean =
            DecisionPatterns.isSocialMediaContext(packageName, urlBarText, hasEmbeddedWebOrAd)

        fun isVideoStreamingContext(
            packageName: String,
            urlBarText: String = ""
        ): Boolean =
            DecisionPatterns.isVideoStreamingContext(packageName, urlBarText)

        fun isSearchEngineQueryOrMediaUrl(urlBarText: String): Boolean =
            DecisionPatterns.isSearchEngineQueryOrMediaUrl(urlBarText)

        fun isImageGridSearchUrl(urlBarText: String): Boolean =
            DecisionPatterns.isImageGridSearchUrl(urlBarText)

        fun extractSearchQueryText(urlBarText: String): String =
            DecisionPatterns.extractSearchQueryText(urlBarText)

        fun isIncognitoLaunchClick(
            nodeText: String,
            nodeDesc: String,
            viewId: String,
            inWebView: Boolean = false
        ): Boolean =
            DecisionPatterns.isIncognitoLaunchClick(nodeText, nodeDesc, viewId, inWebView)

        fun isActiveIncognitoNode(
            nodeText: String,
            nodeDesc: String,
            viewId: String,
            isSelected: Boolean = false,
            inWebView: Boolean = false
        ): Boolean =
            DecisionPatterns.isActiveIncognitoNode(nodeText, nodeDesc, viewId, isSelected, inWebView)

        fun isBrowserOverflowMenu(windowText: String): Boolean =
            DecisionPatterns.isBrowserOverflowMenu(windowText)

        fun isBrowserPasswordOrPaymentScreen(windowText: String): Boolean =
            DecisionPatterns.isBrowserPasswordOrPaymentScreen(windowText)

        fun isEmbeddedWebViewOrAdNode(className: String, viewId: String, nodeDesc: String = ""): Boolean =
            DecisionPatterns.isEmbeddedWebViewOrAdNode(className, viewId, nodeDesc)

        private fun countDistinctMatches(pattern: Pattern, text: String, stopAt: Int): Set<String> =
            DecisionPatterns.countDistinctMatches(pattern, text, stopAt)

        private fun computeCosineSimilarity(vectorA: FloatArray, vectorB: FloatArray): Float =
            DecisionPatterns.computeCosineSimilarity(vectorA, vectorB)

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

                    val isVideoStreamingApp = isVideoStreamingContext(currentPackage, urlBarText)
                    if (isSocialApp && !isVideoStreamingApp) {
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
            val isVideoStreaming = isVideoStreamingContext(sourcePackage, urlBarText)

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

            val revealingThreshold = when {
                isVideoStreaming -> 0.68f
                isSocialApp || isImageGridSearchUrl(urlBarText) -> 0.55f
                else -> 0.68f
            }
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
        hasEmbeddedWebOrAd: Boolean = false,
        useDHashCache: Boolean = true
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
        val classification = tfliteEngine.classifyFrame(
            screenBitmap = screenBitmap,
            allowFastGate = true,
            useDHashCache = useDHashCache
        )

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
