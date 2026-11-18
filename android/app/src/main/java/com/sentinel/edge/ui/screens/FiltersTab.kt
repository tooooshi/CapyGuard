package com.sentinel.edge.ui.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sentinel.edge.decision.CommunityBlocklistPreset
import com.sentinel.edge.decision.UpstreamDnsProvider
import com.sentinel.edge.decision.UpstreamDnsResolver
import com.sentinel.edge.decision.UpstreamDnsTransport
import com.sentinel.edge.ui.theme.CapyGuardColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FiltersTab(
    context: Context,
    clipboardManager: ClipboardManager,
    customBlockedTerms: List<String>,
    whitelistedDomains: List<String>,
    selectedCommunityPreset: CommunityBlocklistPreset,
    communityCustomUrl: String,
    communityAutoRefresh: Boolean,
    communityDomainCount: Int,
    communityLastUpdatedMs: Long,
    isRefreshingCommunity: Boolean,
    vpnCoexistenceMode: Boolean,
    isDnsVpnActive: Boolean,
    dnsBlockedCount: Long,
    selectedDnsTransport: UpstreamDnsTransport,
    selectedDnsProvider: UpstreamDnsProvider,
    nextDnsProfileId: String,
    onAddBlockedTerm: (String) -> Unit,
    onRemoveBlockedTerm: (String) -> Unit,
    onAddWhitelistedDomain: (String) -> Unit,
    onRemoveWhitelistedDomain: (String) -> Unit,
    onSelectCommunityPreset: (CommunityBlocklistPreset) -> Unit,
    onUpdateCommunityCustomUrl: (String) -> Unit,
    onToggleCommunityAutoRefresh: (Boolean) -> Unit,
    onRefreshCommunityNow: () -> Unit,
    onToggleVpnCoexistence: (Boolean) -> Unit,
    onToggleDnsVpn: (Boolean) -> Unit,
    onSelectDnsTransport: (UpstreamDnsTransport) -> Unit,
    onSelectDnsProvider: (UpstreamDnsProvider) -> Unit,
    onUpdateNextDnsProfileId: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    var activeFilterTab by rememberSaveable { mutableStateOf(0) } // 0 = Blocked, 1 = Whitelisted
    var newBlockedInput by rememberSaveable { mutableStateOf("") }
    var newWhitelistInput by rememberSaveable { mutableStateOf("") }

    val formattedLastUpdated = remember(communityLastUpdatedMs) {
        if (communityLastUpdatedMs <= 0L) {
            "Never"
        } else {
            SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(communityLastUpdatedMs))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Custom Blocklist & Safe Whitelist
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    SectionHeader(title = "Custom Blocklist & Safe Whitelist")
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Add websites or keywords to block immediately, or whitelist trusted sites.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { activeFilterTab = 0 },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (activeFilterTab == 0) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Blocked (${customBlockedTerms.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                        Button(
                            onClick = { activeFilterTab = 1 },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (activeFilterTab == 1) {
                                    CapyGuardColors.SuccessButton
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Whitelisted (${whitelistedDomains.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (activeFilterTab == 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = newBlockedInput,
                                onValueChange = { newBlockedInput = it },
                                placeholder = {
                                    Text(
                                        text = "e.g. badsite.com or keyword",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CapyGuardColors.OnSurfaceSubtle
                                    )
                                },
                                singleLine = true,
                                colors = capyOutlinedTextFieldColors(),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    if (newBlockedInput.isNotBlank()) {
                                        onAddBlockedTerm(newBlockedInput)
                                        newBlockedInput = ""
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = "Add",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        if (customBlockedTerms.isEmpty()) {
                            Text(
                                text = "No custom blocked terms yet. Built-in adult domain & keyword rules are always active.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CapyGuardColors.OnSurfaceSubtle
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                customBlockedTerms.forEach { term ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.background,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = term,
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = CapyGuardColors.ErrorSoft,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(
                                                onClick = { onRemoveBlockedTerm(term) },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text(
                                                    text = "Remove",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = newWhitelistInput,
                                onValueChange = { newWhitelistInput = it },
                                placeholder = {
                                    Text(
                                        text = "e.g. wikipedia.org",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CapyGuardColors.OnSurfaceSubtle
                                    )
                                },
                                singleLine = true,
                                colors = capyOutlinedTextFieldColors(
                                    focusedBorderColor = MaterialTheme.colorScheme.secondary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    if (newWhitelistInput.isNotBlank()) {
                                        onAddWhitelistedDomain(newWhitelistInput)
                                        newWhitelistInput = ""
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = CapyGuardColors.SuccessButton),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = "Add",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            whitelistedDomains.forEach { domain ->
                                Surface(
                                    color = MaterialTheme.colorScheme.background,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = domain,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = CapyGuardColors.SuccessText,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { onRemoveWhitelistedDomain(domain) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                text = "Remove",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Community Blocklists
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SectionHeader(title = "Community Blocklists")
                        Text(
                            text = "$communityDomainCount DOMAINS",
                            color = if (communityDomainCount > 0) CapyGuardColors.SuccessLight else CapyGuardColors.OnSurfaceSubtle,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Optional open-source adult and ad blocklists (HaGeZi, StevenBlack, or custom HTTPS URL).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CommunityBlocklistPreset.entries.forEach { preset ->
                            val isSelected = selectedCommunityPreset == preset
                            Surface(
                                color = if (isSelected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.background,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .selectable(
                                        selected = isSelected,
                                        role = Role.RadioButton,
                                        onClick = { onSelectCommunityPreset(preset) }
                                    )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = null,
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = MaterialTheme.colorScheme.primary,
                                            unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else CapyGuardColors.OnSurfaceMuted,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (selectedCommunityPreset == CommunityBlocklistPreset.CUSTOM) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = communityCustomUrl,
                            onValueChange = onUpdateCommunityCustomUrl,
                            label = { Text("Custom HTTPS Blocklist URL", style = MaterialTheme.typography.bodySmall) },
                            singleLine = true,
                            colors = capyOutlinedTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "Weekly Auto-Refresh (Wi-Fi)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CapyGuardColors.OnSurfaceSecondary
                        )
                        Switch(
                            checked = communityAutoRefresh,
                            onCheckedChange = onToggleCommunityAutoRefresh,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary,
                                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = onRefreshCommunityNow,
                        enabled = !isRefreshingCommunity && selectedCommunityPreset != CommunityBlocklistPreset.NONE,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (isRefreshingCommunity) "Downloading & Parsing..." else "Refresh Now",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "$communityDomainCount domains loaded · Updated: $formattedLastUpdated",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Normal,
                        color = CapyGuardColors.OnSurfaceSubtle
                    )
                }
            }
        }

        // 3. Network & DNS Protection
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    SectionHeader(title = "Network & DNS Protection")
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Blocks adult domains at the network layer—even inside private tabs or apps.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    GuardToggleRow(
                        title = "Use External VPN (Coexistence Mode)",
                        subtitle = "Pauses CapyGuard's local VPN so WireGuard, Mullvad, or Tailscale can run alongside screen protection.",
                        checked = vpnCoexistenceMode,
                        onCheckedChange = onToggleVpnCoexistence
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    if (!vpnCoexistenceMode) {
                        val activeTransportShort = when (selectedDnsTransport) {
                            UpstreamDnsTransport.DOH -> "DoH"
                            UpstreamDnsTransport.DOT -> "DoT"
                            UpstreamDnsTransport.UDP -> "UDP"
                        }
                        GuardToggleRow(
                            title = if (isDnsVpnActive) {
                                "Local DNS Shield ($dnsBlockedCount blocked · $activeTransportShort)"
                            } else {
                                "Local DNS Shield ($activeTransportShort · ${selectedDnsProvider.label})"
                            },
                            subtitle = "Blocks 100+ adult domains and your custom blocklist at the DNS layer.",
                            checked = isDnsVpnActive,
                            onCheckedChange = onToggleDnsVpn
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Encrypted DNS Transport",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = CapyGuardColors.OnSurfaceMuted
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            UpstreamDnsTransport.values().forEach { transport ->
                                val selected = selectedDnsTransport == transport
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .selectable(
                                            selected = selected,
                                            role = Role.RadioButton,
                                            onClick = { onSelectDnsTransport(transport) }
                                        ),
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) CapyGuardColors.SuccessContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
                                    )
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = when (transport) {
                                                UpstreamDnsTransport.DOH -> "DoH"
                                                UpstreamDnsTransport.DOT -> "DoT :853"
                                                UpstreamDnsTransport.UDP -> "UDP :53"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) CapyGuardColors.SuccessText else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Upstream DNS Provider",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = CapyGuardColors.OnSurfaceMuted
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            UpstreamDnsProvider.values().toList().chunked(2).forEach { rowProviders ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    rowProviders.forEach { provider ->
                                        val selected = selectedDnsProvider == provider
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .selectable(
                                                    selected = selected,
                                                    role = Role.RadioButton,
                                                    onClick = { onSelectDnsProvider(provider) }
                                                ),
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                            )
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = provider.label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (selectedDnsProvider == UpstreamDnsProvider.NEXTDNS) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = nextDnsProfileId,
                                onValueChange = onUpdateNextDnsProfileId,
                                label = { Text("NextDNS Profile ID (e.g. abc123)", style = MaterialTheme.typography.bodyMedium) },
                                singleLine = true,
                                colors = capyOutlinedTextFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        val privateDnsHost = UpstreamDnsResolver.getPrivateDnsHostname(
                            provider = selectedDnsProvider,
                            nextDnsProfileId = nextDnsProfileId
                        )
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "Private DNS Coexistence Setup",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Local VPN is paused so your external VPN can run. Set Android System Private DNS to:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = privateDnsHost,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = CapyGuardColors.WarningText,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            clipboardManager.setText(AnnotatedString(privateDnsHost))
                                            onShowMessage("Copied Private DNS hostname: $privateDnsHost")
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text("Copy Hostname", style = MaterialTheme.typography.bodySmall)
                                    }
                                    Button(
                                        onClick = {
                                            val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: Exception) {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_SETTINGS).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text("Private DNS Settings", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
