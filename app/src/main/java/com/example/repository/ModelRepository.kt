package com.example.repository

import com.example.data.db.LocalModelDao
import com.example.data.db.LocalModelEntity
import kotlinx.coroutines.flow.Flow

class ModelRepository(private val localModelDao: LocalModelDao) {
    fun getAllLocalModels(): Flow<List<LocalModelEntity>> {
        return localModelDao.getAllModels()
    }
    
    suspend fun getModelById(id: String): LocalModelEntity? {
        return localModelDao.getModelById(id)
    }
    
    suspend fun updateLastUsed(id: String) {
        val model = localModelDao.getModelById(id)
        if (model != null) {
            localModelDao.updateModel(model.copy(lastUsed = System.currentTimeMillis()))
        }
    }
    
    suspend fun deleteModel(model: LocalModelEntity) {
        // Implementation would also delete the actual file via ModelManager
        localModelDao.deleteModel(model)
    }
}
