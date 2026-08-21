package com.example.inference

import kotlinx.coroutines.flow.Flow

/**
 * Core interface for the local AI inference engine.
 * The UI layer should only communicate with this interface, ensuring the underlying
 * implementation (e.g., Mock vs Native llama.cpp) can be swapped seamlessly.
 */
interface LocalInferenceEngine {
    suspend fun initialize()
    
    @Throws(InferenceError::class)
    suspend fun loadModel(localModelPath: String)
    
    suspend fun unloadModel()
    
    fun isModelLoaded(): Boolean
    
    fun generateResponse(
        messages: List<ChatMessageData>, 
        settings: InferenceSettings
    ): Flow<String>
    
    fun stopGeneration()
    
    fun getModelMetadata(): ModelMetadata?
}
