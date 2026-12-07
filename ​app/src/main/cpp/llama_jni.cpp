#include <jni.h>
#include <string>
#include <atomic>
#include "llama.h"

namespace {
    llama_model* g_model = nullptr;
    llama_context* g_ctx = nullptr;
    std::atomic<bool> g_stop_requested{false};
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_exemplo_ggufchat_engine_LlamaEngine_nativeInitModel(
        JNIEnv* env,
        jobject,
        jstring jModelPath,
        jint nCtx,
        jint nThreads) {
    const char* path = env->GetStringUTFChars(jModelPath, nullptr);

    llama_backend_init();

    llama_model_params model_params = llama_model_default_params();
    g_model = llama_model_load_from_file(path, model_params);
    env->ReleaseStringUTFChars(jModelPath, path);

    if (!g_model) {
        return JNI_FALSE;
    }

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = nCtx;
    ctx_params.n_threads = nThreads;
    ctx_params.n_threads_batch = nThreads;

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
Java_com_exemplo_ggufchat_engine_LlamaEngine_nativeStopGeneration(JNIEnv*, jobject) {
    g_stop_requested.store(true);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_exemplo_ggufchat_engine_LlamaEngine_nativeRelease(JNIEnv*, jobject) {
    g_stop_requested.store(true);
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
