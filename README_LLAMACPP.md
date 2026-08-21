# LocalMind AI - llama.cpp Integration Guide

This document outlines the architecture and future steps required to fully integrate `llama.cpp` for native, offline AI inference on Android, replacing the current `MockInferenceEngine`.

## 1. Project Architecture (Modular Inference Layer)

The application is structured to isolate the UI from the C++ inference engine:

-   **`LocalInferenceEngine.kt`**: The core interface. The chat UI only knows about this.
-   **`MockInferenceEngine.kt`**: Currently simulates the AI. Remove or disable this once native is ready.
-   **`NativeInferenceEngine.kt`**: The placeholder for the real JNI bridge.
-   **`ModelManager.kt`**: Handles copying files from public Downloads to the private app storage (`context.filesDir/models`). **Important:** llama.cpp must read the model from this private path for security and stability.

## 2. Steps to Integrate llama.cpp (Android Studio)

To complete the offline AI implementation, follow these steps inside Android Studio:

### Step A: Setup NDK and CMake
1. Open `app/build.gradle.kts`.
2. Add the `externalNativeBuild` block configuring CMake.
3. Add NDK version configuration.

### Step B: Compile llama.cpp for arm64-v8a
1. Clone the official `ggerganov/llama.cpp` repository into your project (e.g., `app/src/main/cpp/llama.cpp`).
2. Create an `app/src/main/cpp/CMakeLists.txt` file that builds `llama.cpp` as a shared library (`libllamacpp_jni.so`).

### Step C: Implement the JNI Bridge
1. Open `NativeInferenceEngine.kt`.
2. Uncomment the `System.loadLibrary` block.
3. Create a C++ file (e.g., `native-lib.cpp`) in `app/src/main/cpp/`.
4. Implement the external functions defined in `NativeInferenceEngine.kt`:
   - `nativeInit()`
   - `nativeLoadModel()`: Pass the absolute path string (from `LocalModelEntity.localPath`) to `llama_load_model_from_file()`.
   - `nativeGenerateTokens()`

### Step D: Handle Token Streaming
Because text generation takes time, you must not block the main Android UI thread. 
- In C++, use a callback function or thread that emits generated tokens back to Kotlin.
- In Kotlin, wrap this JNI callback in a `callbackFlow` to match the `Flow<String>` return type of `LocalInferenceEngine.generateResponse()`.

### Step E: Memory and Error Handling
- Use the `InferenceError` sealed classes provided in `InferenceModels.kt`.
- Before loading, use `ModelManager` to verify the device has enough RAM compared to the model size (e.g., a 4GB Q4 GGUF model requires ~4.5GB of free RAM).
- Catch `std::bad_alloc` in C++ and throw `InferenceError.InsufficientRam` back to Kotlin.

## 3. Storage and Permissions

The app currently uses the Android `DownloadManager` which saves to public `Downloads`. The provided `ModelManager.importModelToPrivateStorage()` takes the URI of the downloaded file and copies it directly into the app's internal sandbox. 

Always pass the `localPath` from `ModelManager` to the C++ layer, never the raw URI.
