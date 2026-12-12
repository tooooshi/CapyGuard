package com.sentinel.edge.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sentinel.edge.R
import com.sentinel.edge.decision.LastBlockedItem
import com.sentinel.edge.decision.ZenStats
import com.sentinel.edge.ui.DashboardSystemUtils
import com.sentinel.edge.ui.theme.CapyGuardColors

@Composable
fun ShieldTab(
    context: Context,
    isA11yActive: Boolean,
    isBatteryUnrestricted: Boolean,
    zenStats: ZenStats,
    vectorCount: Int,
    socialFeedShieldEnabled: Boolean,
    targetedElementCoverEnabled: Boolean,
    incognitoGuardEnabled: Boolean,
    settingsSelfDefenseEnabled: Boolean,
    nightOwlModeEnabled: Boolean,
    isNightWatchActiveNow: Boolean,
    lastBlocked: LastBlockedItem?,
    scriptureGateEnabled: Boolean,
    scriptureGatedPackages: Set<String>,
    scriptureGatedWebsites: Set<String> = emptySet(),
    scripturePassDurationMinutes: Int,
    scriptureMinReadSeconds: Int,
    scriptureTodayPassages: Int,
    scriptureTotalPassages: Int,
    onToggleSocialFeedShield: (Boolean) -> Unit,
    onToggleTargetedElementCover: (Boolean) -> Unit,
    onToggleIncognitoGuard: (Boolean) -> Unit,
    onToggleSettingsSelfDefense: (Boolean) -> Unit,
    onToggleNightOwlMode: (Boolean) -> Unit,
    onToggleScriptureGate: (Boolean) -> Unit,
    onToggleScriptureGatedPackage: (String, Boolean) -> Unit,
    onToggleScriptureGatedWebsite: (String, Boolean) -> Unit = { _, _ -> },
    onSelectScripturePassDuration: (Int) -> Unit,
    onSelectScriptureMinReadSeconds: (Int) -> Unit,
    onOpenScriptureReader: () -> Unit,
    onRevokeAllScripturePasses: () -> Unit,
    onOpenFeedbackDialog: () -> Unit,
    onShowMessage: (String) -> Unit,
    scriptureLibraryState: ScriptureLibraryState = ScriptureLibraryState(),
    scriptureLibraryActions: ScriptureLibraryActions? = null
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Pinned Setup Checklist when permissions are incomplete
        if (!isA11yActive || !isBatteryUnrestricted) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = "Setup required",
                                tint = CapyGuardColors.WarningText,
                                modifier = Modifier.size(20.dp)
                            )
                            SectionHeader(
                                title = "Finish Setup to Activate Shield",
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Complete these quick steps so CapyGuard can protect your screen reliably.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        if (!isA11yActive) {
                            val isSettingOn = DashboardSystemUtils.isAccessibilityServiceSettingEnabled(context)
                            Button(
                                onClick = {
                                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    context.startActivity(intent)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = if (isSettingOn) {
                                        "1. Re-enable Screen Shield (Toggle Off & On)"
                                    } else {
                                        "1. Enable Screen Shield in Settings"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        if (!isBatteryUnrestricted) {
                            OutlinedButton(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                        }
                                        try {
                                            context.startActivity(intent)
                                        } catch (_: Exception) {
                                            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                            context.startActivity(fallback)
                                        }
                                    }
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = if (!isA11yActive) "2. Allow Unrestricted Battery" else "Allow Unrestricted Battery",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CapyGuardColors.WarningText
                                )
                            }
                        }
                    }
                }
            }
        }

        // 1. Capybara Zen Hero Banner & Streak Stats
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, CapyGuardColors.OutlineAmber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.capybara_zen_guardian),
                            contentDescription = "Capybara Zen Guardian",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            SectionHeader(title = "Peace & Focus Mode")
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Staying chill and mindful. Blocked tabs redirect to a clean safe page automatically.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ZenStatPill(
                            label = "Zen Streak",
                            value = "Day ${zenStats.streakDays}",
                            accentColor = CapyGuardColors.WarningLight,
                            modifier = Modifier.weight(1f)
                        )
                        ZenStatPill(
                            label = "Blocked Today",
                            value = "${zenStats.todayInterceptions}",
                            accentColor = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        ZenStatPill(
                            label = "Learned",
                            value = "$vectorCount",
                            accentColor = CapyGuardColors.SuccessLight,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 2. Screen Inspection Shield Status
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (isA11yActive) CapyGuardColors.SuccessBorder else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SectionHeader(title = "Screen Inspection Shield")
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isA11yActive) CapyGuardColors.SuccessLight else CapyGuardColors.WarningLight
                                    )
                                    .semantics {
                                        contentDescription = if (isA11yActive) "Shield active" else "Shield needs setup"
                                    }
                            )
                            Text(
                                text = if (isA11yActive) "Active" else "Action Needed",
                                color = if (isA11yActive) CapyGuardColors.SuccessLight else CapyGuardColors.WarningLight,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = if (isA11yActive) {
                            "CapyGuard is actively guarding your screen in browsers and social apps."
                        } else if (DashboardSystemUtils.isAccessibilityServiceSettingEnabled(context)) {
                            "Accessibility permission is granted, but the service was interrupted (e.g. after a system update). Toggle CapyGuard off and back on in Settings to restore active protection."
                        } else {
                            "Turn on CapyGuard in Android Accessibility Settings to enable real-time protection."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (isA11yActive && isBatteryUnrestricted) {
                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = {
                                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                                context.startActivity(intent)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Manage Accessibility Settings",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = {
                                onShowMessage("Battery is already Unrestricted — CapyGuard stays awake 24/7.")
                            },
                            border = BorderStroke(1.dp, CapyGuardColors.SuccessBorder),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = CapyGuardColors.SuccessLight,
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 4.dp)
                            )
                            Text(
                                text = "Battery Unrestricted (Anti-Sleep Active)",
                                style = MaterialTheme.typography.labelMedium,
                                color = CapyGuardColors.SuccessLight
                            )
                        }
                    }
                }
            }
        }

        // 3. Core Protection Toggles
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, CapyGuardColors.OutlineAmber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SectionHeader(title = "Core Protection")
                        Text(
                            text = if (isNightWatchActiveNow) "NIGHT WATCH ON" else "ACTIVE",
                            color = if (isNightWatchActiveNow) CapyGuardColors.WarningText else CapyGuardColors.SuccessLight,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Runs 100% on your device. When Partner Lock is on, turning these off requires your partner's PIN.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    GuardToggleRow(
                        title = "Adult & Social Feed Filter",
                        subtitle = "Blocks explicit sites and revealing posts on Instagram, Facebook, and TikTok.",
                        checked = socialFeedShieldEnabled,
                        onCheckedChange = onToggleSocialFeedShield
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    GuardToggleRow(
                        title = "Targeted Capybara Cover",
                        subtitle = "Covers flagged images in feeds and search results with a capybara so you can keep scrolling.",
                        checked = targetedElementCoverEnabled,
                        onCheckedChange = onToggleTargetedElementCover
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    GuardToggleRow(
                        title = "Block Private & Incognito Tabs",
                        subtitle = "Detects Chrome, Brave, Firefox, and Samsung private tabs and redirects to a safe tab.",
                        checked = incognitoGuardEnabled,
                        onCheckedChange = onToggleIncognitoGuard
                    )

                    if (!incognitoGuardEnabled) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Private tabs allowed. Screen scanning cannot see inside private tabs due to Android OS security. DNS and URL filters remain active.",
                                color = CapyGuardColors.WarningText,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    GuardToggleRow(
                        title = "Night Owl Mode (11 PM – 6 AM)",
                        subtitle = "Applies stricter visual and keyword protection late at night.",
                        checked = nightOwlModeEnabled,
                        onCheckedChange = onToggleNightOwlMode
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    GuardToggleRow(
                        title = "Settings Lock",
                        subtitle = "Blocks uninstalling or disabling CapyGuard in Android Settings without your partner's PIN.",
                        checked = settingsSelfDefenseEnabled,
                        onCheckedChange = onToggleSettingsSelfDefense
                    )
                }
            }
        }

        // 4. Scripture-Gated App Blocker
        item {
            ScriptureGateCard(
                context = context,
                enabled = scriptureGateEnabled,
                gatedPackages = scriptureGatedPackages,
                gatedWebsites = scriptureGatedWebsites,
                passDurationMinutes = scripturePassDurationMinutes,
                minReadSeconds = scriptureMinReadSeconds,
                todayPassages = scriptureTodayPassages,
                totalPassages = scriptureTotalPassages,
                onToggleEnabled = onToggleScriptureGate,
                onTogglePackage = onToggleScriptureGatedPackage,
                onToggleWebsite = onToggleScriptureGatedWebsite,
                onSelectPassDuration = onSelectScripturePassDuration,
                onSelectMinReadSeconds = onSelectScriptureMinReadSeconds,
                onOpenReader = onOpenScriptureReader,
                onRevokeAllPasses = onRevokeAllScripturePasses,
                libraryState = scriptureLibraryState,
                libraryActions = scriptureLibraryActions
            )
        }

        // 5. Recent Block Compact Summary
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    SectionHeader(title = "Recent Block")
                    Spacer(modifier = Modifier.height(8.dp))

                    if (lastBlocked != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "App: ${lastBlocked.appLabel ?: lastBlocked.sourcePackage}",
                                    fontSize = 12.sp,
                                    color = CapyGuardColors.WarningText,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (!lastBlocked.urlOrDomain.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Site: ${lastBlocked.urlOrDomain}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.tertiary,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = lastBlocked.reason,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!lastBlocked.matchedSnippet.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Matched: \"${lastBlocked.matchedSnippet}\"",
                                        fontSize = 11.sp,
                                        color = CapyGuardColors.OnSurfaceSubtle,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onOpenFeedbackDialog,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Review & Calibrate",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    } else {
                        Text(
                            text = "No blocks recorded yet during this session. Your browsing is clear and chill!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
