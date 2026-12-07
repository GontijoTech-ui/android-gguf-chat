package com.gontijotech.ggufchat.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn

class LlamaEngine {

    init {
        System.loadLibrary("gtstore_llama_jni")
    }

    interface TokenCallback {
        fun onToken(token: String)
    }

    fun initialize(modelPath: String, nCtx: Int = 2048, nThreads: Int = 4): Boolean {
        return nativeInitModel(modelPath, nCtx, nThreads)
    }

    fun streamPrompt(
        prompt: String,
        maxTokens: Int = 512,
        temperature: Float = 0.7f
    ): Flow<String> = callbackFlow {
        val cb = object : TokenCallback {
            override fun onToken(token: String) {
                trySend(token)
            }
        }

        nativeGenerateStream(prompt, maxTokens, temperature, cb)
        close()

        awaitClose {
            nativeStopGeneration()
        }
    }.flowOn(Dispatchers.IO)

    fun stop() {
        nativeStopGeneration()
    }

    fun release() {
        nativeRelease()
    }

    private external fun nativeInitModel(modelPath: String, nCtx: Int, nThreads: Int): Boolean
    private external fun nativeGenerateStream(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        callback: TokenCallback
    )
    private external fun nativeStopGeneration()
    private external fun nativeRelease()
}
