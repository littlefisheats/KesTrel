package com.example.ui

import android.app.Application
import android.net.Uri
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.StreamVaultApp
import com.example.data.local.BookmarkEntity
import com.example.data.local.DownloadEntity
import com.example.data.local.HistoryEntity
import com.example.data.model.AppSettings
import com.example.data.model.BrowserTab
import com.example.data.model.DetectedStream
import com.example.data.model.LiveDownloadMetrics
import com.example.data.model.PlayerMediaItem
import com.example.data.model.QuickSite
import com.example.download.DownloadEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

enum class AppDestination {
    BROWSER,
    PROGRESS,
    FINISHED,
    SHIELD
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as StreamVaultApp
    val okHttpClient = app.okHttpClient
    val webViewOkHttpClient = app.webViewOkHttpClient
    val adBlockerEngine = app.adBlockerEngine
    val adBlockInterceptor = app.adBlockInterceptor
    val videoSnifferEngine = app.videoSnifferEngine
    val downloadEngine = app.downloadEngine
    private val repository = app.downloadRepository
    private val settingsRepository = app.settingsRepository

    // Track probed URLs per tab to prevent redundant network probes
    private val probedUrlsByTab = ConcurrentHashMap<String, MutableSet<String>>()

    // Track which page URL already auto-triggered the bottom sheet per tab (prevents nagging)
    private val autoPromptedPageByTab = ConcurrentHashMap<String, String>()
    private val autoTriggerJobsByTab = ConcurrentHashMap<String, Job>()

    // Persistent WebView instances per tab so switching screens doesn't reload pages
    private val webViews = mutableMapOf<String, WebView>()

