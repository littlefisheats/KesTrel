package com.example.engine

import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.net.URI

/**
 * OkHttp Interceptor that blocks known ad/tracking/popup domains and third-party scripts
 * across both direct OkHttp network calls and proxied WebView session requests.
 *
 * When a request is blocked, the interceptor short-circuits before hitting the network
 * and returns a synthetic 200 empty response tagged with [HEADER_BLOCKED_REASON].
 */
class AdBlockInterceptor(
    private val adBlockerEngine: AdBlockerEngine,
    private val onRequestBlocked: ((url: String, reason: AdBlockerEngine.BlockReason) -> Unit)? = null
) : Interceptor {

    data class WebViewInterceptResult(
        val response: WebResourceResponse,
        val wasBlocked: Boolean,
        val blockReason: AdBlockerEngine.BlockReason = AdBlockerEngine.BlockReason.NONE
    )

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val requestUrl = original.url.toString()

        // Extract optional WebView page-context headers so third-party script checks work accurately
        val explicitPageHost = original.header(HEADER_PAGE_HOST)
        val refererHost = original.header("Referer")?.let { ref ->
            runCatching { URI(ref).host }.getOrNull()
        }
        val pageHost = explicitPageHost?.takeIf { it.isNotBlank() } ?: refererHost
        val isMainFrame = original.header(HEADER_IS_MAIN_FRAME).equals("true", ignoreCase = true)

        val headersMap = buildMap {
            for (i in 0 until original.headers.size) {
                val name = original.headers.name(i)
                if (!name.startsWith(INTERNAL_HEADER_PREFIX, ignoreCase = true)) {
                    put(name, original.headers.value(i))
                }
            }
        }

        val reason = adBlockerEngine.evaluateRequest(
            requestUrl = requestUrl,
            pageHost = pageHost,
            isMainFrame = isMainFrame,
            requestHeaders = headersMap
        )

        if (reason != AdBlockerEngine.BlockReason.NONE) {
            onRequestBlocked?.invoke(requestUrl, reason)
            return buildBlockedOkHttpResponse(original, reason, headersMap)
        }

        // Strip internal context headers before forwarding to the origin server
        val cleanBuilder = original.newBuilder()
            .removeHeader(HEADER_PAGE_HOST)
            .removeHeader(HEADER_IS_MAIN_FRAME)

        return chain.proceed(cleanBuilder.build())
    }

    /**
     * Determines whether a WebView request should be routed through OkHttp + [AdBlockInterceptor].
     * Routes all ad/tracker/popup candidates and all third-party script requests through OkHttp
     * while leaving first-party HTML/CSS/media streams on Chromium's native fast path.
     */
    fun shouldInterceptWebViewRequest(
        request: WebResourceRequest,
        pageHost: String?
    ): Boolean {
        val url = request.url?.toString() ?: return false
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false
        if (!request.method.equals("GET", ignoreCase = true)) return false

        val headers = request.requestHeaders ?: emptyMap()

        // 1. Always route requests matching any ad/tracker/popup/third-party-script rule through OkHttp
        val reason = adBlockerEngine.evaluateRequest(
            requestUrl = url,
            pageHost = pageHost,
            isMainFrame = request.isForMainFrame,
            requestHeaders = headers
        )
        if (reason != AdBlockerEngine.BlockReason.NONE) {
            return true
        }

        // 2. Also route third-party scripts through OkHttp so the interceptor governs the session
        if (!request.isForMainFrame &&
            pageHost != null &&
            adBlockerEngine.isScriptRequest(url, headers) &&
            adBlockerEngine.isThirdPartyHost(request.url.host, pageHost)
        ) {
            return true
        }

        return false
    }

    /**
     * Executes a WebView [WebResourceRequest] through the given [okHttpClient] (with this
     * [AdBlockInterceptor] installed) and bridges the OkHttp [Response] back into a
     * [WebResourceResponse], synchronizing cookies and closing underlying resources safely.
     */
    fun executeWebViewRequest(
        okHttpClient: OkHttpClient,
        request: WebResourceRequest,
        pageHost: String?
    ): WebViewInterceptResult? {
        val url = request.url?.toString() ?: return null
        val reqBuilder = Request.Builder().url(url).get()

        request.requestHeaders?.forEach { (key, value) ->
            if (key.isNotBlank() && value.isNotBlank() &&
                !key.equals("Accept-Encoding", ignoreCase = true)
            ) {
                runCatching { reqBuilder.header(key, value) }
            }
        }

        val liveCookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
        if (!liveCookie.isNullOrBlank() && request.requestHeaders?.keys?.none { it.equals("Cookie", true) } != false) {
            runCatching { reqBuilder.header("Cookie", liveCookie) }
        }

        if (!pageHost.isNullOrBlank()) {
            runCatching { reqBuilder.header(HEADER_PAGE_HOST, pageHost) }
        }
        reqBuilder.header(HEADER_IS_MAIN_FRAME, request.isForMainFrame.toString())

        return runCatching {
            val okResponse = okHttpClient.newCall(reqBuilder.build()).execute()
            try {
                val blockedHeader = okResponse.header(HEADER_BLOCKED_REASON)
                if (blockedHeader != null) {
                    val reason = runCatching {
                        AdBlockerEngine.BlockReason.valueOf(blockedHeader)
                    }.getOrDefault(AdBlockerEngine.BlockReason.AD_NETWORK)
                    val webResp = okResponseToWebResourceResponse(okResponse, url)
                    WebViewInterceptResult(
                        response = webResp,
                        wasBlocked = true,
                        blockReason = reason
                    )
                } else {
                    // Sync any Set-Cookie headers back into WebView's CookieManager
                    val cookieManager = runCatching { CookieManager.getInstance() }.getOrNull()
                    if (cookieManager != null) {
                        okResponse.headers("Set-Cookie").forEach { cookie ->
                            runCatching { cookieManager.setCookie(url, cookie) }
                        }
                    }
                    WebViewInterceptResult(
                        response = okResponseToWebResourceResponse(okResponse, url),
                        wasBlocked = false
                    )
                }
            } catch (t: Throwable) {
                runCatching { okResponse.close() }
                throw t
            }
        }.getOrNull()
    }

    private fun buildBlockedOkHttpResponse(
        request: Request,
        reason: AdBlockerEngine.BlockReason,
        requestHeaders: Map<String, String>
    ): Response {
        val isScript = reason == AdBlockerEngine.BlockReason.THIRD_PARTY_SCRIPT ||
            adBlockerEngine.isScriptRequest(request.url.toString(), requestHeaders)
        val mime = if (isScript) "application/javascript" else "text/plain"
        val bodyText = if (isScript) "/* blocked by Kestrel */" else ""
        val mediaType = "$mime; charset=utf-8".toMediaType()

        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("Blocked by Kestrel AdBlockInterceptor")
            .header("Content-Type", "$mime; charset=utf-8")
            .header("Cache-Control", "no-store")
            .header("Access-Control-Allow-Origin", "*")
            .header(HEADER_BLOCKED_REASON, reason.name)
            .body(bodyText.toResponseBody(mediaType))
            .build()
    }

    private fun okResponseToWebResourceResponse(response: Response, url: String): WebResourceResponse {
        val contentType = response.header("Content-Type").orEmpty()
        val mimeType = contentType.substringBefore(';').trim().ifBlank {
            if (url.lowercase().contains(".js")) "application/javascript" else "text/plain"
        }
        val charset = contentType.substringAfter("charset=", "").substringBefore(';').trim().ifBlank { "utf-8" }

        val responseHeaders = mutableMapOf<String, String>()
        for (i in 0 until response.headers.size) {
            val name = response.headers.name(i)
            val value = response.headers.value(i)
            if (!name.equals("Content-Encoding", ignoreCase = true) &&
                !name.equals("Transfer-Encoding", ignoreCase = true)
            ) {
                responseHeaders[name] = value
            }
        }

        val statusCode = response.code.coerceIn(100, 599)
        val reasonPhrase = response.message.ifBlank { "OK" }
        val rawStream = response.body?.byteStream() ?: ByteArrayInputStream(ByteArray(0))
        val managedStream = ResponseClosingInputStream(rawStream, response)

        return WebResourceResponse(
            mimeType,
            charset,
            statusCode,
            reasonPhrase,
            responseHeaders,
            managedStream
        )
    }

    /**
     * Ensures the underlying OkHttp [Response] is always closed once WebView finishes reading the stream.
     */
    private class ResponseClosingInputStream(
        delegate: InputStream,
        private val response: Response
    ) : FilterInputStream(delegate) {
        override fun close() {
            try {
                super.close()
            } finally {
                runCatching { response.close() }
            }
        }
    }

    companion object {
        private const val INTERNAL_HEADER_PREFIX = "X-SV-"
        const val HEADER_PAGE_HOST = "X-SV-Page-Host"
        const val HEADER_IS_MAIN_FRAME = "X-SV-Main-Frame"
        const val HEADER_BLOCKED_REASON = "X-Kestrel-Blocked"
    }
}
