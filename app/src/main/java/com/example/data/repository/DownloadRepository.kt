package com.example.data.repository

import com.example.data.local.BookmarkDao
import com.example.data.local.BookmarkEntity
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntity
import com.example.data.local.HistoryDao
import com.example.data.local.HistoryEntity
import com.example.data.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

class DownloadRepository(
    private val downloadDao: DownloadDao,
    private val bookmarkDao: BookmarkDao,
    private val historyDao: HistoryDao
) {
    val activeDownloads: Flow<List<DownloadEntity>> = downloadDao.observeActive()
    val completedDownloads: Flow<List<DownloadEntity>> = downloadDao.observeCompleted()
    val allDownloads: Flow<List<DownloadEntity>> = downloadDao.observeAll()
    val queuedDownloads: Flow<List<DownloadEntity>> = downloadDao.observeByStatus(DownloadStatus.QUEUED)
    val runningDownloads: Flow<List<DownloadEntity>> = downloadDao.observeByStatus(DownloadStatus.DOWNLOADING)
    val bookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()
    val recentHistory: Flow<List<HistoryEntity>> = historyDao.observeRecent()

    fun observeByStatus(status: DownloadStatus): Flow<List<DownloadEntity>> =
        downloadDao.observeByStatus(status)

    fun observeDownloadById(id: String): Flow<DownloadEntity?> =
        downloadDao.observeById(id)

    fun observeCountByStatus(status: DownloadStatus): Flow<Int> =
        downloadDao.observeCountByStatus(status)

    suspend fun getDownloadById(id: String): DownloadEntity? = downloadDao.getById(id)

    suspend fun getDownloadByUrl(url: String): DownloadEntity? = downloadDao.getByUrl(url)

    suspend fun getDownloadsByStatus(status: DownloadStatus): List<DownloadEntity> =
        downloadDao.getByStatus(status)

    suspend fun upsertDownload(entity: DownloadEntity) = downloadDao.upsert(entity)

    suspend fun updateStatus(
        id: String,
        status: DownloadStatus,
        errorMessage: String? = null
    ) = downloadDao.updateStatus(
        id = id,
        status = status,
        errorMessage = errorMessage
    )

    suspend fun updateProgress(
        id: String,
        status: DownloadStatus,
        downloadedBytes: Long,
        totalBytes: Long,
        completedSegments: Int = 0,
        totalSegments: Int = 0,
        errorMessage: String? = null
    ) {
        val percent = DownloadEntity.computeProgressPercent(
            status = status,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            completedSegments = completedSegments,
            totalSegments = totalSegments
        )
        downloadDao.updateProgress(
            id = id,
            status = status,
            progressPercent = percent,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            completedSegments = completedSegments,
            totalSegments = totalSegments,
            errorMessage = errorMessage
        )
    }

    suspend fun updateFilePath(id: String, localFilePath: String, fileName: String) =
        downloadDao.updateFilePath(id, localFilePath, fileName)

    suspend fun markCompleted(id: String, localFilePath: String, fileName: String, finalBytes: Long) =
        downloadDao.markCompleted(id, localFilePath, fileName, finalBytes)

    suspend fun renameDownload(id: String, title: String, fileName: String, newPath: String) =
        downloadDao.rename(id, title, fileName, newPath)

    suspend fun markExported(id: String) = downloadDao.markExported(id)

    suspend fun deleteDownload(id: String) = downloadDao.deleteById(id)

    suspend fun deleteDownloadsByStatus(status: DownloadStatus) = downloadDao.deleteByStatus(status)

    suspend fun pauseAllRunningOnBoot() = downloadDao.pauseAllRunningOnBoot()

    suspend fun addBookmark(url: String, title: String) {
        bookmarkDao.insert(BookmarkEntity(url = url, title = title.ifBlank { url }))
    }

    suspend fun removeBookmark(url: String) = bookmarkDao.deleteByUrl(url)

    suspend fun recordHistory(url: String, title: String) {
        if (url.startsWith("http://") || url.startsWith("https://")) {
            historyDao.deleteByUrl(url)
            historyDao.insert(HistoryEntity(url = url, title = title.ifBlank { url }))
        }
    }

    suspend fun clearHistory() = historyDao.clearAll()
}
