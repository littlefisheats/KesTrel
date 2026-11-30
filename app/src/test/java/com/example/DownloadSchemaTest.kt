package com.example

import com.example.data.local.Converters
import com.example.data.local.DownloadEntity
import com.example.data.model.DownloadStatus
import com.example.data.model.StreamFormat
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadSchemaTest {

    private val converters = Converters()

    @Test
    fun convertersRoundTripDownloadStatusAndStreamFormat() {
        for (status in DownloadStatus.entries) {
            val raw = converters.fromDownloadStatus(status)
            assertEquals(status, converters.toDownloadStatus(raw))
        }
        assertEquals(DownloadStatus.QUEUED, converters.toDownloadStatus(null))
        assertEquals(DownloadStatus.QUEUED, converters.toDownloadStatus("UNKNOWN_LEGACY"))

        for (format in StreamFormat.entries) {
            val raw = converters.fromStreamFormat(format)
            assertEquals(format, converters.toStreamFormat(raw))
        }
        assertEquals(StreamFormat.MP4, converters.toStreamFormat(null))
        assertEquals(StreamFormat.MP4, converters.toStreamFormat("UNKNOWN_FORMAT"))
    }

    @Test
    fun computeProgressPercentHandlesBytesSegmentsAndLifecycleStates() {
        assertEquals(
            0,
            DownloadEntity.computeProgressPercent(DownloadStatus.QUEUED, 0L, -1L, 0, 0)
        )
        assertEquals(
            50,
            DownloadEntity.computeProgressPercent(DownloadStatus.DOWNLOADING, 5_000L, 10_000L, 0, 0)
        )
        assertEquals(
            75,
            DownloadEntity.computeProgressPercent(DownloadStatus.DOWNLOADING, 100L, -1L, 30, 40)
        )
        assertEquals(
            99,
            DownloadEntity.computeProgressPercent(DownloadStatus.MERGING, 10_000L, 10_000L, 40, 40)
        )
        assertEquals(
            100,
            DownloadEntity.computeProgressPercent(DownloadStatus.COMPLETED, 10_000L, 10_000L, 40, 40)
        )
    }

    @Test
    fun entityProgressFractionAndHeadersMapWorkConsistently() {
        val entity = DownloadEntity(
            id = "task-1",
            title = "Sample Video",
            fileName = "sample.mp4",
            url = "https://example.com/video.mp4",
            headersRaw = "Origin::https://example.com\nX-Token::abc123",
            status = DownloadStatus.DOWNLOADING,
            progressPercent = 42,
            localFilePath = "/storage/emulated/0/Movies/Kestrel/sample.mp4"
        )
        assertEquals(0.42f, entity.progressFraction, 0.001f)
        assertEquals(
            mapOf("Origin" to "https://example.com", "X-Token" to "abc123"),
            entity.extraHeadersMap()
        )

        val completed = entity.copy(status = DownloadStatus.COMPLETED, progressPercent = 100)
        assertEquals(1f, completed.progressFraction, 0.001f)
    }
}
