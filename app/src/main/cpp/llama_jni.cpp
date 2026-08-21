#include <jni.h>
#include <string>
#include <vector>
#include <algorithm>
#include <thread>
#include <atomic>
#include <mutex>
#include <cstring>
#include <unistd.h>
#include <sys/stat.h>
#include <android/log.h>

// Attempt to include llama.h from configured paths
#if __has_include(<llama.h>)
#include <llama.h>
#define LLAMA_AVAILABLE 1
#elif __has_include("llama.h")
#include "llama.h"
#define LLAMA_AVAILABLE 1
#elif __has_include("llama.cpp/include/llama.h")
#include "llama.cpp/include/llama.h"
#define LLAMA_AVAILABLE 1
#elif __has_include("llama.cpp/llama.h")
#include "llama.cpp/llama.h"
#define LLAMA_AVAILABLE 1
#else
#define LLAMA_AVAILABLE 0
#endif

#define LOG_TAG "LocalMind_JNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#if LLAMA_AVAILABLE

struct NativeModelContext {
    llama_model* model = nullptr;
    llama_context* ctx = nullptr;
    const llama_vocab* vocab = nullptr;
    std::mutex inference_mutex;
    std::atomic<bool> is_cancelled{false};
};

static void batch_add_token(llama_batch & batch, llama_token id, llama_pos pos, const std::vector<llama_seq_id> & seq_ids, bool logits) {
    batch.token   [batch.n_tokens] = id;
    batch.pos     [batch.n_tokens] = pos;
    batch.n_seq_id[batch.n_tokens] = static_cast<int32_t>(seq_ids.size());
    for (size_t i = 0; i < seq_ids.size(); ++i) {
        batch.seq_id[batch.n_tokens][i] = seq_ids[i];
    }
    batch.logits  [batch.n_tokens] = logits ? 1 : 0;
    batch.n_tokens++;
}

#endif

