package com.example.inference

sealed class InferenceError(message: String) : Exception(message) {
    class InsufficientRam(message: String = "Device does not have enough RAM for this model.") : InferenceError(message)
    class InsufficientStorage(message: String = "Not enough storage to load model.") : InferenceError(message)
    class CorruptedModel(message: String = "The GGUF file appears to be corrupted or invalid.") : InferenceError(message)
    class ModelFailedToLoad(message: String = "Failed to load the model into memory.") : InferenceError(message)
    class UnsupportedArchitecture(message: String = "This model architecture is not supported by the current engine.") : InferenceError(message)
    class GenerationCancelled(message: String = "Generation was cancelled by the user.") : InferenceError(message)
    class UnknownError(message: String) : InferenceError(message)
}

data class InferenceSettings(
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val maxTokens: Int = 1024,
    val contextLength: Int = 2048,
    val cpuThreads: Int = 4,
    val useGpu: Boolean = false
)

data class ModelMetadata(
    val name: String,
    val architecture: String,
    val parameterCount: Long,
    val contextLength: Int,
    val quantization: String
)

data class ChatMessageData(
    val isUser: Boolean,
    val text: String
)
