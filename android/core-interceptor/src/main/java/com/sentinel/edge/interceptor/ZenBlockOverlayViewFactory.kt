package com.sentinel.edge.interceptor

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/**
 * View builders for the fullscreen Capybara Zen Shield overlay and targeted element covers.
 */
internal object ZenBlockOverlayViewFactory {

    data class ZenOverlayActions(
        val onCleanSafeTab: () -> Unit,
        val onAllowTemporarily: () -> Unit,
        val onConfirmNsfw: (onFeedbackMessage: (String) -> Unit) -> Unit,
        val onOpenCapyGuard: () -> Unit,
        val onReturnHome: () -> Unit
    )

    fun createElementCoverView(context: Context, widthPx: Int, heightPx: Int): View {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_COVER_BG,
                strokeColor = OverlayStyleHelper.COLOR_AMBER_PRIMARY,
                strokeWidthDp = 2,
                radiusDp = 16
            )
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
            val pad = OverlayStyleHelper.dp(context, 6)
            setPadding(pad, pad, pad, pad)
        }

        val imgSize = (minOf(widthPx, heightPx) * 0.55f)
            .toInt()
            .coerceIn(OverlayStyleHelper.dp(context, 32), OverlayStyleHelper.dp(context, 110))
        val capyImage = ImageView(context).apply {
            setImageResource(R.drawable.capybara_zen_guardian)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_CREAM_BG,
                radiusDp = 14
            )
            layoutParams = LinearLayout.LayoutParams(imgSize, imgSize)
        }
        container.addView(capyImage)

        val minPillHeightPx = OverlayStyleHelper.dp(context, ElementCoverLayout.ZEN_COVER_PILL_MIN_HEIGHT_DP)
        if (ElementCoverLayout.shouldShowZenCoverPill(heightPx, minPillHeightPx)) {
            val pill = TextView(context).apply {
                text = "ZEN COVER"
                textSize = 10f
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(OverlayStyleHelper.COLOR_AMBER_TEXT)
                background = OverlayStyleHelper.roundedBg(
                    context = context,
                    fillColor = OverlayStyleHelper.COLOR_AMBER_DARK,
                    strokeColor = OverlayStyleHelper.COLOR_AMBER_PRIMARY,
                    strokeWidthDp = 1,
                    radiusDp = 12
                )
                setPadding(
                    OverlayStyleHelper.dp(context, 8),
                    OverlayStyleHelper.dp(context, 2),
                    OverlayStyleHelper.dp(context, 8),
                    OverlayStyleHelper.dp(context, 2)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = OverlayStyleHelper.dp(context, 6)
                }
            }
            container.addView(pill)
        }

        return container
    }

    fun createZenOverlayView(
        context: Context,
        reason: String,
        sourcePackage: String,
        similarityScore: Float,
        isBrowser: Boolean,
        allowFalsePositiveFeedback: Boolean,
        actions: ZenOverlayActions
    ): View {
        val scrollRoot = ScrollView(context).apply {
            setBackgroundColor(OverlayStyleHelper.COLOR_BG_DARK)
            isFillViewport = true
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(
                OverlayStyleHelper.dp(context, 24),
                OverlayStyleHelper.dp(context, 40),
                OverlayStyleHelper.dp(context, 24),
                OverlayStyleHelper.dp(context, 36)
            )
        }

        addHeaderSection(context, root)
        root.addView(buildDetailCard(context, reason, sourcePackage, similarityScore))

        val feedbackToast = TextView(context).apply {
            text = ""
            textSize = 12f
            setTextColor(OverlayStyleHelper.COLOR_SUCCESS_GREEN)
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 12) }
        }
        root.addView(feedbackToast)

        root.addView(buildSafeTabButton(context, isBrowser, actions.onCleanSafeTab))
        root.addView(
            buildCalibrationRow(
                context = context,
                allowFalsePositiveFeedback = allowFalsePositiveFeedback,
                onAllowTemporarily = actions.onAllowTemporarily,
                onConfirmNsfw = {
                    actions.onConfirmNsfw { message ->
                        feedbackToast.text = message
                        feedbackToast.visibility = View.VISIBLE
                    }
                }
            )
        )
        root.addView(buildBottomActionRow(context, actions.onOpenCapyGuard, actions.onReturnHome))

        scrollRoot.addView(root)
        return scrollRoot
    }

    private fun addHeaderSection(context: Context, root: LinearLayout) {
        root.addView(OverlayStyleHelper.createBadgePill(context, "🍊 CAPYGUARD ZEN SHIELD", bottomMarginDp = 18))
        root.addView(
            OverlayStyleHelper.createArtworkCard(
                context = context,
                drawableResId = R.drawable.capybara_zen_guardian,
                sizeDp = 150,
                outerRadiusDp = 28,
                innerRadiusDp = 22,
                bottomMarginDp = 18
            )
        )

        val title = TextView(context).apply {
            text = "Hold on friend, let's stay chill."
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(OverlayStyleHelper.COLOR_TITLE_CREAM)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 8) }
        }
        root.addView(title)

        val desc = TextView(context).apply {
            text = "CapyGuard Zen Shield paused this page to protect your focus and peace of mind."
            textSize = 14f
            setTextColor(OverlayStyleHelper.COLOR_TEXT_MUTED)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 20) }
        }
        root.addView(desc)
    }

    private fun buildDetailCard(
        context: Context,
        reason: String,
        sourcePackage: String,
        similarityScore: Float
    ): LinearLayout {
        val detailBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_CARD_DARK,
                strokeColor = OverlayStyleHelper.COLOR_BORDER_STONE,
                strokeWidthDp = 1,
                radiusDp = 16
            )
            setPadding(
                OverlayStyleHelper.dp(context, 16),
                OverlayStyleHelper.dp(context, 14),
                OverlayStyleHelper.dp(context, 16),
                OverlayStyleHelper.dp(context, 14)
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 20) }
        }

        val reasonLabel = TextView(context).apply {
            text = "Trigger: $reason"
            textSize = 13f
            setTextColor(OverlayStyleHelper.COLOR_AMBER_ACCENT)
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        }
        detailBox.addView(reasonLabel)

        val pkgLabel = TextView(context).apply {
            text = "Source App: $sourcePackage"
            textSize = 12f
            setTextColor(OverlayStyleHelper.COLOR_TEXT_MUTED)
            setTypeface(Typeface.MONOSPACE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = OverlayStyleHelper.dp(context, 4) }
        }
        detailBox.addView(pkgLabel)

        if (similarityScore > 0f) {
            val formattedPercent = String.format(Locale.US, "%.1f", similarityScore * 100)
            val simLabel = TextView(context).apply {
                text = "Vector Memory Match: $formattedPercent%"
                textSize = 12f
                setTextColor(OverlayStyleHelper.COLOR_AMBER_MID)
                setTypeface(Typeface.MONOSPACE)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = OverlayStyleHelper.dp(context, 4) }
            }
            detailBox.addView(simLabel)
        }
        return detailBox
    }

    private fun buildSafeTabButton(
        context: Context,
        isBrowser: Boolean,
        onCleanSafeTab: () -> Unit
    ): Button {
        return Button(context).apply {
            text = if (isBrowser) "✨ Clean Tab & Open Safe Page" else "✨ Open Clean Safe Tab"
            isAllCaps = false
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_AMBER_PRIMARY,
                radiusDp = 12
            )
            setOnClickListener { onCleanSafeTab() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                OverlayStyleHelper.dp(context, 48)
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 10) }
        }
    }

    private fun buildCalibrationRow(
        context: Context,
        allowFalsePositiveFeedback: Boolean,
        onAllowTemporarily: () -> Unit,
        onConfirmNsfw: () -> Unit
    ): LinearLayout {
        val calibrationRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 10) }
        }

        if (allowFalsePositiveFeedback) {
            val notNsfwBtn = Button(context).apply {
                text = "Not NSFW (Allow)"
                isAllCaps = false
                textSize = 12f
                setTextColor(OverlayStyleHelper.COLOR_TEXT_LIGHT)
                background = OverlayStyleHelper.roundedBg(
                    context = context,
                    fillColor = OverlayStyleHelper.COLOR_SURFACE_DARK,
                    strokeColor = OverlayStyleHelper.COLOR_BORDER_NEUTRAL,
                    strokeWidthDp = 1,
                    radiusDp = 10
                )
                setOnClickListener { onAllowTemporarily() }
                layoutParams = LinearLayout.LayoutParams(0, OverlayStyleHelper.dp(context, 48), 1f).apply {
                    rightMargin = OverlayStyleHelper.dp(context, 6)
                }
            }
            calibrationRow.addView(notNsfwBtn)
        }

        val confirmNsfwBtn = Button(context).apply {
            text = "Definitely NSFW"
            isAllCaps = false
            textSize = 12f
            setTextColor(OverlayStyleHelper.COLOR_DANGER_TEXT)
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_DANGER_BG,
                strokeColor = OverlayStyleHelper.COLOR_DANGER_BORDER,
                strokeWidthDp = 1,
                radiusDp = 10
            )
            setOnClickListener { onConfirmNsfw() }
            layoutParams = LinearLayout.LayoutParams(0, OverlayStyleHelper.dp(context, 48), 1f).apply {
                leftMargin = OverlayStyleHelper.dp(context, 6)
            }
        }
        calibrationRow.addView(confirmNsfwBtn)
        return calibrationRow
    }

    private fun buildBottomActionRow(
        context: Context,
        onOpenCapyGuard: () -> Unit,
        onReturnHome: () -> Unit
    ): LinearLayout {
        val bottomRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val reviewInAppBtn = Button(context).apply {
            text = "Open CapyGuard"
            isAllCaps = false
            textSize = 12f
            setTextColor(OverlayStyleHelper.COLOR_AMBER_TEXT)
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_CARD_DARK,
                strokeColor = OverlayStyleHelper.COLOR_AMBER_BORDER,
                strokeWidthDp = 1,
                radiusDp = 10
            )
            setOnClickListener { onOpenCapyGuard() }
            layoutParams = LinearLayout.LayoutParams(0, OverlayStyleHelper.dp(context, 48), 1f).apply {
                rightMargin = OverlayStyleHelper.dp(context, 6)
            }
        }
        bottomRow.addView(reviewInAppBtn)

        val homeBtn = Button(context).apply {
            text = "Return to Home"
            isAllCaps = false
            textSize = 12f
            setTextColor(OverlayStyleHelper.COLOR_TEXT_MUTED)
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_CARD_DARK,
                strokeColor = OverlayStyleHelper.COLOR_SURFACE_DARK,
                strokeWidthDp = 1,
                radiusDp = 10
            )
            setOnClickListener { onReturnHome() }
            layoutParams = LinearLayout.LayoutParams(0, OverlayStyleHelper.dp(context, 48), 1f).apply {
                leftMargin = OverlayStyleHelper.dp(context, 6)
            }
        }
        bottomRow.addView(homeBtn)
        return bottomRow
    }
}
