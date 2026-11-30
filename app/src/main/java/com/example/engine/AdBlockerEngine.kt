package com.example.engine

import android.webkit.WebResourceResponse
import com.example.data.model.AppSettings
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.concurrent.atomic.AtomicReference

/**
 * Fast O(1) host-suffix + URL pattern ad, tracker, and popup blocker
 * inspired by open-source EasyList / Peter Lowe / StevenBlack host filters.
 */
class AdBlockerEngine {

    private val settingsRef = AtomicReference(AppSettings())

    fun updateSettings(settings: AppSettings) {
        settingsRef.set(settings)
    }

    enum class BlockReason {
        NONE,
        AD_NETWORK,
        TRACKER,
        POPUP_AD,
        THIRD_PARTY_SCRIPT,
        CUSTOM_RULE
    }

    fun isPageWhitelisted(pageHost: String?): Boolean {
        val normalized = pageHost?.lowercase()?.removePrefix("www.") ?: return false
        return isHostInSet(normalized, settingsRef.get().whitelistedDomains)
    }

    fun evaluateRequest(
        requestUrl: String,
        pageHost: String?,
        isMainFrame: Boolean = false,
        requestHeaders: Map<String, String> = emptyMap()
    ): BlockReason {
        val settings = settingsRef.get()
        if (!settings.adBlockEnabled) return BlockReason.NONE

        // Never block top-level pages the user explicitly navigated to unless it's a known popup host
        val host = extractHost(requestUrl)?.lowercase()?.removePrefix("www.") ?: return BlockReason.NONE

        val normalizedPageHost = pageHost?.lowercase()?.removePrefix("www.")
        if (normalizedPageHost != null && isHostInSet(normalizedPageHost, settings.whitelistedDomains)) {
            return BlockReason.NONE
        }
        if (isHostInSet(host, settings.whitelistedDomains)) {
            return BlockReason.NONE
        }
        if (isMainFrame) {
            return if (settings.blockPopups && isHostInSet(host, POPUP_HOSTS)) {
                BlockReason.POPUP_AD
            } else {
                BlockReason.NONE
            }
        }

        // Never accidentally block actual video stream fetches unless strictly on a known ad network
        val fetchDest = requestHeaders.entries
            .firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }
            ?.value?.lowercase()
        val isVideoFetch = fetchDest == "video" || fetchDest == "audio"

        if (isHostInSet(host, settings.customBlockedDomains)) {
            return BlockReason.CUSTOM_RULE
        }
        if (isHostInSet(host, AD_HOSTS)) {
            return BlockReason.AD_NETWORK
        }
        if (settings.blockPopups && isHostInSet(host, POPUP_HOSTS)) {
            return BlockReason.POPUP_AD
        }
        if (isVideoFetch) {
            return BlockReason.NONE
        }
        if (settings.blockTrackers && isHostInSet(host, TRACKER_HOSTS)) {
            return BlockReason.TRACKER
        }

        val lowerUrl = requestUrl.lowercase()
        if (AD_URL_PATTERNS.any { lowerUrl.contains(it) }) {
            return BlockReason.AD_NETWORK
        }

        if (settings.blockThirdPartyScripts &&
            normalizedPageHost != null &&
            isScriptRequest(requestUrl, requestHeaders) &&
            isThirdPartyHost(host, normalizedPageHost) &&
            !isHostInSet(host, ESSENTIAL_PLAYER_CDN_HOSTS)
        ) {
            return BlockReason.THIRD_PARTY_SCRIPT
        }

