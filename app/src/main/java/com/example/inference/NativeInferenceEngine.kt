package com.example.inference

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import android.util.Log

/**
 * Native JNI Bridge for llama.cpp.
 * Connects the Kotlin UI layer to the C++ logic.
 */
class NativeInferenceEngine : LocalInferenceEngine {

    companion object {
        private var isLibraryLoaded = false
        
        init {
            try {
                System.loadLibrary("localmind_jni")
                isLibraryLoaded = true
                Log.i("NativeInferenceEngine", "Successfully loaded localmind_jni.so")
            } catch (e: UnsatisfiedLinkError) {
                Log.e("NativeInferenceEngine", "Failed to load native library. Falling back to mock if needed.", e)
            }
        }
    }

    // Pointer to the native llama_context / llama_model struct
    private var nativeModelPointer: Long = 0L

    override suspend fun initialize() = withContext(Dispatchers.IO) {
        if (isLibraryLoaded) {
            nativeInit()
        }
    }

    override suspend fun loadModel(localModelPath: String) = withContext(Dispatchers.IO) {
        if (!isLibraryLoaded) throw InferenceError.ModelFailedToLoad("Native AI engine is not available in this build.")
        
        nativeModelPointer = nativeLoadModel(localModelPath)
        if (nativeModelPointer == 0L) {
            throw InferenceError.ModelFailedToLoad("Failed to load model file from: $localModelPath")
        }
    }

    override suspend fun unloadModel() = withContext(Dispatchers.IO) {
        if (isLibraryLoaded && nativeModelPointer != 0L) {
            nativeUnloadModel(nativeModelPointer)
            nativeModelPointer = 0L
        }
    }

    override fun isModelLoaded(): Boolean = nativeModelPointer != 0L

    interface TokenCallback {
        fun onToken(token: String)
    }

    override fun generateResponse(
        messages: List<ChatMessageData>,
        settings: InferenceSettings
    ): Flow<String> = callbackFlow {
        if (!isLibraryLoaded || nativeModelPointer == 0L) {
            close(InferenceError.ModelFailedToLoad("Native AI engine is not available in this build."))
            return@callbackFlow
        }
        
        // Convert message history to a single prompt string for the model (simplified)
        val prompt = messages.joinToString("\n") { if (it.isUser) "User: ${it.text}" else "AI: ${it.text}" } + "\nAI:"
        
        val callback = object : TokenCallback {
            override fun onToken(token: String) {
                trySend(token)
            }
        }
        
        // This blocks the current IO thread while generation happens in C++
        withContext(Dispatchers.IO) {
            nativeGenerateTokens(nativeModelPointer, prompt, callback)
            close() // Close the flow when generation completes natively
        }
        
        awaitClose { 
            stopGeneration() 
        }
    }

    override fun stopGeneration() {
        if (isLibraryLoaded && nativeModelPointer != 0L) {
            nativeStopGeneration(nativeModelPointer)
        }
    }

    override fun getModelMetadata(): ModelMetadata? {
        if (!isLibraryLoaded || nativeModelPointer == 0L) return null
        
        // Placeholder metadata. Ideally fetched via a nativeGetModelMetadata JNI call.
        return ModelMetadata(
            name = "Local Model",
            architecture = "llama",
            parameterCount = 0L,
            contextLength = 4096,
            quantization = "GGUF"
        )
    }

    // =========================================================================
    // EXTERNAL JNI FUNCTIONS (Implemented in llama_jni.cpp)
    // =========================================================================
    private external fun nativeInit()
    private external fun nativeLoadModel(path: String): Long
    private external fun nativeUnloadModel(ptr: Long)
    private external fun nativeGenerateTokens(ptr: Long, prompt: String, callback: TokenCallback)
    private external fun nativeStopGeneration(ptr: Long)
}
