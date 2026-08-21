package com.example.repository

import com.example.data.HFModel
import com.example.data.NetworkModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class HuggingFaceRepository {
    private val api = NetworkModule.api

    suspend fun searchGgufModels(query: String): List<HFModel> = withContext(Dispatchers.IO) {
        // Enforce GGUF filter natively to ensure compatibility with local inference
        api.searchModels(search = query, filter = "gguf")
    }

    suspend fun getGgufFilesForModel(modelId: String): List<String> = withContext(Dispatchers.IO) {
        val details = api.getModelDetails(modelId)
        details.siblings
            ?.map { it.rfilename }
            ?.filter { it.endsWith(".gguf") }
            ?: emptyList()
    }
}
