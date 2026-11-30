package com.example.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.data.local.BookmarkEntity
import com.example.data.local.HistoryEntity
import com.example.data.model.AppSettings
import com.example.data.model.BrowserTab
import com.example.data.model.QuickSite
import com.example.ui.MainViewModel
import com.example.ui.components.WebBrowserView
import com.example.ui.theme.AmberGold
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.SignalCrimson

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    tab: BrowserTab,
    tabCount: Int,
    settings: AppSettings,
    quickSites: List<QuickSite>,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    viewModel: MainViewModel,
    onOpenShield: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var isOmniboxFocused by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showHowToSheet by remember { mutableStateOf(false) }

    val displayDomain = remember(tab.url, tab.isHome) {
        when {
            tab.isHome -> ""
            tab.url == BrowserTab.STREAM_LAB_URL -> "kestrel.local/lab"
            else -> runCatching { Uri.parse(tab.url).host?.removePrefix("www.") }.getOrNull() ?: tab.url
        }
    }

    var addressText by remember(tab.id, tab.url) {
        mutableStateOf(if (tab.isHome) "" else tab.url)
    }
    LaunchedEffect(tab.url, tab.isHome) {
        if (!isOmniboxFocused) {
            addressText = if (tab.isHome) "" else tab.url
        }
    }

    val isBookmarked = remember(tab.url, bookmarks) {
        !tab.isHome && bookmarks.any { it.url == tab.url }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Authentic Chrome / Mobile Browser Top Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (tab.isHome) {
                    // Clean, uncluttered New-Tab Top Bar (Shield left, Tabs + Menu right)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Subtle Ad Shield status button
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(onClick = onOpenShield)
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("top_adshield_pill"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = "Ad Shield",
                                tint = if (settings.adBlockEnabled) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            if (settings.adBlockEnabled && settings.totalAdsBlocked > 0) {
                                Text(
                                    text = "${settings.totalAdsBlocked}",
                                    fontFamily = JetBrainsMono,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ChromeTabCounterButton(
                                count = tabCount,
                                onClick = { viewModel.setShowTabSwitcher(true) }
                            )
                            Box {
                                IconButton(
                                    onClick = { showOverflowMenu = true },
                                    modifier = Modifier.testTag("browser_menu_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Browser menu",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                BrowserOverflowMenu(
                                    expanded = showOverflowMenu,
                                    tab = tab,
                                    isBookmarked = isBookmarked,
                                    isSiteWhitelisted = viewModel.adBlockerEngine.isPageWhitelisted(displayDomain),
                                    onDismiss = { showOverflowMenu = false },
                                    onNewTab = { viewModel.createNewTab() },
                                    onPasteLink = { viewModel.setShowPasteLinkDialog(true) },
                                    onBack = { viewModel.getWebView(tab.id)?.goBack() },
                                    onForward = { viewModel.getWebView(tab.id)?.goForward() },
                                    onToggleBookmark = { viewModel.toggleBookmarkForActiveTab() },
                                    onRescan = { viewModel.triggerManualRescan() },
                                    onToggleDesktop = { viewModel.toggleDesktopMode() },
                                    onToggleSiteShield = { viewModel.toggleAdShieldForCurrentSite() },
                                    onOpenShield = onOpenShield
                                )
                            }
                        }
                    }
                } else {
                    // Authentic Active Webpage Chrome-style Address Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { viewModel.goHomeInActiveTab() },
                            modifier = Modifier.testTag("browser_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = "Home",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        // Sleek rounded address bar pill
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (tab.isSecure) Icons.Rounded.Lock else Icons.Rounded.Public,
                                    contentDescription = "Connection status",
                                    tint = if (tab.isSecure) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )

                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    val shownText = if (isOmniboxFocused) addressText else displayDomain
                                    BasicTextField(
                                        value = shownText,
                                        onValueChange = { addressText = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                        keyboardActions = KeyboardActions(
                                            onGo = {
                                                focusManager.clearFocus()
                                                viewModel.navigateInput(addressText)
                                            }
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onFocusChanged { state ->
                                                isOmniboxFocused = state.isFocused
                                                if (state.isFocused) {
                                                    addressText = if (tab.url == BrowserTab.STREAM_LAB_URL) "" else tab.url
                                                }
                                            }
                                            .testTag("browser_address_input")
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        if (isOmniboxFocused) {
                                            addressText = ""
                                        } else if (tab.url == BrowserTab.STREAM_LAB_URL) {
                                            viewModel.openUrlInActiveTab(BrowserTab.STREAM_LAB_URL)
                                        } else {
                                            viewModel.getWebView(tab.id)?.reload()
                                        }
                                    },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("browser_reload_button")
                                ) {
                                    Icon(
                                        imageVector = if (isOmniboxFocused) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                        contentDescription = if (isOmniboxFocused) "Clear" else "Reload",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // Compact Ad Shield icon with subtle page-blocked count
                        IconButton(
                            onClick = onOpenShield,
                            modifier = Modifier.testTag("top_adshield_pill")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "Ad Shield",
                                    tint = if (settings.adBlockEnabled) ShieldEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                if (tab.pageAdsBlocked > 0) {
                                    Surface(
                                        color = ShieldEmerald,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(start = 12.dp)
                                    ) {
                                        Text(
                                            text = tab.pageAdsBlocked.coerceAtMost(99).toString(),
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 3.dp)
                                        )
                                    }
                                }
                            }
                        }

                        ChromeTabCounterButton(
                            count = tabCount,
                            onClick = { viewModel.setShowTabSwitcher(true) }
                        )

                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier.testTag("browser_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Browser menu",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            BrowserOverflowMenu(
                                expanded = showOverflowMenu,
                                tab = tab,
                                isBookmarked = isBookmarked,
                                isSiteWhitelisted = viewModel.adBlockerEngine.isPageWhitelisted(displayDomain),
                                onDismiss = { showOverflowMenu = false },
                                onNewTab = { viewModel.createNewTab() },
                                onPasteLink = { viewModel.setShowPasteLinkDialog(true) },
                                onBack = { viewModel.getWebView(tab.id)?.goBack() },
                                onForward = { viewModel.getWebView(tab.id)?.goForward() },
                                onToggleBookmark = { viewModel.toggleBookmarkForActiveTab() },
                                onRescan = { viewModel.triggerManualRescan() },
                                onToggleDesktop = { viewModel.toggleDesktopMode() },
                                onToggleSiteShield = { viewModel.toggleAdShieldForCurrentSite() },
                                onOpenShield = onOpenShield
                            )
                        }
                    }

                    // Thin Chrome-style page loading bar
                    AnimatedVisibility(
                        visible = tab.isLoading && tab.loadingProgress in 1..99,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        LinearProgressIndicator(
                            progress = { tab.loadingProgress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = Color.Transparent
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }

        // Main Viewport: Clean Browser Start Page OR Full-bleed WebView
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (tab.isHome) {
                NormalBrowserHomePage(
                    quickSites = quickSites,
                    bookmarks = bookmarks,
                    history = history,
                    onSearchOrUrl = { viewModel.navigateInput(it) },
                    onOpenSite = { viewModel.openUrlInActiveTab(it) },
                    onPasteLink = { viewModel.setShowPasteLinkDialog(true) },
                    onOpenHowTo = { showHowToSheet = true },
                    onRemoveBookmark = { viewModel.removeBookmark(it) }
                )
            } else {
                key(tab.id) {
                    WebBrowserView(
                        tab = tab,
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Iconic Crimson Floating Video Download Button (thumb zone)
                SnifferFloatingActionButton(
                    detectedCount = tab.detectedStreams.size,
                    onClick = { viewModel.openStreamPickerForActiveTab() },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 18.dp)
                )
            }
        }
    }

    if (showHowToSheet) {
        ModalBottomSheet(
            onDismissRequest = { showHowToSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "How to Download Videos",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                StepRow("1", "Search or browse any video site, or paste a direct .mp4 / .m3u8 URL.")
                StepRow("2", "Tap Play on the video — Kestrel automatically detects available qualities.")
                StepRow("3", "Tap the coral Download button at the bottom right to pick HD quality and save offline.")
            }
        }
    }
}

@Composable
private fun ChromeTabCounterButton(
    count: Int,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.testTag("open_tabs_button")
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .border(
                    width = 1.8.dp,
                    color = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(6.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = count.coerceAtMost(99).toString(),
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun BrowserOverflowMenu(
    expanded: Boolean,
    tab: BrowserTab,
    isBookmarked: Boolean,
    isSiteWhitelisted: Boolean,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onPasteLink: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onToggleBookmark: () -> Unit,
    onRescan: () -> Unit,
    onToggleDesktop: () -> Unit,
    onToggleSiteShield: () -> Unit,
    onOpenShield: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        if (!tab.isHome) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                IconButton(
                    onClick = { onDismiss(); onBack() },
                    enabled = tab.canGoBack,
                    modifier = Modifier.testTag("browser_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                IconButton(
                    onClick = { onDismiss(); onForward() },
                    enabled = tab.canGoForward,
                    modifier = Modifier.testTag("browser_forward_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Forward")
                }
                IconButton(
                    onClick = { onDismiss(); onToggleBookmark() },
                    modifier = Modifier.testTag("browser_bookmark_button")
                ) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = "Bookmark",
                        tint = if (isBookmarked) AmberGold else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = { onDismiss(); onRescan() },
                    modifier = Modifier.testTag("browser_rescan_button")
                ) {
                    Icon(Icons.Rounded.Radar, contentDescription = "Rescan videos")
                }
            }
            HorizontalDivider()
        }

        DropdownMenuItem(
            text = { Text("New Tab") },
            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
            onClick = { onDismiss(); onNewTab() }
        )
        DropdownMenuItem(
            text = { Text("Paste Video URL") },
            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
            onClick = { onDismiss(); onPasteLink() }
        )
        if (!tab.isHome) {
            DropdownMenuItem(
                text = { Text("Desktop Site") },
                leadingIcon = { Icon(Icons.Rounded.DesktopWindows, contentDescription = null) },
                trailingIcon = {
                    Checkbox(checked = tab.isDesktopMode, onCheckedChange = null)
                },
                onClick = { onDismiss(); onToggleDesktop() }
            )
            DropdownMenuItem(
                text = { Text(if (isSiteWhitelisted) "Enable Ad Shield Here" else "Pause Ad Shield Here") },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = if (isSiteWhitelisted) MaterialTheme.colorScheme.onSurfaceVariant else ShieldEmerald
                    )
                },
                onClick = { onDismiss(); onToggleSiteShield() }
            )
        }
        DropdownMenuItem(
            text = { Text("Ad Shield & Settings") },
            leadingIcon = { Icon(Icons.Rounded.Shield, contentDescription = null, tint = ShieldEmerald) },
            onClick = { onDismiss(); onOpenShield() }
        )
    }
}

/**
 * Clean, airy native mobile browser Start Page (Chrome / Brave / InShot Video Downloader style):
 * - Centered subtle brand header
 * - Prominent rounded Search / Type URL pill with inline Paste button
 * - 4-column circular Speed Dial with real favicons
 * - Compact subtle "How to download" pill link (not a giant box)
 * - Clean Bookmarks & Recent History below when present
 */
@Composable
private fun NormalBrowserHomePage(
    quickSites: List<QuickSite>,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    onSearchOrUrl: (String) -> Unit,
    onOpenSite: (String) -> Unit,
    onPasteLink: () -> Unit,
    onOpenHowTo: () -> Unit,
    onRemoveBookmark: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var searchQuery by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Breathing room + clean minimalist Kestrel browser wordmark
        item {
            Spacer(Modifier.height(28.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.kestrel_icon_fg_1795802105392),
                    contentDescription = "Kestrel emblem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Text(
                    text = "Kestrel",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(Modifier.height(24.dp))
        }

        // Prominent Chrome / InShot-style Search or Type URL Pill
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                shadowElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .height(54.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 18.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search or type URL",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    focusManager.clearFocus()
                                    onSearchOrUrl(searchQuery)
                                    searchQuery = ""
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("browser_address_input")
                        )
                    }

                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.testTag("clear_address_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onPasteLink,
                            modifier = Modifier.testTag("home_paste_link_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = "Paste video link",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }

        // Clean 4-Column Circular Speed Dial with Real Site Favicons (Chrome / InShot style)
        item {
            val rows = quickSites.chunked(4)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                rows.forEach { rowSites ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        rowSites.forEach { site ->
                            BrowserSpeedDialItem(
                                site = site,
                                onClick = { onOpenSite(site.url) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(4 - rowSites.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        // Subtle, clean "HOW TO DOWNLOAD" pill (matching reference screenshot without clutter)
        item {
            Surface(
                onClick = onOpenHowTo,
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .height(40.dp)
                    .testTag("home_how_to_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = "How to download",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        }

        // Bookmarks strip (only if user saved bookmarks)
        if (bookmarks.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Bookmarks",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(bookmarks, key = { it.url }) { bm ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onOpenSite(bm.url) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bookmark,
                                        contentDescription = null,
                                        tint = AmberGold,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = bm.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 130.dp)
                                    )
                                    IconButton(
                                        onClick = { onRemoveBookmark(bm.url) },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove bookmark",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }

        // Recent History (only if user has browsed pages)
        if (history.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Recent",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(2.dp))
                    history.take(5).forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenSite(entry.url) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = runCatching { Uri.parse(entry.url).host?.removePrefix("www.") }.getOrNull() ?: entry.url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserSpeedDialItem(
    site: QuickSite,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(site.accentHex)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .testTag("quick_site_${site.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (site.faviconDomain != null) {
            // Crisp Chrome-style circular shortcut container with real site favicon
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(50.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SubcomposeAsyncImage(
                        model = "https://www.google.com/s2/favicons?domain=${site.faviconDomain}&sz=128",
                        contentDescription = site.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape),
                        loading = {
                            FallbackBrandCircle(accent = accent, label = site.badgeText)
                        },
                        error = {
                            FallbackBrandCircle(accent = accent, label = site.badgeText)
                        }
                    )
                }
            }
        } else {
            // Clean vibrant circular icon for built-in Test Streams Lab
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = site.name,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Text(
            text = site.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun FallbackBrandCircle(accent: Color, label: String) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(accent),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = Color.White
        )
    }
}

@Composable
private fun SnifferFloatingActionButton(
    detectedCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasStreams = detectedCount > 0
    val pulseTransition = rememberInfiniteTransition(label = "sniffer_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (hasStreams) 1.26f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = if (hasStreams) 0.38f else 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_alpha"
    )

    Box(
        modifier = modifier.size(68.dp),
        contentAlignment = Alignment.Center
    ) {
        if (hasStreams) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(SignalCrimson.copy(alpha = pulseAlpha))
            )
        }

        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = if (hasStreams) SignalCrimson else MaterialTheme.colorScheme.surface,
            shadowElevation = if (hasStreams) 8.dp else 4.dp,
            border = if (hasStreams) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .size(56.dp)
                .testTag("sniffed_download_fab")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = if (hasStreams) "Download detected videos" else "Scan for videos",
                    tint = if (hasStreams) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        if (hasStreams) {
            Surface(
                color = Color(0xFF111317),
                shape = CircleShape,
                border = BorderStroke(1.5.dp, Color.White),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
            ) {
                Text(
                    text = detectedCount.coerceAtMost(99).toString(),
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun StepRow(number: String, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
        )
    }
}
