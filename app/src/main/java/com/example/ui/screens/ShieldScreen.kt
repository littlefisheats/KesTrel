package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AppSettings
import com.example.ui.theme.MonoMetricLarge
import com.example.ui.theme.ShieldEmerald

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShieldScreen(
    settings: AppSettings,
    onToggleAdBlock: (Boolean) -> Unit,
    onToggleTrackers: (Boolean) -> Unit,
    onTogglePopups: (Boolean) -> Unit,
    onToggleThirdPartyScripts: (Boolean) -> Unit,
    onToggleAutoShowDownloadSheet: (Boolean) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onSetMaxConcurrent: (Int) -> Unit,
    onSetThemeMode: (Boolean?) -> Unit,
    onAddBlockedDomain: (String) -> Unit,
    onRemoveBlockedDomain: (String) -> Unit,
    onAddWhitelistedDomain: (String) -> Unit,
    onRemoveWhitelistedDomain: (String) -> Unit,
    onClearHistory: () -> Unit,
    onClearCacheAndCookies: () -> Unit,
    modifier: Modifier = Modifier
) {
    var domainInput by remember { mutableStateOf("") }
    var isWhitelistInput by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Clean Theme-Adaptive Ad Shield Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (settings.adBlockEnabled) ShieldEmerald.copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (settings.adBlockEnabled) ShieldEmerald.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "Ad Shield",
                                    tint = if (settings.adBlockEnabled) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = if (settings.adBlockEnabled) "Ad Shield Active" else "Ad Shield Paused",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "EasyList-style host & cosmetic filter",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Switch(
                            checked = settings.adBlockEnabled,
                            onCheckedChange = onToggleAdBlock,
                            modifier = Modifier.testTag("adshield_master_switch")
                        )
                    }

                    Surface(
                        color = if (settings.adBlockEnabled) ShieldEmerald.copy(alpha = 0.08f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = settings.totalAdsBlocked.toString(),
                                    style = MonoMetricLarge,
                                    color = if (settings.adBlockEnabled) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Ads, trackers & popups blocked",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Protection Layers
        item {
            SettingsCard(title = "Protection Rules") {
                ToggleRow(
                    title = "Block Analytics & Trackers",
                    subtitle = "Stops third-party tracking scripts & pixels",
                    checked = settings.blockTrackers,
                    enabled = settings.adBlockEnabled,
                    onCheckedChange = onToggleTrackers,
                    testTag = "toggle_block_trackers"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ToggleRow(
                    title = "Block Popup Ad Redirects",
                    subtitle = "Prevents aggressive popunder & ad hijacks",
                    checked = settings.blockPopups,
                    enabled = settings.adBlockEnabled,
                    onCheckedChange = onTogglePopups,
                    testTag = "toggle_block_popups"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ToggleRow(
                    title = "Block Third-Party Scripts",
                    subtitle = "Stops cross-site tracking & ad scripts in WebView via OkHttp",
                    checked = settings.blockThirdPartyScripts,
                    enabled = settings.adBlockEnabled,
                    onCheckedChange = onToggleThirdPartyScripts,
                    testTag = "toggle_block_third_party_scripts"
                )
            }
        }

        // Custom Domain Rules (Blocklist / Allowlist)
        item {
            SettingsCard(title = "Custom Domain Rules") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !isWhitelistInput,
                        onClick = { isWhitelistInput = false },
                        label = { Text("Block Domain") }
                    )
                    FilterChip(
                        selected = isWhitelistInput,
                        onClick = { isWhitelistInput = true },
                        label = { Text("Allow Site") }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = domainInput,
                        onValueChange = { domainInput = it },
                        placeholder = { Text(if (isWhitelistInput) "trustedsite.com" else "ads.example.com") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_domain_input")
                    )
                    Surface(
                        onClick = {
                            if (domainInput.isNotBlank()) {
                                if (isWhitelistInput) onAddWhitelistedDomain(domainInput)
                                else onAddBlockedDomain(domainInput)
                                domainInput = ""
                            }
                        },
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("add_custom_domain_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Add domain rule",
                                tint = Color.White
                            )
                        }
                    }
                }

                if (settings.customBlockedDomains.isNotEmpty()) {
                    Text(
                        text = "Blocked Domains",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        settings.customBlockedDomains.forEach { domain ->
                            InputChip(
                                selected = false,
                                onClick = { onRemoveBlockedDomain(domain) },
                                label = { Text(domain) },
                                trailingIcon = {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }

                if (settings.whitelistedDomains.isNotEmpty()) {
                    Text(
                        text = "Allowed Sites (Ad Shield Off)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        settings.whitelistedDomains.forEach { domain ->
                            InputChip(
                                selected = true,
                                onClick = { onRemoveWhitelistedDomain(domain) },
                                label = { Text(domain) },
                                trailingIcon = {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }
            }
        }

        // Download & Appearance Preferences
        item {
            SettingsCard(title = "Downloader & Display") {
                ToggleRow(
                    title = "Auto-Open Video Quality Sheet",
                    subtitle = "Automatically pop up resolution & format picker when a video is detected",
                    checked = settings.autoShowDownloadSheet,
                    enabled = true,
                    onCheckedChange = onToggleAutoShowDownloadSheet,
                    testTag = "toggle_auto_show_download_sheet"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ToggleRow(
                    title = "Wi-Fi Only Downloads",
                    subtitle = "Pause downloads automatically on cellular data",
                    checked = settings.wifiOnlyDownloads,
                    enabled = true,
                    onCheckedChange = onToggleWifiOnly,
                    testTag = "toggle_wifi_only"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Simultaneous Downloads",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 3, 5).forEach { count ->
                            FilterChip(
                                selected = settings.maxConcurrentDownloads == count,
                                onClick = { onSetMaxConcurrent(count) },
                                label = { Text("$count") },
                                modifier = Modifier.testTag("concurrent_$count")
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Theme",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.darkThemeOverride == null,
                            onClick = { onSetThemeMode(null) },
                            label = { Text("System") }
                        )
                        FilterChip(
                            selected = settings.darkThemeOverride == true,
                            onClick = { onSetThemeMode(true) },
                            label = { Text("Dark") }
                        )
                        FilterChip(
                            selected = settings.darkThemeOverride == false,
                            onClick = { onSetThemeMode(false) },
                            label = { Text("Light") }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                OutlinedButton(
                    onClick = onClearHistory,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("clear_history_button")
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Clear Browsing History")
                }

                OutlinedButton(
                    onClick = onClearCacheAndCookies,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("clear_cache_cookies_button")
                ) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Clear Cache & Cookies")
                }
            }
        }

        // About Kestrel (Open Source)
        item {
            SettingsCard(title = "About Kestrel") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("about_kestrel_card"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.kestrel_icon_fg_1795802105392),
                        contentDescription = "Kestrel app icon",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Kestrel v1.0",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "MIT Open Source",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "Open-source private video browser & stream downloader",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "100% on-device privacy — zero analytics, zero telemetry, and no background tracking. Respects DRM and only downloads open, unencrypted media streams.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
