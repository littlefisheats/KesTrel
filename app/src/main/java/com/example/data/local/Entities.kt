package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.DownloadStatus
import com.example.data.model.StreamFormat

/**
 * Room entity persisting a download task for the download manager, including
 * byte/segment/percentage progress, local file paths, HTTP session headers, and lifecycle status.
 */
@Entity(
    tableName = "downloads",
    indices = [
        Index(value = ["status"]),
        Index(value = ["createdAt"]),
        Index(value = ["updatedAt"]),
        Index(value = ["url"])
    ]
)
data class DownloadEntity(
    @PrimaryKey val id: String,
    val title: String,
    val fileName: String,
    val url: String,
    val sourcePageUrl: String = "",
    val referer: String = "",
    val userAgent: String = "",
    val cookie: String = "",
    val headersRaw: String = "",
    val audioUrl: String? = null,
    val format: StreamFormat = StreamFormat.MP4,
    val qualityLabel: String = "HD",
    val mimeType: String = "video/mp4",
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progressPercent: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val completedSegments: Int = 0,
    val totalSegments: Int = 0,
    val localFilePath: String = "",
    val thumbnailUrl: String? = null,
    val durationSec: Long = -1L,
    val errorMessage: String? = null,
    val exportedToGallery: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
) {
    /** Strongly-typed status alias kept for UI/engine readability. */
    val downloadStatus: DownloadStatus
        get() = status

    /** Strongly-typed format alias kept for UI/engine readability. */
    val streamFormat: StreamFormat
        get() = format

    fun extraHeadersMap(): Map<String, String> {
        if (headersRaw.isBlank()) return emptyMap()
        return headersRaw.lines()
            .mapNotNull { line ->
                val sep = line.indexOf("::")
                if (sep <= 0) null
                else line.substring(0, sep).trim() to line.substring(sep + 2).trim()
            }
            .filter { it.first.isNotBlank() && it.second.isNotBlank() }
            .toMap()
    }

    val progressFraction: Float
        get() = when {
            status == DownloadStatus.COMPLETED -> 1f
            totalSegments > 0 -> (completedSegments.toFloat() / totalSegments.toFloat()).coerceIn(0f, 1f)
            totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            progressPercent > 0 -> (progressPercent / 100f).coerceIn(0f, 1f)
            else -> 0f
        }

    companion object {
        fun computeProgressPercent(
            status: DownloadStatus,
            downloadedBytes: Long,
            totalBytes: Long,
            completedSegments: Int,
            totalSegments: Int
        ): Int = when {
            status == DownloadStatus.COMPLETED -> 100
            status == DownloadStatus.MERGING -> 99
            totalSegments > 0 -> ((completedSegments * 100L) / totalSegments).toInt().coerceIn(0, 99)
            totalBytes > 0L -> ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 99)
            else -> 0
        }
    }
}

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val url: String,
    val title: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val visitedAt: Long = System.currentTimeMillis()
)
