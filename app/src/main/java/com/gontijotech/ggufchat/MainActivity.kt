package com.gontijotech.ggufchat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import com.gontijotech.ggufchat.engine.LlamaEngine
import com.gontijotech.ggufchat.ui.ChatScreen

class MainActivity : ComponentActivity() {

    private lateinit var engine: LlamaEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = LlamaEngine()

        setContent {
            MaterialTheme {
                ChatScreen(engine = engine)
            }
        }
    }

    override fun onDestroy() {
        if (::engine.isInitialized) {
            engine.release()
        }
        super.onDestroy()
    }
}
