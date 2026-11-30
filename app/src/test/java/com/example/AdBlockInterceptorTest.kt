package com.example

import com.example.data.model.AppSettings
import com.example.engine.AdBlockInterceptor
import com.example.engine.AdBlockerEngine
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBlockInterceptorTest {

    private fun createClient(
        engine: AdBlockerEngine,
        onProceed: (Request) -> Unit = {}
    ): OkHttpClient {
        val terminalInterceptor = Interceptor { chain ->
            val req = chain.request()
            onProceed(req)
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "application/javascript")
                .body("console.log('ok');".toResponseBody("application/javascript".toMediaType()))
                .build()
        }
        return OkHttpClient.Builder()
            .addInterceptor(AdBlockInterceptor(engine))
            .addInterceptor(terminalInterceptor)
            .build()
    }

    @Test
    fun blocksKnownAdAndTrackingDomainsWithoutNetworkCall() {
        val engine = AdBlockerEngine()
        var reachedNetwork = false
        val client = createClient(engine) { reachedNetwork = true }

        val adReq = Request.Builder()
            .url("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js")
            .header(AdBlockInterceptor.HEADER_PAGE_HOST, "example.com")
            .build()
        client.newCall(adReq).execute().use { resp ->
            assertEquals(200, resp.code)
            assertEquals(
                AdBlockerEngine.BlockReason.AD_NETWORK.name,
                resp.header(AdBlockInterceptor.HEADER_BLOCKED_REASON)
            )
            assertFalse("Blocked ad request must not reach network", reachedNetwork)
        }

        val trackerReq = Request.Builder()
            .url("https://www.google-analytics.com/analytics.js")
            .header(AdBlockInterceptor.HEADER_PAGE_HOST, "example.com")
            .build()
        client.newCall(trackerReq).execute().use { resp ->
            assertEquals(
                AdBlockerEngine.BlockReason.TRACKER.name,
                resp.header(AdBlockInterceptor.HEADER_BLOCKED_REASON)
            )
            assertFalse("Blocked tracker request must not reach network", reachedNetwork)
        }
    }

    @Test
    fun blocksThirdPartyScriptsAndAllowsFirstPartyScripts() {
        val engine = AdBlockerEngine()
        var networkCalls = 0
        var lastForwardedRequest: Request? = null
        val client = createClient(engine) { req ->
            networkCalls++
            lastForwardedRequest = req
        }

        // Third-party script on an unrelated domain -> blocked
        val thirdPartyScript = Request.Builder()
            .url("https://cdn.random-third-party-tracker.io/widget.js")
            .header("Sec-Fetch-Dest", "script")
            .header(AdBlockInterceptor.HEADER_PAGE_HOST, "videosite.co.uk")
            .build()
        client.newCall(thirdPartyScript).execute().use { resp ->
            assertEquals(
                AdBlockerEngine.BlockReason.THIRD_PARTY_SCRIPT.name,
                resp.header(AdBlockInterceptor.HEADER_BLOCKED_REASON)
            )
            assertEquals(0, networkCalls)
        }

        // First-party subdomain script -> allowed & internal headers stripped
        val firstPartyScript = Request.Builder()
            .url("https://static.videosite.co.uk/player.js")
            .header("Sec-Fetch-Dest", "script")
            .header(AdBlockInterceptor.HEADER_PAGE_HOST, "www.videosite.co.uk")
            .build()
        client.newCall(firstPartyScript).execute().use { resp ->
            assertNull(resp.header(AdBlockInterceptor.HEADER_BLOCKED_REASON))
            assertEquals(1, networkCalls)
            assertNull(lastForwardedRequest?.header(AdBlockInterceptor.HEADER_PAGE_HOST))
            assertNull(lastForwardedRequest?.header(AdBlockInterceptor.HEADER_IS_MAIN_FRAME))
        }
    }

    @Test
    fun respectsWhitelistedSiteAndToggleOff() {
        val engine = AdBlockerEngine()
        engine.updateSettings(
            AppSettings(
                adBlockEnabled = true,
                blockThirdPartyScripts = true,
                whitelistedDomains = setOf("trustedsite.com")
            )
        )
        var reachedNetwork = false
        val client = createClient(engine) { reachedNetwork = true }

        val reqOnTrustedPage = Request.Builder()
            .url("https://external-widget.io/embed.js")
            .header("Sec-Fetch-Dest", "script")
            .header(AdBlockInterceptor.HEADER_PAGE_HOST, "trustedsite.com")
            .build()
        client.newCall(reqOnTrustedPage).execute().use { resp ->
            assertNull(resp.header(AdBlockInterceptor.HEADER_BLOCKED_REASON))
            assertTrue(reachedNetwork)
        }
    }
}
