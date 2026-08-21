package com.example.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalModelDao {
    @Query("SELECT * FROM local_models ORDER BY lastUsed DESC")
    fun getAllModels(): Flow<List<LocalModelEntity>>

    @Query("SELECT * FROM local_models WHERE status = :status")
    fun getModelsByStatus(status: String): Flow<List<LocalModelEntity>>

    @Query("SELECT * FROM local_models WHERE id = :id LIMIT 1")
    suspend fun getModelById(id: String): LocalModelEntity?

    @Query("SELECT * FROM local_models WHERE downloadId = :downloadId LIMIT 1")
    suspend fun getModelByDownloadId(downloadId: Long): LocalModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertModel(model: LocalModelEntity)

    @Update
    suspend fun updateModel(model: LocalModelEntity)

    @Query("UPDATE local_models SET status = :status WHERE id = :id")
    suspend fun updateModelStatus(id: String, status: String)

    @Query("UPDATE local_models SET status = :status WHERE downloadId = :downloadId")
    suspend fun updateStatusByDownloadId(downloadId: Long, status: String)

    @Delete
    suspend fun deleteModel(model: LocalModelEntity)
}
