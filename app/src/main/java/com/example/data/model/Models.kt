package com.example.data.model

import java.util.UUID

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    MERGING,
    COMPLETED,
    FAILED
}

enum class StreamFormat(val label: String, val defaultExt: String) {
    MP4("MP4", "mp4"),
    HLS("HLS", "ts"),
    WEBM("WEBM", "webm"),
    DASH("DASH", "mp4"),
    MOV("MOV", "mov"),
    MKV("MKV", "mkv"),
    AUDIO("AUDIO", "m4a"),
    UNKNOWN("VIDEO", "mp4")
}

data class DetectedStream(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val title: String,
    val qualityLabel: String = "HD",
    val resolution: String = "",
    val format: StreamFormat = StreamFormat.MP4,
    val fileSizeBytes: Long = -1L,
    val durationSec: Long = -1L,
    val mimeType: String = "video/mp4",
    val referer: String = "",
    val userAgent: String = "",
    val cookie: String = "",
    val extraHeaders: Map<String, String> = emptyMap(),
    val audioUrl: String? = null,
    val thumbnailUrl: String? = null,
    val isDrmProtected: Boolean = false,
    val isMasterPlaylist: Boolean = false,
    val bitrateBps: Long = -1L,
    val sourcePageUrl: String = "",
    val detectedAt: Long = System.currentTimeMillis()
)

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Home",
    val url: String = HOME_URL,
    val isHome: Boolean = true,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val loadingProgress: Int = 0,
    val isLoading: Boolean = false,
    val detectedStreams: List<DetectedStream> = emptyList(),
    val pageAdsBlocked: Int = 0,
    val isSecure: Boolean = true,
    val isDesktopMode: Boolean = false
) {
    companion object {
        const val HOME_URL = "about:home"
        const val STREAM_LAB_URL = "streamvault://lab"
    }
}

data class QuickSite(
    val id: String,
    val name: String,
    val url: String,
    val faviconDomain: String?,
    val accentHex: Long,
    val badgeText: String
)

data class AppSettings(
    val adBlockEnabled: Boolean = true,
    val blockTrackers: Boolean = true,
    val blockPopups: Boolean = true,
    val blockThirdPartyScripts: Boolean = true,
    val autoShowDownloadSheet: Boolean = true,
    val wifiOnlyDownloads: Boolean = false,
    val maxConcurrentDownloads: Int = 3,
    val darkThemeOverride: Boolean? = false, // false = light (default), true = dark, null = system
    val totalAdsBlocked: Long = 0L,
    val customBlockedDomains: Set<String> = emptySet(),
    val whitelistedDomains: Set<String> = emptySet(),
    val showHowToGuide: Boolean = true
)

data class LiveDownloadMetrics(
    val speedBytesPerSec: Long = 0L,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val completedSegments: Int = 0,
    val totalSegments: Int = 0,
    val activeThreads: Int = 1,
    val etaSeconds: Long = -1L
)

data class PlayerMediaItem(
    val title: String,
    val uri: String,
    val isLocal: Boolean,
    val referer: String = "",
    val userAgent: String = "",
    val cookie: String = "",
    val extraHeaders: Map<String, String> = emptyMap(),
    val mimeType: String = "",
    val formatLabel: String = ""
)

object Formatters {
    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format("%.2f GB", bytes / gb)
            bytes >= mb -> String.format("%.2f MB", bytes / mb)
            bytes >= kb -> String.format("%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytesPerSec >= mb -> String.format("%.1f MB/s", bytesPerSec / mb)
            bytesPerSec >= kb -> String.format("%.0f KB/s", bytesPerSec / kb)
            else -> "$bytesPerSec B/s"
        }
    }

    fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) {
            String.format("%d:%02d:%02d", h, m, s)
        } else {
            String.format("%02d:%02d", m, s)
        }
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0L) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> "${h}h ${m}m left"
            m > 0 -> "${m}m ${s}s left"
            else -> "${s}s left"
        }
    }

    fun sanitizeFileName(raw: String, ext: String): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), "_")
            .trim()
            .take(72)
            .ifBlank { "video_${System.currentTimeMillis() / 1000}" }
        val lower = cleaned.lowercase()
        val safeExt = ext.lowercase().removePrefix(".").ifBlank { "mp4" }
        return if (lower.endsWith(".$safeExt")) cleaned else "$cleaned.$safeExt"
    }
}
