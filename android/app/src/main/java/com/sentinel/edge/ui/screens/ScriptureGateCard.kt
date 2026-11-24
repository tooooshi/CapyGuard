package com.sentinel.edge.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.ScriptureGateManager
import com.sentinel.edge.ui.theme.CapyGuardColors
import java.util.Locale

private data class InstalledAppEntry(
    val packageName: String,
    val label: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScriptureGateCard(
    context: Context,
    enabled: Boolean,
    gatedPackages: Set<String>,
    gatedWebsites: Set<String> = emptySet(),
    passDurationMinutes: Int,
    minReadSeconds: Int,
    todayPassages: Int,
    totalPassages: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onTogglePackage: (String, Boolean) -> Unit,
    onToggleWebsite: (String, Boolean) -> Unit = { _, _ -> },
    onSelectPassDuration: (Int) -> Unit,
    onSelectMinReadSeconds: (Int) -> Unit,
    onOpenReader: () -> Unit,
    onRevokeAllPasses: () -> Unit,
    libraryState: ScriptureLibraryState = ScriptureLibraryState(),
    libraryActions: ScriptureLibraryActions? = null
) {
    var showAppPicker by remember { mutableStateOf(false) }
    var targetTab by rememberSaveable { mutableStateOf(0) }
    var customWebsiteInput by remember { mutableStateOf("") }

    val suggestedChips = remember(gatedPackages) {
        val pm = context.packageManager
        val installedSuggested = ScriptureGateManager.SUGGESTED_DISTRACTION_APPS.filter { app ->
            try {
                pm.getPackageInfo(app.packageName, 0)
                true
            } catch (_: Exception) {
                app.packageName in gatedPackages
            }
        }
        if (installedSuggested.isNotEmpty()) {
            installedSuggested
        } else {
            ScriptureGateManager.SUGGESTED_DISTRACTION_APPS.take(5)
        }
    }

    if (showAppPicker) {
        InstalledAppPickerDialog(
            context = context,
            gatedPackages = gatedPackages,
            onTogglePackage = onTogglePackage,
            onDismiss = { showAppPicker = false }
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (enabled) CapyGuardColors.OutlineAmber else MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader(title = "📖 Scripture App Gate")

            GuardToggleRow(
                title = "Require Bible Reading Before Distraction Apps",
                subtitle = "Blocks selected apps until you read an offline Bible passage & pass a quick check.",
                checked = enabled,
                onCheckedChange = onToggleEnabled
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ZenStatPill(
                    label = "Today",
                    value = "$todayPassages",
                    accentColor = CapyGuardColors.SuccessLight,
                    modifier = Modifier.weight(1f)
                )
                ZenStatPill(
                    label = "Total Read",
                    value = "$totalPassages",
                    accentColor = CapyGuardColors.WarningText,
                    modifier = Modifier.weight(1f)
                )
                val totalGated = gatedPackages.size + gatedWebsites.size
                ZenStatPill(
                    label = "Gated Items",
                    value = "$totalGated",
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = targetTab == 0,
                    onClick = { targetTab = 0 },
                    label = { Text("Apps (${gatedPackages.size})", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = targetTab == 1,
                    onClick = { targetTab = 1 },
                    label = { Text("Websites (${gatedWebsites.size})", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.weight(1f)
                )
            }

            if (targetTab == 0) {
                Text(
                    text = "Gated Apps",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    suggestedChips.forEach { app ->
                        val isGated = app.packageName in gatedPackages
                        FilterChip(
                            selected = isGated,
                            onClick = { onTogglePackage(app.packageName, !isGated) },
                            label = { Text(app.displayName, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    val customOnly = gatedPackages.filter { pkg ->
                        ScriptureGateManager.SUGGESTED_DISTRACTION_APPS.none { it.packageName == pkg }
                    }
                    customOnly.forEach { pkg ->
                        val label = remember(pkg) {
                            try {
                                val pm = context.packageManager
                                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                            } catch (_: Exception) {
                                pkg.substringAfterLast('.')
                            }
                        }
                        FilterChip(
                            selected = true,
                            onClick = { onTogglePackage(pkg, false) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showAppPicker = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Pick Any Installed App (${gatedPackages.size} selected)")
                }
            } else {
                Text(
                    text = "Suggested Websites",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ScriptureGateManager.SUGGESTED_DISTRACTION_WEBSITES.forEach { site ->
                        val isGated = site.domain in gatedWebsites
                        FilterChip(
                            selected = isGated,
                            onClick = { onToggleWebsite(site.domain, !isGated) },
                            label = { Text(site.displayName, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customWebsiteInput,
                        onValueChange = { customWebsiteInput = it },
                        placeholder = { Text("e.g. reddit.com", style = MaterialTheme.typography.bodySmall) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Button(
                        onClick = {
                            val normalized = CustomFilterManager.normalizeDomain(customWebsiteInput)
                            if (normalized.isNotBlank() && CustomFilterManager.isDomainFormat(normalized)) {
                                onToggleWebsite(normalized, true)
                                customWebsiteInput = ""
                            }
                        },
                        enabled = customWebsiteInput.isNotBlank(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Add")
                    }
                }

                val customWebsitesOnly = gatedWebsites.filter { site ->
                    ScriptureGateManager.SUGGESTED_DISTRACTION_WEBSITES.none { it.domain == site }
                }
                if (customWebsitesOnly.isNotEmpty()) {
                    Text(
                        text = "Custom Gated Websites",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        customWebsitesOnly.forEach { domain ->
                            FilterChip(
                                selected = true,
                                onClick = { onToggleWebsite(domain, false) },
                                label = { Text(domain, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                Text(
                    text = "Visiting these websites in Chrome, Firefox, Samsung Internet, etc., will prompt the Scripture Gate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Unlock Pass Duration",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 10, 15, 30).forEach { mins ->
                        FilterChip(
                            selected = passDurationMinutes == mins,
                            onClick = { onSelectPassDuration(mins) },
                            label = { Text("${mins}m") }
                        )
                    }
                }

                Text(
                    text = "Minimum Read Timer",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15, 30, 60).forEach { secs ->
                        FilterChip(
                            selected = minReadSeconds == secs,
                            onClick = { onSelectMinReadSeconds(secs) },
                            label = { Text("${secs}s") }
                        )
                    }
                }
            }

            if (libraryActions != null) {
                ScriptureTranslationSection(state = libraryState, actions = libraryActions)
                DevotionalPackSection(state = libraryState, actions = libraryActions)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenReader,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CapyGuardColors.Primary,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("📖 Read Now", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onRevokeAllPasses,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("🔒 Lock Apps")
                }
            }
        }
    }
}

@Composable
private fun InstalledAppPickerDialog(
    context: Context,
    gatedPackages: Set<String>,
    onTogglePackage: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val allApps = remember {
        val pm = context.packageManager
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(launchIntent, 0)
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (ScriptureGateManager.isProtectedPackage(pkg)) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.ifBlank { pkg } ?: pkg
                InstalledAppEntry(pkg, label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
    }

    val filtered = remember(search, allApps) {
        val q = search.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            allApps
        } else {
            allApps.filter {
                it.label.lowercase(Locale.ROOT).contains(q) ||
                    it.packageName.lowercase(Locale.ROOT).contains(q)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Apps to Gate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search installed apps...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        val checked = app.packageName in gatedPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onTogglePackage(app.packageName, !checked) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onTogglePackage(app.packageName, it) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    app.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}