    private val initialTab = BrowserTab()
    private val _tabs = MutableStateFlow(listOf(initialTab))
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(initialTab.id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _currentDestination = MutableStateFlow(AppDestination.BROWSER)
    val currentDestination: StateFlow<AppDestination> = _currentDestination.asStateFlow()

    private val _showStreamPicker = MutableStateFlow(false)
    val showStreamPicker: StateFlow<Boolean> = _showStreamPicker.asStateFlow()

    private val _showTabSwitcher = MutableStateFlow(false)
    val showTabSwitcher: StateFlow<Boolean> = _showTabSwitcher.asStateFlow()

    private val _showPasteLinkDialog = MutableStateFlow(false)
    val showPasteLinkDialog: StateFlow<Boolean> = _showPasteLinkDialog.asStateFlow()

    private val _isProbingDirectLink = MutableStateFlow(false)
    val isProbingDirectLink: StateFlow<Boolean> = _isProbingDirectLink.asStateFlow()

    private val _directProbedStreams = MutableStateFlow<List<DetectedStream>>(emptyList())
    val directProbedStreams: StateFlow<List<DetectedStream>> = _directProbedStreams.asStateFlow()

    private val _activePlayerMedia = MutableStateFlow<PlayerMediaItem?>(null)
    val activePlayerMedia: StateFlow<PlayerMediaItem?> = _activePlayerMedia.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<SnackbarMessage>(extraBufferCapacity = 16)
    val snackbarEvents: SharedFlow<SnackbarMessage> = _snackbarEvents.asSharedFlow()

    data class SnackbarMessage(
        val text: String,
        val actionLabel: String? = null,
        val openFinishedOnAction: Boolean = false
    )

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val activeDownloads: StateFlow<List<DownloadEntity>> = repository.activeDownloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val completedDownloads: StateFlow<List<DownloadEntity>> = repository.completedDownloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentHistory: StateFlow<List<HistoryEntity>> = repository.recentHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val liveMetrics: StateFlow<Map<String, LiveDownloadMetrics>> = downloadEngine.liveMetrics

    val quickSites: List<QuickSite> = listOf(
        QuickSite(
            id = "google",
            name = "Google",
            url = "https://www.google.com",
            faviconDomain = "google.com",
            accentHex = 0xFF4285F4,
            badgeText = "G"
        ),
        QuickSite(
            id = "vimeo",
            name = "Vimeo",
            url = "https://vimeo.com/watch",
            faviconDomain = "vimeo.com",
            accentHex = 0xFF1AB7EA,
            badgeText = "v"
        ),
        QuickSite(
            id = "dailymotion",
            name = "Dailymotion",
            url = "https://www.dailymotion.com",
            faviconDomain = "dailymotion.com",
            accentHex = 0xFF0066DC,
            badgeText = "d"
        ),
        QuickSite(
            id = "pexels",
            name = "Pexels",
            url = "https://www.pexels.com/videos/",
            faviconDomain = "pexels.com",
            accentHex = 0xFF05A081,
            badgeText = "P"
        ),
        QuickSite(
            id = "pixabay",
            name = "Pixabay",
            url = "https://pixabay.com/videos/",
            faviconDomain = "pixabay.com",
            accentHex = 0xFF2EC66D,
            badgeText = "Px"
        ),
        QuickSite(
            id = "archive",
            name = "Archive",
            url = "https://archive.org/details/movies",
            faviconDomain = "archive.org",
            accentHex = 0xFF334155,
            badgeText = "IA"
        ),
        QuickSite(
            id = "wikimedia",
            name = "Wikimedia",
            url = "https://commons.wikimedia.org/wiki/Category:Videos",
            faviconDomain = "wikimedia.org",
            accentHex = 0xFF006699,
            badgeText = "W"
        ),
        QuickSite(
            id = "stream_lab",
            name = "Test Streams",
            url = BrowserTab.STREAM_LAB_URL,
            faviconDomain = null,
            accentHex = 0xFFEA580C,
            badgeText = "▶"
        )
    )

    init {
        viewModelScope.launch {
            settings.collect { s ->
                adBlockerEngine.updateSettings(s)
                downloadEngine.wifiOnlyEnabled = s.wifiOnlyDownloads
                downloadEngine.updateConcurrency(s.maxConcurrentDownloads)
            }
        }
        viewModelScope.launch {
            downloadEngine.events.collect { event ->
                when (event) {
                    is DownloadEngine.DownloadEvent.Completed -> {
                        _snackbarEvents.tryEmit(
                            SnackbarMessage(
                                text = "Saved \"${event.title}\"",
                                actionLabel = "Open",
                                openFinishedOnAction = true
                            )
                        )
                    }
                    is DownloadEngine.DownloadEvent.Failed -> {
                        _snackbarEvents.tryEmit(
                            SnackbarMessage(text = "Failed: ${event.reason}")
                        )
                    }
                    is DownloadEngine.DownloadEvent.Info -> {
                        _snackbarEvents.tryEmit(SnackbarMessage(text = event.message))
                    }
                }
            }
        }
    }

    fun getOrStoreWebView(tabId: String, factory: () -> WebView): WebView {
        return webViews.getOrPut(tabId, factory)
    }

    fun getWebView(tabId: String): WebView? = webViews[tabId]

    fun selectDestination(dest: AppDestination) {
        _currentDestination.value = dest
    }

    fun activeTab(): BrowserTab {
        val id = _activeTabId.value
        return _tabs.value.firstOrNull { it.id == id } ?: _tabs.value.first()
    }

    fun navigateInput(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        if (trimmed == BrowserTab.STREAM_LAB_URL) {
            openUrlInActiveTab(BrowserTab.STREAM_LAB_URL)
            return
        }

        val resolvedUrl = resolveUserUrlOrSearch(trimmed)
        if (videoSnifferEngine.isCandidateVideoUrl(resolvedUrl)) {
            probeDirectVideoLink(resolvedUrl)
            return
        }
        openUrlInActiveTab(resolvedUrl)
    }

    fun openUrlInActiveTab(url: String) {
        val tabId = _activeTabId.value
        probedUrlsByTab.remove(tabId)
        autoPromptedPageByTab.remove(tabId)
        autoTriggerJobsByTab.remove(tabId)?.cancel()
        _currentDestination.value = AppDestination.BROWSER
        _directProbedStreams.value = emptyList()
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(
                        url = url,
                        title = if (url == BrowserTab.STREAM_LAB_URL) "Kestrel Test Streams" else url,
                        isHome = false,
                        detectedStreams = emptyList(),
                        pageAdsBlocked = 0,
                        isLoading = true,
                        loadingProgress = 12,
                        isSecure = url.startsWith("https://") || url == BrowserTab.STREAM_LAB_URL
                    )
                } else tab
            }
        }
        webViews[tabId]?.let { wv ->
            if (url == BrowserTab.STREAM_LAB_URL) {
                wv.loadDataWithBaseURL(
                    "https://kestrel.local/",
                    com.example.engine.VideoSnifferEngine.STREAM_LAB_HTML,
                    "text/html",
                    "utf-8",
                    null
                )
            } else {
                wv.loadUrl(url)
            }
        }
    }

    fun goHomeInActiveTab() {
        val tabId = _activeTabId.value
        probedUrlsByTab.remove(tabId)
        autoPromptedPageByTab.remove(tabId)
        autoTriggerJobsByTab.remove(tabId)?.cancel()
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(
                        url = BrowserTab.HOME_URL,
                        title = "Home",
                        isHome = true,
                        isLoading = false,
                        loadingProgress = 0,
                        detectedStreams = emptyList(),
                        pageAdsBlocked = 0
                    )
                } else tab
            }
        }
    }

    fun createNewTab(initialUrl: String? = null) {
        val newTab = if (initialUrl == null) {
            BrowserTab()
        } else {
            BrowserTab(
                url = initialUrl,
                title = initialUrl,
                isHome = false,
                isLoading = true,
                isSecure = initialUrl.startsWith("https://") || initialUrl == BrowserTab.STREAM_LAB_URL
            )
        }
        _tabs.update { it + newTab }
        _activeTabId.value = newTab.id
        _showTabSwitcher.value = false
        _currentDestination.value = AppDestination.BROWSER
    }

    fun switchTab(tabId: String) {
        if (_tabs.value.any { it.id == tabId }) {
            _activeTabId.value = tabId
        }
        _showTabSwitcher.value = false
    }

    fun closeTab(tabId: String) {
        webViews.remove(tabId)?.apply {
            stopLoading()
            destroy()
        }
        probedUrlsByTab.remove(tabId)
        autoPromptedPageByTab.remove(tabId)
        autoTriggerJobsByTab.remove(tabId)?.cancel()
        val remaining = _tabs.value.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val fresh = BrowserTab()
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                _activeTabId.value = remaining.last().id
            }
        }
    }

    fun onWebPageStarted(tabId: String, url: String) {
        if (url.startsWith("https://kestrel.local")) return
        probedUrlsByTab.remove(tabId)
        autoPromptedPageByTab.remove(tabId)
        autoTriggerJobsByTab.remove(tabId)?.cancel()
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(
                        url = url,
                        isHome = false,
                        isLoading = true,
                        loadingProgress = 15,
                        detectedStreams = emptyList(),
                        pageAdsBlocked = 0,
                        isSecure = url.startsWith("https://")
                    )
                } else tab
            }
        }
    }

    fun onWebPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
        val displayUrl = if (url.startsWith("https://kestrel.local")) BrowserTab.STREAM_LAB_URL else url
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(
                        url = displayUrl,
                        title = title?.takeIf { it.isNotBlank() } ?: tab.title,
                        canGoBack = canGoBack,
                        canGoForward = canGoForward,
                        isLoading = false,
                        loadingProgress = 100,
                        isSecure = displayUrl.startsWith("https://") || displayUrl == BrowserTab.STREAM_LAB_URL
                    )
                } else tab
            }
        }
        if (displayUrl.startsWith("http://") || displayUrl.startsWith("https://")) {
            viewModelScope.launch {
                repository.recordHistory(displayUrl, title.orEmpty())
            }
        }
    }

    fun onWebProgressChanged(tabId: String, progress: Int, canGoBack: Boolean, canGoForward: Boolean) {
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(
                        loadingProgress = progress,
                        isLoading = progress in 1..99,
                        canGoBack = canGoBack,
                        canGoForward = canGoForward
                    )
                } else tab
            }
        }
    }

    fun onAdBlockedOnTab(tabId: String) {
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) tab.copy(pageAdsBlocked = tab.pageAdsBlocked + 1) else tab
            }
        }
        viewModelScope.launch {
            settingsRepository.incrementAdsBlocked(1L)
        }
    }

    fun onCandidateStreamSniffed(
        tabId: String,
        candidateUrl: String,
        pageTitle: String,
        pageUrl: String,
        userAgent: String,
        requestHeaders: Map<String, String> = emptyMap(),
        thumbnailUrl: String? = null,
        isHighConfidence: Boolean = false,
        knownFormatHint: com.example.data.model.StreamFormat? = null
    ) {
        val tabSet = probedUrlsByTab.getOrPut(tabId) { ConcurrentHashMap.newKeySet() }
        if (!tabSet.add(candidateUrl)) return

        viewModelScope.launch(Dispatchers.IO) {
            val resolved = videoSnifferEngine.probeUrl(
                url = candidateUrl,
                pageTitle = pageTitle,
                pageUrl = pageUrl,
                userAgent = userAgent,
                requestHeaders = requestHeaders,
                thumbnailUrl = thumbnailUrl,
                isHighConfidence = isHighConfidence,
                knownFormatHint = knownFormatHint
            )
            if (resolved.isEmpty()) return@launch

            var addedDownloadable = false
            _tabs.update { list ->
                list.map { tab ->
                    if (tab.id == tabId) {
                        val existingUrls = tab.detectedStreams.map { it.url }.toSet()
                        val fresh = resolved.filterNot { it.url in existingUrls }
                        if (fresh.isEmpty()) {
                            tab
                        } else {
                            if (fresh.any { !it.isDrmProtected }) {
                                addedDownloadable = true
                            }
                            tab.copy(
                                detectedStreams = (fresh + tab.detectedStreams)
                                    .sortedWith(
                                        compareBy<DetectedStream> { it.isDrmProtected }
                                            .thenByDescending { resolutionSortRank(it) }
                                            .thenByDescending { it.bitrateBps }
                                            .thenByDescending { it.fileSizeBytes }
                                    )
                                    .take(24)
                            )
                        }
                    } else tab
                }
            }

            if (addedDownloadable) {
                scheduleAutoOpenDownloadSheet(tabId, pageUrl)
            }
        }
    }

    private fun scheduleAutoOpenDownloadSheet(tabId: String, pageUrl: String) {
        if (!settings.value.autoShowDownloadSheet) return
        if (_activeTabId.value != tabId) return
        if (_currentDestination.value != AppDestination.BROWSER) return
        if (_activePlayerMedia.value != null) return
        if (_showStreamPicker.value || _showTabSwitcher.value || _showPasteLinkDialog.value) return

        val normalizedPageKey = pageUrl.ifBlank { activeTab().url }
        if (autoPromptedPageByTab[tabId] == normalizedPageKey) return

        // Debounce briefly so multi-resolution HLS/MP4 variants settle together before sliding up
        autoTriggerJobsByTab[tabId]?.cancel()
        autoTriggerJobsByTab[tabId] = viewModelScope.launch {
            delay(550L)
            val currentTab = _tabs.value.firstOrNull { it.id == tabId } ?: return@launch
            val stillValid = settings.value.autoShowDownloadSheet &&
                _activeTabId.value == tabId &&
                _currentDestination.value == AppDestination.BROWSER &&
                !currentTab.isHome &&
                currentTab.detectedStreams.any { !it.isDrmProtected } &&
                _activePlayerMedia.value == null &&
                !_showStreamPicker.value &&
                !_showTabSwitcher.value &&
                !_showPasteLinkDialog.value
            if (stillValid && autoPromptedPageByTab.put(tabId, normalizedPageKey) != normalizedPageKey) {
                _directProbedStreams.value = emptyList()
                _showStreamPicker.value = true
            }
        }
    }

    private fun resolutionSortRank(stream: DetectedStream): Int {
        val label = stream.qualityLabel.uppercase()
        val heightFromRes = stream.resolution.substringAfter('x', "").toIntOrNull() ?: 0
        if (heightFromRes > 0) return heightFromRes
        return when {
            label.contains("4K") || label.contains("2160") -> 2160
            label.contains("2K") || label.contains("1440") -> 1440
            label.contains("1080") -> 1080
            label.contains("720") -> 720
            label.contains("540") -> 540
            label.contains("480") -> 480
            label.contains("360") -> 360
            label.contains("240") -> 240
            label == "HD" -> 700
            label == "HLS" -> 600
            label == "FILE" -> 500
            label == "AUDIO" -> 100
            else -> 300
        }
    }

    /**
     * Triggered by WebView DownloadListener (e.g., clicking a download link on Filecoaster
     * or any file/video hoster returning Content-Disposition: attachment).
     * Captures the exact URL + cookies + headers without burning single-use tokens and opens the picker.
     */
    fun onDirectDownloadTriggered(
        tabId: String,
        url: String,
        suggestedFileName: String,
        mimeType: String,
        contentLength: Long,
        referer: String,
        userAgent: String,
        cookie: String
    ) {
        val inferred = videoSnifferEngine.inferFormat(suggestedFileName.ifBlank { url }, mimeType)
        val cleanTitle = suggestedFileName.substringBeforeLast('.').ifBlank { "Downloaded Video" }
        val stream = DetectedStream(
            url = url,
            title = cleanTitle,
            qualityLabel = if (inferred == com.example.data.model.StreamFormat.HLS) "HLS" else "FILE",
            format = if (inferred == com.example.data.model.StreamFormat.UNKNOWN) com.example.data.model.StreamFormat.MP4 else inferred,
            fileSizeBytes = contentLength,
            mimeType = mimeType.ifBlank { "video/mp4" },
            referer = referer,
            userAgent = userAgent,
            cookie = cookie,
            sourcePageUrl = referer
        )
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    val deduped = tab.detectedStreams.filterNot { it.url == url }
                    tab.copy(detectedStreams = (listOf(stream) + deduped).take(24))
                } else tab
            }
        }
        _directProbedStreams.value = listOf(stream)
        _showStreamPicker.value = true
    }

    fun triggerManualRescan() {
        val tab = activeTab()
        if (tab.isHome) return
        webViews[tab.id]?.evaluateJavascript(
            com.example.engine.VideoSnifferEngine.SNIFFER_INJECTION_JS,
            null
        )
        _snackbarEvents.tryEmit(SnackbarMessage("Scanning page for video streams…"))
    }

    fun probeDirectVideoLink(rawUrl: String) {
        val url = rawUrl.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            _snackbarEvents.tryEmit(SnackbarMessage("Please enter a valid http:// or https:// URL"))
            return
        }
        _isProbingDirectLink.value = true
        viewModelScope.launch {
            val streams = try {
                videoSnifferEngine.probeUrl(
                    url = url,
                    pageTitle = Uri.parse(url).lastPathSegment.orEmpty(),
                    pageUrl = url,
                    userAgent = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36"
                )
            } catch (_: Throwable) {
                emptyList()
            } finally {
                _isProbingDirectLink.value = false
                _showPasteLinkDialog.value = false
            }
            if (streams.isNotEmpty()) {
                _directProbedStreams.value = streams
                _showStreamPicker.value = true
            } else {
                // If it's a webpage rather than a direct stream URL, open it in the browser to sniff!
                openUrlInActiveTab(url)
                _snackbarEvents.tryEmit(SnackbarMessage("Opening page in browser to sniff streams…"))
            }
        }
    }

    fun openStreamPickerForActiveTab() {
        _directProbedStreams.value = emptyList()
        _showStreamPicker.value = true
    }

    fun closeStreamPicker() {
        _showStreamPicker.value = false
        _directProbedStreams.value = emptyList()
    }

    fun setShowTabSwitcher(show: Boolean) {
        _showTabSwitcher.value = show
    }

    fun setShowPasteLinkDialog(show: Boolean) {
        _showPasteLinkDialog.value = show
    }

    fun startDownload(stream: DetectedStream, customTitle: String) {
        downloadEngine.enqueueStream(stream, customTitle)
        _showStreamPicker.value = false
        _directProbedStreams.value = emptyList()
        _snackbarEvents.tryEmit(
            SnackbarMessage(
                text = "Downloading \"$customTitle\" (${stream.qualityLabel})"
            )
        )
    }

    fun previewStream(stream: DetectedStream) {
        _showStreamPicker.value = false
        _activePlayerMedia.value = PlayerMediaItem(
            title = stream.title,
            uri = stream.url,
            isLocal = false,
            referer = stream.referer,
            userAgent = stream.userAgent,
            cookie = stream.cookie,
            extraHeaders = stream.extraHeaders,
            mimeType = stream.mimeType,
            formatLabel = "${stream.qualityLabel} • ${stream.format.label}"
        )
    }

    fun playCompletedVideo(entity: DownloadEntity) {
        val localFile = java.io.File(entity.localFilePath)
        if (!localFile.exists() || localFile.length() <= 0L) {
            _snackbarEvents.tryEmit(SnackbarMessage("Video file is missing from storage"))
            return
        }
        _activePlayerMedia.value = PlayerMediaItem(
            title = entity.title,
            uri = entity.localFilePath,
            isLocal = true,
            mimeType = entity.mimeType,
            formatLabel = "${entity.qualityLabel} • ${entity.streamFormat.label}"
        )
    }

    fun closeVideoPlayer() {
        _activePlayerMedia.value = null
    }

    fun pauseDownload(id: String) = downloadEngine.pauseDownload(id)
    fun resumeDownload(id: String) = downloadEngine.resumeDownload(id)
    fun deleteDownload(id: String) = downloadEngine.cancelAndDelete(id)

    fun renameVideo(id: String, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            val ok = downloadEngine.renameCompleted(id, newTitle)
            _snackbarEvents.tryEmit(
                SnackbarMessage(if (ok) "Renamed video" else "Could not rename file")
            )
        }
    }

    fun exportVideoToGallery(id: String) {
        viewModelScope.launch {
            val result = downloadEngine.exportToGallery(id)
            _snackbarEvents.tryEmit(
                SnackbarMessage(result.getOrElse { "Export failed: ${it.message}" })
            )
        }
    }

    fun toggleBookmarkForActiveTab() {
        val tab = activeTab()
        if (tab.isHome || !tab.url.startsWith("http")) return
        viewModelScope.launch {
            val exists = bookmarks.value.any { it.url == tab.url }
            if (exists) {
                repository.removeBookmark(tab.url)
                _snackbarEvents.tryEmit(SnackbarMessage("Removed bookmark"))
            } else {
                repository.addBookmark(tab.url, tab.title)
                _snackbarEvents.tryEmit(SnackbarMessage("Saved to bookmarks"))
            }
        }
    }

    fun removeBookmark(url: String) {
        viewModelScope.launch { repository.removeBookmark(url) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _snackbarEvents.tryEmit(SnackbarMessage("Browsing history cleared"))
        }
    }

    fun clearBrowserCacheAndCookies() {
        runCatching {
            val cookieManager = android.webkit.CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
            android.webkit.WebStorage.getInstance().deleteAllData()
            webViews.values.forEach { wv ->
                wv.clearCache(true)
                wv.clearFormData()
            }
        }
        _snackbarEvents.tryEmit(SnackbarMessage("Browser cache & cookies cleared"))
    }

    fun toggleDesktopMode() {
        val tab = activeTab()
        val nextDesktop = !tab.isDesktopMode
        _tabs.update { list ->
            list.map { if (it.id == tab.id) it.copy(isDesktopMode = nextDesktop) else it }
        }
        webViews[tab.id]?.let { wv ->
            wv.settings.userAgentString = if (nextDesktop) {
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            } else {
                android.webkit.WebSettings.getDefaultUserAgent(getApplication())
                    .replace("; wv)", ")")
                    .replace("Version/4.0 ", "")
            }
            wv.settings.useWideViewPort = true
            wv.settings.loadWithOverviewMode = true
            if (!tab.isHome && tab.url.startsWith("http")) {
                wv.reload()
            }
        }
        _snackbarEvents.tryEmit(
            SnackbarMessage(if (nextDesktop) "Desktop site enabled" else "Mobile site enabled")
        )
    }

    fun toggleAdShieldForCurrentSite() {
        val tab = activeTab()
        val host = runCatching { Uri.parse(tab.url).host?.lowercase()?.removePrefix("www.") }.getOrNull()
        if (host.isNullOrBlank()) return
        val currentlyWhitelisted = adBlockerEngine.isPageWhitelisted(host)
        viewModelScope.launch {
            if (currentlyWhitelisted) {
                settingsRepository.removeWhitelistedDomain(host)
                _snackbarEvents.tryEmit(SnackbarMessage("Ad Shield enabled for $host"))
            } else {
                settingsRepository.addWhitelistedDomain(host)
                _snackbarEvents.tryEmit(SnackbarMessage("Ad Shield paused on $host"))
            }
            webViews[tab.id]?.reload()
        }
    }

    // Settings actions
    fun setAdBlockEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepository.setAdBlockEnabled(enabled) }
    fun setBlockTrackers(enabled: Boolean) = viewModelScope.launch { settingsRepository.setBlockTrackers(enabled) }
    fun setBlockPopups(enabled: Boolean) = viewModelScope.launch { settingsRepository.setBlockPopups(enabled) }
    fun setBlockThirdPartyScripts(enabled: Boolean) = viewModelScope.launch { settingsRepository.setBlockThirdPartyScripts(enabled) }
    fun setAutoShowDownloadSheet(enabled: Boolean) = viewModelScope.launch { settingsRepository.setAutoShowDownloadSheet(enabled) }
    fun setWifiOnly(enabled: Boolean) = viewModelScope.launch { settingsRepository.setWifiOnly(enabled) }
    fun setMaxConcurrent(count: Int) = viewModelScope.launch { settingsRepository.setMaxConcurrentDownloads(count) }
    fun setThemeMode(darkOverride: Boolean?) = viewModelScope.launch { settingsRepository.setThemeMode(darkOverride) }
    fun addCustomBlockedDomain(domain: String) = viewModelScope.launch { settingsRepository.addCustomBlockedDomain(domain) }
    fun removeCustomBlockedDomain(domain: String) = viewModelScope.launch { settingsRepository.removeCustomBlockedDomain(domain) }
    fun addWhitelistedDomain(domain: String) = viewModelScope.launch { settingsRepository.addWhitelistedDomain(domain) }
    fun removeWhitelistedDomain(domain: String) = viewModelScope.launch { settingsRepository.removeWhitelistedDomain(domain) }
    fun dismissHowToGuide() = viewModelScope.launch { settingsRepository.dismissHowToGuide() }

    fun handleIncomingSharedText(sharedText: String) {
        val urlMatch = Regex("""https?://\S+""").find(sharedText)?.value ?: return
        probeDirectVideoLink(urlMatch)
    }

    private fun resolveUserUrlOrSearch(input: String): String {
        if (input.startsWith("http://") || input.startsWith("https://")) return input
        val looksLikeDomain = !input.contains(' ') && input.contains('.')
        return if (looksLikeDomain) {
            "https://$input"
        } else {
            val encoded = URLEncoder.encode(input, "UTF-8")
            "https://duckduckgo.com/?q=$encoded"
        }
    }

    override fun onCleared() {
        super.onCleared()
        webViews.values.forEach { runCatching { it.destroy() } }
        webViews.clear()
    }
}
