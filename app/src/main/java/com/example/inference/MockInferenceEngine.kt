package com.example.inference

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A simulated inference engine used as a fallback until the native llama.cpp 
 * implementation is fully integrated via JNI.
 */
class MockInferenceEngine : LocalInferenceEngine {
    
    private var isLoaded = false
    private val isCancelled = AtomicBoolean(false)
    private var currentModelPath: String? = null

    override suspend fun initialize() {
        delay(500) // Simulate init
    }

    override suspend fun loadModel(localModelPath: String) {
        // Simulate RAM/Corruption checks
        delay(1500)
        isLoaded = true
        currentModelPath = localModelPath
    }

    override suspend fun unloadModel() {
        delay(500)
        isLoaded = false
        currentModelPath = null
    }

    override fun isModelLoaded(): Boolean = isLoaded

    override fun generateResponse(
        messages: List<ChatMessageData>,
        settings: InferenceSettings
    ): Flow<String> = flow {
        throw InferenceError.ModelFailedToLoad("Native AI engine is not available in this build.")
    }

    override fun stopGeneration() {
        isCancelled.set(true)
    }

    override fun getModelMetadata(): ModelMetadata? {
        if (!isLoaded) return null
        return ModelMetadata(
            name = currentModelPath?.substringAfterLast("/") ?: "Unknown",
            architecture = "llama",
            parameterCount = 3_000_000_000,
            contextLength = 4096,
            quantization = "Q4_K_M"
        )
    }
}
