package com.sentinel.edge.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.sentinel.edge.decision.DevotionalPack
import com.sentinel.edge.decision.DevotionalRepository
import com.sentinel.edge.decision.ScriptureTranslationCatalog
import com.sentinel.edge.decision.ScriptureTranslationSource
import com.sentinel.edge.ui.theme.CapyGuardColors

data class ScriptureLibraryState(
    val selectedTranslationId: String = ScriptureTranslationCatalog.ID_BBE,
    val downloadedTranslations: Set<String> = setOf(ScriptureTranslationCatalog.ID_BBE),
    val esvApiKey: String = "",
    val esvCachedVerses: Int = 0,
    val selectedDevotionalId: String = "",
    val installedDevotionals: List<DevotionalPack> = emptyList(),
    val isLibraryBusy: Boolean = false,
    val downloadProgressText: String? = null
)

data class ScriptureLibraryActions(
    val onSelectTranslation: (String) -> Unit,
    val onDownloadTranslation: (String) -> Unit,
    val onRemoveTranslation: (String) -> Unit,
    val onSaveEsvApiKey: (String) -> Unit,
    val onClearEsvCache: () -> Unit,
    val onSelectDevotional: (String) -> Unit,
    val onDownloadCuratedDevotional: (String) -> Unit,
    val onImportDevotionalUrl: (String) -> Unit,
    val onImportDevotionalJson: (String) -> Unit,
    val onRemoveDevotional: (String) -> Unit
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScriptureTranslationSection(
    state: ScriptureLibraryState,
    actions: ScriptureLibraryActions
) {
    val activeInfo = ScriptureTranslationCatalog.findById(state.selectedTranslationId)
    var keyDraft by remember(state.esvApiKey) { mutableStateOf(state.esvApiKey) }
    var showKey by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Bible Translation",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ScriptureTranslationCatalog.ALL.forEach { info ->
                val isSelected = state.selectedTranslationId == info.id
                val isCached = info.id in state.downloadedTranslations
                val badge = when {
                    info.source == ScriptureTranslationSource.BUNDLED_ASSET -> " ✓"
                    info.source == ScriptureTranslationSource.ESV_BYOK_API -> " (BYOK)"
                    isCached -> " ✓"
                    else -> ""
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { actions.onSelectTranslation(info.id) },
                    label = { Text("${info.code}$badge", style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        Text(
            text = "${activeInfo.name} • ${activeInfo.licenseNote}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (state.downloadProgressText != null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                text = state.downloadProgressText,
                style = MaterialTheme.typography.labelSmall,
                color = CapyGuardColors.WarningText
            )
        }

        if (activeInfo.source == ScriptureTranslationSource.PUBLIC_DOMAIN_DOWNLOAD) {
            val isDownloaded = activeInfo.id in state.downloadedTranslations
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isDownloaded) {
                    OutlinedButton(
                        onClick = { actions.onDownloadTranslation(activeInfo.id) },
                        enabled = !state.isLibraryBusy,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Download ${activeInfo.code} Offline")
                    }
                } else {
                    OutlinedButton(
                        onClick = { actions.onRemoveTranslation(activeInfo.id) },
                        enabled = !state.isLibraryBusy,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Remove ${activeInfo.code} Cache")
                    }
                }
            }
        }

        if (activeInfo.source == ScriptureTranslationSource.ESV_BYOK_API) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = { keyDraft = it },
                        label = { Text("ESV API Key (api.esv.org)") },
                        placeholder = { Text("Paste your personal ESV API token") },
                        singleLine = true,
                        visualTransformation = if (showKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { showKey = !showKey }) {
                            Text(if (showKey) "Hide Key" else "Show Key")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = actions.onClearEsvCache) {
                                Text("Clear (${state.esvCachedVerses}/500)")
                            }
                            OutlinedButton(onClick = { actions.onSaveEsvApiKey(keyDraft) }) {
                                Text("Save Key")
                            }
                        }
                    }
                    Text(
                        text = ScriptureTranslationCatalog.ESV_COPYRIGHT_NOTICE,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun DevotionalPackSection(
    state: ScriptureLibraryState,
    actions: ScriptureLibraryActions
) {
    var showImportDialog by remember { mutableStateOf(false) }

    if (showImportDialog) {
        ImportDevotionalDialog(
            onImportUrl = { url ->
                showImportDialog = false
                actions.onImportDevotionalUrl(url)
            },
            onImportJson = { json ->
                showImportDialog = false
                actions.onImportDevotionalJson(json)
            },
            onDismiss = { showImportDialog = false }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Devotionals (Public Domain & Custom)",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )

        val installedById = state.installedDevotionals.associateBy { it.id }

        DevotionalRepository.CURATED_CATALOG.forEach { item ->
            val installed = installedById[item.id]
            val isSelected = state.selectedDevotionalId == item.id
            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    1.dp,
                    if (isSelected) CapyGuardColors.OutlineAmber else MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${item.author} • ${item.editionNote}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (installed == null) {
                        TextButton(
                            onClick = { actions.onDownloadCuratedDevotional(item.id) },
                            enabled = !state.isLibraryBusy
                        ) {
                            Text("Download")
                        }
                    } else {
                        Row {
                            TextButton(onClick = { actions.onSelectDevotional(item.id) }) {
                                Text(if (isSelected) "Active" else "Use")
                            }
                            TextButton(onClick = { actions.onRemoveDevotional(item.id) }) {
                                Text("Remove")
                            }
                        }
                    }
                }
            }
        }

        val curatedIds = DevotionalRepository.CURATED_CATALOG.map { it.id }.toSet()
        state.installedDevotionals.filter { it.id !in curatedIds }.forEach { custom ->
            val isSelected = state.selectedDevotionalId == custom.id
            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    1.dp,
                    if (isSelected) CapyGuardColors.OutlineAmber else MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(custom.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "${custom.author} • ${custom.entries.size} entries (Custom)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row {
                        TextButton(onClick = { actions.onSelectDevotional(custom.id) }) {
                            Text(if (isSelected) "Active" else "Use")
                        }
                        TextButton(onClick = { actions.onRemoveDevotional(custom.id) }) {
                            Text("Remove")
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = { showImportDialog = true },
            enabled = !state.isLibraryBusy,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Import Custom Devotional (JSON / HTTPS URL)")
        }
    }
}

@Composable
private fun ImportDevotionalDialog(
    onImportUrl: (String) -> Unit,
    onImportJson: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var useUrl by remember { mutableStateOf(true) }
    var inputText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Custom Devotional") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = useUrl,
                        onClick = { useUrl = true },
                        label = { Text("HTTPS URL") }
                    )
                    FilterChip(
                        selected = !useUrl,
                        onClick = { useUrl = false },
                        label = { Text("Paste JSON") }
                    )
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text(if (useUrl) "Devotional JSON URL" else "Devotional Pack JSON") },
                    placeholder = {
                        Text(
                            if (useUrl) {
                                "https://example.org/devotional.json"
                            } else {
                                "{\"id\":\"my_pack\",\"title\":\"...\",\"entries\":[...]}"
                            }
                        )
                    },
                    singleLine = useUrl,
                    maxLines = if (useUrl) 1 else 6,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Format: { id, title, author, entries: [{ day, title, scriptureRef, body }] }",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (useUrl) onImportUrl(inputText) else onImportJson(inputText)
                },
                enabled = inputText.isNotBlank()
            ) {
                Text("Import")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