        return BlockReason.NONE
    }

    fun isScriptRequest(url: String, requestHeaders: Map<String, String> = emptyMap()): Boolean {
        val fetchDest = requestHeaders.entries
            .firstOrNull { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }
            ?.value?.lowercase()
        if (fetchDest == "script" || fetchDest == "worker" || fetchDest == "sharedworker") {
            return true
        }

        val accept = requestHeaders.entries
            .firstOrNull { it.key.equals("Accept", ignoreCase = true) }
            ?.value?.lowercase().orEmpty()
        if (accept.contains("javascript") || accept.contains("ecmascript")) {
            return true
        }

        val path = extractPath(url).lowercase()
        return path.endsWith(".js") || path.endsWith(".mjs") || path.endsWith(".cjs")
    }

    fun isThirdPartyHost(requestHost: String?, pageHost: String?): Boolean {
        val reqDomain = extractRegistrableDomain(requestHost ?: return false)
        val pageDomain = extractRegistrableDomain(pageHost ?: return false)
        if (reqDomain.isBlank() || pageDomain.isBlank()) return false
        return reqDomain != pageDomain
    }

    fun extractRegistrableDomain(rawHost: String): String {
        val host = rawHost.trim().lowercase().removePrefix("www.").substringBefore(':')
        if (host.isBlank()) return ""
        // Preserve IP addresses as-is
        if (host.all { it.isDigit() || it == '.' }) return host
        val parts = host.split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return host
        val lastTwo = "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        return if (lastTwo in MULTI_PART_TLDS && parts.size >= 3) {
            "${parts[parts.size - 3]}.$lastTwo"
        } else {
            lastTwo
        }
    }

    fun shouldBlockPopupUrl(url: String, pageHost: String?): Boolean {
        val settings = settingsRef.get()
        if (!settings.adBlockEnabled || !settings.blockPopups) return false
        return evaluateRequest(url, pageHost) != BlockReason.NONE
    }

    fun createEmptyBlockedResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            200,
            "Blocked by Kestrel Ad Shield",
            mapOf("X-Blocked-By" to "Kestrel"),
            ByteArrayInputStream(ByteArray(0))
        )
    }

    fun isAdDomain(url: String): Boolean {
        val host = extractHost(url)?.lowercase()?.removePrefix("www.") ?: return false
        return isHostInSet(host, AD_HOSTS) || isHostInSet(host, POPUP_HOSTS)
    }

    private fun extractHost(url: String): String? {
        return runCatching { URI(url).host }.getOrNull()
            ?: url.substringAfter("://", "")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore(':')
                .takeIf { it.isNotBlank() }
    }

    private fun extractPath(url: String): String {
        return runCatching { URI(url).path }.getOrNull()
            ?: url.substringAfter("://", "")
                .substringAfter('/', "")
                .substringBefore('?')
                .substringBefore('#')
    }

    private fun isHostInSet(host: String, domainSet: Set<String>): Boolean {
        if (domainSet.isEmpty()) return false
        var current = host
        while (true) {
            if (domainSet.contains(current)) return true
            val dotIndex = current.indexOf('.')
            if (dotIndex < 0 || dotIndex == current.lastIndex) break
            current = current.substring(dotIndex + 1)
        }
        return false
    }

    companion object {
        // Cosmetic CSS + invisible popup-overlay click-jacking defeater
        const val COSMETIC_FILTER_JS = """
            (function() {
                if (window.__svCosmeticApplied) return;
                window.__svCosmeticApplied = true;
                var css = [
                    'ins.adsbygoogle',
                    '[id^="google_ads_iframe"]',
                    '[id^="div-gpt-ad"]',
                    '.ad-banner', '.ad-container', '.ads-wrapper',
                    '.sponsored-banner', '.video-ad-overlay',
                    'iframe[src*="doubleclick.net"]',
                    'iframe[src*="googlesyndication.com"]',
                    'iframe[src*="adnxs.com"]',
                    '.popup-ad-overlay',
                    '[class*="popunder"]',
                    '[id*="popunder"]'
                ].join(',') + ' { display: none !important; visibility: hidden !important; height: 0 !important; min-height: 0 !important; pointer-events: none !important; }';
                var style = document.createElement('style');
                style.type = 'text/css';
                style.appendChild(document.createTextNode(css));
                (document.head || document.documentElement).appendChild(style);

                // Defeat invisible transparent full-screen clickjack overlays over video players
                function neutralizeClickjackOverlays() {
                    try {
                        var vw = window.innerWidth || 360;
                        var vh = window.innerHeight || 640;
                        var nodes = document.querySelectorAll('div, a, section');
                        for (var i = 0; i < nodes.length; i++) {
                            var el = nodes[i];
                            if (el.querySelector && el.querySelector('video, iframe, input, form')) continue;
                            var st = window.getComputedStyle(el);
                            if (!st) continue;
                            if (st.position !== 'fixed' && st.position !== 'absolute') continue;
                            var z = parseInt(st.zIndex, 10);
                            if (isNaN(z) || z < 999) continue;
                            var rect = el.getBoundingClientRect();
                            var coversLargeArea = rect.width >= vw * 0.65 && rect.height >= vh * 0.55;
                            var isTransparent = parseFloat(st.opacity) < 0.08 ||
                                st.backgroundColor === 'rgba(0, 0, 0, 0)' ||
                                st.backgroundColor === 'transparent';
                            if (coversLargeArea && isTransparent && (el.innerText || '').trim().length < 8) {
                                el.style.setProperty('pointer-events', 'none', 'important');
                                el.style.setProperty('display', 'none', 'important');
                            }
                        }
                    } catch (e) {}
                }
                neutralizeClickjackOverlays();
                setTimeout(neutralizeClickjackOverlays, 1200);
                setTimeout(neutralizeClickjackOverlays, 3000);
            })();
        """

        private val AD_URL_PATTERNS = listOf(
            "/pagead/",
            "/adserver/",
            "/ads/vast",
            "vast.xml",
            "vpaid",
            "/doubleclick/",
            "googlesyndication.com/pagead",
            "imasdk.googleapis.com",
            "/preroll-ad",
            "/banner-ad",
            "ad_type=video",
            "adunit=",
            "ad_break"
        )

        private val AD_HOSTS = setOf(
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "adservice.google.com",
            "pagead2.googlesyndication.com",
            "tpc.googlesyndication.com",
            "imasdk.googleapis.com",
            "ads.youtube.com",
            "adnxs.com",
            "adsrvr.org",
            "rubiconproject.com",
            "pubmatic.com",
            "openx.net",
            "criteo.com",
            "criteo.net",
            "taboola.com",
            "outbrain.com",
            "mgid.com",
            "revcontent.com",
            "amazon-adsystem.com",
            "aax.amazon-adsystem.com",
            "media.net",
            "adroll.com",
            "smartadserver.com",
            "casalemedia.com",
            "indexww.com",
            "bidswitch.net",
            "sharethrough.com",
            "triplelift.com",
            "sovrn.com",
            "lijit.com",
            "teads.tv",
            "spotxchange.com",
            "spotx.tv",
            "springserve.com",
            "freewheel.tv",
            "fwmrm.net",
            "innovid.com",
            "moatads.com",
            "doubleverify.com",
            "adsafeprotected.com",
            "yieldmo.com",
            "33across.com",
            "gumgum.com",
            "kargo.com",
            "undertone.com",
            "zedo.com",
            "adblade.com",
            "adform.net",
            "adcolony.com",
            "applovin.com",
            "vungle.com",
            "unityads.unity3d.com",
            "inmobi.com",
            "smaato.net",
            "mopub.com",
            "chartboost.com",
            "flurry.com",
            "admob.com",
            "ads.twitter.com",
            "ads-twitter.com",
            "ads.tiktok.com",
            "ads.linkedin.com",
            "ads.pinterest.com",
            "ads.reddit.com",
            "ads.yahoo.com",
            "advertising.com",
            "adtech.de",
            "serving-sys.com",
            "flashtalking.com",
            "sizmek.com",
            "turn.com",
            "bluekai.com",
            "krxd.net",
            "exelator.com",
            "mathtag.com",
            "rfihub.com",
            "rlcdn.com",
            "tapad.com",
            "tremorhub.com",
            "lkqd.net",
            "connatix.com",
            "primis.tech",
            "aniview.com",
            "vidoomy.com",
            "exoclick.com",
            "juicyads.com",
            "trafficjunky.net",
            "trafficstars.com",
            "adsterra.com",
            "adcash.com",
            "bidvertiser.com",
            "chitika.net",
            "infolinks.com",
            "carbonads.net",
            "buysellads.com"
        )

        private val POPUP_HOSTS = setOf(
            "popads.net",
            "popcash.net",
            "propellerads.com",
            "propellerclick.com",
            "onclickads.net",
            "onclickmax.com",
            "ad-maven.com",
            "admaven.com",
            "hilltopads.net",
            "clickadu.com",
            "pushame.com",
            "monetag.com",
            "a-ads.com",
            "popunder.net",
            "popmyads.com",
            "adspyglass.com",
            "betteradsystem.com",
            "realsrv.com",
            "syndication.realsrv.com",
            "tsyndicate.com",
            "poperblocker.com",
            "exosrv.com",
            "acscdn.com",
            "highcpmgate.com",
            "profitablegate.com",
            "effectivegatecpm.com",
            "topcreativeformat.com",
            "highrevenuegate.com",
            "ad-delivery.net",
            "onclkds.com",
            "dolohen.com",
            "wpadmngr.com",
            "pushwoosh.com",
            "alwingulla.com",
            "glizauvo.net",
            "whos.amung.us",
            "histats.com",
            "mc.yandex.ru"
        )

        private val TRACKER_HOSTS = setOf(
            "google-analytics.com",
            "googletagmanager.com",
            "googletagservices.com",
            "analytics.google.com",
            "stats.g.doubleclick.net",
            "connect.facebook.net",
            "pixel.facebook.com",
            "analytics.tiktok.com",
            "bat.bing.com",
            "clarity.ms",
            "hotjar.com",
            "hotjar.io",
            "fullstory.com",
            "mixpanel.com",
            "segment.io",
            "segment.com",
            "amplitude.com",
            "heap.io",
            "heapanalytics.com",
            "newrelic.com",
            "nr-data.net",
            "scorecardresearch.com",
            "quantserve.com",
            "quantcount.com",
            "chartbeat.com",
            "chartbeat.net",
            "omtrdc.net",
            "2o7.net",
            "demdex.net",
            "everesttech.net",
            "branch.io",
            "app.link",
            "adjust.com",
            "appsflyer.com",
            "kochava.com",
            "singular.net",
            "bugsnag.com",
            "sentry.io",
            "crazyegg.com",
            "mouseflow.com",
            "luckyorange.com",
            "inspectlet.com",
            "optimizely.com",
            "kissmetrics.com",
            "pardot.com",
            "marketo.net",
            "mktoresp.com",
            "hs-analytics.net",
            "hubspot.com",
            "intercom.io",
            "drift.com",
            "crwdcntrl.net",
            "agkn.com",
            "addthis.com",
            "sharethis.com",
            "outbrainimg.com",
            "taboolasyndication.com",
            "onesignal.com",
            "stats.wp.com",
            "pixel.wp.com",
            "mc.yandex.ru",
            "clarity.ms",
            "tiktokw.us",
            "analytics.twitter.com",
            "t.co"
        )

        // Common multi-part public suffixes for accurate first-party vs third-party matching
        private val MULTI_PART_TLDS = setOf(
            "co.uk", "org.uk", "ac.uk", "gov.uk",
            "com.au", "net.au", "org.au",
            "co.jp", "ne.jp", "or.jp",
            "com.br", "com.mx", "com.tr", "com.sg", "com.hk", "com.tw",
            "co.in", "co.nz", "co.za", "co.kr", "co.id"
        )

        // Essential media-player & core JS framework CDNs allowed when third-party script blocking is active
        // (Known ad/tracker hosts on these domains are still blocked first by AD_HOSTS/TRACKER_HOSTS)
        private val ESSENTIAL_PLAYER_CDN_HOSTS = setOf(
            "vjs.zencdn.net",
            "cdn.plyr.io",
            "jwplatform.com",
            "jwpcdn.com",
            "content.jwplatform.com",
            "cdn.jsdelivr.net",
            "cdnjs.cloudflare.com",
            "unpkg.com",
            "ajax.googleapis.com",
            "code.jquery.com",
            "vimeocdn.com",
            "f.vimeocdn.com",
            "dmcdn.net",
            "static1.dmcdn.net"
        )
    }
}
