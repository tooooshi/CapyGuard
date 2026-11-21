package com.sentinel.edge.interceptor

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Builds the fullscreen Scripture-Gated App Blocker overlay shown when a user opens
 * a gated distraction app before completing a short offline Bible reading.
 */
internal object ScriptureGateOverlayViewFactory {

    fun createScriptureGateView(
        context: Context,
        appLabel: String,
        passDurationMinutes: Int,
        minReadSeconds: Int,
        onReadScripture: () -> Unit,
        onReturnHome: () -> Unit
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

        root.addView(OverlayStyleHelper.createBadgePill(context, "📖 SCRIPTURE APP GATE", 18))
        root.addView(
            OverlayStyleHelper.createArtworkCard(
                context = context,
                drawableResId = R.drawable.capybara_zen_guardian,
                sizeDp = 160,
                outerRadiusDp = 26,
                innerRadiusDp = 22,
                bottomMarginDp = 20
            )
        )

        val title = TextView(context).apply {
            text = "Pause & Read Scripture First"
            textSize = 23f
            setTypeface(null, Typeface.BOLD)
            setTextColor(OverlayStyleHelper.COLOR_TITLE_CREAM)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 8) }
        }
        root.addView(title)

        val subtitle = TextView(context).apply {
            text = "$appLabel is gated by CapyGuard.\nComplete a short ${minReadSeconds}s Bible reading to unlock a $passDurationMinutes-minute pass."
            textSize = 14f
            setTextColor(OverlayStyleHelper.COLOR_TEXT_MUTED)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.3f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 24) }
        }
        root.addView(subtitle)

        val readBtn = Button(context).apply {
            text = "📖  Read Scripture to Unlock"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            isAllCaps = false
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_AMBER_PRIMARY,
                radiusDp = 14
            )
            setPadding(
                OverlayStyleHelper.dp(context, 20),
                OverlayStyleHelper.dp(context, 15),
                OverlayStyleHelper.dp(context, 20),
                OverlayStyleHelper.dp(context, 15)
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 12) }
            setOnClickListener { onReadScripture() }
        }
        root.addView(readBtn)

        val homeBtn = Button(context).apply {
            text = "🏠  Stay Off & Return Home"
            textSize = 14f
            setTextColor(OverlayStyleHelper.COLOR_TEXT_LIGHT)
            isAllCaps = false
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_SURFACE_DARK,
                strokeColor = OverlayStyleHelper.COLOR_BORDER_NEUTRAL,
                strokeWidthDp = 1,
                radiusDp = 12
            )
            setPadding(
                OverlayStyleHelper.dp(context, 16),
                OverlayStyleHelper.dp(context, 13),
                OverlayStyleHelper.dp(context, 16),
                OverlayStyleHelper.dp(context, 13)
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { onReturnHome() }
        }
        root.addView(homeBtn)

        scrollRoot.addView(root)
        return scrollRoot
    }
}
