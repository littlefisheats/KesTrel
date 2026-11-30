package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for persisting and querying download manager tasks reactively via Flow
 * and updating progress, file paths, and status transitions off the main thread.
 */
@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status != 'COMPLETED' ORDER BY createdAt DESC")
    fun observeActive(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' ORDER BY COALESCE(completedAt, updatedAt) DESC")
    fun observeCompleted(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status = :status ORDER BY updatedAt DESC")
    fun observeByStatus(status: DownloadStatus): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status IN (:statuses) ORDER BY updatedAt DESC")
    fun observeByStatuses(statuses: List<DownloadStatus>): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<DownloadEntity?>

    @Query("SELECT COUNT(*) FROM downloads WHERE status = :status")
    fun observeCountByStatus(status: DownloadStatus): Flow<Int>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE url = :url ORDER BY createdAt DESC LIMIT 1")
    suspend fun getByUrl(url: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status = :status ORDER BY createdAt ASC")
    suspend fun getByStatus(status: DownloadStatus): List<DownloadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DownloadEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<DownloadEntity>)

    @Update
    suspend fun update(item: DownloadEntity)

    @Delete
    suspend fun delete(item: DownloadEntity)

    @Query(
        "UPDATE downloads SET status = :status, errorMessage = :errorMessage, updatedAt = :updatedAt " +
            "WHERE id = :id"
    )
    suspend fun updateStatus(
        id: String,
        status: DownloadStatus,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE downloads SET status = :status, progressPercent = :progressPercent, " +
            "downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, " +
            "completedSegments = :completedSegments, totalSegments = :totalSegments, " +
            "errorMessage = :errorMessage, updatedAt = :updatedAt " +
            "WHERE id = :id"
    )
    suspend fun updateProgress(
        id: String,
        status: DownloadStatus,
        progressPercent: Int,
        downloadedBytes: Long,
        totalBytes: Long,
        completedSegments: Int,
        totalSegments: Int,
        errorMessage: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE downloads SET localFilePath = :localFilePath, fileName = :fileName, updatedAt = :updatedAt " +
            "WHERE id = :id"
    )
    suspend fun updateFilePath(
        id: String,
        localFilePath: String,
        fileName: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE downloads SET status = 'COMPLETED', progressPercent = 100, " +
            "localFilePath = :localFilePath, fileName = :fileName, " +
            "downloadedBytes = :finalBytes, totalBytes = :finalBytes, " +
            "errorMessage = NULL, completedAt = :completedAt, updatedAt = :updatedAt " +
            "WHERE id = :id"
    )
    suspend fun markCompleted(
        id: String,
        localFilePath: String,
        fileName: String,
        finalBytes: Long,
        completedAt: Long = System.currentTimeMillis(),
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE downloads SET title = :title, fileName = :fileName, localFilePath = :newPath, " +
            "updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun rename(
        id: String,
        title: String,
        fileName: String,
        newPath: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE downloads SET exportedToGallery = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markExported(id: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM downloads WHERE status = :status")
    suspend fun deleteByStatus(status: DownloadStatus)

    @Query("UPDATE downloads SET status = 'PAUSED', updatedAt = :updatedAt WHERE status IN ('DOWNLOADING', 'QUEUED', 'MERGING')")
    suspend fun pauseAllRunningOnBoot(updatedAt: Long = System.currentTimeMillis())
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE url = :url")
    suspend fun deleteByUrl(url: String)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 30")
    fun observeRecent(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: HistoryEntity)

    @Query("DELETE FROM history WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM history")
    suspend fun clearAll()
}