extern "C" JNIEXPORT void JNICALL
Java_com_example_inference_NativeInferenceEngine_nativeInit(JNIEnv *env, jobject thiz) {
    LOGI("nativeInit called.");
#if LLAMA_AVAILABLE
    llama_backend_init();
    LOGI("llama_backend_init completed successfully.");
#else
    LOGW("llama.cpp source not linked in current compilation environment.");
#endif
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_example_inference_NativeInferenceEngine_nativeLoadModel(JNIEnv *env, jobject thiz, jstring path) {
    if (path == nullptr) {
        LOGE("nativeLoadModel: path parameter is null");
        return 0;
    }

    const char *native_path = env->GetStringUTFChars(path, nullptr);
    if (!native_path || strlen(native_path) == 0) {
        LOGE("nativeLoadModel: empty path string");
        if (native_path) env->ReleaseStringUTFChars(path, native_path);
        return 0;
    }

    LOGI("nativeLoadModel: validating path %s", native_path);

    // Verify file accessibility on disk
    struct stat st;
    if (stat(native_path, &st) != 0 || !S_ISREG(st.st_mode) || access(native_path, R_OK) != 0) {
        LOGE("nativeLoadModel: file does not exist or is unreadable at %s", native_path);
        env->ReleaseStringUTFChars(path, native_path);
        return 0;
    }

#if LLAMA_AVAILABLE
    // Initialize model parameters
    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0; // Android CPU inference

    LOGI("Loading GGUF model via llama_model_load_from_file...");
    llama_model * model = llama_model_load_from_file(native_path, model_params);
    if (!model) {
        LOGE("llama_model_load_from_file failed for %s", native_path);
        env->ReleaseStringUTFChars(path, native_path);
        return 0;
    }

    // Configure context parameters for mobile
    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = 2048;
    ctx_params.n_batch = 512;
    
    int num_threads = std::max(1, std::min(4, static_cast<int>(std::thread::hardware_concurrency())));
    ctx_params.n_threads = num_threads;
    ctx_params.n_threads_batch = num_threads;

    LOGI("Creating llama context with n_ctx=%d, n_threads=%d...", ctx_params.n_ctx, num_threads);
    llama_context * ctx = llama_init_from_model(model, ctx_params);
    if (!ctx) {
        LOGE("llama_init_from_model failed for %s", native_path);
        llama_model_free(model);
        env->ReleaseStringUTFChars(path, native_path);
        return 0;
    }

    const llama_vocab * vocab = llama_model_get_vocab(model);

    auto * wrapper = new NativeModelContext();
    wrapper->model = model;
    wrapper->ctx = ctx;
    wrapper->vocab = vocab;
    wrapper->is_cancelled.store(false);

    env->ReleaseStringUTFChars(path, native_path);
    LOGI("Model and context successfully created. Native handle: %p", wrapper);
    return reinterpret_cast<jlong>(wrapper);
#else
    LOGE("nativeLoadModel: llama.cpp engine is not available in this build.");
    env->ReleaseStringUTFChars(path, native_path);
    return 0;
#endif
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_inference_NativeInferenceEngine_nativeUnloadModel(JNIEnv *env, jobject thiz, jlong ptr) {
    LOGI("nativeUnloadModel called for ptr: %lld", (long long)ptr);
    if (ptr == 0) return;

#if LLAMA_AVAILABLE
    auto * wrapper = reinterpret_cast<NativeModelContext *>(ptr);
    if (wrapper) {
        std::lock_guard<std::mutex> lock(wrapper->inference_mutex);
        wrapper->is_cancelled.store(true);

        if (wrapper->ctx) {
            llama_free(wrapper->ctx);
            wrapper->ctx = nullptr;
        }
        if (wrapper->model) {
            llama_model_free(wrapper->model);
            wrapper->model = nullptr;
        }
        delete wrapper;
        LOGI("Native model and context freed.");
    }
#endif
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_inference_NativeInferenceEngine_nativeStopGeneration(JNIEnv *env, jobject thiz, jlong ptr) {
    LOGI("nativeStopGeneration called for ptr: %lld", (long long)ptr);
    if (ptr == 0) return;

#if LLAMA_AVAILABLE
    auto * wrapper = reinterpret_cast<NativeModelContext *>(ptr);
    if (wrapper) {
        wrapper->is_cancelled.store(true);
    }
#endif
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_inference_NativeInferenceEngine_nativeGenerateTokens(
        JNIEnv *env, 
        jobject thiz, 
        jlong ptr, 
        jstring prompt, 
        jobject callback
) {
    if (ptr == 0 || prompt == nullptr || callback == nullptr) {
        LOGE("nativeGenerateTokens: Invalid parameters");
        return;
    }

    const char *native_prompt = env->GetStringUTFChars(prompt, nullptr);
    if (!native_prompt) {
        LOGE("nativeGenerateTokens: Failed to get prompt UTF string");
        return;
    }

    jclass callbackClass = env->GetObjectClass(callback);
    if (!callbackClass) {
        LOGE("nativeGenerateTokens: Failed to get callback class");
        env->ReleaseStringUTFChars(prompt, native_prompt);
        return;
    }

    jmethodID onTokenMethod = env->GetMethodID(callbackClass, "onToken", "(Ljava/lang/String;)V");
    if (!onTokenMethod) {
        LOGE("nativeGenerateTokens: Failed to get onToken method ID");
        env->ReleaseStringUTFChars(prompt, native_prompt);
        return;
    }

#if LLAMA_AVAILABLE
    auto * wrapper = reinterpret_cast<NativeModelContext *>(ptr);
    if (!wrapper || !wrapper->model || !wrapper->ctx || !wrapper->vocab) {
        LOGE("nativeGenerateTokens: Invalid native context pointer");
        env->ReleaseStringUTFChars(prompt, native_prompt);
        return;
    }

    std::lock_guard<std::mutex> lock(wrapper->inference_mutex);
    wrapper->is_cancelled.store(false);

    const llama_vocab * vocab = wrapper->vocab;
    const size_t prompt_len = strlen(native_prompt);

    // 1. Tokenize input prompt
    int n_prompt_tokens = -llama_tokenize(vocab, native_prompt, prompt_len, nullptr, 0, true, true);
    if (n_prompt_tokens <= 0) {
        n_prompt_tokens = 2048;
    }
    std::vector<llama_token> prompt_tokens(n_prompt_tokens);
    n_prompt_tokens = llama_tokenize(vocab, native_prompt, prompt_len, prompt_tokens.data(), prompt_tokens.size(), true, true);
    if (n_prompt_tokens < 0) {
        prompt_tokens.resize(-n_prompt_tokens);
        n_prompt_tokens = llama_tokenize(vocab, native_prompt, prompt_len, prompt_tokens.data(), prompt_tokens.size(), true, true);
    }
    if (n_prompt_tokens > 0) {
        prompt_tokens.resize(n_prompt_tokens);
    } else {
        LOGE("nativeGenerateTokens: Tokenization failed");
        env->ReleaseStringUTFChars(prompt, native_prompt);
        return;
    }

    LOGI("nativeGenerateTokens: Prompt tokenized into %zu tokens", prompt_tokens.size());

    // 2. Clear KV Cache for fresh evaluation
    llama_kv_cache_clear(wrapper->ctx);

    // 3. Evaluate prompt in chunks
    const int batch_capacity = 512;
    llama_batch batch = llama_batch_init(batch_capacity, 0, 1);

    for (size_t i = 0; i < prompt_tokens.size(); i += batch_capacity) {
        if (wrapper->is_cancelled.load()) {
            LOGI("Generation cancelled during prompt processing.");
            llama_batch_free(batch);
            env->ReleaseStringUTFChars(prompt, native_prompt);
            return;
        }

        size_t n_eval = std::min(static_cast<size_t>(batch_capacity), prompt_tokens.size() - i);
        batch.n_tokens = 0;

        for (size_t j = 0; j < n_eval; ++j) {
            bool is_last = (i + j == prompt_tokens.size() - 1);
            batch_add_token(batch, prompt_tokens[i + j], static_cast<llama_pos>(i + j), { 0 }, is_last);
        }

        if (llama_decode(wrapper->ctx, batch) != 0) {
            LOGE("llama_decode failed during prompt processing");
            llama_batch_free(batch);
            env->ReleaseStringUTFChars(prompt, native_prompt);
            return;
        }
    }

    // 4. Initialize Sampler
    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    llama_sampler * smpl = llama_sampler_chain_init(sparams);
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(1337));

    int n_cur = static_cast<int>(prompt_tokens.size());
    int n_generated = 0;
    const int max_tokens = 512;
    char token_buf[256];

    // 5. Generation loop
    while (n_cur < 2048 && n_generated < max_tokens) {
        if (wrapper->is_cancelled.load()) {
            LOGI("Generation stopped by cancellation flag.");
            break;
        }

        // Sample next token
        llama_token new_token_id = llama_sampler_sample(smpl, wrapper->ctx, -1);
        llama_sampler_accept(smpl, new_token_id);

        // Check for End-Of-Generation / EOS
        if (llama_vocab_is_eog(vocab, new_token_id)) {
            LOGI("EOG token detected. Generation complete.");
            break;
        }

        // Convert token to text piece
        int n_chars = llama_token_to_piece(vocab, new_token_id, token_buf, sizeof(token_buf), 0, false);
        if (n_chars > 0) {
            std::string piece(token_buf, n_chars);
            jstring jpiece = env->NewStringUTF(piece.c_str());
            if (jpiece != nullptr) {
                env->CallVoidMethod(callback, onTokenMethod, jpiece);
                env->DeleteLocalRef(jpiece);
            }
        }

        // Decode new token
        batch.n_tokens = 0;
        batch_add_token(batch, new_token_id, static_cast<llama_pos>(n_cur), { 0 }, true);
        n_cur++;
        n_generated++;

        if (llama_decode(wrapper->ctx, batch) != 0) {
            LOGE("llama_decode failed during token generation step %d", n_generated);
            break;
        }
    }

    llama_sampler_free(smpl);
    llama_batch_free(batch);
    LOGI("Generation finished. Total tokens generated: %d", n_generated);
#else
    LOGE("nativeGenerateTokens: llama.cpp engine is not available in this build.");
#endif

    env->ReleaseStringUTFChars(prompt, native_prompt);
}
