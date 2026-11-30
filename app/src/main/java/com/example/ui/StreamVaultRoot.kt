package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.BrowserTab
import com.example.data.model.DetectedStream
import com.example.ui.components.PasteDirectLinkDialog
import com.example.ui.components.StreamPickerSheet
import com.example.ui.components.TabSwitcherSheet
import com.example.ui.components.VideoPlayerOverlay
import com.example.ui.screens.BrowserScreen
import com.example.ui.screens.FinishedScreen
import com.example.ui.screens.ProgressScreen
import com.example.ui.screens.ShieldScreen
import com.example.ui.theme.StreamVaultTheme

private data class NavItem(
    val destination: AppDestination,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0,
    val testTag: String
)

@Composable
fun StreamVaultRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val destination by viewModel.currentDestination.collectAsStateWithLifecycle()
    val activeDownloads by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val completedDownloads by viewModel.completedDownloads.collectAsStateWithLifecycle()
    val liveMetrics by viewModel.liveMetrics.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.recentHistory.collectAsStateWithLifecycle()
    val showStreamPicker by viewModel.showStreamPicker.collectAsStateWithLifecycle()
    val directProbedStreams by viewModel.directProbedStreams.collectAsStateWithLifecycle()
    val showTabSwitcher by viewModel.showTabSwitcher.collectAsStateWithLifecycle()
    val showPasteLinkDialog by viewModel.showPasteLinkDialog.collectAsStateWithLifecycle()
    val isProbingDirectLink by viewModel.isProbingDirectLink.collectAsStateWithLifecycle()
    val activePlayerMedia by viewModel.activePlayerMedia.collectAsStateWithLifecycle()

    val activeTab = remember(tabs, activeTabId) {
        tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    }

    val snackbarHostState = remember { SnackbarHostState() }

    // Runtime notification permission for Android 13+ foreground download progress
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* Graceful: downloads still run even if notification permission is declined */ }
    )

    fun startDownloadWithNotificationCheck(stream: DetectedStream, customTitle: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        viewModel.startDownload(stream, customTitle)
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            val result = snackbarHostState.showSnackbar(
                message = msg.text,
                actionLabel = msg.actionLabel,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && msg.openFinishedOnAction) {
                viewModel.selectDestination(AppDestination.FINISHED)
            }
        }
    }

    // Back navigation handling for non-home screens & WebView history
    BackHandler(enabled = activePlayerMedia == null && (destination != AppDestination.BROWSER || !activeTab.isHome)) {
        if (destination != AppDestination.BROWSER) {
            viewModel.selectDestination(AppDestination.BROWSER)
        } else {
            val wv = viewModel.getWebView(activeTab.id)
            if (wv?.canGoBack() == true) {
                wv.goBack()
            } else {
                viewModel.goHomeInActiveTab()
            }
        }
    }

    val navItems = listOf(
        NavItem(
            destination = AppDestination.BROWSER,
            label = "Browser",
            selectedIcon = Icons.Rounded.Language,
            unselectedIcon = Icons.Outlined.Language,
            testTag = "nav_browser"
        ),
        NavItem(
            destination = AppDestination.PROGRESS,
            label = "Progress",
            selectedIcon = Icons.Rounded.Download,
            unselectedIcon = Icons.Outlined.Download,
            badgeCount = activeDownloads.size,
            testTag = "nav_progress"
        ),
        NavItem(
            destination = AppDestination.FINISHED,
            label = "Library",
            selectedIcon = Icons.Rounded.VideoLibrary,
            unselectedIcon = Icons.Outlined.VideoLibrary,
            badgeCount = completedDownloads.size,
            testTag = "nav_finished"
        ),
        NavItem(
            destination = AppDestination.SHIELD,
            label = "Shield",
            selectedIcon = Icons.Rounded.Shield,
            unselectedIcon = Icons.Outlined.Shield,
            testTag = "nav_shield"
        )
    )

    StreamVaultTheme(darkThemeOverride = settings.darkThemeOverride) {
        Box(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavigationRail = maxWidth >= 680.dp

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useNavigationRail) {
                            androidx.compose.foundation.layout.Column {
                                androidx.compose.material3.HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp
                                ) {
                                    navItems.forEach { item ->
                                        val selected = destination == item.destination
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { viewModel.selectDestination(item.destination) },
                                            icon = {
                                                NavIconWithBadge(item = item, selected = selected)
                                            },
                                            label = { Text(item.label, style = MaterialTheme.typography.bodySmall) },
                                            colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            modifier = Modifier.testTag(item.testTag)
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavigationRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                navItems.forEach { item ->
                                    val selected = destination == item.destination
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { viewModel.selectDestination(item.destination) },
                                        icon = {
                                            NavIconWithBadge(item = item, selected = selected)
                                        },
                                        label = { Text(item.label, style = MaterialTheme.typography.bodySmall) },
                                        modifier = Modifier.testTag(item.testTag)
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            when (destination) {
                                AppDestination.BROWSER -> {
                                    BrowserScreen(
                                        tab = activeTab,
                                        tabCount = tabs.size,
                                        settings = settings,
                                        quickSites = viewModel.quickSites,
                                        bookmarks = bookmarks,
                                        history = history,
                                        viewModel = viewModel,
                                        onOpenShield = { viewModel.selectDestination(AppDestination.SHIELD) }
                                    )
                                }
                                AppDestination.PROGRESS -> {
                                    ProgressScreen(
                                        activeDownloads = activeDownloads,
                                        liveMetrics = liveMetrics,
                                        onPause = viewModel::pauseDownload,
                                        onResume = viewModel::resumeDownload,
                                        onCancel = viewModel::deleteDownload,
                                        onPasteLink = { viewModel.setShowPasteLinkDialog(true) },
                                        onOpenStreamLab = { viewModel.openUrlInActiveTab(BrowserTab.STREAM_LAB_URL) }
                                    )
                                }
                                AppDestination.FINISHED -> {
                                    FinishedScreen(
                                        completedDownloads = completedDownloads,
                                        onPlay = viewModel::playCompletedVideo,
                                        onExportToGallery = viewModel::exportVideoToGallery,
                                        onRename = viewModel::renameVideo,
                                        onDelete = viewModel::deleteDownload,
                                        onOpenBrowser = { viewModel.selectDestination(AppDestination.BROWSER) }
                                    )
                                }
                                AppDestination.SHIELD -> {
                                    ShieldScreen(
                                        settings = settings,
                                        onToggleAdBlock = viewModel::setAdBlockEnabled,
                                        onToggleTrackers = viewModel::setBlockTrackers,
                                        onTogglePopups = viewModel::setBlockPopups,
                                        onToggleThirdPartyScripts = viewModel::setBlockThirdPartyScripts,
                                        onToggleAutoShowDownloadSheet = viewModel::setAutoShowDownloadSheet,
                                        onToggleWifiOnly = viewModel::setWifiOnly,
                                        onSetMaxConcurrent = viewModel::setMaxConcurrent,
                                        onSetThemeMode = viewModel::setThemeMode,
                                        onAddBlockedDomain = viewModel::addCustomBlockedDomain,
                                        onRemoveBlockedDomain = viewModel::removeCustomBlockedDomain,
                                        onAddWhitelistedDomain = viewModel::addWhitelistedDomain,
                                        onRemoveWhitelistedDomain = viewModel::removeWhitelistedDomain,
                                        onClearHistory = viewModel::clearHistory,
                                        onClearCacheAndCookies = viewModel::clearBrowserCacheAndCookies
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Stream Quality Picker Bottom Sheet
            if (showStreamPicker) {
                val streams = if (directProbedStreams.isNotEmpty()) {
                    directProbedStreams
                } else {
                    activeTab.detectedStreams
                }
                StreamPickerSheet(
                    streams = streams,
                    onDismiss = viewModel::closeStreamPicker,
                    onDownload = { stream, title -> startDownloadWithNotificationCheck(stream, title) },
                    onPreview = viewModel::previewStream,
                    onRescan = viewModel::triggerManualRescan
                )
            }

            // Browser Tab Switcher Bottom Sheet
            if (showTabSwitcher) {
                TabSwitcherSheet(
                    tabs = tabs,
                    activeTabId = activeTab.id,
                    onSelectTab = viewModel::switchTab,
                    onCloseTab = viewModel::closeTab,
                    onNewTab = { viewModel.createNewTab() },
                    onDismiss = { viewModel.setShowTabSwitcher(false) }
                )
            }

            // Paste Direct Video Link Dialog
            if (showPasteLinkDialog) {
                PasteDirectLinkDialog(
                    isProbing = isProbingDirectLink,
                    onProbe = viewModel::probeDirectVideoLink,
                    onDismiss = { viewModel.setShowPasteLinkDialog(false) }
                )
            }

            // Built-in Media3 ExoPlayer Overlay (Preview & Offline Playback)
            activePlayerMedia?.let { media ->
                VideoPlayerOverlay(
                    media = media,
                    onClose = viewModel::closeVideoPlayer
                )
            }
        }
    }
}

@Composable
private fun NavIconWithBadge(item: NavItem, selected: Boolean) {
    val icon = if (selected) item.selectedIcon else item.unselectedIcon
    if (item.badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text(item.badgeCount.coerceAtMost(99).toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = item.label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = item.label)
    }
}
