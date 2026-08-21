package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ModelStatus {
    DOWNLOADING,
    DOWNLOADED,
    IMPORTING,
    VALIDATING,
    READY,
    LOADING,
    LOADED,
    ERROR
}

@Entity(tableName = "local_models")
data class LocalModelEntity(
    @PrimaryKey val id: String, // format: author/name/filename
    val name: String,
    val repository: String,
    val filename: String,
    val localPath: String,
    val fileSize: Long,
    val format: String,
    val quantization: String,
    val status: String, 
    val downloadDate: Long,
    val lastUsed: Long,
    val downloadId: Long = -1L
)
