package com.example.ui.components

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.data.model.BrowserTab
import com.example.data.model.StreamFormat
import com.example.engine.AdBlockerEngine
import com.example.engine.VideoSnifferEngine
import com.example.ui.MainViewModel
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Persistent WebView host engineered for universal video sniffing across arbitrary sites:
 * - Clean Chrome Mobile UA (strips "; wv" so sites don't block embedded WebView)
 * - Captures exact requestHeaders (preserving cross-origin iframe Referer, Origin, Cookie, Range, Sec-Fetch-Dest)
 * - Wires WebView DownloadListener so file hosters (Filecoaster, direct attachment links) trigger instant capture
 * - Smart onCreateWindow popup-ad firewall: blocks popunders/ad tabs while allowing legitimate target="_blank" links
 * - Native HTML5 fullscreen video support (onShowCustomView / onHideCustomView)
 * - Injects deep JS DOM + iframe + inline script + play-event + fetch/XHR (#EXTM3U) sniffer
 */
@Composable
fun WebBrowserView(
    tab: BrowserTab,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var fullscreenExitCallback by remember(tab.id) { mutableStateOf<(() -> Unit)?>(null) }

    BackHandler(enabled = fullscreenExitCallback != null) {
        fullscreenExitCallback?.invoke()
    }

    DisposableEffect(tab.id) {
        onDispose {
            fullscreenExitCallback?.invoke()
            (viewModel.getWebView(tab.id)?.tag as? WebViewHostBridge)?.let { bridge ->
                bridge.activityRef.set(null)
            }
        }
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            createOrReuseWebView(
                context = ctx,
                activity = activity,
                tab = tab,
                viewModel = viewModel,
                onFullscreenStateChanged = { exitAction ->
                    fullscreenExitCallback = exitAction
                }
            )
        }
    )
}

private class WebViewHostBridge(
    initialActivity: Activity?,
    initialOnFullscreenChanged: ((() -> Unit)?) -> Unit
) {
    val activityRef = AtomicReference(initialActivity)
    val onFullscreenChangedRef = AtomicReference(initialOnFullscreenChanged)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@SuppressLint("SetJavaScriptEnabled")
private fun createOrReuseWebView(
    context: Context,
    activity: Activity?,
    tab: BrowserTab,
    viewModel: MainViewModel,
    onFullscreenStateChanged: ((() -> Unit)?) -> Unit
): WebView {
    val webView = viewModel.getOrStoreWebView(tab.id) {
        val hostBridge = WebViewHostBridge(activity, onFullscreenStateChanged)
        val webView = WebView(context).apply {
            tag = hostBridge
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }

        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        // Enable multi-window solely so onCreateWindow can filter legitimate target="_blank" video links vs popunder ads
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)

        // Strip "; wv" token so video/file hosters treat this as standard Mobile Chrome
        val cleanChromeUa = settings.userAgentString
            .replace("; wv)", ")")
            .replace("Version/4.0 ", "")
        settings.userAgentString = cleanChromeUa

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        val currentPageUrl = AtomicReference(tab.url)
        val currentPageTitle = AtomicReference(tab.title)
        val currentPageHost = AtomicReference(
            runCatching { Uri.parse(tab.url).host }.getOrNull()
        )

        // 1. DownloadListener — catches direct file/video download triggers on file hosters (Filecoaster, etc.)
        webView.setDownloadListener { downloadUrl, userAgent, contentDisposition, mimeType, contentLength ->
            if (downloadUrl.isNullOrBlank()) return@setDownloadListener
            val guessedName = runCatching {
                URLUtil.guessFileName(downloadUrl, contentDisposition, mimeType)
            }.getOrDefault("video.mp4")
            val cookie = runCatching { CookieManager.getInstance().getCookie(downloadUrl) }.getOrNull().orEmpty()
            viewModel.onDirectDownloadTriggered(
                tabId = tab.id,
                url = downloadUrl,
                suggestedFileName = guessedName,
                mimeType = mimeType.orEmpty(),
                contentLength = contentLength,
                referer = currentPageUrl.get(),
                userAgent = userAgent?.takeIf { it.isNotBlank() } ?: webView.settings.userAgentString,
                cookie = cookie
            )
        }

        // 2. JavaScript DOM + Iframe + Inline Script + Play Event + Fetch/XHR (#EXTM3U) Sniffer Bridge
        val jsBridge = object {
            @JavascriptInterface
            fun onMediaFound(mediaUrl: String?, title: String?, poster: String?, formatHint: String?) {
                if (mediaUrl.isNullOrBlank()) return
                if (!mediaUrl.startsWith("http://") && !mediaUrl.startsWith("https://")) return
                val parsedFormat = when (formatHint?.uppercase()) {
                    "HLS" -> StreamFormat.HLS
                    "DASH" -> StreamFormat.DASH
                    "MP4" -> StreamFormat.MP4
                    else -> null
                }
                val isHighConf = !formatHint.isNullOrBlank()
                viewModel.onCandidateStreamSniffed(
                    tabId = tab.id,
                    candidateUrl = mediaUrl,
                    pageTitle = title?.takeIf { it.isNotBlank() } ?: currentPageTitle.get(),
                    pageUrl = currentPageUrl.get(),
                    userAgent = webView.settings.userAgentString,
                    requestHeaders = mapOf("Referer" to currentPageUrl.get()),
                    thumbnailUrl = poster?.takeIf { it.startsWith("http") },
                    isHighConfidence = isHighConf,
                    knownFormatHint = parsedFormat
                )
            }
        }
        webView.addJavascriptInterface(jsBridge, "StreamVaultSniffer")

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val targetUrl = request?.url?.toString() ?: return false
                // Block known popup ad redirects while allowing legitimate navigation
                if (viewModel.adBlockerEngine.shouldBlockPopupUrl(targetUrl, currentPageHost.get())) {
                    viewModel.onAdBlockedOnTab(tab.id)
                    return true
                }
                // Block non-HTTP intent/market hijack links from ad overlays
                if (!targetUrl.startsWith("http://") && !targetUrl.startsWith("https://")) {
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!url.isNullOrBlank()) {
                    currentPageUrl.set(url)
                    currentPageHost.set(runCatching { Uri.parse(url).host }.getOrNull())
                    viewModel.onWebPageStarted(tab.id, url)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val resolvedUrl = url ?: currentPageUrl.get()
                val resolvedTitle = view?.title
                if (!resolvedTitle.isNullOrBlank()) currentPageTitle.set(resolvedTitle)
                currentPageUrl.set(resolvedUrl)
                viewModel.onWebPageFinished(
                    tabId = tab.id,
                    url = resolvedUrl,
                    title = resolvedTitle,
                    canGoBack = view?.canGoBack() == true,
                    canGoForward = view?.canGoForward() == true
                )
                // Inject universal JS DOM / iframe / inline-script / play / fetch / XHR sniffer
                view?.evaluateJavascript(VideoSnifferEngine.SNIFFER_INJECTION_JS, null)
                val host = currentPageHost.get()
                if (viewModel.settings.value.adBlockEnabled && !viewModel.adBlockerEngine.isPageWhitelisted(host)) {
                    view?.evaluateJavascript(AdBlockerEngine.COSMETIC_FILTER_JS, null)
                }
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val req = request ?: return null
                val reqUrl = req.url?.toString() ?: return super.shouldInterceptRequest(view, req)
                val reqHeaders = req.requestHeaders ?: emptyMap()
                val pageHost = currentPageHost.get()

                // 1. OkHttp AdBlockInterceptor session bridge: filters ad-tracking domains,
                //    popups, and third-party scripts through OkHttpClient + AdBlockInterceptor
                if (viewModel.adBlockInterceptor.shouldInterceptWebViewRequest(req, pageHost)) {
                    val intercepted = viewModel.adBlockInterceptor.executeWebViewRequest(
                        okHttpClient = viewModel.webViewOkHttpClient,
                        request = req,
                        pageHost = pageHost
                    )
                    if (intercepted != null) {
                        if (intercepted.wasBlocked) {
                            viewModel.onAdBlockedOnTab(tab.id)
                            return intercepted.response
                        }
                        // Allowed third-party script proxied via OkHttp; return its bridged response
                        return intercepted.response
                    }
                }

                // 2. Universal Network Video Sniffer (catches cross-origin iframes, Range/Sec-Fetch-Dest: video,
                //    extensionless CDN links, MP4/WebM/MKV/MOV/HLS/DASH manifests)
                val confidence = viewModel.videoSnifferEngine.classifyRequest(reqUrl, reqHeaders)
                if (confidence != VideoSnifferEngine.SniffConfidence.NONE) {
                    viewModel.onCandidateStreamSniffed(
                        tabId = tab.id,
                        candidateUrl = reqUrl,
                        pageTitle = currentPageTitle.get(),
                        pageUrl = currentPageUrl.get(),
                        userAgent = cleanChromeUa,
                        requestHeaders = reqHeaders,
                        isHighConfidence = confidence == VideoSnifferEngine.SniffConfidence.HIGH_CONFIDENCE
                    )
                }

                return super.shouldInterceptRequest(view, req)
            }
        }

        // Fullscreen custom view holder for HTML5 video players
        var customFullscreenContainer: FrameLayout? = null
        var customViewCallback: WebChromeClient.CustomViewCallback? = null

        fun exitFullscreen() {
            val container = customFullscreenContainer
            val callback = customViewCallback
            customFullscreenContainer = null
            customViewCallback = null
            hostBridge.onFullscreenChangedRef.get()?.invoke(null)

            if (container != null) {
                (container.parent as? ViewGroup)?.removeView(container)
            }
            hostBridge.activityRef.get()?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
            runCatching { callback?.onCustomViewHidden() }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                viewModel.onWebProgressChanged(
                    tabId = tab.id,
                    progress = newProgress,
                    canGoBack = view?.canGoBack() == true,
                    canGoForward = view?.canGoForward() == true
                )
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                super.onReceivedTitle(view, title)
                if (!title.isNullOrBlank()) currentPageTitle.set(title)
            }

            /**
             * Smart Popup-Ad Firewall:
             * Intercepts target="_blank" and window.open() calls in a disposable transport WebView.
             * Blocks ad/popunder networks and silent non-user-gesture popups while allowing legitimate
             * video mirror links & file hoster pages to open cleanly in the active tab.
             */
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                // Block non-user-gesture background popunders immediately when popup blocking is on
                if (!isUserGesture && viewModel.settings.value.adBlockEnabled && viewModel.settings.value.blockPopups) {
                    viewModel.onAdBlockedOnTab(tab.id)
                    return false
                }

                val handled = AtomicBoolean(false)
                val interceptor = WebView(context)
                interceptor.webViewClient = object : WebViewClient() {
                    private fun evaluateAndRoute(targetUrl: String?) {
                        if (!handled.compareAndSet(false, true)) return
                        if (targetUrl.isNullOrBlank() ||
                            (!targetUrl.startsWith("http://") && !targetUrl.startsWith("https://"))
                        ) {
                            interceptor.destroy()
                            return
                        }
                        val blocked = viewModel.adBlockerEngine.shouldBlockPopupUrl(targetUrl, currentPageHost.get()) ||
                            (viewModel.settings.value.adBlockEnabled && viewModel.adBlockerEngine.isAdDomain(targetUrl))
                        if (blocked) {
                            viewModel.onAdBlockedOnTab(tab.id)
                        } else {
                            webView.loadUrl(targetUrl)
                        }
                        interceptor.post { runCatching { interceptor.destroy() } }
                    }

                    override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                        evaluateAndRoute(req?.url?.toString())
                        return true
                    }

                    override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                        evaluateAndRoute(url)
                    }
                }

                // Safety cleanup in case an empty popup never navigates
                interceptor.postDelayed({
                    if (handled.compareAndSet(false, true)) {
                        runCatching { interceptor.destroy() }
                    }
                }, 4_000L)

                transport.webView = interceptor
                resultMsg.sendToTarget()
                return true
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                val currentActivity = hostBridge.activityRef.get()
                if (view == null || currentActivity == null || currentActivity.isFinishing || currentActivity.isDestroyed) {
                    callback?.onCustomViewHidden()
                    return
                }
                if (customFullscreenContainer != null) {
                    exitFullscreen()
                }
                val decor = currentActivity.window.decorView as? ViewGroup
                if (decor == null) {
                    callback?.onCustomViewHidden()
                    return
                }
                val container = FrameLayout(currentActivity).apply {
                    setBackgroundColor(Color.BLACK)
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    addView(
                        view,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                }
                decor.addView(container)
                customFullscreenContainer = container
                customViewCallback = callback

                val controller = WindowCompat.getInsetsController(currentActivity.window, decor)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())

                hostBridge.onFullscreenChangedRef.get()?.invoke { exitFullscreen() }
            }

            override fun onHideCustomView() {
                exitFullscreen()
            }
        }

        if (tab.url == BrowserTab.STREAM_LAB_URL) {
            webView.loadDataWithBaseURL(
                "https://kestrel.local/",
                VideoSnifferEngine.STREAM_LAB_HTML,
                "text/html",
                "utf-8",
                null
            )
        } else if (!tab.isHome && tab.url.startsWith("http")) {
            webView.loadUrl(tab.url)
        }

        webView
    }
    // Refresh live Activity & callback references every time a persistent WebView is re-attached
    (webView.tag as? WebViewHostBridge)?.let { bridge ->
        bridge.activityRef.set(activity)
        bridge.onFullscreenChangedRef.set(onFullscreenStateChanged)
    }
    (webView.parent as? ViewGroup)?.removeView(webView)
    return webView
}

