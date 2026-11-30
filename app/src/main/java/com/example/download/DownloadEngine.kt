package com.example.download

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import com.example.data.local.DownloadEntity
import com.example.data.model.DetectedStream
import com.example.data.model.DownloadStatus
import com.example.data.model.Formatters
import com.example.data.model.LiveDownloadMetrics
import com.example.data.model.StreamFormat
import com.example.data.repository.DownloadRepository
import com.example.engine.VideoSnifferEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * High-speed open-source-inspired Android video download engine (YTDx / Loadz / 1DM architecture):
 * - 4-thread parallel HTTP Range downloader for direct videos >= 4MB (bypasses CDN single-stream throttling)
 * - Automatic pause/resume per chunk + 3x exponential-backoff retry on transient network drops
 * - 4-way concurrent HLS (.m3u8) segment engine supporting #EXT-X-BYTERANGE, AES-128 clear-key,
 *   fake PNG/GIF wrapper stripping before 0x47 MPEG-TS sync, and separate #EXT-X-MEDIA audio tracks
 * - Native MediaExtractor + MediaMuxer stream-copy muxing (separate video+audio -> MP4, TS -> MP4)
 * - Zero-permission MediaStore Gallery export
 */
class DownloadEngine(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val repository: DownloadRepository,
    private val snifferEngine: VideoSnifferEngine
) {
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pausedIds = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var currentMaxConcurrent: Int = 3

    @Volatile
    private var concurrencySemaphore = Semaphore(3)

    @Volatile
    var wifiOnlyEnabled: Boolean = false

    private val _liveMetrics = MutableStateFlow<Map<String, LiveDownloadMetrics>>(emptyMap())
    val liveMetrics: StateFlow<Map<String, LiveDownloadMetrics>> = _liveMetrics.asStateFlow()

    private val _events = MutableSharedFlow<DownloadEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<DownloadEvent> = _events.asSharedFlow()

    sealed interface DownloadEvent {
        data class Completed(val id: String, val title: String) : DownloadEvent
        data class Failed(val id: String, val title: String, val reason: String) : DownloadEvent
        data class Info(val message: String) : DownloadEvent
    }

    init {
        engineScope.launch {
            repository.pauseAllRunningOnBoot()
        }
    }

    fun updateConcurrency(maxConcurrent: Int) {
        val clamped = maxConcurrent.coerceIn(1, 5)
        if (clamped != currentMaxConcurrent) {
            currentMaxConcurrent = clamped
            concurrencySemaphore = Semaphore(clamped)
        }
    }

    fun getOutputDirectory(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
            ?: File(context.filesDir, "videos")
        val dir = File(base, "Kestrel")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun enqueueStream(stream: DetectedStream, customTitle: String? = null) {
        if (stream.isDrmProtected) {
            _events.tryEmit(
                DownloadEvent.Failed(
                    stream.id,
                    customTitle ?: stream.title,
                    "DRM-protected streams cannot be downloaded."
                )
            )
            return
        }
        val finalTitle = (customTitle ?: stream.title).trim().ifBlank { "Captured Video" }
        val ext = if (stream.format == StreamFormat.HLS) "mp4" else stream.format.defaultExt
        val uniqueFileName = resolveUniqueFileName(Formatters.sanitizeFileName(finalTitle, ext))
        val targetFile = File(getOutputDirectory(), uniqueFileName)
        val id = UUID.randomUUID().toString()

        val serializedHeaders = stream.extraHeaders.entries
            .joinToString("\n") { (k, v) -> "$k::$v" }

        val entity = DownloadEntity(
            id = id,
            title = finalTitle,
            fileName = uniqueFileName,
            url = stream.url,
            sourcePageUrl = stream.sourcePageUrl,
            referer = stream.referer,
            userAgent = stream.userAgent,
            cookie = stream.cookie,
            headersRaw = serializedHeaders,
            audioUrl = stream.audioUrl,
            format = stream.format,
            qualityLabel = stream.qualityLabel,
            mimeType = stream.mimeType,
            status = DownloadStatus.QUEUED,
            downloadedBytes = 0L,
            totalBytes = stream.fileSizeBytes,
            localFilePath = targetFile.absolutePath,
            thumbnailUrl = stream.thumbnailUrl,
            durationSec = stream.durationSec
        )

        engineScope.launch {
            repository.upsertDownload(entity)
            startDownloadJob(id)
        }
    }

    fun pauseDownload(id: String) {
        pausedIds.add(id)
        activeJobs.remove(id)?.cancel()
        engineScope.launch {
            val item = repository.getDownloadById(id) ?: return@launch
            repository.updateProgress(
                id = id,
                status = DownloadStatus.PAUSED,
                downloadedBytes = item.downloadedBytes,
                totalBytes = item.totalBytes,
                completedSegments = item.completedSegments,
                totalSegments = item.totalSegments,
                errorMessage = null
            )
            removeMetrics(id)
            refreshForegroundService()
        }
    }

    fun resumeDownload(id: String) {
        pausedIds.remove(id)
        engineScope.launch {
            val item = repository.getDownloadById(id) ?: return@launch
            repository.updateProgress(
                id = id,
                status = DownloadStatus.QUEUED,
                downloadedBytes = item.downloadedBytes,
                totalBytes = item.totalBytes,
                completedSegments = item.completedSegments,
                totalSegments = item.totalSegments,
                errorMessage = null
            )
            startDownloadJob(id)
        }
    }

    fun cancelAndDelete(id: String) {
        pausedIds.add(id)
        activeJobs.remove(id)?.cancel()
        engineScope.launch {
            val item = repository.getDownloadById(id)
            if (item != null) {
                runCatching { File(item.localFilePath).delete() }
                runCatching { File(item.localFilePath + ".part").delete() }
                runCatching { getChunkDir(id).deleteRecursively() }
                runCatching { getHlsTempDir(id).deleteRecursively() }
            }
            repository.deleteDownload(id)
            removeMetrics(id)
            refreshForegroundService()
        }
    }

    suspend fun renameCompleted(id: String, newTitle: String): Boolean = withContext(Dispatchers.IO) {
        val item = repository.getDownloadById(id) ?: return@withContext false
        val oldFile = File(item.localFilePath)
        if (!oldFile.exists()) return@withContext false
        val ext = oldFile.extension.ifBlank { item.streamFormat.defaultExt }
        val newFileName = resolveUniqueFileName(Formatters.sanitizeFileName(newTitle, ext))
        val newFile = File(oldFile.parentFile ?: getOutputDirectory(), newFileName)
        val renamed = oldFile.renameTo(newFile)
        if (renamed) {
            repository.renameDownload(id, newTitle.trim(), newFileName, newFile.absolutePath)
        }
        renamed
    }

    suspend fun exportToGallery(id: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val item = repository.getDownloadById(id) ?: error("Download not found")
            val sourceFile = File(item.localFilePath)
            if (!sourceFile.exists() || sourceFile.length() <= 0L) {
                error("Video file is missing from storage")
            }
            val mime = when (sourceFile.extension.lowercase()) {
                "webm" -> "video/webm"
                "mkv" -> "video/x-matroska"
                "mov" -> "video/quicktime"
                "ts" -> "video/mp2t"
                else -> "video/mp4"
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, sourceFile.name)
                    put(MediaStore.Video.Media.MIME_TYPE, mime)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Kestrel")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create MediaStore entry")
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: error("Failed to open output stream")

                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                repository.markExported(id)
                "Saved to Movies/Kestrel"
            } else {
                repository.markExported(id)
                "Saved in app Movies folder"
            }
        }
    }

    private fun startDownloadJob(id: String) {
        if (activeJobs.containsKey(id)) return
        pausedIds.remove(id)

        val job = engineScope.launch {
            try {
                concurrencySemaphore.withPermit {
                    val entity = repository.getDownloadById(id) ?: return@withPermit
                    if (wifiOnlyEnabled && !isOnWifi()) {
                        repository.updateProgress(
                            id = id,
                            status = DownloadStatus.PAUSED,
                            downloadedBytes = entity.downloadedBytes,
                            totalBytes = entity.totalBytes,
                            completedSegments = entity.completedSegments,
                            totalSegments = entity.totalSegments,
                            errorMessage = "Waiting for Wi-Fi (Wi-Fi Only enabled)"
                        )
                        _events.tryEmit(DownloadEvent.Info("Paused: Waiting for Wi-Fi connection"))
                        return@withPermit
                    }

                    refreshForegroundService(entity.title, "Starting download…", -1)

                    if (entity.streamFormat == StreamFormat.HLS || entity.url.contains(".m3u8", true)) {
                        downloadHlsStream(entity)
                    } else {
                        downloadDirectSmart(entity)
                    }
                }
            } catch (ce: CancellationException) {
                if (!pausedIds.contains(id)) {
                    val cur = repository.getDownloadById(id)
                    if (cur != null && cur.downloadStatus != DownloadStatus.COMPLETED) {
                        repository.updateProgress(
                            id = id,
                            status = DownloadStatus.PAUSED,
                            downloadedBytes = cur.downloadedBytes,
                            totalBytes = cur.totalBytes,
                            completedSegments = cur.completedSegments,
                            totalSegments = cur.totalSegments,
                            errorMessage = null
                        )
                    }
                }
                throw ce
            } catch (t: Throwable) {
                val cur = repository.getDownloadById(id)
                val msg = t.message?.take(120) ?: "Network error"
                if (cur != null) {
                    repository.updateProgress(
                        id = id,
                        status = DownloadStatus.FAILED,
                        downloadedBytes = cur.downloadedBytes,
                        totalBytes = cur.totalBytes,
                        completedSegments = cur.completedSegments,
                        totalSegments = cur.totalSegments,
                        errorMessage = msg
                    )
                    _events.tryEmit(DownloadEvent.Failed(id, cur.title, msg))
                }
            } finally {
                activeJobs.remove(id)
                removeMetrics(id)
                refreshForegroundService()
            }
        }
        activeJobs[id] = job
    }

    /**
     * Checks Range support + Content-Length; uses 4-thread parallel segmented download
     * for files >= 4 MB that support HTTP 206 Partial Content, otherwise falls back to
     * single-stream resumable download.
     */
    private class RangeNotSupportedException : Exception("Server ignored HTTP Range header")

    private suspend fun downloadDirectSmart(entity: DownloadEntity) = withContext(Dispatchers.IO) {
        val probe = probeRangeSupport(entity)
        val canMultiThread = probe.supportsRange && probe.totalBytes >= MULTI_THREAD_MIN_BYTES
        if (canMultiThread) {
            try {
                downloadDirectMultiThread(entity, probe.totalBytes, threadCount = 4)
            } catch (_: RangeNotSupportedException) {
                runCatching { getChunkDir(entity.id).deleteRecursively() }
                downloadDirectSingleStream(entity, probe.totalBytes)
            }
        } else {
            downloadDirectSingleStream(entity, probe.totalBytes)
        }
    }

    private data class RangeProbeResult(
        val supportsRange: Boolean,
        val totalBytes: Long
    )

    private fun probeRangeSupport(entity: DownloadEntity): RangeProbeResult {
        return runCatching {
            val req = buildEntityRequestBuilder(entity.url, entity)
                .header("Range", "bytes=0-0")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.code == 206) {
                    val total = resp.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                        ?: entity.totalBytes
                    RangeProbeResult(supportsRange = total > 0L, totalBytes = total)
                } else if (resp.isSuccessful) {
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: entity.totalBytes
                    RangeProbeResult(supportsRange = false, totalBytes = len)
                } else {
                    RangeProbeResult(supportsRange = false, totalBytes = entity.totalBytes)
                }
            }
        }.getOrElse { RangeProbeResult(false, entity.totalBytes) }
    }

    private suspend fun downloadDirectMultiThread(
        entity: DownloadEntity,
        totalBytes: Long,
        threadCount: Int
    ) = withContext(Dispatchers.IO) {
        val chunkDir = getChunkDir(entity.id).apply { mkdirs() }
        val chunkSize = totalBytes / threadCount
        val ranges = (0 until threadCount).map { idx ->
            val start = idx * chunkSize
            val end = if (idx == threadCount - 1) totalBytes - 1 else (start + chunkSize - 1)
            Triple(idx, start, end)
        }

        val downloadedAtomic = AtomicLong(0L)
        ranges.forEach { (idx, _, _) ->
            val f = File(chunkDir, "chunk_$idx.part")
            if (f.exists()) downloadedAtomic.addAndGet(f.length())
        }

        repository.updateProgress(
            id = entity.id,
            status = DownloadStatus.DOWNLOADING,
            downloadedBytes = downloadedAtomic.get(),
            totalBytes = totalBytes,
            errorMessage = null
        )

        val windowStart = AtomicLong(System.currentTimeMillis())
        val windowBytes = AtomicLong(0L)
        val lastDbPush = AtomicLong(System.currentTimeMillis())

        val jobs = ranges.map { (idx, rangeStart, rangeEnd) ->
            async(Dispatchers.IO) {
                val chunkFile = File(chunkDir, "chunk_$idx.part")
                val expectedLen = rangeEnd - rangeStart + 1
                var attempt = 0
                while (isActive && !pausedIds.contains(entity.id)) {
                    val existing = if (chunkFile.exists()) chunkFile.length() else 0L
                    if (existing >= expectedLen) break

                    try {
                        val resumeStart = rangeStart + existing
                        val req = buildEntityRequestBuilder(entity.url, entity)
                            .header("Range", "bytes=$resumeStart-$rangeEnd")
                            .build()

                        okHttpClient.newCall(req).execute().use { resp ->
                            if (resp.code == 200) {
                                // Server ignored Range header and sent full body; fall back cleanly to single stream
                                throw RangeNotSupportedException()
                            }
                            if (resp.code != 206) {
                                error("HTTP ${resp.code} on thread ${idx + 1}")
                            }
                            val body = resp.body ?: error("Empty chunk body")
                            val buffer = ByteArray(64 * 1024)
                            var chunkWritten = existing
                            RandomAccessFile(chunkFile, "rw").use { raf ->
                                raf.seek(existing)
                                body.byteStream().use { input ->
                                    while (isActive && !pausedIds.contains(entity.id)) {
                                        val remaining = expectedLen - chunkWritten
                                        if (remaining <= 0L) break
                                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                                        val read = input.read(buffer, 0, toRead)
                                        if (read == -1) break
                                        raf.write(buffer, 0, read)
                                        chunkWritten += read
                                        val totalDown = downloadedAtomic.addAndGet(read.toLong())
                                        windowBytes.addAndGet(read.toLong())

                                        val now = System.currentTimeMillis()
                                        val prevWindow = windowStart.get()
                                        val dt = now - prevWindow
                                        if (dt >= 300L && windowStart.compareAndSet(prevWindow, now)) {
                                            val winB = windowBytes.getAndSet(0L)
                                            val speed = (winB * 1000L) / dt.coerceAtLeast(1L)
                                            val eta = if (speed > 0L) ((totalBytes - totalDown).coerceAtLeast(0L) / speed) else -1L
                                            updateMetrics(
                                                entity.id,
                                                LiveDownloadMetrics(
                                                    speedBytesPerSec = speed,
                                                    downloadedBytes = totalDown,
                                                    totalBytes = totalBytes,
                                                    activeThreads = threadCount,
                                                    etaSeconds = eta
                                                )
                                            )
                                            val pct = ((totalDown * 100) / totalBytes).toInt().coerceIn(0, 99)
                                            refreshForegroundService(
                                                entity.title,
                                                "${Formatters.formatFileSize(totalDown)} • ${Formatters.formatSpeed(speed)} (${threadCount}x)",
                                                pct
                                            )
                                        }
                                        val prevDb = lastDbPush.get()
                                        if (now - prevDb >= 900L && lastDbPush.compareAndSet(prevDb, now)) {
                                            repository.updateProgress(
                                                id = entity.id,
                                                status = DownloadStatus.DOWNLOADING,
                                                downloadedBytes = totalDown,
                                                totalBytes = totalBytes,
                                                errorMessage = null
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        break
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (rnse: RangeNotSupportedException) {
                        throw rnse
                    } catch (e: Throwable) {
                        attempt++
                        if (attempt > 3 || pausedIds.contains(entity.id)) throw e
                        delay(500L * attempt)
                    }
                }
            }
        }
        jobs.awaitAll()

        if (!isActive || pausedIds.contains(entity.id)) return@withContext

        repository.updateProgress(
            id = entity.id,
            status = DownloadStatus.MERGING,
            downloadedBytes = totalBytes,
            totalBytes = totalBytes,
            errorMessage = null
        )

        val targetFile = File(entity.localFilePath).apply { parentFile?.mkdirs() }
        FileOutputStream(targetFile).use { out ->
            for (idx in 0 until threadCount) {
                val chunkFile = File(chunkDir, "chunk_$idx.part")
                FileInputStream(chunkFile).use { it.copyTo(out, 128 * 1024) }
            }
        }
        chunkDir.deleteRecursively()

        val finalSize = targetFile.length()
        repository.markCompleted(entity.id, targetFile.absolutePath, targetFile.name, finalSize)
        _events.tryEmit(DownloadEvent.Completed(entity.id, entity.title))
    }

    private suspend fun downloadDirectSingleStream(entity: DownloadEntity, knownTotal: Long) = withContext(Dispatchers.IO) {
        val targetFile = File(entity.localFilePath)
        targetFile.parentFile?.mkdirs()
        val partFile = File(entity.localFilePath + ".part")

        var attempt = 0
        while (isActive && !pausedIds.contains(entity.id)) {
            try {
                var existingBytes = if (partFile.exists()) partFile.length() else 0L
                val requestBuilder = buildEntityRequestBuilder(entity.url, entity)
                if (existingBytes > 0L) {
                    requestBuilder.header("Range", "bytes=$existingBytes-")
                }

                val firstResp = okHttpClient.newCall(requestBuilder.build()).execute()
                val activeResp = if (firstResp.code == 416 && partFile.exists()) {
                    firstResp.close()
                    partFile.delete()
                    existingBytes = 0L
                    okHttpClient.newCall(buildEntityRequestBuilder(entity.url, entity).build()).execute()
                } else {
                    firstResp
                }

                activeResp.use { response ->
                    if (!response.isSuccessful && response.code != 206) {
                        error("HTTP ${response.code}: ${response.message}")
                    }

                    val isPartial = response.code == 206
                    if (!isPartial && existingBytes > 0L) {
                        partFile.delete()
                        existingBytes = 0L
                    }

                    val body = response.body ?: error("Empty response body")
                    val contentLength = body.contentLength()
                    val totalBytes = when {
                        isPartial && contentLength > 0L -> existingBytes + contentLength
                        contentLength > 0L -> contentLength
                        knownTotal > 0L -> knownTotal
                        entity.totalBytes > 0L -> entity.totalBytes
                        else -> -1L
                    }

                    repository.updateProgress(
                        id = entity.id,
                        status = DownloadStatus.DOWNLOADING,
                        downloadedBytes = existingBytes,
                        totalBytes = totalBytes,
                        errorMessage = null
                    )

                    var downloaded = existingBytes
                    val buffer = ByteArray(64 * 1024)
                    var lastUiUpdate = System.currentTimeMillis()
                    var lastDbUpdate = lastUiUpdate
                    var bytesSinceLastTick = 0L

                    RandomAccessFile(partFile, "rw").use { raf ->
                        if (isPartial) raf.seek(existingBytes) else raf.setLength(0L)
                        body.byteStream().use { input ->
                            while (isActive && !pausedIds.contains(entity.id)) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                raf.write(buffer, 0, read)
                                downloaded += read
                                bytesSinceLastTick += read

                                val now = System.currentTimeMillis()
                                val dt = now - lastUiUpdate
                                if (dt >= 300L) {
                                    val speed = (bytesSinceLastTick * 1000L) / dt.coerceAtLeast(1L)
                                    val eta = if (totalBytes > 0L && speed > 0L) {
                                        ((totalBytes - downloaded).coerceAtLeast(0L) / speed)
                                    } else -1L
                                    updateMetrics(
                                        entity.id,
                                        LiveDownloadMetrics(
                                            speedBytesPerSec = speed,
                                            downloadedBytes = downloaded,
                                            totalBytes = totalBytes,
                                            activeThreads = 1,
                                            etaSeconds = eta
                                        )
                                    )
                                    val pct = if (totalBytes > 0L) ((downloaded * 100) / totalBytes).toInt() else -1
                                    refreshForegroundService(
                                        entity.title,
                                        "${Formatters.formatFileSize(downloaded)} • ${Formatters.formatSpeed(speed)}",
                                        pct
                                    )
                                    bytesSinceLastTick = 0L
                                    lastUiUpdate = now
                                }
                                if (now - lastDbUpdate >= 900L) {
                                    repository.updateProgress(
                                        id = entity.id,
                                        status = DownloadStatus.DOWNLOADING,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                        errorMessage = null
                                    )
                                    lastDbUpdate = now
                                }
                            }
                        }
                    }
                }
                break
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                attempt++
                if (attempt > 3 || pausedIds.contains(entity.id)) throw e
                delay(600L * attempt)
            }
        }

        if (!isActive || pausedIds.contains(entity.id)) return@withContext

        if (targetFile.exists()) targetFile.delete()
        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }
        val finalSize = targetFile.length()
        repository.markCompleted(entity.id, targetFile.absolutePath, targetFile.name, finalSize)
        _events.tryEmit(DownloadEvent.Completed(entity.id, entity.title))
    }

    private data class HlsSegment(
        val index: Int,
        val url: String,
        val keyUri: String?,
        val ivBytes: ByteArray?,
        val byteRangeHeader: String? = null
    )

    private data class ParsedHlsTrack(
        val initMapUrl: String?,
        val segments: List<HlsSegment>
    )

    private fun parseMediaPlaylistTrack(
        playlistUrl: String,
        playlistText: String
    ): ParsedHlsTrack {
        if (playlistText.contains("SAMPLE-AES", ignoreCase = true) ||
            playlistText.contains("com.widevine", ignoreCase = true) ||
            playlistText.contains("com.apple.streamingkeydelivery", ignoreCase = true)
        ) {
            error("DRM-protected HLS stream cannot be downloaded")
        }

        val segments = mutableListOf<HlsSegment>()
        var initMapUrl: String? = null
        var currentKeyUri: String? = null
        var currentIv: ByteArray? = null
        var mediaSeq = 0
        var segIdx = 0
        var pendingByteRangeLen: Long? = null
        var pendingByteRangeOffset: Long? = null
        var runningByteOffset = 0L

        for (rawLine in playlistText.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    mediaSeq = line.substringAfter(':').trim().toIntOrNull() ?: 0
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val mapUri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1)
                    if (mapUri != null) initMapUrl = snifferEngine.resolveUrl(playlistUrl, mapUri)
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    val spec = line.removePrefix("#EXT-X-BYTERANGE:").trim()
                    val parts = spec.split('@')
                    pendingByteRangeLen = parts.getOrNull(0)?.toLongOrNull()
                    pendingByteRangeOffset = parts.getOrNull(1)?.toLongOrNull()
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val method = Regex("""METHOD=([^,\s]+)""").find(line)?.groupValues?.get(1).orEmpty()
                    if (method.equals("AES-128", ignoreCase = true)) {
                        val keyRel = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1)
                        currentKeyUri = keyRel?.let { snifferEngine.resolveUrl(playlistUrl, it) }
                        val ivHex = Regex("""IV=0x([0-9a-fA-F]+)""").find(line)?.groupValues?.get(1)
                        currentIv = ivHex?.let { hexToBytes(it) }
                    } else if (method.equals("NONE", ignoreCase = true)) {
                        currentKeyUri = null
                        currentIv = null
                    }
                }
                !line.startsWith("#") -> {
                    val resolved = snifferEngine.resolveUrl(playlistUrl, line)
                    val iv = currentIv ?: intToIv(mediaSeq + segIdx)
                    val rangeHeader = pendingByteRangeLen?.let { len ->
                        val start = pendingByteRangeOffset ?: runningByteOffset
                        val end = start + len - 1
                        runningByteOffset = end + 1
                        "bytes=$start-$end"
                    }
                    pendingByteRangeLen = null
                    pendingByteRangeOffset = null
                    segments += HlsSegment(segIdx, resolved, currentKeyUri, iv, rangeHeader)
                    segIdx++
                }
            }
        }
        return ParsedHlsTrack(initMapUrl, segments)
    }

    private suspend fun downloadHlsStream(entity: DownloadEntity) = withContext(Dispatchers.IO) {
        var playlistUrl = entity.url
        var playlistText = fetchText(playlistUrl, entity) ?: error("Unable to fetch HLS playlist")
        var audioPlaylistUrl = entity.audioUrl

        // If user enqueued a master playlist directly, pick highest bitrate variant + its audio track
        if (playlistText.contains("#EXT-X-STREAM-INF")) {
            val lines = playlistText.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (audioPlaylistUrl.isNullOrBlank()) {
                val audioLine = lines.firstOrNull {
                    it.startsWith("#EXT-X-MEDIA:") && it.contains("TYPE=AUDIO", ignoreCase = true)
                }
                val audioUri = audioLine?.let { Regex("""URI="([^"]+)"""").find(it)?.groupValues?.get(1) }
                if (audioUri != null) audioPlaylistUrl = snifferEngine.resolveUrl(playlistUrl, audioUri)
            }
            var bestUrl: String? = null
            var bestBw = -1L
            for (i in lines.indices) {
                if (lines[i].startsWith("#EXT-X-STREAM-INF:")) {
                    val bw = Regex("""BANDWIDTH=(\d+)""").find(lines[i])?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val next = lines.drop(i + 1).firstOrNull { !it.startsWith("#") }
                    if (next != null && bw >= bestBw) {
                        bestBw = bw
                        bestUrl = snifferEngine.resolveUrl(playlistUrl, next)
                    }
                }
            }
            if (bestUrl != null) {
                playlistUrl = bestUrl
                playlistText = fetchText(playlistUrl, entity) ?: error("Unable to fetch HLS variant playlist")
            }
        }

        val videoTrack = parseMediaPlaylistTrack(playlistUrl, playlistText)
        if (videoTrack.segments.isEmpty()) error("No downloadable segments found in HLS playlist")

        val audioTrack = if (!audioPlaylistUrl.isNullOrBlank()) {
            val audioText = runCatching { fetchText(audioPlaylistUrl, entity) }.getOrNull()
            if (!audioText.isNullOrBlank() && audioText.contains("#EXTM3U")) {
                runCatching { parseMediaPlaylistTrack(audioPlaylistUrl, audioText) }.getOrNull()
            } else null
        } else null

        val tempDir = getHlsTempDir(entity.id).apply { mkdirs() }
        val videoDir = File(tempDir, "video").apply { mkdirs() }
        val audioDir = File(tempDir, "audio").apply { mkdirs() }

        val totalSegments = videoTrack.segments.size + (audioTrack?.segments?.size ?: 0)
        val completedCount = AtomicInteger(0)
        val downloadedBytesAtomic = AtomicLong(0L)
        val keyCache = ConcurrentHashMap<String, ByteArray>()

        // Count pre-existing cached segments for instant resume
        videoTrack.segments.forEach { seg ->
            val f = File(videoDir, "seg_%06d.bin".format(seg.index))
            if (f.exists() && f.length() > 0L) {
                completedCount.incrementAndGet()
                downloadedBytesAtomic.addAndGet(f.length())
            }
        }
        audioTrack?.segments?.forEach { seg ->
            val f = File(audioDir, "seg_%06d.bin".format(seg.index))
            if (f.exists() && f.length() > 0L) {
                completedCount.incrementAndGet()
                downloadedBytesAtomic.addAndGet(f.length())
            }
        }

        repository.updateProgress(
            id = entity.id,
            status = DownloadStatus.DOWNLOADING,
            downloadedBytes = downloadedBytesAtomic.get(),
            totalBytes = entity.totalBytes,
            completedSegments = completedCount.get(),
            totalSegments = totalSegments,
            errorMessage = null
        )

        val segSemaphore = Semaphore(4)
        val windowStart = AtomicLong(System.currentTimeMillis())
        val windowBytes = AtomicLong(0L)
        val lastDbPush = AtomicLong(System.currentTimeMillis())

        suspend fun downloadTrackSegments(
            track: ParsedHlsTrack,
            dir: File,
            isVideoTrack: Boolean
        ): File {
            val initFile = if (track.initMapUrl != null) {
                File(dir, "init.mp4").also { f ->
                    if (!f.exists()) {
                        val bytes = fetchBytesWithRetry(track.initMapUrl, entity, null, retries = 3)
                            ?: error("Failed to fetch HLS init segment")
                        f.writeBytes(bytes)
                    }
                }
            } else null

            val jobs = track.segments.map { seg ->
                async(Dispatchers.IO) {
                    segSemaphore.withPermit {
                        if (!isActive || pausedIds.contains(entity.id)) return@withPermit
                        val segFile = File(dir, "seg_%06d.bin".format(seg.index))
                        if (segFile.exists() && segFile.length() > 0L) return@withPermit

                        var rawBytes = fetchBytesWithRetry(seg.url, entity, seg.byteRangeHeader, retries = 3)
                            ?: error("Failed segment ${seg.index + 1}/${track.segments.size}")

                        if (seg.keyUri != null && seg.ivBytes != null) {
                            val keyBytes = keyCache.getOrPut(seg.keyUri) {
                                fetchBytesWithRetry(seg.keyUri, entity, null, retries = 3)
                                    ?: error("Failed to fetch AES-128 key")
                            }
                            rawBytes = decryptAes128Cbc(rawBytes, keyBytes, seg.ivBytes)
                        }

                        if (isVideoTrack) {
                            rawBytes = stripFakeTsHeaderIfNeeded(rawBytes)
                        }

                        segFile.writeBytes(rawBytes)
                        val done = completedCount.incrementAndGet()
                        val totalDownloaded = downloadedBytesAtomic.addAndGet(rawBytes.size.toLong())
                        windowBytes.addAndGet(rawBytes.size.toLong())

                        val now = System.currentTimeMillis()
                        val prevWindow = windowStart.get()
                        val dt = now - prevWindow
                        if (dt >= 350L && windowStart.compareAndSet(prevWindow, now)) {
                            val winB = windowBytes.getAndSet(0L)
                            val speed = (winB * 1000L) / dt.coerceAtLeast(1L)
                            val estimatedTotal = if (done > 0) (totalDownloaded * totalSegments) / done else entity.totalBytes
                            val eta = if (speed > 0L && estimatedTotal > totalDownloaded) {
                                (estimatedTotal - totalDownloaded) / speed
                            } else -1L
                            updateMetrics(
                                entity.id,
                                LiveDownloadMetrics(
                                    speedBytesPerSec = speed,
                                    downloadedBytes = totalDownloaded,
                                    totalBytes = estimatedTotal,
                                    completedSegments = done,
                                    totalSegments = totalSegments,
                                    activeThreads = 4,
                                    etaSeconds = eta
                                )
                            )
                            val pct = ((done * 100) / totalSegments).coerceIn(0, 99)
                            refreshForegroundService(
                                entity.title,
                                "Segment $done/$totalSegments • ${Formatters.formatSpeed(speed)}",
                                pct
                            )
                        }

                        val prevDb = lastDbPush.get()
                        if (now - prevDb >= 900L && lastDbPush.compareAndSet(prevDb, now)) {
                            val estimatedTotal = if (done > 0) (totalDownloaded * totalSegments) / done else entity.totalBytes
                            repository.updateProgress(
                                id = entity.id,
                                status = DownloadStatus.DOWNLOADING,
                                downloadedBytes = totalDownloaded,
                                totalBytes = estimatedTotal,
                                completedSegments = done,
                                totalSegments = totalSegments,
                                errorMessage = null
                            )
                        }
                    }
                }
            }
            jobs.awaitAll()

            val ext = if (initFile != null) "mp4" else "ts"
            val stitched = File(tempDir, if (isVideoTrack) "stitched_video.$ext" else "stitched_audio.$ext")
            FileOutputStream(stitched).use { out ->
                if (initFile != null && initFile.exists()) {
                    FileInputStream(initFile).use { it.copyTo(out, 64 * 1024) }
                }
                for (seg in track.segments) {
                    val segFile = File(dir, "seg_%06d.bin".format(seg.index))
                    if (segFile.exists()) {
                        FileInputStream(segFile).use { it.copyTo(out, 64 * 1024) }
                    }
                }
            }
            return stitched
        }

        val stitchedVideo = downloadTrackSegments(videoTrack, videoDir, isVideoTrack = true)
        if (!isActive || pausedIds.contains(entity.id)) return@withContext

        val stitchedAudio = if (audioTrack != null && audioTrack.segments.isNotEmpty()) {
            downloadTrackSegments(audioTrack, audioDir, isVideoTrack = false)
        } else null
        if (!isActive || pausedIds.contains(entity.id)) return@withContext

        // Remux / Merge stage
        repository.updateProgress(
            id = entity.id,
            status = DownloadStatus.MERGING,
            downloadedBytes = downloadedBytesAtomic.get(),
            totalBytes = downloadedBytesAtomic.get(),
            completedSegments = totalSegments,
            totalSegments = totalSegments,
            errorMessage = null
        )

        val mp4Name = resolveUniqueFileName(Formatters.sanitizeFileName(entity.title, "mp4"))
        val mp4Target = File(getOutputDirectory(), mp4Name)

        val finalFile: File = when {
            stitchedAudio != null && MediaRemuxer.muxVideoAndAudio(stitchedVideo, stitchedAudio, mp4Target) -> {
                mp4Target
            }
            stitchedVideo.extension == "mp4" -> {
                stitchedVideo.copyTo(mp4Target, overwrite = true)
                mp4Target
            }
            MediaRemuxer.remuxToMp4(stitchedVideo, mp4Target) -> {
                mp4Target
            }
            else -> {
                // Graceful .ts fallback if codec isn't supported by Android MediaMuxer
                val tsName = resolveUniqueFileName(Formatters.sanitizeFileName(entity.title, "ts"))
                val tsTarget = File(getOutputDirectory(), tsName)
                stitchedVideo.copyTo(tsTarget, overwrite = true)
                tsTarget
            }
        }

        tempDir.deleteRecursively()

        val finalSize = finalFile.length()
        repository.markCompleted(entity.id, finalFile.absolutePath, finalFile.name, finalSize)
        _events.tryEmit(DownloadEvent.Completed(entity.id, entity.title))
    }

    private fun buildEntityRequestBuilder(url: String, entity: DownloadEntity): Request.Builder {
        val builder = Request.Builder().url(url)
        entity.extraHeadersMap().forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) runCatching { builder.header(k, v) }
        }
        if (entity.userAgent.isNotBlank()) runCatching { builder.header("User-Agent", entity.userAgent) }
        if (entity.referer.isNotBlank()) runCatching { builder.header("Referer", entity.referer) }
        val liveCookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()
        val cookieToSend = entity.cookie.ifBlank { liveCookie }
        if (cookieToSend.isNotBlank()) runCatching { builder.header("Cookie", cookieToSend) }
        return builder
    }

    private fun stripFakeTsHeaderIfNeeded(data: ByteArray): ByteArray {
        if (data.size < 564) return data
        if (data[0] == 0x47.toByte() && data[188] == 0x47.toByte()) return data
        if (data.size >= 8 && data[4] == 'f'.code.toByte() && data[5] == 't'.code.toByte()) return data
        if (data.size >= 8 && data[4] == 'm'.code.toByte() && data[5] == 'o'.code.toByte()) return data

        val maxScan = minOf(512, data.size - 377)
        for (i in 1..maxScan) {
            if (data[i] == 0x47.toByte() && data[i + 188] == 0x47.toByte() && data[i + 376] == 0x47.toByte()) {
                return data.copyOfRange(i, data.size)
            }
        }
        return data
    }

    private fun fetchText(url: String, entity: DownloadEntity): String? {
        val req = buildEntityRequestBuilder(url, entity).build()
        return okHttpClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }
    }

    private suspend fun fetchBytesWithRetry(
        url: String,
        entity: DownloadEntity,
        rangeHeader: String?,
        retries: Int
    ): ByteArray? {
        repeat(retries + 1) { attempt ->
            val res = runCatching {
                val builder = buildEntityRequestBuilder(url, entity)
                if (!rangeHeader.isNullOrBlank()) builder.header("Range", rangeHeader)
                okHttpClient.newCall(builder.build()).execute().use { resp ->
                    if (resp.isSuccessful || resp.code == 206) resp.body?.bytes() else null
                }
            }.getOrNull()
            if (res != null) return res
            if (attempt < retries) delay(350L * (attempt + 1))
        }
        return null
    }

    private fun decryptAes128Cbc(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    private fun hexToBytes(hex: String): ByteArray {
        val padded = hex.padStart(32, '0').takeLast(32)
        return ByteArray(16) { i ->
            padded.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun intToIv(seq: Int): ByteArray {
        val iv = ByteArray(16)
        iv[12] = ((seq ushr 24) and 0xFF).toByte()
        iv[13] = ((seq ushr 16) and 0xFF).toByte()
        iv[14] = ((seq ushr 8) and 0xFF).toByte()
        iv[15] = (seq and 0xFF).toByte()
        return iv
    }

    private fun getHlsTempDir(id: String): File = File(context.cacheDir, "hls_$id")
    private fun getChunkDir(id: String): File = File(context.cacheDir, "chunks_$id")

    private fun resolveUniqueFileName(desired: String): String {
        val dir = getOutputDirectory()
        if (!File(dir, desired).exists()) return desired
        val base = desired.substringBeforeLast('.')
        val ext = desired.substringAfterLast('.', "mp4")
        var counter = 2
        while (File(dir, "${base}_$counter.$ext").exists()) {
            counter++
        }
        return "${base}_$counter.$ext"
    }

    private fun isOnWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun updateMetrics(id: String, metrics: LiveDownloadMetrics) {
        _liveMetrics.update { current -> current + (id to metrics) }
    }

    private fun removeMetrics(id: String) {
        _liveMetrics.update { current -> current - id }
    }

    private fun refreshForegroundService(
        title: String = "Kestrel Downloads",
        detail: String = "Active downloads running",
        progress: Int = -1
    ) {
        if (activeJobs.isEmpty()) {
            DownloadForegroundService.stop(context)
        } else {
            val count = activeJobs.size
            val header = if (count > 1) "$title (+${count - 1} more)" else title
            DownloadForegroundService.updateProgress(context, header, detail, progress)
        }
    }

    companion object {
        private const val MULTI_THREAD_MIN_BYTES = 4L * 1024L * 1024L // 4 MB threshold for 4x parallel Range
    }
}
