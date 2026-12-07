#include <jni.h>
#include <string>
#include <vector>
#include <atomic>
#include <mutex>
#include "llama.h"

namespace {
    llama_model* g_model = nullptr;
    llama_context* g_ctx = nullptr;
    std::atomic<bool> g_stop_requested{false};
    std::mutex g_engine_mutex;

    void clear_kv_cache() {
        if (!g_ctx) return;
        llama_memory_t mem = llama_get_memory(g_ctx);
        if (mem) {
            llama_memory_clear(mem, true);
        }
    }
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_gontijotech_ggufchat_engine_LlamaEngine_nativeInitModel(
        JNIEnv* env,
        jobject,
        jstring jModelPath,
        jint nCtx,
        jint nThreads) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    if (!jModelPath) return JNI_FALSE;

    const char* path = env->GetStringUTFChars(jModelPath, nullptr);
    if (!path) return JNI_FALSE;

    if (g_ctx) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }

    llama_backend_init();

    llama_model_params model_params = llama_model_default_params();
    g_model = llama_model_load_from_file(path, model_params);
    env->ReleaseStringUTFChars(jModelPath, path);

    if (!g_model) {
        return JNI_FALSE;
    }

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = static_cast<uint32_t>(nCtx > 0 ? nCtx : 2048);
    ctx_params.n_batch = ctx_params.n_ctx;
    ctx_params.n_threads = nThreads > 0 ? nThreads : 4;
    ctx_params.n_threads_batch = ctx_params.n_threads;

    g_ctx = llama_init_from_model(g_model, ctx_params);
    if (!g_ctx) {
        llama_model_free(g_model);
        g_model = nullptr;
        return JNI_FALSE;
    }

    return JNI_TRUE;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_gontijotech_ggufchat_engine_LlamaEngine_nativeGenerateStream(
        JNIEnv* env,
        jobject,
        jstring jPrompt,
        jint maxTokens,
        jfloat temperature,
        jobject jCallback) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    if (!g_model || !g_ctx || !jCallback || !jPrompt) return;

    g_stop_requested.store(false);
    clear_kv_cache();

    const char* prompt_cstr = env->GetStringUTFChars(jPrompt, nullptr);
    if (!prompt_cstr) return;
    std::string prompt(prompt_cstr);
    env->ReleaseStringUTFChars(jPrompt, prompt_cstr);

    const llama_vocab* vocab = llama_model_get_vocab(g_model);

    int32_t n_prompt_tokens = -llama_tokenize(
            vocab,
            prompt.c_str(),
            static_cast<int32_t>(prompt.size()),
            nullptr,
            0,
            true,
            true
    );
    if (n_prompt_tokens <= 0) return;

    std::vector<llama_token> prompt_tokens(n_prompt_tokens);
    if (llama_tokenize(
            vocab,
            prompt.c_str(),
            static_cast<int32_t>(prompt.size()),
            prompt_tokens.data(),
            static_cast<int32_t>(prompt_tokens.size()),
            true,
            true
    ) < 0) {
        return;
    }

    const uint32_t n_ctx = llama_n_ctx(g_ctx);
    if (static_cast<uint32_t>(prompt_tokens.size()) >= n_ctx) {
        return;
    }

    llama_batch batch = llama_batch_get_one(
            prompt_tokens.data(),
            static_cast<int32_t>(prompt_tokens.size())
    );

    if (llama_decode(g_ctx, batch) != 0) {
        return;
    }

    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    llama_sampler* smpl = llama_sampler_chain_init(sparams);
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    jclass cbClass = env->GetObjectClass(jCallback);
    jmethodID onTokenMethod = cbClass
            ? env->GetMethodID(cbClass, "onToken", "(Ljava/lang/String;)V")
            : nullptr;

    int n_generated = 0;
    int32_t n_cur = static_cast<int32_t>(prompt_tokens.size());

    while (n_generated < maxTokens && !g_stop_requested.load()) {
        if (static_cast<uint32_t>(n_cur) >= n_ctx) {
            break;
        }

        llama_token new_token_id = llama_sampler_sample(smpl, g_ctx, -1);

        if (llama_vocab_is_eog(vocab, new_token_id)) {
            break;
        }

        char buf[256];
        int n_chars = llama_token_to_piece(vocab, new_token_id, buf, sizeof(buf) - 1, 0, true);
        if (n_chars > 0) {
            buf[n_chars] = '\0';
            jstring jPiece = env->NewStringUTF(buf);
            if (jPiece != nullptr && onTokenMethod != nullptr) {
                env->CallVoidMethod(jCallback, onTokenMethod, jPiece);
                env->DeleteLocalRef(jPiece);
            }
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                break;
            }
        }

        llama_batch next_batch = llama_batch_get_one(&new_token_id, 1);
        if (llama_decode(g_ctx, next_batch) != 0) {
            break;
        }

        n_cur++;
        n_generated++;
    }

    llama_sampler_free(smpl);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_gontijotech_ggufchat_engine_LlamaEngine_nativeStopGeneration(JNIEnv*, jobject) {
    g_stop_requested.store(true);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_gontijotech_ggufchat_engine_LlamaEngine_nativeRelease(JNIEnv*, jobject) {
    g_stop_requested.store(true);
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    if (g_ctx) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    llama_backend_free();
}
