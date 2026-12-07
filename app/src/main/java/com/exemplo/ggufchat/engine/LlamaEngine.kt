package com.exemplo.ggufchat.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

class LlamaEngine {

    init {
        System.loadLibrary("gguf_chat_jni")
    }

    fun initialize(modelPath: String, nCtx: Int = 2048, nThreads: Int = 4): Boolean {
        return nativeInitModel(modelPath, nCtx, nThreads)
    }

    fun streamPrompt(prompt: String, maxTokens: Int = 512): Flow<String> = flow {
        // Aqui você conectará o loop de decodificação token a token via JNI,
        // emitindo cada string decodificada conforme o modelo gera.
        emit(nativeGenerateChunked(prompt, maxTokens))
    }.flowOn(Dispatchers.IO)

    fun stop() {
        nativeStopGeneration()
    }

    fun release() {
        nativeRelease()
    }

    private external fun nativeInitModel(modelPath: String, nCtx: Int, nThreads: Int): Boolean
    private external fun nativeGenerateChunked(prompt: String, maxTokens: Int): String
    private external fun nativeStopGeneration()
    private external fun nativeRelease()
}
