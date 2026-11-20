package com.sentinel.edge.interceptor

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Shared styling helpers, color palette constants, and reusable View builders for
 * CapyGuard accessibility overlay views.
 */
internal object OverlayStyleHelper {

    val COLOR_BG_DARK: Int = Color.parseColor("#FA12100E")
    val COLOR_COVER_BG: Int = Color.parseColor("#F51C1917")
    val COLOR_CARD_DARK: Int = Color.parseColor("#1C1917")
    val COLOR_SURFACE_DARK: Int = Color.parseColor("#292524")
    val COLOR_AMBER_PRIMARY: Int = Color.parseColor("#D97706")
    val COLOR_AMBER_DARK: Int = Color.parseColor("#451A03")
    val COLOR_AMBER_BORDER: Int = Color.parseColor("#78350F")
    val COLOR_AMBER_TEXT: Int = Color.parseColor("#FDE68A")
    val COLOR_AMBER_ACCENT: Int = Color.parseColor("#FCD34D")
    val COLOR_AMBER_MID: Int = Color.parseColor("#F59E0B")
    val COLOR_CREAM_BG: Int = Color.parseColor("#FAF8F5")
    val COLOR_TITLE_CREAM: Int = Color.parseColor("#FEF3C7")
    val COLOR_TEXT_MUTED: Int = Color.parseColor("#A8A29E")
    val COLOR_TEXT_LIGHT: Int = Color.parseColor("#E7E5E4")
    val COLOR_HINT_MUTED: Int = Color.parseColor("#78716C")
    val COLOR_BORDER_STONE: Int = Color.parseColor("#44403C")
    val COLOR_BORDER_NEUTRAL: Int = Color.parseColor("#57534E")
    val COLOR_ERROR_RED: Int = Color.parseColor("#F87171")
    val COLOR_SUCCESS_GREEN: Int = Color.parseColor("#4ADE80")
    val COLOR_DANGER_BG: Int = Color.parseColor("#450A0A")
    val COLOR_DANGER_BORDER: Int = Color.parseColor("#991B1B")
    val COLOR_DANGER_TEXT: Int = Color.parseColor("#FECACA")

    fun dp(context: Context, value: Int): Int {
        val density = context.resources.displayMetrics.density
        return (value * density).toInt()
    }

    fun roundedBg(
        context: Context,
        fillColor: Int,
        strokeColor: Int = 0,
        strokeWidthDp: Int = 0,
        radiusDp: Int = 16
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(fillColor)
            if (strokeWidthDp > 0 && strokeColor != 0) {
                setStroke(dp(context, strokeWidthDp), strokeColor)
            }
        }
    }

    fun createBadgePill(context: Context, label: String, bottomMarginDp: Int): TextView {
        return TextView(context).apply {
            text = label
            textSize = 11f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(COLOR_AMBER_TEXT)
            background = roundedBg(
                context = context,
                fillColor = COLOR_AMBER_DARK,
                strokeColor = COLOR_AMBER_PRIMARY,
                strokeWidthDp = 1,
                radiusDp = 20
            )
            setPadding(dp(context, 14), dp(context, 6), dp(context, 14), dp(context, 6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(context, bottomMarginDp)
            }
        }
    }

    fun createArtworkCard(
        context: Context,
        drawableResId: Int,
        sizeDp: Int,
        outerRadiusDp: Int,
        innerRadiusDp: Int,
        bottomMarginDp: Int
    ): LinearLayout {
        val imageContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBg(
                context = context,
                fillColor = COLOR_CREAM_BG,
                strokeColor = COLOR_AMBER_PRIMARY,
                strokeWidthDp = 3,
                radiusDp = outerRadiusDp
            )
            setPadding(dp(context, 6), dp(context, 6), dp(context, 6), dp(context, 6))
            layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp)).apply {
                bottomMargin = dp(context, bottomMarginDp)
            }
        }

        val capyImage = ImageView(context).apply {
            setImageResource(drawableResId)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
            background = roundedBg(context = context, fillColor = COLOR_CREAM_BG, radiusDp = innerRadiusDp)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        imageContainer.addView(capyImage)
        return imageContainer
    }
}
