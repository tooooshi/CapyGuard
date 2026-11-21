package com.sentinel.edge.interceptor

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * View builder for the No-ADB Settings Self-Defense Partner PIN overlay.
 */
internal object SettingsTamperOverlayViewFactory {

    fun createSettingsTamperView(
        context: Context,
        partnerName: String,
        tamperReason: String,
        onStayStrong: () -> Unit,
        onVerifyPin: (String) -> String?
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
                OverlayStyleHelper.dp(context, 36),
                OverlayStyleHelper.dp(context, 24),
                OverlayStyleHelper.dp(context, 36)
            )
        }

        addHeader(context, root, partnerName, tamperReason)
        addPinControls(context, root, partnerName, onStayStrong, onVerifyPin)

        scrollRoot.addView(root)
        return scrollRoot
    }

    private fun addHeader(
        context: Context,
        root: LinearLayout,
        partnerName: String,
        tamperReason: String
    ) {
        root.addView(
            OverlayStyleHelper.createBadgePill(context, "🔒 ACCOUNTABILITY SELF-DEFENSE", bottomMarginDp = 16)
        )
        root.addView(
            OverlayStyleHelper.createArtworkCard(
                context = context,
                drawableResId = R.drawable.capybara_shield_emblem,
                sizeDp = 130,
                outerRadiusDp = 26,
                innerRadiusDp = 20,
                bottomMarginDp = 16
            )
        )

        val title = TextView(context).apply {
            text = "Protected by $partnerName"
            textSize = 21f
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
            text = "CapyGuard Settings Self-Defense paused '$tamperReason'. Hand your phone to $partnerName to enter their passcode if you need to modify or uninstall CapyGuard."
            textSize = 13f
            setTextColor(OverlayStyleHelper.COLOR_TEXT_MUTED)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 18) }
        }
        root.addView(desc)
    }

    private fun addPinControls(
        context: Context,
        root: LinearLayout,
        partnerName: String,
        onStayStrong: () -> Unit,
        onVerifyPin: (String) -> String?
    ) {
        val pinInput = EditText(context).apply {
            hint = "Enter $partnerName's 4–6 Digit PIN"
            setHintTextColor(OverlayStyleHelper.COLOR_HINT_MUTED)
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_CARD_DARK,
                strokeColor = OverlayStyleHelper.COLOR_AMBER_PRIMARY,
                strokeWidthDp = 1,
                radiusDp = 12
            )
            setPadding(
                OverlayStyleHelper.dp(context, 16),
                OverlayStyleHelper.dp(context, 12),
                OverlayStyleHelper.dp(context, 16),
                OverlayStyleHelper.dp(context, 12)
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 10) }
        }
        root.addView(pinInput)

        val errorLabel = TextView(context).apply {
            text = ""
            textSize = 12f
            setTextColor(OverlayStyleHelper.COLOR_ERROR_RED)
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 10) }
        }
        root.addView(errorLabel)

        val stayStrongBtn = Button(context).apply {
            text = "🍊 Stay Strong & Return Home"
            isAllCaps = false
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_AMBER_PRIMARY,
                radiusDp = 12
            )
            setOnClickListener { onStayStrong() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                OverlayStyleHelper.dp(context, 48)
            ).apply { bottomMargin = OverlayStyleHelper.dp(context, 10) }
        }
        root.addView(stayStrongBtn)

        val unlockBtn = Button(context).apply {
            text = "Verify Partner PIN & Unlock"
            isAllCaps = false
            textSize = 13f
            setTextColor(OverlayStyleHelper.COLOR_AMBER_TEXT)
            background = OverlayStyleHelper.roundedBg(
                context = context,
                fillColor = OverlayStyleHelper.COLOR_SURFACE_DARK,
                strokeColor = OverlayStyleHelper.COLOR_AMBER_BORDER,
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
                val errorMessage = onVerifyPin(pin)
                if (errorMessage != null) {
                    errorLabel.text = errorMessage
                    errorLabel.visibility = View.VISIBLE
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                OverlayStyleHelper.dp(context, 48)
            )
        }
        root.addView(unlockBtn)
    }
}
