#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <cmath>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"

#define LOG_TAG "LocalMindLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::mutex g_mutex;
llama_model * g_model = nullptr;
llama_context * g_ctx = nullptr;
std::atomic<bool> g_cancel_requested{false};
std::atomic<bool> g_backend_initialized{false};
int32_t g_n_ctx = 0;
int32_t g_n_threads = 2;

void ensure_backend_initialized() {
    bool expected = false;
    if (g_backend_initialized.compare_exchange_strong(expected, true)) {
        llama_backend_init();
        LOGI("llama.cpp backend initialized");
    }
}

void unload_locked() {
    if (g_ctx != nullptr) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model != nullptr) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    g_n_ctx = 0;
}

bool contains_stop_sequence(const std::string & text) {
    return text.find("<|im_end|>") != std::string::npos ||
           text.find("<|endoftext|>") != std::string::npos ||
           text.find("</s>") != std::string::npos;
}

std::string strip_stop_suffix(const std::string & piece) {
    const char * stops[] = {"<|im_end|>", "<|endoftext|>", "</s>"};
    std::string result = piece;
    for (const char * stop : stops) {
        size_t pos = result.find(stop);
        if (pos != std::string::npos) {
            result = result.substr(0, pos);
        }
    }
    return result;
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_localmind_departmentai_domain_inference_LlamaNativeBridge_nativeLoadModel(
        JNIEnv * env,
        jobject /* thiz */,
        jstring model_path,
        jint n_ctx,
        jint n_threads) {
    if (model_path == nullptr) {
        LOGE("Model path is null");
        return JNI_FALSE;
    }

    const char * c_path = env->GetStringUTFChars(model_path, nullptr);
    if (c_path == nullptr) {
        return JNI_FALSE;
    }
    std::string path_str(c_path);
    env->ReleaseStringUTFChars(model_path, c_path);

    std::lock_guard<std::mutex> lock(g_mutex);
    ensure_backend_initialized();
    unload_locked();

    const int32_t clamped_ctx = (n_ctx >= 512 && n_ctx <= 4096) ? n_ctx : 2048;
    const int32_t clamped_threads = (n_threads >= 1 && n_threads <= 8) ? n_threads : 2;

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0; // Strictly CPU inference on Android
    mparams.use_mmap = true;
    mparams.use_mlock = false;

    LOGI("Loading model: %s (n_ctx=%d, n_threads=%d)", path_str.c_str(), clamped_ctx, clamped_threads);
    llama_model * model = llama_model_load_from_file(path_str.c_str(), mparams);
    if (model == nullptr) {
        LOGE("Failed to load GGUF model from %s", path_str.c_str());
        return JNI_FALSE;
    }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(clamped_ctx);
    cparams.n_batch = 512;
    cparams.n_ubatch = 256;
    cparams.n_threads = clamped_threads;
    cparams.n_threads_batch = clamped_threads;
    cparams.no_perf = true;

    llama_context * ctx = llama_init_from_model(model, cparams);
    if (ctx == nullptr) {
        LOGE("Failed to initialize llama_context");
        llama_model_free(model);
        return JNI_FALSE;
    }

    g_model = model;
    g_ctx = ctx;
    g_n_ctx = clamped_ctx;
    g_n_threads = clamped_threads;
    g_cancel_requested.store(false);

    LOGI("Model loaded successfully");
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_localmind_departmentai_domain_inference_LlamaNativeBridge_nativeUnloadModel(
        JNIEnv * /* env */,
        jobject /* thiz */) {
    g_cancel_requested.store(true);
    std::lock_guard<std::mutex> lock(g_mutex);
    unload_locked();
    LOGI("Model unloaded");
}

JNIEXPORT jboolean JNICALL
Java_com_localmind_departmentai_domain_inference_LlamaNativeBridge_nativeIsModelLoaded(
        JNIEnv * /* env */,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return (g_model != nullptr && g_ctx != nullptr) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_localmind_departmentai_domain_inference_LlamaNativeBridge_nativeStopGeneration(
        JNIEnv * /* env */,
        jobject /* thiz */) {
    g_cancel_requested.store(true);
}

JNIEXPORT jstring JNICALL
Java_com_localmind_departmentai_domain_inference_LlamaNativeBridge_nativeGenerate(
        JNIEnv * env,
        jobject /* thiz */,
        jstring prompt_jstr,
        jint max_tokens,
        jfloat temperature,
        jfloat top_p,
        jfloat repeat_penalty,
        jobject callback) {
    if (prompt_jstr == nullptr) {
        return env->NewStringUTF("");
    }

    const char * prompt_cstr = env->GetStringUTFChars(prompt_jstr, nullptr);
    if (prompt_cstr == nullptr) {
        return env->NewStringUTF("");
    }
    std::string prompt(prompt_cstr);
    env->ReleaseStringUTFChars(prompt_jstr, prompt_cstr);

    jmethodID on_token_method = nullptr;
    if (callback != nullptr) {
        jclass cb_class = env->GetObjectClass(callback);
        if (cb_class != nullptr) {
            on_token_method = env->GetMethodID(cb_class, "onToken", "(Ljava/lang/String;)V");
            env->DeleteLocalRef(cb_class);
        }
    }

    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_model == nullptr || g_ctx == nullptr) {
        LOGW("nativeGenerate called with no model loaded");
        return env->NewStringUTF("");
    }

    g_cancel_requested.store(false);
    llama_memory_clear(llama_get_memory(g_ctx), true);

    const llama_vocab * vocab = llama_model_get_vocab(g_model);
    if (vocab == nullptr) {
        LOGE("Model vocab is null");
        return env->NewStringUTF("");
    }

    // Tokenize prompt
    const int32_t prompt_len_est = static_cast<int32_t>(prompt.size()) + 16;
    std::vector<llama_token> tokens(prompt_len_est);
    int32_t n_prompt = llama_tokenize(
            vocab,
            prompt.c_str(),
            static_cast<int32_t>(prompt.size()),
            tokens.data(),
            static_cast<int32_t>(tokens.size()),
            true,
            true);

    if (n_prompt < 0) {
        tokens.resize(static_cast<size_t>(-n_prompt));
        n_prompt = llama_tokenize(
                vocab,
                prompt.c_str(),
                static_cast<int32_t>(prompt.size()),
                tokens.data(),
                static_cast<int32_t>(tokens.size()),
                true,
                true);
    }

    if (n_prompt <= 0) {
        LOGE("Prompt tokenization failed");
        return env->NewStringUTF("");
    }
    tokens.resize(static_cast<size_t>(n_prompt));

    // Keep room for generation inside n_ctx
    const int32_t max_new = (max_tokens > 0 && max_tokens <= 1024) ? max_tokens : 320;
    if (n_prompt >= g_n_ctx - 32) {
        LOGW("Prompt (%d tokens) exceeds safe context budget (%d); truncating head", n_prompt, g_n_ctx);
        const int32_t keep = g_n_ctx - std::min(max_new, 256) - 16;
        if (keep > 64 && static_cast<int32_t>(tokens.size()) > keep) {
            tokens.erase(tokens.begin(), tokens.end() - keep);
            n_prompt = static_cast<int32_t>(tokens.size());
        }
    }

    // Decode prompt in batches
    const int32_t batch_size = 256;
    for (int32_t i = 0; i < n_prompt; i += batch_size) {
        if (g_cancel_requested.load()) {
            return env->NewStringUTF("");
        }
        const int32_t chunk = std::min(batch_size, n_prompt - i);
        llama_batch batch = llama_batch_get_one(tokens.data() + i, chunk);
        if (llama_decode(g_ctx, batch) != 0) {
            LOGE("llama_decode failed during prompt eval at offset %d", i);
            return env->NewStringUTF("");
        }
    }

    // Build sampler chain tuned for deterministic grounded RAG
    auto sparams = llama_sampler_chain_default_params();
    sparams.no_perf = true;
    llama_sampler * smpl = llama_sampler_chain_init(sparams);

    const float clamped_repeat = (repeat_penalty >= 1.0f && repeat_penalty <= 1.5f) ? repeat_penalty : 1.1f;
    llama_sampler_chain_add(smpl, llama_sampler_init_penalties(64, clamped_repeat, 0.0f, 0.0f));

    if (temperature <= 0.05f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        const float clamped_top_p = (top_p > 0.05f && top_p <= 1.0f) ? top_p : 0.9f;
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(clamped_top_p, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(42u));
    }

    std::string generated;
    std::string pending_utf8;
    char piece_buf[256];

    for (int32_t step = 0; step < max_new; ++step) {
        if (g_cancel_requested.load()) {
            break;
        }
        if (n_prompt + step >= g_n_ctx - 1) {
            break;
        }

        llama_token new_token = llama_sampler_sample(smpl, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, new_token)) {
            break;
        }

        const int32_t n_piece = llama_token_to_piece(vocab, new_token, piece_buf, sizeof(piece_buf), 0, true);
        if (n_piece > 0) {
            std::string piece(piece_buf, static_cast<size_t>(n_piece));
            generated += piece;

            if (contains_stop_sequence(generated)) {
                generated = strip_stop_suffix(generated);
                break;
            }

            if (on_token_method != nullptr && callback != nullptr) {
                pending_utf8 += piece;
                // Only emit complete UTF-8 sequences to avoid JNI Modified UTF-8 issues
                if (pending_utf8.size() >= 1 && (static_cast<unsigned char>(pending_utf8.back()) < 0x80 || pending_utf8.size() >= 4)) {
                    jstring tok_jstr = env->NewStringUTF(pending_utf8.c_str());
                    if (tok_jstr != nullptr) {
                        env->CallVoidMethod(callback, on_token_method, tok_jstr);
                        env->DeleteLocalRef(tok_jstr);
                    }
                    pending_utf8.clear();
                    if (env->ExceptionCheck()) {
                        env->ExceptionClear();
                        LOGW("Exception in Java token callback; stopping generation");
                        break;
                    }
                }
            }
        }

        llama_batch next_batch = llama_batch_get_one(&new_token, 1);
        if (llama_decode(g_ctx, next_batch) != 0) {
            LOGE("llama_decode failed during token generation step %d", step);
            break;
        }
    }

    if (!pending_utf8.empty() && on_token_method != nullptr && callback != nullptr && !g_cancel_requested.load()) {
        std::string clean_tail = strip_stop_suffix(pending_utf8);
        if (!clean_tail.empty()) {
            jstring tok_jstr = env->NewStringUTF(clean_tail.c_str());
            if (tok_jstr != nullptr) {
                env->CallVoidMethod(callback, on_token_method, tok_jstr);
                env->DeleteLocalRef(tok_jstr);
            }
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
            }
        }
    }

    llama_sampler_free(smpl);
    return env->NewStringUTF(strip_stop_suffix(generated).c_str());
}

} // extern "C"
