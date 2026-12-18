package com.example.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "compression_history")
data class CompressionHistory(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "filename")
    val filename: String,
    @ColumnInfo(name = "original_file_name")
    val originalFileName: String,
    @ColumnInfo(name = "file_size")
    val fileSize: Long,
    @ColumnInfo(name = "original_size_bytes")
    val originalSizeBytes: Long,
    @ColumnInfo(name = "space_saved_bytes")
    val spaceSavedBytes: Long,
    @ColumnInfo(name = "compression_percentage")
    val compressionPercentage: Double,
    @ColumnInfo(name = "compression_mode")
    val compressionMode: String,
    @ColumnInfo(name = "page_count")
    val pageCount: Int,
    @ColumnInfo(name = "timestamp")
    val timestamp: Long,
    @ColumnInfo(name = "managed_file_path")
    val managedFilePath: String? = null,
    @ColumnInfo(name = "exported_uri_string")
    val exportedUriString: String? = null
)
