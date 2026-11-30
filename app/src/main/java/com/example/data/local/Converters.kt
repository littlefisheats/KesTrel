package com.example.data.local

import androidx.room.TypeConverter
import com.example.data.model.DownloadStatus
import com.example.data.model.StreamFormat

/**
 * Room TypeConverters for strongly-typed download manager enums.
 * Persists enum names as readable SQLite TEXT values with safe fallbacks for forward compatibility.
 */
class Converters {

    @TypeConverter
    fun fromDownloadStatus(status: DownloadStatus): String = status.name

    @TypeConverter
    fun toDownloadStatus(value: String?): DownloadStatus {
        if (value.isNullOrBlank()) return DownloadStatus.QUEUED
        return runCatching { DownloadStatus.valueOf(value) }.getOrDefault(DownloadStatus.QUEUED)
    }

    @TypeConverter
    fun fromStreamFormat(format: StreamFormat): String = format.name

    @TypeConverter
    fun toStreamFormat(value: String?): StreamFormat {
        if (value.isNullOrBlank()) return StreamFormat.MP4
        return runCatching { StreamFormat.valueOf(value) }.getOrDefault(StreamFormat.MP4)
    }
}
