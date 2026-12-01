package com.example

import com.example.data.model.StreamFormat
import com.example.engine.AdBlockerEngine
import com.example.engine.VideoSnifferEngine
import com.example.engine.VideoSnifferEngine.SniffConfidence
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VideoSnifferEngineTest {

    private fun createEngine(handler: (Request) -> Response): VideoSnifferEngine {
        val mockInterceptor = Interceptor { chain -> handler(chain.request()) }
        val client = OkHttpClient.Builder()
            .addInterceptor(mockInterceptor)
            .build()
        return VideoSnifferEngine(client, AdBlockerEngine())
    }

    private fun textResponse(
        request: Request,
        code: Int,
        contentType: String,
        body: String,
        contentRange: String? = null
    ): Response {
        val builder = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .header("Content-Type", contentType)
            .body(body.toResponseBody(contentType.toMediaType()))
        if (contentRange != null) {
            builder.header("Content-Range", contentRange)
        }
        return builder.build()
    }

    private fun binaryResponse(
        request: Request,
        code: Int,
        contentType: String,
        bytes: ByteArray,
        contentRange: String? = null
    ): Response {
        val builder = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .header("Content-Type", contentType)
            .body(bytes.toResponseBody(contentType.toMediaType()))
        if (contentRange != null) {
            builder.header("Content-Range", contentRange)
        }
        return builder.build()
    }

    @Test
    fun classifyRequestDistinguishesMediaAssetsSegmentsAndAds() {
        val engine = createEngine { req -> textResponse(req, 200, "text/plain", "") }

        assertEquals(
            SniffConfidence.HIGH_CONFIDENCE,
            engine.classifyRequest(
                "https://cdn.example.org/stream/abc123",
                mapOf("Sec-Fetch-Dest" to "video")
            )
        )
        assertEquals(
            SniffConfidence.HIGH_CONFIDENCE,
            engine.classifyRequest("https://cdn.example.org/watch/master.m3u8?token=1")
        )
        assertEquals(
            SniffConfidence.HIGH_CONFIDENCE,
            engine.classifyRequest(
                "https://cdn.example.org/media/chunk",
                mapOf("Range" to "bytes=0-1023")
            )
        )
        assertEquals(
            SniffConfidence.CANDIDATE,
            engine.classifyRequest("https://cdn.example.org/hls/manifest?id=42")
        )
        assertEquals(
            SniffConfidence.NONE,
            engine.classifyRequest("https://cdn.example.org/hls/seg_001.ts")
        )
        assertEquals(
            SniffConfidence.NONE,
            engine.classifyRequest("https://cdn.example.org/assets/player.js")
        )
        assertEquals(
            SniffConfidence.NONE,
            engine.classifyRequest("https://doubleclick.net/video/ad.mp4")
        )
    }

    @Test
    fun inferFormatMapsExtensionsAndMimeTypes() {
        val engine = createEngine { req -> textResponse(req, 200, "text/plain", "") }

        assertEquals(StreamFormat.HLS, engine.inferFormat("https://cdn.example.org/live.m3u8"))
        assertEquals(StreamFormat.HLS, engine.inferFormat("https://cdn.example.org/blob", "application/vnd.apple.mpegurl"))
        assertEquals(StreamFormat.DASH, engine.inferFormat("https://cdn.example.org/manifest.mpd"))
        assertEquals(StreamFormat.WEBM, engine.inferFormat("https://cdn.example.org/clip.webm"))
        assertEquals(StreamFormat.MOV, engine.inferFormat("https://cdn.example.org/clip", "video/quicktime"))
        assertEquals(StreamFormat.AUDIO, engine.inferFormat("https://cdn.example.org/track.m4a"))
        assertEquals(StreamFormat.MP4, engine.inferFormat("https://cdn.example.org/movie.mp4"))
        assertEquals(StreamFormat.UNKNOWN, engine.inferFormat("https://cdn.example.org/unknown"))
    }

    @Test
    fun probeUrlParsesHlsMasterVariantsAudioAndDuration() = runTest {
        val masterBody = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="English",DEFAULT=YES,URI="audio/en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=1200000,RESOLUTION=854x480,AUDIO="aac"
            480p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=4000000,RESOLUTION=1920x1080,AUDIO="aac"
            1080p/index.m3u8
        """.trimIndent()

        val mediaPlaylist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:10
            #EXTINF:10.0,
            seg0.ts
            #EXTINF:10.0,
            seg1.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        val engine = createEngine { req ->
            val url = req.url.toString()
            when {
                url.endsWith("/master.m3u8") -> textResponse(req, 200, "application/vnd.apple.mpegurl", masterBody)
                url.endsWith("/1080p/index.m3u8") || url.endsWith("/480p/index.m3u8") ->
                    textResponse(req, 200, "application/vnd.apple.mpegurl", mediaPlaylist)
                else -> textResponse(req, 404, "text/plain", "not found")
            }
        }

        val streams = engine.probeUrl(
            url = "https://cdn.example.org/video/master.m3u8",
            pageTitle = "Big Buck Bunny - Watch",
            pageUrl = "https://example.org/watch",
            userAgent = "KestrelTest/1.0"
        )

        assertEquals(2, streams.size)
        // Highest bitrate comes first
        assertEquals("1080P", streams[0].qualityLabel)
        assertEquals("https://cdn.example.org/video/1080p/index.m3u8", streams[0].url)
        assertEquals("https://cdn.example.org/video/audio/en.m3u8", streams[0].audioUrl)
        assertEquals(20L, streams[0].durationSec)
        assertEquals((4_000_000L * 20L) / 8L, streams[0].fileSizeBytes)
        assertEquals("Big Buck Bunny", streams[0].title)
        assertFalse(streams[0].isDrmProtected)

        assertEquals("480P", streams[1].qualityLabel)
        assertEquals("https://cdn.example.org/video/480p/index.m3u8", streams[1].url)
    }

    @Test
    fun probeUrlDetectsDisguisedHlsMagicBytesAndDrmFlags() = runTest {
        val disguisedPlaylist = """
            #EXTM3U
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://key"
            #EXTINF:6.0,
            segment.png
            #EXT-X-ENDLIST
        """.trimIndent()

        val engine = createEngine { req ->
            if (req.header("Range") == "bytes=0-1023") {
                textResponse(
                    req,
                    206,
                    "image/png",
                    disguisedPlaylist,
                    contentRange = "bytes 0-${disguisedPlaylist.length - 1}/${disguisedPlaylist.length}"
                )
            } else {
                textResponse(req, 200, "image/png", disguisedPlaylist)
            }
        }

        val streams = engine.probeUrl(
            url = "https://cdn.example.org/fake/cover.png",
            pageTitle = "Protected Stream",
            pageUrl = "https://example.org/player",
            userAgent = "KestrelTest/1.0",
            isHighConfidence = true
        )

        assertEquals(1, streams.size)
        assertEquals(StreamFormat.HLS, streams[0].format)
        assertTrue(streams[0].isDrmProtected)
        assertEquals(6L, streams[0].durationSec)
    }

    @Test
    fun probeUrlDetectsMp4MagicBytesAndPreservesHighConfidenceFallback() = runTest {
        val mp4Magic = byteArrayOf(
            0x00, 0x00, 0x00, 0x18,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'm'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(), '2'.code.toByte(),
            0x00, 0x00, 0x00, 0x00
        )

        val mp4Engine = createEngine { req ->
            binaryResponse(
                req,
                206,
                "application/octet-stream",
                mp4Magic,
                contentRange = "bytes 0-15/2097152"
            )
        }

        val mp4Result = mp4Engine.probeUrl(
            url = "https://cdn.example.org/stream/720p_token",
            pageTitle = "Sample Clip",
            pageUrl = "https://example.org/clip",
            userAgent = "KestrelTest/1.0",
            isHighConfidence = true
        )

        assertEquals(1, mp4Result.size)
        assertEquals(StreamFormat.MP4, mp4Result[0].format)
        assertEquals("720P", mp4Result[0].qualityLabel)
        assertEquals(2_097_152L, mp4Result[0].fileSizeBytes)

        // When a single-use CDN rejects Range & HEAD with 403, high-confidence signal still survives
        val blockingEngine = createEngine { req -> textResponse(req, 403, "text/plain", "Forbidden") }
        val fallbackResult = blockingEngine.probeUrl(
            url = "https://cdn.example.org/token/stream.mp4",
            pageTitle = "Protected Token Video",
            pageUrl = "https://example.org/v",
            userAgent = "KestrelTest/1.0",
            isHighConfidence = true
        )
        assertEquals(1, fallbackResult.size)
        assertEquals(StreamFormat.MP4, fallbackResult[0].format)
    }
}
